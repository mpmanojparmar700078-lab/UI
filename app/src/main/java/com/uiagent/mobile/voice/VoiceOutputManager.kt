package com.uiagent.mobile.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.uiagent.mobile.model.VoiceLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

class VoiceOutputManager(context: Context) {

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var initialized = false
    private var initFailed = false
    private var pendingSpeak: Triple<String, String, VoiceLanguage>? = null

    private val _speakingMessageId = MutableStateFlow<String?>(null)
    val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    init {
        ensureInitialized()
    }

    private fun ensureInitialized() {
        if (tts != null || initFailed) return
        try {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    initialized = true
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _speakingMessageId.value = utteranceId
                        }

                        override fun onDone(utteranceId: String?) {
                            if (_speakingMessageId.value == utteranceId) {
                                _speakingMessageId.value = null
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            if (_speakingMessageId.value == utteranceId) {
                                _speakingMessageId.value = null
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            if (_speakingMessageId.value == utteranceId) {
                                _speakingMessageId.value = null
                            }
                        }

                        override fun onStop(utteranceId: String?, interrupted: Boolean) {
                            if (_speakingMessageId.value == utteranceId) {
                                _speakingMessageId.value = null
                            }
                        }
                    })
                    pendingSpeak?.let { (id, text, lang) ->
                        pendingSpeak = null
                        speakNow(id, text, lang)
                    }
                } else {
                    initFailed = true
                    _speakingMessageId.value = null
                    _lastError.value = "Voice output is not available on this device."
                }
            }
        } catch (_: Exception) {
            initFailed = true
            _lastError.value = "Voice output is not available on this device."
        }
    }

    fun speak(messageId: String, rawText: String, voiceLanguage: VoiceLanguage) {
        val cleanText = rawText.trim()
        if (cleanText.isEmpty()) return

        if (initFailed) {
            _lastError.value = "Voice output is not available on this device."
            return
        }

        if (!initialized) {
            pendingSpeak = Triple(messageId, cleanText, voiceLanguage)
            ensureInitialized()
            return
        }

        speakNow(messageId, cleanText, voiceLanguage)
    }

    private fun speakNow(messageId: String, cleanText: String, voiceLanguage: VoiceLanguage) {
        val engine = tts ?: return
        val locale = chooseLocale(cleanText, voiceLanguage)
        val langResult = engine.setLanguage(locale)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            // Fall back cleanly to Indian English or device default
            val fallbackResult = engine.setLanguage(Locale("en", "IN"))
            if (fallbackResult == TextToSpeech.LANG_MISSING_DATA || fallbackResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.getDefault())
            }
        }
        engine.setSpeechRate(1.0f)
        engine.setPitch(1.0f)
        _speakingMessageId.value = messageId
        val result = engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, messageId)
        if (result == TextToSpeech.ERROR) {
            _speakingMessageId.value = null
            _lastError.value = "Could not play voice output."
        }
    }

    fun stop() {
        pendingSpeak = null
        try {
            tts?.stop()
        } catch (_: Exception) {
            // Ignore engine stop errors
        }
        _speakingMessageId.value = null
    }

    fun clearError() {
        _lastError.value = null
    }

    fun release() {
        stop()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
            // Ignore shutdown errors
        }
        tts = null
        initialized = false
    }

    private fun chooseLocale(text: String, preference: VoiceLanguage): Locale = when (preference) {
        VoiceLanguage.HINDI_IN -> Locale("hi", "IN")
        VoiceLanguage.ENGLISH_IN -> Locale("en", "IN")
        VoiceLanguage.AUTO -> {
            val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
            if (hasDevanagari) Locale("hi", "IN") else Locale("en", "IN")
        }
    }
}
