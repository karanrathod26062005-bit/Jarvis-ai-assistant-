package com.example.core

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val VOICE_TAG = "VoiceEngine"
private const val GOOGLE_TTS_PACKAGE = "com.google.android.tts"
private const val VOICE_PREFS = "vayu_jarvis_voice_prefs"
private const val KEY_STYLE = "voice_style"
private const val KEY_PITCH = "voice_pitch"
private const val KEY_RATE = "voice_rate"

enum class JarvisVoiceStyle(
    val label: String,
    val subtitle: String,
    val defaultPitch: Float,
    val defaultRate: Float,
) {
    COMMANDER("Jarvis Deep", "Strong, commanding baritone", 0.84f, 0.94f),
    BALANCED("Executive", "Crisp, calm authority", 0.92f, 0.97f),
    WARM("Friendly", "Natural, human warmth", 1.00f, 1.00f);

    companion object {
        fun fromRaw(raw: String?): JarvisVoiceStyle =
            entries.firstOrNull { it.name == raw } ?: COMMANDER
    }
}

data class VoiceSettings(
    val style: JarvisVoiceStyle = JarvisVoiceStyle.COMMANDER,
    val pitch: Float = JarvisVoiceStyle.COMMANDER.defaultPitch,
    val rate: Float = JarvisVoiceStyle.COMMANDER.defaultRate,
    val selectedVoiceName: String = "",
    val activeLocaleTag: String = "hi-IN",
)

