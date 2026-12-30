package com.example.features.settings

import com.example.ui.theme.AppThemeMode

/**
 * Active settings: BLE sampling rate, theme appearance, recognition threshold, TTS options, and saved gloves.
 */
data class SettingsUiState(
    val streamRateHz: Int = 50,
    val themeMode: AppThemeMode = AppThemeMode.LIGHT,
    val confidenceThreshold: Float = 0.80f,
    val ttsEnabled: Boolean = true,
    val ttsSpeechRate: Float = 1.0f,
    val ttsCooldownMs: Long = 2_500L,
    val leftRememberedAddress: String? = null,
    val rightRememberedAddress: String? = null
)
