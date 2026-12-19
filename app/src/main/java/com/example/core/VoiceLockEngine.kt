package com.example.core

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

private const val LOCK_TAG = "VoiceLockEngine"
private const val PREFS_NAME = "vayu_voice_lock_prefs"
private const val KEY_ENABLED = "voice_lock_enabled"
private const val KEY_STRICTNESS = "voice_lock_strictness"
private const val KEY_TEMPLATE = "voice_lock_template"
private const val KEY_ENROLLED_SAMPLES = "voice_lock_samples"
private const val KEY_SESSION_SEC = "voice_lock_session_sec"
private const val KEY_PITCH_MEAN = "voice_lock_pitch_mean"
private const val KEY_PITCH_STD = "voice_lock_pitch_std"

private const val SAMPLE_RATE = 16000
private const val FRAME_SIZE = 512
private const val HOP_SIZE = 256
private const val NUM_BANDS = 16
private const val FEATURE_DIM = NUM_BANDS + 4 // 16 log-spectral bands + ZCR + centroid + rolloff + pitchNorm

enum class VoiceLockStrictness(
    val label: String,
    val description: String,
    val threshold: Float,
) {
    BALANCED("Balanced", "Easier in light noise", 0.72f),
    STRICT("Strict", "Recommended for Karan Sir", 0.80f),
    ULTRA("Ultra", "Maximum voice lock", 0.86f);

    companion object {
        fun fromRaw(raw: String?): VoiceLockStrictness =
            entries.firstOrNull { it.name == raw } ?: STRICT
    }
}

data class VoiceLockState(
    val enrolled: Boolean = false,
    val enabled: Boolean = false,
    val enrolledSamples: Int = 0,
    val strictness: VoiceLockStrictness = VoiceLockStrictness.STRICT,
    val sessionWindowSec: Int = 30,
    val sessionUnlockedUntilMs: Long = 0L,
    val enrolling: Boolean = false,
    val verifying: Boolean = false,
    val captureProgress: Float = 0f,
    val lastScore: Float? = null,
    val lastVerified: Boolean? = null,
    val statusNote: String? = null,
) {
    fun isSessionActive(nowMs: Long = System.currentTimeMillis()): Boolean =
        !enabled || !enrolled || nowMs < sessionUnlockedUntilMs
}

data class VoiceVerificationResult(
    val matched: Boolean,
    val score: Float,
    val reason: String,
)

private data class AcousticSignature(
    val embedding: FloatArray,
    val pitchMeanHz: Float,
    val pitchStdHz: Float,
    val voicedFrames: Int,
)

class VoiceLockEngine(private val appContext: Context) {

    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<VoiceLockState> = _state.asStateFlow()

    private val _captureLevel = MutableStateFlow(0f)
    val captureLevel: StateFlow<Float> = _captureLevel.asStateFlow()

    // In-memory staging samples during enrollment
    private val pendingSignatures = mutableListOf<AcousticSignature>()

    private fun loadInitialState(): VoiceLockState {
        val template = prefs.getString(KEY_TEMPLATE, null)
        val samples = prefs.getInt(KEY_ENROLLED_SAMPLES, 0)
        val enrolled = !template.isNullOrBlank() && samples >= 3
        val enabled = enrolled && prefs.getBoolean(KEY_ENABLED, true)
        val strictness = VoiceLockStrictness.fromRaw(prefs.getString(KEY_STRICTNESS, null))
        val sessionSec = prefs.getInt(KEY_SESSION_SEC, 30).coerceIn(0, 120)
        return VoiceLockState(
            enrolled = enrolled,
            enabled = enabled,
            enrolledSamples = samples,
            strictness = strictness,
            sessionWindowSec = sessionSec,
        )
    }