class VoiceEngine(private val appContext: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs = appContext.getSharedPreferences(VOICE_PREFS, Context.MODE_PRIVATE)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _listening = MutableStateFlow(false)
    val listening: StateFlow<Boolean> = _listening.asStateFlow()

    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _voiceError = MutableStateFlow<String?>(null)
    val voiceError: StateFlow<String?> = _voiceError.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<VoiceSettings> = _settings.asStateFlow()

    private val _ttsReady = MutableStateFlow(false)
    val ttsReady: StateFlow<Boolean> = _ttsReady.asStateFlow()

    private val _ttsStatus = MutableStateFlow("Initializing voice engine…")
    val ttsStatus: StateFlow<String> = _ttsStatus.asStateFlow()

    private val _systemSpeechFallbackEvent = MutableStateFlow(0)
    val systemSpeechFallbackEvent: StateFlow<Int> = _systemSpeechFallbackEvent.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var triedGoogleTtsFallback = false
    private var pendingSpeak: Pair<String, String>? = null
    private var lastRequestedLanguage: String = "hi-IN"
    private var triedSpeechLocaleFallback = false

    private var onFinalResultCallback: ((String) -> Unit)? = null

    init {
        initTts(enginePackage = null)
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun loadSettings(): VoiceSettings {
        val style = JarvisVoiceStyle.fromRaw(prefs.getString(KEY_STYLE, null))
        val pitch = prefs.getFloat(KEY_PITCH, style.defaultPitch).coerceIn(0.70f, 1.25f)
        val rate = prefs.getFloat(KEY_RATE, style.defaultRate).coerceIn(0.75f, 1.25f)
        return VoiceSettings(style = style, pitch = pitch, rate = rate)
    }

    fun applyStyle(style: JarvisVoiceStyle) {
        prefs.edit()
            .putString(KEY_STYLE, style.name)
            .putFloat(KEY_PITCH, style.defaultPitch)
            .putFloat(KEY_RATE, style.defaultRate)
            .apply()
        _settings.value = _settings.value.copy(
            style = style,
            pitch = style.defaultPitch,
            rate = style.defaultRate,
        )
        runOnMain { applyTtsParameters(lastRequestedLanguage) }
    }

    fun updatePitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.70f, 1.25f)
        prefs.edit().putFloat(KEY_PITCH, clamped).apply()
        _settings.value = _settings.value.copy(pitch = clamped)
        runOnMain { textToSpeech?.setPitch(clamped) }
    }

    fun updateRate(rate: Float) {
        val clamped = rate.coerceIn(0.75f, 1.25f)
        prefs.edit().putFloat(KEY_RATE, clamped).apply()
        _settings.value = _settings.value.copy(rate = clamped)
        runOnMain { textToSpeech?.setSpeechRate(clamped) }
    }

    fun reinitializeTts() {
        runOnMain {
            _ttsReady.value = false
            _ttsStatus.value = "Reconnecting voice engine…"
            try {
                textToSpeech?.stop()
                textToSpeech?.shutdown()
            } catch (_: Exception) {
            }
            textToSpeech = null
            triedGoogleTtsFallback = false
            initTts(enginePackage = GOOGLE_TTS_PACKAGE)
        }
    }

    private fun initTts(enginePackage: String?) {
        runOnMain {
            try {
                _ttsStatus.value = if (enginePackage != null) {
                    "Connecting Google Speech engine…"
                } else {
                    "Initializing voice engine…"
                }
                val listener = TextToSpeech.OnInitListener { status ->
                    runOnMain {
                        if (status == TextToSpeech.SUCCESS) {
                            configureReadyTts()
                        } else if (!triedGoogleTtsFallback) {
                            triedGoogleTtsFallback = true
                            Log.w(VOICE_TAG, "Default TTS failed ($status); retrying $GOOGLE_TTS_PACKAGE")
                            try {
                                textToSpeech?.shutdown()
                            } catch (_: Exception) {
                            }
                            textToSpeech = null
                            initTts(enginePackage = GOOGLE_TTS_PACKAGE)
                        } else {
                            _ttsReady.value = false
                            _ttsStatus.value = "Voice engine unavailable — tap Settings"
                            _voiceError.value = "Voice engine ready nahi ho saka. Settings mein Google Speech Services install/enable karein."
                            Log.w(VOICE_TAG, "TTS initialization failed with status $status")
                        }
                    }
                }
                textToSpeech = if (enginePackage != null) {
                    TextToSpeech(appContext, listener, enginePackage)
                } else {
                    TextToSpeech(appContext, listener)
                }
            } catch (e: Exception) {
                Log.e(VOICE_TAG, "Failed to initialize TextToSpeech", e)
                if (!triedGoogleTtsFallback && enginePackage == null) {
                    triedGoogleTtsFallback = true
                    initTts(enginePackage = GOOGLE_TTS_PACKAGE)
                } else {
                    _ttsReady.value = false
                    _ttsStatus.value = "Voice engine unavailable"
                    _voiceError.value = "Is phone par Text-to-Speech engine nahi mila."
                }
            }
        }
    }

    private fun configureReadyTts() {
        val tts = textToSpeech ?: return
        try {
            // USAGE_MEDIA routes reliably through the main media speaker on all Android devices and emulators.
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            tts.setAudioAttributes(attributes)
        } catch (e: Exception) {
            Log.w(VOICE_TAG, "Unable to set audio attributes", e)
        }

        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _speaking.value = true
            }

            override fun onDone(utteranceId: String?) {
                _speaking.value = false
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _speaking.value = false
                _voiceError.value = "Awaaz play nahi ho saki. Voice Settings check karein."
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                _speaking.value = false
                _voiceError.value = "TTS playback error ($errorCode). Volume aur Voice Settings check karein."
            }
        })

        val locale = applyTtsParameters(lastRequestedLanguage)
        _ttsReady.value = true
        val voiceLabel = _settings.value.selectedVoiceName.ifBlank { locale.displayLanguage.ifBlank { locale.toLanguageTag() } }
        _ttsStatus.value = "Ready • ${locale.toLanguageTag()} ($voiceLabel)"

        val queued = pendingSpeak
        if (queued != null) {
            pendingSpeak = null
            speakInternal(queued.first, queued.second)
        }
    }

    private fun pickBestJarvisVoice(chosenLocale: Locale): Voice? {
        val voices = try {
            textToSpeech?.voices?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        if (voices.isEmpty()) return null

        val targetLang = chosenLocale.language
        val matching = voices.filter { v ->
            v.locale.language.equals(targetLang, ignoreCase = true) &&
                !v.features.contains("notInstalled")
        }
        if (matching.isEmpty()) return null

        return matching.maxByOrNull { v ->
            val name = v.name.lowercase(Locale.ROOT)
            var score = v.quality * 10
            if (v.locale.country.equals(chosenLocale.country, ignoreCase = true)) score += 25
            if (!v.isNetworkConnectionRequired) score += 20
            if ("hie" in name || "hid" in name || "ene" in name || "male" in name || "man" in name) score += 35
            if ("neural" in name || "wavenet" in name || "enhanced" in name || "local" in name) score += 15
            score - v.latency
        }
    }

    private fun applyTtsParameters(languageTag: String): Locale {
        val tts = textToSpeech ?: return Locale("hi", "IN")
        lastRequestedLanguage = languageTag

        val candidates = buildList {
            if (languageTag.startsWith("en", ignoreCase = true)) {
                add(Locale("en", "IN"))
                add(Locale.US)
                add(Locale.ENGLISH)
                add(Locale("hi", "IN"))
            } else {
                add(Locale("hi", "IN"))
                add(Locale("en", "IN"))
                add(Locale.getDefault())
                add(Locale.US)
                add(Locale.ENGLISH)
            }
        }.distinctBy { "${it.language}_${it.country}" }

        var chosenLocale = candidates.first()
        var languageSet = false
        for (candidate in candidates) {
            val result = try {
                tts.setLanguage(candidate)
            } catch (_: Exception) {
                TextToSpeech.LANG_NOT_SUPPORTED
            }
            if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                chosenLocale = candidate
                languageSet = true
                break
            }
        }

        if (!languageSet) {
            _ttsStatus.value = "Voice pack missing — open Settings"
        }

        val bestVoice = pickBestJarvisVoice(chosenLocale)
        var voiceName = ""
        if (bestVoice != null) {
            try {
                val res = tts.setVoice(bestVoice)
                if (res == TextToSpeech.SUCCESS) {
                    voiceName = bestVoice.name.substringAfterLast("-").take(14)
                }
            } catch (_: Exception) {
            }
        }

        val s = _settings.value
        tts.setPitch(s.pitch.coerceIn(0.70f, 1.25f))
        tts.setSpeechRate(s.rate.coerceIn(0.75f, 1.25f))
        _settings.value = s.copy(
            selectedVoiceName = voiceName,
            activeLocaleTag = chosenLocale.toLanguageTag(),
        )
        return chosenLocale
    }

    fun isSpeechRecognitionAvailable(): Boolean {
        return try {
            SpeechRecognizer.isRecognitionAvailable(appContext)
        } catch (_: Exception) {
            false
        }
    }

    fun startListening(languageTag: String = "hi-IN", onFinalResult: (String) -> Unit) {
        lastRequestedLanguage = languageTag
        onFinalResultCallback = onFinalResult
        triedSpeechLocaleFallback = false

        runOnMain {
            stopSpeaking()
            _voiceError.value = null
            _partialText.value = ""

            if (!isSpeechRecognitionAvailable()) {
                _voiceError.value = "System voice dialog open kar raha hoon…"
                _systemSpeechFallbackEvent.value += 1
                return@runOnMain
            }

            startInlineSpeechRecognizer(languageTag)
        }
    }

    private fun startInlineSpeechRecognizer(languageTag: String) {
        try {
            speechRecognizer?.let { old ->
                try {
                    old.cancel()
                } catch (_: Exception) {
                }
                try {
                    old.destroy()
                } catch (_: Exception) {
                }
            }
            speechRecognizer = null

            val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _listening.value = true
                    _rmsLevel.value = 0.12f
                }

                override fun onBeginningOfSpeech() {
                    _listening.value = true
                }

                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    _rmsLevel.value = normalized
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _listening.value = false
                    _rmsLevel.value = 0f
                }

                override fun onError(error: Int) {
                    _listening.value = false
                    _rmsLevel.value = 0f
                    handleSpeechError(error, languageTag)
                }

                override fun onResults(results: Bundle?) {
                    _listening.value = false
                    _rmsLevel.value = 0f
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull()?.trim().orEmpty()
                    _partialText.value = ""
                    if (text.isNotBlank()) {
                        onFinalResultCallback?.invoke(text)
                    } else {
                        _voiceError.value = "Awaaz clear nahi mili, Karan Sir. Dobara boliye."
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (partial.isNotBlank()) {
                        _partialText.value = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = createSystemSpeechIntent(languageTag).apply {
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            }
            recognizer.startListening(intent)
        } catch (e: Exception) {
            Log.e(VOICE_TAG, "Failed to start inline SpeechRecognizer", e)
            _listening.value = false
            _rmsLevel.value = 0f
            _voiceError.value = "Inline mic busy tha — system voice dialog open kar raha hoon."
            _systemSpeechFallbackEvent.value += 1
        }
    }

    private fun handleSpeechError(error: Int, attemptedLocale: String) {
        if ((error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) &&
            !triedSpeechLocaleFallback
        ) {
            triedSpeechLocaleFallback = true
            val fallbackLocale = Locale.getDefault().toLanguageTag()
                .takeIf { !it.equals(attemptedLocale, ignoreCase = true) } ?: "en-US"
            Log.w(VOICE_TAG, "Speech locale $attemptedLocale unavailable; retrying $fallbackLocale")
            startInlineSpeechRecognizer(fallbackLocale)
            return
        }

        val shouldFallbackToSystemDialog = error == SpeechRecognizer.ERROR_CLIENT ||
            error == SpeechRecognizer.ERROR_SERVER ||
            error == SpeechRecognizer.ERROR_AUDIO ||
            error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
            error == SpeechRecognizer.ERROR_TOO_MANY_REQUESTS

        val message = when (error) {
            SpeechRecognizer.ERROR_NO_MATCH ->
                "Awaaz samajh nahi aayi, Karan Sir. Thoda clear boliye ya Mic Dialog try karein."
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                "Kuch sunai nahi diya, Karan Sir. Orb tap karke dobara boliye."
            SpeechRecognizer.ERROR_AUDIO ->
                "Mic audio capture nahi hua — system voice dialog try kar raha hoon."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                "Internet issue ki wajah se voice recognition fail hua."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                "Microphone permission required hai."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                "Speech service busy thi — system dialog khol raha hoon."
            SpeechRecognizer.ERROR_CLIENT ->
                "Inline mic reset kar raha hoon — system dialog use karein."
            SpeechRecognizer.ERROR_SERVER ->
                "Voice server issue — system dialog try kar raha hoon."
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS ->
                "Bahut jaldi retry hua — 1 sec baad system dialog try karein."
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                "Hindi voice recognition pack missing hai. System dialog try karein."
            else ->
                "Voice recognition issue ($error) — Mic Dialog ya typing use karein."
        }
        _voiceError.value = message

        if (shouldFallbackToSystemDialog) {
            _systemSpeechFallbackEvent.value += 1
        }
    }

    fun createSystemSpeechIntent(languageTag: String = lastRequestedLanguage): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Boliye Karan Sir…")
        }
    }

    fun deliverExternalSpeechResult(text: String) {
        val cleaned = text.trim()
        if (cleaned.isBlank()) return
        _voiceError.value = null
        _partialText.value = ""
        onFinalResultCallback?.invoke(cleaned)
    }

    fun stopListening() {
        runOnMain {
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
            } finally {
                _listening.value = false
                _rmsLevel.value = 0f
            }
        }
    }

    fun speak(text: String, languageTag: String = "hi-IN") {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        lastRequestedLanguage = languageTag

        runOnMain {
            if (!_ttsReady.value || textToSpeech == null) {
                pendingSpeak = trimmed to languageTag
                _ttsStatus.value = "Voice starting… queued reply"
                if (textToSpeech == null) {
                    triedGoogleTtsFallback = false
                    initTts(enginePackage = null)
                }
                return@runOnMain
            }
            speakInternal(trimmed, languageTag)
        }
    }

    private fun speakInternal(text: String, languageTag: String) {
        try {
            val currentVolume = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 1
            if (currentVolume == 0) {
                _voiceError.value = "Media Volume 0 (muted) hai, Karan Sir! Phone volume up karein."
            }

            applyTtsParameters(languageTag)
            val cleanText = text
                .replace(Regex("[*_#`~]"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleanText.isBlank()) return

            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
            }
            val result = textToSpeech?.speak(
                cleanText,
                TextToSpeech.QUEUE_FLUSH,
                params,
                UUID.randomUUID().toString(),
            )
            if (result == TextToSpeech.ERROR) {
                Log.w(VOICE_TAG, "TTS speak() returned ERROR; re-initializing")
                _voiceError.value = "Voice engine restart kar raha hoon…"
                pendingSpeak = cleanText to languageTag
                reinitializeTts()
            } else {
                _speaking.value = true
            }
        } catch (e: Exception) {
            Log.e(VOICE_TAG, "TTS speak failed", e)
            _speaking.value = false
            _voiceError.value = "Vayu bol nahi saka. Voice Settings check karein."
        }
    }

    fun testJarvisVoice(preferredName: String = "Karan Sir", languageTag: String = "hi-IN") {
        _voiceError.value = null
        speak(
            "Namaste $preferredName. Vayu aapki seva mein tayyar hai. Strong voice active hai aur main ab clearly bol aur sun sakta hoon.",
            languageTag,
        )
    }

    fun stopSpeaking() {
        runOnMain {
            try {
                textToSpeech?.stop()
            } catch (_: Exception) {
            } finally {
                _speaking.value = false
            }
        }
    }

    fun clearError() {
        _voiceError.value = null
    }

    fun release() {
        runOnMain {
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
                speechRecognizer = null
            } catch (_: Exception) {
            }
            try {
                textToSpeech?.stop()
                textToSpeech?.shutdown()
                textToSpeech = null
            } catch (_: Exception) {
            }
            _ttsReady.value = false
            _listening.value = false
            _speaking.value = false
        }
    }

    companion object {
        fun openTtsSettings(context: Context) {
            val ttsIntent = Intent("com.android.settings.TTS_SETTINGS").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(ttsIntent)
            } catch (_: Exception) {
                try {
                    val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(fallback)
                } catch (_: Exception) {
                }
            }
        }
    }
}
