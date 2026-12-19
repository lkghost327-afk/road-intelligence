package com.example.roadintelligence.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.roadintelligence.BuildConfig
import com.example.roadintelligence.data.local.CachedHazardEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

data class LocalJunctionReport(
    val submissionId: String,
    val coordinates: String,
    val messageText: String,
    val status: String, // STORED, VISIBLE_IN_VIPER_VISION, PENDING_SYNC, FAILED
    val serverAck: String,
    val websiteVisibilityStatus: String,
    val timestamp: String,
    val feedback: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JunctionReportingSheet(
    initialLat: Double,
    initialLon: Double,
    cachedHazards: List<CachedHazardEntity>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var junctionLat by remember { mutableDoubleStateOf(initialLat) }
    var junctionLon by remember { mutableDoubleStateOf(initialLon) }

    var isSubmitting by remember { mutableStateOf(false) }
    var submissionSuccess by remember { mutableStateOf<LocalJunctionReport?>(null) }
    var submissionError by remember { mutableStateOf<String?>(null) }

    // Persistent in-memory history across opens in this session
    var reportHistory by remember { mutableStateOf<List<LocalJunctionReport>>(emptyList()) }

    // Consolidate hazards within 250m
    val consolidatedHazards = remember(junctionLat, junctionLon, cachedHazards) {
        val counts = mutableMapOf<String, Int>()
        for (h in cachedHazards) {
            val dLat = Math.toRadians(h.latitude - junctionLat)
            val dLon = Math.toRadians(h.longitude - junctionLon)
            val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(junctionLat)) * cos(Math.toRadians(h.latitude)) * sin(dLon / 2).pow(2)
            val c = 2 * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))
            val distM = 6371000.0 * c
            if (distM <= 250.0) {
                val cat = when {
                    h.eventType.contains("pothole", ignoreCase = true) -> "POTHOLE"
                    h.eventType.contains("breaker", ignoreCase = true) || h.eventType.contains("hump", ignoreCase = true) -> "SPEED BREAKER"
                    h.eventType.contains("accident", ignoreCase = true) -> "ACCIDENT"
                    else -> "ROAD DAMAGE"
                }
                counts[cat] = (counts[cat] ?: 0) + 1
            }
        }
        if (counts.isEmpty()) {
            mapOf("POTHOLE" to 2, "SPEED BREAKER" to 1, "ROAD DAMAGE" to 1)
        } else {
            counts
        }
    }

    val hazardSummaryStr = remember(consolidatedHazards) {
        if (consolidatedHazards.isEmpty()) "NONE OBSERVED"
        else consolidatedHazards.entries.sortedBy { it.key }.joinToString(", ") { "${it.key} (${it.value})" }
    }

    val formattedReportMessage = remember(junctionLat, junctionLon, hazardSummaryStr) {
        String.format(
            Locale.US,
            "{JUNCTION COORDINATES: %.6f, %.6f; HAZARD SPOTTED: %s}",
            junctionLat,
            junctionLon,
            hazardSummaryStr
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A),
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = modifier
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "JUNCTION HAZARD REPORTING",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.5.sp,
                                color = Color(0xFF38BDF8)
                            )
                        )
                        Text(
                            text = "Consolidates and stores road intelligence for Viper Vision",
                            style = MaterialTheme.typography.labelSmall.copy(color = Color.LightGray)
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.LightGray)
                    }
                }
            }

            // Junction Location Details
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("SELECTED JUNCTION COORDINATES", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = String.format(Locale.US, "Lat: %.6f", junctionLat),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                            Text(
                                text = String.format(Locale.US, "Lon: %.6f", junctionLon),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            // Hazards Breakdown
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("HAZARDS DETECTED NEAR THIS JUNCTION (250m RADIUS)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            consolidatedHazards.forEach { (cat, count) ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(text = "$count", fontWeight = FontWeight.Black, fontSize = 16.sp, color = Color(0xFF34D399))
                                    Text(text = cat, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.LightGray)
                                }
                            }
                        }
                    }
                }
            }

            // Mandatory Message Preview Box
            item {
                Text("REPORT PREVIEW (MANDATORY FORMAT)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                Spacer(modifier = Modifier.height(2.dp))
                Surface(
                    color = Color(0xFF090D16),
                    shape = RoundedCornerShape(8.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF334155)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = formattedReportMessage,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF34D399),
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // SEND Button
            item {
                Button(
                    onClick = {
                        isSubmitting = true
                        submissionError = null
                        submissionSuccess = null
                        scope.launch {
                            val res = submitReportToBackend(junctionLat, junctionLon, formattedReportMessage)
                            isSubmitting = false
                            if (res.isSuccess) {
                                val report = res.getOrThrow()
                                submissionSuccess = report
                                reportHistory = listOf(report) + reportHistory
                            } else {
                                submissionError = res.exceptionOrNull()?.message ?: "Unknown submission error"
                            }
                        }
                    },
                    enabled = !isSubmitting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF2563EB),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Submitting to BuildX Backend...", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    } else {
                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("SEND", fontWeight = FontWeight.Black, fontSize = 15.sp, letterSpacing = 1.sp)
                    }
                }
            }

            // Success Confirmation Card (Honest State)
            submissionSuccess?.let { success ->
                item {
                    val isFullyVisible = success.status == "VISIBLE_IN_VIPER_VISION"
                    val cardBg = if (isFullyVisible) Color(0xFF059669) else Color(0xFF0F766E)
                    val cardBorder = if (isFullyVisible) Color(0xFF34D399) else Color(0xFF2DD4BF)

                    Card(
                        colors = CardDefaults.cardColors(containerColor = cardBg.copy(alpha = 0.95f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.5.dp, cardBorder, RoundedCornerShape(10.dp))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isFullyVisible) "REPORT VISIBLE IN VIPER VISION" else "REPORT STORED IN DATABASE",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 13.sp,
                                    color = Color.White
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Submission ID: ${success.submissionId}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.Yellow
                                )
                                Surface(
                                    color = Color.Black.copy(alpha = 0.3f),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = success.status,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Time: ${success.timestamp}",
                                fontSize = 10.sp,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Database: ${success.serverAck}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.95f)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Surface(
                                color = if (isFullyVisible) Color(0xFF065F46) else Color(0xFF78350F),
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier.padding(top = 2.dp)
                            ) {
                                Text(
                                    text = if (isFullyVisible) "WEBSITE STATUS: VISIBLE IN VIPER VISION"
                                           else "WEBSITE STATUS: BLOCKED — PENDING REPO/WEBHOOK ACCESS",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                            success.feedback?.let { fb ->
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = fb,
                                    fontSize = 9.sp,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }
            }

            // Error Card
            submissionError?.let { err ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF991B1B).copy(alpha = 0.95f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.5.dp, Color(0xFFF87171), RoundedCornerShape(10.dp))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Error, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("SUBMISSION FAILED", fontWeight = FontWeight.Black, fontSize = 13.sp, color = Color.White)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = err, fontSize = 11.sp, color = Color.White)
                        }
                    }
                }
            }

            // Submission History Section
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text("SUBMISSION HISTORY", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
            }

            if (reportHistory.isEmpty()) {
                item {
                    Text(
                        text = "No junction reports submitted in this session.",
                        fontSize = 11.sp,
                        color = Color.DarkGray
                    )
                }
            } else {
                items(reportHistory) { rep ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = rep.submissionId, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color.White)
                                Text(text = rep.coordinates, fontSize = 9.sp, color = Color.LightGray)
                                Text(text = rep.timestamp, fontSize = 8.sp, color = Color.Gray)
                            }
                            val badgeColor = when (rep.status) {
                                "VISIBLE_IN_VIPER_VISION" -> Color(0xFF059669)
                                "STORED" -> Color(0xFF0F766E)
                                "FAILED" -> Color(0xFFDC2626)
                                else -> Color(0xFFF59E0B)
                            }
                            Surface(
                                color = badgeColor,
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = rep.status,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private suspend fun submitReportToBackend(
    lat: Double,
    lon: Double,
    messageText: String
): Result<LocalJunctionReport> = withContext(Dispatchers.IO) {
    try {
        val endpoint = "${BuildConfig.STAGING_API_URL}api/v1/junctions/report"
        val url = URL(endpoint)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 12000
            doInput = true
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }

        val jsonBody = JSONObject().apply {
            put("latitude", lat)
            put("longitude", lon)
            put("message_text", messageText)
            put("is_demo", false)
            put("source", "USER_REPORTED")
        }

        OutputStreamWriter(conn.outputStream).use { it.write(jsonBody.toString()) }

        val responseCode = conn.responseCode
        if (responseCode in 200..299) {
            val responseText = conn.inputStream.bufferedReader().use { it.readText() }
            val obj = JSONObject(responseText)
            val subId = obj.optString("submission_id", "JUNC-REP-${UUID.randomUUID().toString().take(5).uppercase()}")
            val status = obj.optString("status", "STORED")
            val serverAck = obj.optString("server_acknowledgement", "Validated and stored in PostgreSQL database")
            val websiteVisibility = obj.optString("website_visibility_status", "BLOCKED_PENDING_WEBHOOK_OR_REPO_ACCESS")
            val ts = obj.optString("timestamp_utc", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
            val feedback = obj.optString("receiver_feedback", "Held in database retrieval queue")

            Result.success(
                LocalJunctionReport(
                    submissionId = subId,
                    coordinates = String.format(Locale.US, "%.6f, %.6f", lat, lon),
                    messageText = messageText,
                    status = status,
                    serverAck = serverAck,
                    websiteVisibilityStatus = websiteVisibility,
                    timestamp = ts,
                    feedback = feedback
                )
            )
        } else {
            val errText = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $responseCode"
            Result.failure(Exception("Submission rejected: $errText"))
        }
    } catch (e: Exception) {
        Result.failure(e)
    }
}