    fun setEnabled(enabled: Boolean) {
        val canEnable = enabled && _state.value.enrolled
        prefs.edit().putBoolean(KEY_ENABLED, canEnable).apply()
        _state.value = _state.value.copy(
            enabled = canEnable,
            sessionUnlockedUntilMs = 0L,
            statusNote = if (canEnable) "Voice Lock active — sirf aapki aawaz sununga." else "Voice Lock paused.",
        )
    }

    fun setStrictness(strictness: VoiceLockStrictness) {
        prefs.edit().putString(KEY_STRICTNESS, strictness.name).apply()
        _state.value = _state.value.copy(strictness = strictness)
    }

    fun setSessionWindowSec(seconds: Int) {
        val clamped = seconds.coerceIn(0, 120)
        prefs.edit().putInt(KEY_SESSION_SEC, clamped).apply()
        _state.value = _state.value.copy(sessionWindowSec = clamped)
    }

    fun lockNow() {
        _state.value = _state.value.copy(
            sessionUnlockedUntilMs = 0L,
            lastVerified = null,
            statusNote = "Voice Lock sealed. Dobara verify kijiye, Karan Sir.",
        )
    }

    fun clearVoiceprint() {
        pendingSignatures.clear()
        prefs.edit()
            .remove(KEY_TEMPLATE)
            .remove(KEY_ENROLLED_SAMPLES)
            .remove(KEY_PITCH_MEAN)
            .remove(KEY_PITCH_STD)
            .putBoolean(KEY_ENABLED, false)
            .apply()
        _state.value = VoiceLockState(
            enrolled = false,
            enabled = false,
            enrolledSamples = 0,
            strictness = _state.value.strictness,
            sessionWindowSec = _state.value.sessionWindowSec,
            statusNote = "Voiceprint delete ho gaya.",
        )
    }

    fun resetPendingEnrollment() {
        pendingSignatures.clear()
        _state.value = _state.value.copy(
            enrolling = false,
            captureProgress = 0f,
            statusNote = null,
        )
    }

    /**
     * Records one ~2.8-second sample and stages it toward the 3-sample voiceprint enrollment.
     */
    suspend fun recordEnrollmentSample(): Result<Int> = withContext(Dispatchers.IO) {
        _state.value = _state.value.copy(
            enrolling = true,
            captureProgress = 0f,
            statusNote = "Boliye, Karan Sir… voiceprint record ho raha hai.",
        )
        try {
            val pcm = capturePcm(durationMs = 2800L)
                ?: return@withContext failEnroll("Microphone access nahi mila.")
            val sig = extractSignature(pcm)
                ?: return@withContext failEnroll("Aawaz bahut dheemi thi. Phone ke paas bolkar dobara try karein.")

            pendingSignatures.add(sig)
            val count = pendingSignatures.size
            if (count >= 3) {
                val template = averageEmbeddings(pendingSignatures.map { it.embedding })
                val meanPitch = pendingSignatures.map { it.pitchMeanHz }.average().toFloat()
                val avgStd = pendingSignatures.map { it.pitchStdHz }.average().toFloat().coerceAtLeast(18f)
                saveTemplate(template, meanPitch, avgStd, count)
                pendingSignatures.clear()
                _state.value = _state.value.copy(
                    enrolled = true,
                    enabled = true,
                    enrolledSamples = count,
                    enrolling = false,
                    captureProgress = 1f,
                    sessionUnlockedUntilMs = 0L,
                    lastVerified = true,
                    lastScore = 1f,
                    statusNote = "Voiceprint locked! Ab Vayu sirf Karan Sir ki aawaz sunega.",
                )
            } else {
                _state.value = _state.value.copy(
                    enrolling = false,
                    captureProgress = count / 3f,
                    statusNote = "Sample $count/3 saved! Agla phrase boliye.",
                )
            }
            Result.success(count)
        } catch (e: Exception) {
            Log.e(LOCK_TAG, "Enrollment capture failed", e)
            failEnroll("Voice recording fail hui: ${e.localizedMessage ?: "Error"}")
        } finally {
            _captureLevel.value = 0f
        }
    }

