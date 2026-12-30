package com.example.features.recognition

import android.content.Context
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

class GloveTtsSpeaker(context: Context) {

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var speechRate: Float = 1.0f

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _errorText = MutableStateFlow<String?>(null)
    val errorText: StateFlow<String?> = _errorText.asStateFlow()

    fun initialize() {
        if (tts != null) return
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts
                    val langResult = engine?.setLanguage(Locale.getDefault())
                    if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                        langResult == TextToSpeech.LANG_NOT_SUPPORTED
                    ) {
                        engine?.setLanguage(Locale.US)
                    }
                    engine?.setSpeechRate(speechRate)
                    _isReady.value = true
                    _errorText.value = null
                } else {
                    _isReady.value = false
                    _errorText.value = "Text-to-Speech engine unavailable on this device."
                }
            }
        }.onFailure { err ->
            _isReady.value = false
            _errorText.value = err.message ?: "Could not initialize Text-to-Speech."
        }
    }

    fun setSpeechRate(rate: Float) {
        speechRate = rate.coerceIn(0.5f, 1.8f)
        if (_isReady.value) {
            tts?.setSpeechRate(speechRate)
        }
    }

    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || !_isReady.value) return
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "signvocal_${System.currentTimeMillis()}")
    }

    fun stop() {
        tts?.stop()
    }

    fun release() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        _isReady.value = false
    }
}
