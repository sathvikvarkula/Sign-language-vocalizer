package com.example.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.ble.GloveUuids
import com.example.core.models.GloveSide
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.signVocalDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "signvocal_preferences"
)

data class RememberedGlove(
    val address: String,
    val name: String?
)

data class RecognitionPreferences(
    val confidenceThreshold: Float = 0.80f,
    val ttsEnabled: Boolean = true,
    val ttsSpeechRate: Float = 1.0f,
    val ttsCooldownMs: Long = 2_500L
)

class GlovePreferencesRepository(private val context: Context) {

    private object Keys {
        val LEFT_ADDRESS = stringPreferencesKey("left_glove_address")
        val LEFT_NAME = stringPreferencesKey("left_glove_name")
        val RIGHT_ADDRESS = stringPreferencesKey("right_glove_address")
        val RIGHT_NAME = stringPreferencesKey("right_glove_name")
        val STREAM_RATE_HZ = intPreferencesKey("stream_rate_hz")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val CONFIDENCE_THRESHOLD = floatPreferencesKey("confidence_threshold")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val TTS_SPEECH_RATE = floatPreferencesKey("tts_speech_rate")
        val TTS_COOLDOWN_MS = longPreferencesKey("tts_cooldown_ms")
    }

    val leftGloveFlow: Flow<RememberedGlove?> = context.signVocalDataStore.data.map { prefs ->
        prefs[Keys.LEFT_ADDRESS]?.let { address ->
            RememberedGlove(address = address, name = prefs[Keys.LEFT_NAME])
        }
    }

    val rightGloveFlow: Flow<RememberedGlove?> = context.signVocalDataStore.data.map { prefs ->
        prefs[Keys.RIGHT_ADDRESS]?.let { address ->
            RememberedGlove(address = address, name = prefs[Keys.RIGHT_NAME])
        }
    }

    val streamRateHzFlow: Flow<Int> = context.signVocalDataStore.data.map { prefs ->
        val rate = prefs[Keys.STREAM_RATE_HZ] ?: GloveUuids.DEFAULT_STREAM_RATE_HZ
        if (rate in GloveUuids.ALLOWED_STREAM_RATES_HZ) rate else GloveUuids.DEFAULT_STREAM_RATE_HZ
    }

    val themeModeFlow: Flow<AppThemeMode> = context.signVocalDataStore.data.map { prefs ->
        val raw = prefs[Keys.THEME_MODE]
        AppThemeMode.entries.firstOrNull { it.name == raw } ?: AppThemeMode.LIGHT
    }

    val recognitionPrefsFlow: Flow<RecognitionPreferences> = context.signVocalDataStore.data.map { prefs ->
        RecognitionPreferences(
            confidenceThreshold = (prefs[Keys.CONFIDENCE_THRESHOLD] ?: 0.80f).coerceIn(0.50f, 0.95f),
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            ttsSpeechRate = (prefs[Keys.TTS_SPEECH_RATE] ?: 1.0f).coerceIn(0.5f, 1.8f),
            ttsCooldownMs = (prefs[Keys.TTS_COOLDOWN_MS] ?: 2_500L).coerceIn(500L, 10_000L)
        )
    }

    suspend fun saveRememberedGlove(side: GloveSide, address: String, name: String?) {
        context.signVocalDataStore.edit { prefs ->
            when (side) {
                GloveSide.LEFT -> {
                    prefs[Keys.LEFT_ADDRESS] = address
                    if (name != null) prefs[Keys.LEFT_NAME] = name
                }
                GloveSide.RIGHT -> {
                    prefs[Keys.RIGHT_ADDRESS] = address
                    if (name != null) prefs[Keys.RIGHT_NAME] = name
                }
            }
        }
    }

    suspend fun clearRememberedGlove(side: GloveSide) {
        context.signVocalDataStore.edit { prefs ->
            when (side) {
                GloveSide.LEFT -> {
                    prefs.remove(Keys.LEFT_ADDRESS)
                    prefs.remove(Keys.LEFT_NAME)
                }
                GloveSide.RIGHT -> {
                    prefs.remove(Keys.RIGHT_ADDRESS)
                    prefs.remove(Keys.RIGHT_NAME)
                }
            }
        }
    }

    suspend fun setStreamRateHz(hz: Int) {
        val validHz = if (hz in GloveUuids.ALLOWED_STREAM_RATES_HZ) hz else GloveUuids.DEFAULT_STREAM_RATE_HZ
        context.signVocalDataStore.edit { prefs ->
            prefs[Keys.STREAM_RATE_HZ] = validHz
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.signVocalDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setConfidenceThreshold(threshold: Float) {
        context.signVocalDataStore.edit { prefs ->
            prefs[Keys.CONFIDENCE_THRESHOLD] = threshold.coerceIn(0.50f, 0.95f)
        }
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        context.signVocalDataStore.edit { prefs ->
            prefs[Keys.TTS_ENABLED] = enabled
        }
    }

    suspend fun setTtsSpeechRate(rate: Float) {
        context.signVocalDataStore.edit { prefs ->
            prefs[Keys.TTS_SPEECH_RATE] = rate.coerceIn(0.5f, 1.8f)
        }
    }

    suspend fun setTtsCooldownMs(cooldownMs: Long) {
        context.signVocalDataStore.edit { prefs ->
            prefs[Keys.TTS_COOLDOWN_MS] = cooldownMs.coerceIn(500L, 10_000L)
        }
    }
}