    /**
     * Captures a short ~2.2-second live sample and verifies against the stored on-device template.
     */
    suspend fun verifySpeaker(): VoiceVerificationResult = withContext(Dispatchers.IO) {
        val current = _state.value
        if (!current.enrolled || !current.enabled) {
            return@withContext VoiceVerificationResult(true, 1f, "Voice Lock off")
        }
        val template = loadTemplate()
            ?: return@withContext VoiceVerificationResult(false, 0f, "Voiceprint missing. Please re-enroll.")
        val refPitch = prefs.getFloat(KEY_PITCH_MEAN, 140f)
        val refPitchStd = prefs.getFloat(KEY_PITCH_STD, 28f).coerceAtLeast(18f)

        _state.value = _state.value.copy(
            verifying = true,
            captureProgress = 0f,
            statusNote = "Aawaz verify ho rahi hai…",
        )
        try {
            val pcm = capturePcm(durationMs = 2200L)
            if (pcm == null) {
                val res = VoiceVerificationResult(false, 0f, "Microphone start nahi ho saka.")
                applyVerifyState(res)
                return@withContext res
            }
            val live = extractSignature(pcm)
            if (live == null) {
                val res = VoiceVerificationResult(false, 0f, "Saaf aawaz nahi mili, Karan Sir. Dobara boliye.")
                applyVerifyState(res)
                return@withContext res
            }

            val spectralSim = cosineSimilarity(template, live.embedding).coerceIn(-1f, 1f)
            // Map cosine similarity [-1,1] cleanly to [0,1] focusing on high-end discrimination
            val spectralScore = ((spectralSim + 0.1f) / 1.1f).coerceIn(0f, 1f)

            // Pitch distance penalty (distinguishes markedly higher/lower speakers cleanly)
            val pitchDiff = abs(live.pitchMeanHz - refPitch)
            val pitchTolerance = max(refPitchStd * 2.2f, 38f)
            val pitchScore = (1f - (pitchDiff / (pitchTolerance * 2.4f))).coerceIn(0f, 1f)

            val combined = (0.76f * spectralScore + 0.24f * pitchScore).coerceIn(0f, 1f)
            val matched = combined >= current.strictness.threshold

            val pct = (combined * 100).toInt()
            val reason = if (matched) {
                "Verified • Karan Sir ($pct% match)"
            } else {
                "Access Denied — yeh Karan Sir ki aawaz nahi hai ($pct% match)"
            }
            val result = VoiceVerificationResult(matched, combined, reason)
            applyVerifyState(result)
            result
        } catch (e: Exception) {
            Log.e(LOCK_TAG, "Verification error", e)
            val res = VoiceVerificationResult(false, 0f, "Verification error: ${e.localizedMessage ?: "Retry"}")
            applyVerifyState(res)
            res
        } finally {
            _captureLevel.value = 0f
        }
    }

    /**
     * Verifies the speaker directly from an already-captured boosted PCM clip (single-tap flow).
     */
    suspend fun verifyFromPcm(pcm: ShortArray): VoiceVerificationResult = withContext(Dispatchers.IO) {
        val current = _state.value
        if (!current.enrolled || !current.enabled) {
            return@withContext VoiceVerificationResult(true, 1f, "Voice Lock off")
        }
        val template = loadTemplate()
            ?: return@withContext VoiceVerificationResult(false, 0f, "Voiceprint missing. Please re-enroll.")
        val refPitch = prefs.getFloat(KEY_PITCH_MEAN, 140f)
        val refPitchStd = prefs.getFloat(KEY_PITCH_STD, 28f).coerceAtLeast(18f)

        val live = extractSignature(pcm)
            ?: return@withContext VoiceVerificationResult(false, 0f, "Aawaz bahut dheemi thi, Karan Sir. Thoda paas boliye.").also {
                applyVerifyState(it)
            }

        val spectralSim = cosineSimilarity(template, live.embedding).coerceIn(-1f, 1f)
        val spectralScore = ((spectralSim + 0.1f) / 1.1f).coerceIn(0f, 1f)
        val pitchDiff = abs(live.pitchMeanHz - refPitch)
        val pitchTolerance = max(refPitchStd * 2.2f, 38f)
        val pitchScore = (1f - (pitchDiff / (pitchTolerance * 2.4f))).coerceIn(0f, 1f)
        val combined = (0.76f * spectralScore + 0.24f * pitchScore).coerceIn(0f, 1f)
        val matched = combined >= current.strictness.threshold
        val pct = (combined * 100).toInt()
        val reason = if (matched) {
            "Verified • Karan Sir ($pct% match)"
        } else {
            "Access Denied — yeh Karan Sir ki aawaz nahi hai ($pct% match)"
        }
        VoiceVerificationResult(matched, combined, reason).also { applyVerifyState(it) }
    }

