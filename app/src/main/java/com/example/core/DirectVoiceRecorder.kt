package com.example.core

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tanh

private const val REC_TAG = "DirectVoiceRecorder"
private const val TARGET_SAMPLE_RATE = 16000
private const val MAX_RECORD_MS = 14_000L
private const val INITIAL_SILENCE_TIMEOUT_MS = 7_000L
private const val TRAILING_SILENCE_STOP_MS = 1_850L
private const val MIN_RECORD_BEFORE_AUTOSTOP_MS = 2_000L
private const val MIN_CLIP_MS = 400L

data class RecordedVoiceClip(
    val pcm: ShortArray,
    val wavBytes: ByteArray,
    val rawRms: Float,
    val boostedRms: Float,
    val peakSample: Int,
    val appliedGain: Float,
    val sampleRateUsed: Int,
    val durationMs: Long,
    val speechDetected: Boolean,
)

class DirectVoiceRecorder {

    private val _recording = MutableStateFlow(false)
    val recording: StateFlow<Boolean> = _recording.asStateFlow()

    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level.asStateFlow()

    private val _elapsedSec = MutableStateFlow(0f)
    val elapsedSec: StateFlow<Float> = _elapsedSec.asStateFlow()

    private val _speechDetected = MutableStateFlow(false)
    val speechDetected: StateFlow<Boolean> = _speechDetected.asStateFlow()

    private val _lastCaptureInfo = MutableStateFlow("No recording yet")
    val lastCaptureInfo: StateFlow<String> = _lastCaptureInfo.asStateFlow()

    private val _manualBoost = MutableStateFlow(1.8f)
    val manualBoost: StateFlow<Float> = _manualBoost.asStateFlow()

    private val stopRequested = AtomicBoolean(false)
    private val cancelRequested = AtomicBoolean(false)

    @Volatile
    private var lastBoostedPcm: ShortArray? = null

    fun setManualBoost(multiplier: Float) {
        _manualBoost.value = multiplier.coerceIn(1.0f, 3.5f)
    }

    fun hasLastClip(): Boolean = lastBoostedPcm != null

    fun requestStop() {
        stopRequested.set(true)
    }

    fun requestCancel() {
        cancelRequested.set(true)
        stopRequested.set(true)
    }

