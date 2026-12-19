package com.example.roadintelligence.model

import com.example.roadintelligence.BuildConfig

data class AppSettings(
    val apiBaseUrl: String = BuildConfig.STAGING_API_URL,
    val samplingFps: Int = 2,
    val allowEvidenceUpload: Boolean = true,
    val isAutoSyncEnabled: Boolean = true,
    val syncOverWifiOnly: Boolean = false
)