    private fun applyVerifyState(result: VoiceVerificationResult) {
        val current = _state.value
        val unlockedUntil = if (result.matched && current.sessionWindowSec > 0) {
            System.currentTimeMillis() + current.sessionWindowSec * 1000L
        } else {
            0L
        }
        _state.value = current.copy(
            verifying = false,
            captureProgress = 1f,
            lastScore = result.score,
            lastVerified = result.matched,
            sessionUnlockedUntilMs = unlockedUntil,
            statusNote = result.reason,
        )
    }

    private fun failEnroll(message: String): Result<Int> {
        _state.value = _state.value.copy(
            enrolling = false,
            statusNote = message,
        )
        return Result.failure(IllegalStateException(message))
    }

    @SuppressLint("MissingPermission")
    private fun capturePcm(durationMs: Long): ShortArray? {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return null
        val bufferSize = max(minBuf, SAMPLE_RATE * 2)
        val totalSamples = ((SAMPLE_RATE * durationMs) / 1000L).toInt()
        val output = ShortArray(totalSamples)

        val recorder = createAudioRecorder(MediaRecorder.AudioSource.VOICE_RECOGNITION, bufferSize)
            ?: createAudioRecorder(MediaRecorder.AudioSource.MIC, bufferSize)
            ?: return null

        return try {
            recorder.startRecording()
            var offset = 0
            val chunk = ShortArray(HOP_SIZE * 2)
            while (offset < totalSamples) {
                val read = recorder.read(chunk, 0, minOf(chunk.size, totalSamples - offset))
                if (read <= 0) break
                System.arraycopy(chunk, 0, output, offset, read)
                offset += read

                var sumSq = 0.0
                for (i in 0 until read) {
                    val v = chunk[i] / 32768.0
                    sumSq += v * v
                }
                val rms = sqrt(sumSq / read).toFloat()
                _captureLevel.value = (rms * 14.0f).coerceIn(0f, 1f)
                _state.value = _state.value.copy(
                    captureProgress = (offset.toFloat() / totalSamples.toFloat()).coerceIn(0f, 1f)
                )
            }
            if (offset < SAMPLE_RATE / 2) null else output.copyOf(offset)
        } catch (e: Exception) {
            Log.e(LOCK_TAG, "AudioRecord read failed", e)
            null
        } finally {
            try {
                recorder.stop()
            } catch (_: Exception) {
            }
            recorder.release()
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecorder(source: Int, bufferSize: Int): AudioRecord? {
        return try {
            val rec = AudioRecord(
                source,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
            if (rec.state == AudioRecord.STATE_INITIALIZED) {
                rec
            } else {
                rec.release()
                null
            }
        } catch (e: Exception) {
            Log.w(LOCK_TAG, "AudioRecord source $source failed", e)
            null
        }
    }

    private fun extractSignature(pcm: ShortArray): AcousticSignature? {
        if (pcm.size < FRAME_SIZE * 4) return null

        // Compute frame energies for adaptive VAD
        val frameCount = (pcm.size - FRAME_SIZE) / HOP_SIZE
        if (frameCount < 4) return null
        val energies = DoubleArray(frameCount)
        for (f in 0 until frameCount) {
            val start = f * HOP_SIZE
            var sumSq = 0.0
            for (i in 0 until FRAME_SIZE) {
                val v = pcm[start + i] / 32768.0
                sumSq += v * v
            }
            energies[f] = sqrt(sumSq / FRAME_SIZE)
        }

        val sortedE = energies.sortedArray()
        val noiseFloor = sortedE[sortedE.size / 6]
        val peakE = sortedE[(sortedE.size * 95) / 100]
        val vadThreshold = max(0.015, noiseFloor * 2.2 + (peakE - noiseFloor) * 0.16)

        val window = DoubleArray(FRAME_SIZE) { i -> 0.54 - 0.46 * cos(2.0 * PI * i / (FRAME_SIZE - 1)) }
        val bandAccum = DoubleArray(NUM_BANDS)
        var zcrAccum = 0.0
        var centroidAccum = 0.0
        var rolloffAccum = 0.0
        val pitches = mutableListOf<Float>()
        var voicedFrames = 0

        // Goertzel-like representative frequency bins spanning 110 Hz..3800 Hz (log-spaced)
        val bandFreqs = DoubleArray(NUM_BANDS) { b ->
            val ratio = b.toDouble() / (NUM_BANDS - 1)
            110.0 * Math.pow(3800.0 / 110.0, ratio)
        }

        for (f in 0 until frameCount) {
            if (energies[f] < vadThreshold) continue
            voicedFrames++
            val start = f * HOP_SIZE
            val frame = DoubleArray(FRAME_SIZE) { i -> (pcm[start + i] / 32768.0) * window[i] }

            // Zero crossing rate
            var crossings = 0
            for (i in 1 until FRAME_SIZE) {
                val prev = pcm[start + i - 1]
                val curr = pcm[start + i]
                if ((prev >= 0 && curr < 0) || (prev < 0 && curr >= 0)) crossings++
            }
            zcrAccum += crossings.toDouble() / FRAME_SIZE

            // Log spectral bands via Goertzel power
            val powers = DoubleArray(NUM_BANDS)
            var totalPow = 1e-9
            var weightedFreq = 0.0
            for (b in 0 until NUM_BANDS) {
                val p = goertzelPower(frame, bandFreqs[b])
                powers[b] = p
                totalPow += p
                weightedFreq += p * bandFreqs[b]
            }
            val meanLog = powers.map { log10(it + 1e-6) }.average()
            for (b in 0 until NUM_BANDS) {
                bandAccum[b] += (log10(powers[b] + 1e-6) - meanLog)
            }
            centroidAccum += (weightedFreq / totalPow) / 4000.0

            // Spectral rolloff (85%)
            var cum = 0.0
            var rollIdx = NUM_BANDS - 1
            for (b in 0 until NUM_BANDS) {
                cum += powers[b]
                if (cum >= 0.85 * totalPow) {
                    rollIdx = b
                    break
                }
            }
            rolloffAccum += rollIdx.toDouble() / (NUM_BANDS - 1)

            // Fundamental pitch via autocorrelation (70 Hz - 360 Hz)
            estimatePitchHz(pcm, start)?.let { pitches.add(it) }
        }

        if (voicedFrames < 10) return null

        val embedding = FloatArray(FEATURE_DIM)
        for (b in 0 until NUM_BANDS) {
            embedding[b] = (bandAccum[b] / voicedFrames).toFloat()
        }
        val pitchMean = if (pitches.isNotEmpty()) pitches.sorted()[pitches.size / 2] else 140f
        val pitchStd = if (pitches.size > 3) {
            val mean = pitches.average()
            sqrt(pitches.map { (it - mean) * (it - mean) }.average()).toFloat()
        } else {
            28f
        }

        embedding[NUM_BANDS] = (zcrAccum / voicedFrames).toFloat() * 4f
        embedding[NUM_BANDS + 1] = (centroidAccum / voicedFrames).toFloat() * 2f
        embedding[NUM_BANDS + 2] = (rolloffAccum / voicedFrames).toFloat() * 1.5f
        embedding[NUM_BANDS + 3] = ((pitchMean - 150f) / 120f).coerceIn(-1.5f, 1.5f)

        return AcousticSignature(
            embedding = l2Normalize(embedding),
            pitchMeanHz = pitchMean,
            pitchStdHz = pitchStd,
            voicedFrames = voicedFrames,
        )
    }

    private fun goertzelPower(frame: DoubleArray, targetHz: Double): Double {
        val omega = 2.0 * PI * targetHz / SAMPLE_RATE
        val coeff = 2.0 * cos(omega)
        var s0: Double
        var s1 = 0.0
        var s2 = 0.0
        for (sample in frame) {
            s0 = sample + coeff * s1 - s2
            s2 = s1
            s1 = s0
        }
        val pow = s1 * s1 + s2 * s2 - coeff * s1 * s2
        return max(0.0, pow)
    }

    private fun estimatePitchHz(pcm: ShortArray, start: Int): Float? {
        val minLag = SAMPLE_RATE / 360 // ~44
        val maxLag = SAMPLE_RATE / 70  // ~228
        if (start + FRAME_SIZE + maxLag >= pcm.size) return null

        var bestLag = -1
        var bestCorr = 0.0
        var zeroLag = 1e-9
        for (i in 0 until FRAME_SIZE) {
            val v = pcm[start + i].toDouble()
            zeroLag += v * v
        }
        if (zeroLag < 1e4) return null

        for (lag in minLag..maxLag) {
            var corr = 0.0
            for (i in 0 until FRAME_SIZE step 2) {
                corr += pcm[start + i].toDouble() * pcm[start + i + lag].toDouble()
            }
            val norm = (corr * 2.0) / zeroLag
            if (norm > bestCorr) {
                bestCorr = norm
                bestLag = lag
            }
        }
        return if (bestCorr > 0.42 && bestLag > 0) {
            SAMPLE_RATE.toFloat() / bestLag.toFloat()
        } else {
            null
        }
    }

    private fun averageEmbeddings(list: List<FloatArray>): FloatArray {
        val avg = FloatArray(FEATURE_DIM)
        for (vec in list) {
            for (i in 0 until FEATURE_DIM) avg[i] += vec[i]
        }
        for (i in 0 until FEATURE_DIM) avg[i] /= list.size.toFloat()
        return l2Normalize(avg)
    }

    private fun l2Normalize(vec: FloatArray): FloatArray {
        var normSq = 0.0
        for (v in vec) normSq += v * v
        val norm = sqrt(normSq).toFloat().coerceAtLeast(1e-6f)
        return FloatArray(vec.size) { i -> vec[i] / norm }
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        val denom = sqrt(na * nb).coerceAtLeast(1e-9)
        return (dot / denom).toFloat()
    }

    private fun saveTemplate(template: FloatArray, pitchMean: Float, pitchStd: Float, samples: Int) {
        val serialized = template.joinToString(",") { it.toString() }
        prefs.edit()
            .putString(KEY_TEMPLATE, serialized)
            .putFloat(KEY_PITCH_MEAN, pitchMean)
            .putFloat(KEY_PITCH_STD, pitchStd)
            .putInt(KEY_ENROLLED_SAMPLES, samples)
            .putBoolean(KEY_ENABLED, true)
            .apply()
    }

    private fun loadTemplate(): FloatArray? {
        val raw = prefs.getString(KEY_TEMPLATE, null) ?: return null
        val parts = raw.split(",")
        if (parts.size != FEATURE_DIM) return null
        return try {
            FloatArray(FEATURE_DIM) { i -> parts[i].toFloat() }
        } catch (_: Exception) {
            null
        }
    }
}
