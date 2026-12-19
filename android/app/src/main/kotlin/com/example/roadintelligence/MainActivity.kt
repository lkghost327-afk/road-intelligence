package com.example.roadintelligence

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.example.roadintelligence.ui.theme.RoadIntelligenceTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        enableEdgeToEdge()
        setContent {
            RoadIntelligenceTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainNavigation()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val tab = intent.getStringExtra("tab")
        if (!tab.isNullOrBlank()) {
            ActiveAppNavigation.requestedTab.value = tab
        }
        val role = intent.getStringExtra("role") ?: intent.getStringExtra("vehicle_id")
        if (!role.isNullOrBlank()) {
            ActiveAppNavigation.requestedRole.value = role.uppercase()
        }
        val scenario = intent.getStringExtra("scenario")
        if (!scenario.isNullOrBlank()) {
            ActiveAppNavigation.requestedScenario.value = scenario
        }
        val sessId = intent.getStringExtra("session_id")
        if (!sessId.isNullOrBlank()) {
            ActiveAppNavigation.requestedSessionId.value = sessId
        }
    }
}