    @SuppressLint("MissingPermission")
    suspend fun recordClip(): Result<RecordedVoiceClip> = withContext(Dispatchers.IO) {
        stopRequested.set(false)
        cancelRequested.set(false)
        _speechDetected.value = false
        _elapsedSec.value = 0f
        _level.value = 0f

        val opened = openRecorderWithFallback()
            ?: return@withContext Result.failure(
                IllegalStateException("Microphone open nahi hua. Permission check karke dobara try karein.")
            )

        val recorder = opened.recorder
        val actualRate = opened.sampleRate
        val chunkSize = max(512, actualRate / 25) // ~40ms
        val collected = ArrayList<Short>(actualRate * 6)
        val chunk = ShortArray(chunkSize)

        return@withContext try {
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                return@withContext Result.failure(
                    IllegalStateException("Mic start nahi hua. Dobara tap karein.")
                )
            }
            _recording.value = true

            val startMs = System.currentTimeMillis()
            var lastVoiceMs = startMs
            var noiseFloor = 0.006f
            var calibratedFrames = 0
            var heardSpeech = false
            var maxSample = 0
            var sumRawSq = 0.0
            var totalSamples = 0L

            while (!stopRequested.get()) {
                val read = recorder.read(chunk, 0, chunk.size)
                if (read < 0) {
                    Log.w(REC_TAG, "AudioRecord read error: $read")
                    break
                }
                if (read == 0) continue

                val nowMs = System.currentTimeMillis()
                val elapsed = nowMs - startMs
                _elapsedSec.value = elapsed / 1000f

                var chunkSumSq = 0.0
                for (i in 0 until read) {
                    val sample = chunk[i]
                    val absVal = abs(sample.toInt())
                    if (absVal > maxSample) maxSample = absVal
                    collected.add(sample)
                    val norm = sample / 32768.0
                    chunkSumSq += norm * norm
                    sumRawSq += norm * norm
                    totalSamples++
                }

                val rms = sqrt(chunkSumSq / read).toFloat()

                // Calibrate ambient noise floor after ignoring initial tap transient
                if (elapsed in 120L..500L && calibratedFrames < 10) {
                    noiseFloor = ((noiseFloor * calibratedFrames) + rms) / (calibratedFrames + 1)
                    calibratedFrames++
                }

                val userBoost = _manualBoost.value
                // Honest 0% when mic produces pure digital zero, responsive boost when speaking
                val visualLevel = if (rms < 0.0004f) {
                    0f
                } else {
                    ((rms - noiseFloor * 0.2f) * 14.0f * userBoost).coerceIn(0.06f, 1f)
                }
                _level.value = visualLevel

                val adaptiveThreshold = max(0.007f, noiseFloor * 1.8f)
                if (elapsed > 140L && rms >= adaptiveThreshold) {
                    heardSpeech = true
                    _speechDetected.value = true
                    lastVoiceMs = nowMs
                }

                if (elapsed >= MAX_RECORD_MS) break
                if (heardSpeech &&
                    elapsed >= MIN_RECORD_BEFORE_AUTOSTOP_MS &&
                    (nowMs - lastVoiceMs) >= TRAILING_SILENCE_STOP_MS
                ) {
                    break
                }
                if (!heardSpeech && elapsed >= INITIAL_SILENCE_TIMEOUT_MS) {
                    break
                }
            }

            if (cancelRequested.get()) {
                return@withContext Result.failure(CancelledRecordingException())
            }

            val totalMs = (collected.size * 1000L) / actualRate
            if (totalMs < MIN_CLIP_MS || collected.size < chunkSize * 3) {
                _lastCaptureInfo.value = "Too short (${totalMs}ms)"
                return@withContext Result.failure(
                    IllegalStateException("Recording chhoti thi (${totalMs}ms). Tap karke 1–2 sec boliye.")
                )
            }

            if (maxSample <= 2) {
                _lastCaptureInfo.value = "0 signal (${actualRate}Hz)"
                return@withContext Result.failure(
                    IllegalStateException(
                        "Mic se zero signal aa raha hai. Phone mic ya emulator toolbar mein Microphone ON karein."
                    )
                )
            }

            val rawPcmFull = ShortArray(collected.size) { i -> collected[i] }
            // Trim initial 100ms button-tap thump if recording is long enough
            val trimCount = minOf((actualRate * 0.10f).toInt(), rawPcmFull.size / 6)
            val trimmed = if (rawPcmFull.size - trimCount > actualRate / 3) {
                rawPcmFull.copyOfRange(trimCount, rawPcmFull.size)
            } else {
                rawPcmFull
            }

            val pcm16k = if (actualRate == TARGET_SAMPLE_RATE) {
                trimmed
            } else {
                resampleLinear(trimmed, actualRate, TARGET_SAMPLE_RATE)
            }

            // 1. High-pass filter (~85 Hz) strips DC offset, finger rumble & low hum
            val cleaned = highPassFilter(pcm16k)

            // 2. Broadcast RMS + 97th-percentile gain normalization (immune to single tap spikes!)
            val processed = studioNormalize(cleaned, _manualBoost.value)
            val boostedPcm = processed.pcm
            lastBoostedPcm = boostedPcm
            val wavBytes = encodeWav(boostedPcm, TARGET_SAMPLE_RATE)

            val rawRms = if (totalSamples > 0) sqrt(sumRawSq / totalSamples).toFloat() else 0f
            val boostPct = (processed.boostedRms * 100f).roundToInt()
            val gainStr = String.format(java.util.Locale.US, "%.1f×", processed.gain)
            _lastCaptureInfo.value = "OK ${String.format(java.util.Locale.US, "%.1f", totalMs / 1000.0)}s • gain $gainStr • RMS $boostPct%"
            Log.i(REC_TAG, "Studio clip: rate=$actualRate ms=$totalMs rawRms=$rawRms boostedRms=${processed.boostedRms} gain=$gainStr wav=${wavBytes.size}B")

            Result.success(
                RecordedVoiceClip(
                    pcm = boostedPcm,
                    wavBytes = wavBytes,
                    rawRms = rawRms,
                    boostedRms = processed.boostedRms,
                    peakSample = maxSample,
                    appliedGain = processed.gain,
                    sampleRateUsed = actualRate,
                    durationMs = totalMs,
                    speechDetected = heardSpeech || processed.boostedRms > 0.03f,
                )
            )
        } catch (e: Exception) {
            Log.e(REC_TAG, "Direct recording failed", e)
            _lastCaptureInfo.value = "Error: ${e.message}"
            Result.failure(IllegalStateException("Audio capture failed: ${e.localizedMessage ?: "Retry"}"))
        } finally {
            _recording.value = false
            _level.value = 0f
            _elapsedSec.value = 0f
            _speechDetected.value = false
            try {
                recorder.stop()
            } catch (_: Exception) {
            }
            recorder.release()
        }
    }

    suspend fun playLastClip(): Result<Unit> = withContext(Dispatchers.IO) {
        val pcm = lastBoostedPcm
            ?: return@withContext Result.failure(IllegalStateException("Pehle ek baar mic se boliye."))
        val byteLen = pcm.size * 2
        val minBuf = AudioTrack.getMinBufferSize(
            TARGET_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(TARGET_SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(max(minBuf, byteLen))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        } catch (e: Exception) {
            return@withContext Result.failure(IllegalStateException("Playback error: ${e.localizedMessage}"))
        }

        return@withContext try {
            track.write(pcm, 0, pcm.size)
            track.play()
            val sleepMs = ((pcm.size * 1000L) / TARGET_SAMPLE_RATE) + 180L
            Thread.sleep(sleepMs)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            try {
                track.stop()
            } catch (_: Exception) {
            }
            track.release()
        }
    }

    private data class OpenedRecorder(val recorder: AudioRecord, val sampleRate: Int)

    @SuppressLint("MissingPermission")
    private fun openRecorderWithFallback(): OpenedRecorder? {
        val sources = listOf(
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.DEFAULT,
        )
        val rates = listOf(16000, 44100, 48000, 8000)

        for (rate in rates) {
            val minBuf = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuf <= 0) continue
            val bufferSize = max(minBuf * 2, rate * 2)

            for (source in sources) {
                try {
                    val rec = AudioRecord(
                        source,
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferSize,
                    )
                    if (rec.state == AudioRecord.STATE_INITIALIZED) {
                        Log.i(REC_TAG, "Opened AudioRecord source=$source rate=$rate buf=$bufferSize")
                        return OpenedRecorder(rec, rate)
                    }
                    rec.release()
                } catch (e: Exception) {
                    Log.w(REC_TAG, "AudioRecord source=$source rate=$rate failed", e)
                }
            }
        }
        return null
    }

    /**
     * 1-pole high-pass filter (~85 Hz at 16kHz) removing DC offset, button thump rumble, and wind hum.
     */
    private fun highPassFilter(input: ShortArray): FloatArray {
        val out = FloatArray(input.size)
        val alpha = 0.967f
        var prevX = 0f
        var prevY = 0f
        for (i in input.indices) {
            val x = input[i] / 32768f
            val y = alpha * (prevY + x - prevX)
            out[i] = y
            prevX = x
            prevY = y
        }
        return out
    }

    private data class NormalizedAudio(val pcm: ShortArray, val gain: Float, val boostedRms: Float)

    /**
     * Robust 97th-percentile speech loudness normalizer:
     * Ignores isolated tap/pop spikes and brings quiet voice right up to broadcast speech loudness (-12 dBFS)
     * with smooth tanh soft-limiting so every Hindi/Hinglish word stays loud and crystal clear.
     */
    private fun studioNormalize(signal: FloatArray, manualBoost: Float): NormalizedAudio {
        if (signal.isEmpty()) return NormalizedAudio(ShortArray(0), 1f, 0f)

        // Subsample absolute magnitudes to estimate 97th-percentile speech amplitude quickly
        val step = max(1, signal.size / 2000)
        val mags = FloatArray((signal.size + step - 1) / step)
        var idx = 0
        var i = 0
        while (i < signal.size && idx < mags.size) {
            mags[idx++] = abs(signal[i])
            i += step
        }
        java.util.Arrays.sort(mags, 0, idx)
        val p97 = mags[(idx * 97) / 100].coerceAtLeast(0.008f)

        // Target speech p97 amplitude ~0.46 (~-12 dBFS average speech), multiplied by user boost preference
        val baseGain = (0.46f / p97) * manualBoost.coerceIn(1.0f, 3.0f)
        val gain = baseGain.coerceIn(1.2f, 24.0f)

        val out = ShortArray(signal.size)
        var sumSq = 0.0
        for (n in signal.indices) {
            val driven = signal[n] * gain
            // Soft tanh limiter protects against harsh clipping when a tap/shout hits
            val limited = tanh(driven.toDouble()).toFloat()
            val sample = (limited * 31500f).roundToInt().coerceIn(-32767, 32767).toShort()
            out[n] = sample
            val norm = sample / 32768.0
            sumSq += norm * norm
        }
        val rms = sqrt(sumSq / out.size).toFloat()
        return NormalizedAudio(out, gain, rms)
    }

    private fun resampleLinear(input: ShortArray, fromRate: Int, toRate: Int): ShortArray {
        if (input.isEmpty() || fromRate == toRate) return input
        val outLen = ((input.size.toLong() * toRate) / fromRate).toInt().coerceAtLeast(1)
        val ratio = fromRate.toDouble() / toRate.toDouble()
        return ShortArray(outLen) { i ->
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, input.size - 1)
            val idx1 = (idx0 + 1).coerceIn(0, input.size - 1)
            val frac = srcPos - idx0
            val sample = input[idx0] * (1.0 - frac) + input[idx1] * frac
            sample.roundToInt().coerceIn(-32767, 32767).toShort()
        }
    }

    private fun encodeWav(pcm: ShortArray, sampleRate: Int): ByteArray {
        val dataSize = pcm.size * 2
        val totalSize = 44 + dataSize
        val out = ByteArrayOutputStream(totalSize)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }
        out.write(header.array())
        val pcmBuffer = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) {
            pcmBuffer.putShort(s)
        }
        out.write(pcmBuffer.array())
        return out.toByteArray()
    }
}

class CancelledRecordingException : Exception("Recording cancelled")
