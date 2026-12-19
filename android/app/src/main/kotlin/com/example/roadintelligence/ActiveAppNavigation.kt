package com.example.roadintelligence

import kotlinx.coroutines.flow.MutableStateFlow

object ActiveAppNavigation {
    val requestedTab = MutableStateFlow<String?>(null)
    val requestedRole = MutableStateFlow<String>("CAR_A")
    val requestedScenario = MutableStateFlow<String>("pothole-emergency")
    val requestedSessionId = MutableStateFlow<String?>(null)
}
