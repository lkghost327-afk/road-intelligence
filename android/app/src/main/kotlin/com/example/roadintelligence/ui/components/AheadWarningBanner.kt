package com.example.roadintelligence.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.roadintelligence.ahead.AheadAlert
import kotlin.math.roundToInt

/**
 * Automotive Heads-Up Display Ahead-of-Vehicle Warning Card.
 * Matches NIRA Dynamics style forward corridor alert presentation.
 */
@Composable
fun AheadWarningBanner(
    alert: AheadAlert?,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit = {},
    onClick: (AheadAlert) -> Unit = {}
) {
    AnimatedVisibility(
        visible = alert != null,
        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
        modifier = modifier
    ) {
        if (alert == null) return@AnimatedVisibility

        val (accentColor, iconText) = when {
            "pothole" in alert.eventType.lowercase() -> Pair(Color(0xFFF97316), "🕳️")
            "speed" in alert.eventType.lowercase() -> Pair(Color(0xFFEAB308), "⚠️")
            "crack" in alert.eventType.lowercase() || "damage" in alert.eventType.lowercase() -> Pair(Color(0xFFFB923C), "⚡")
            "accident" in alert.eventType.lowercase() -> Pair(Color(0xFFEF4444), "🚨")
            else -> Pair(Color(0xFFA855F7), "⚠️")
        }

        val distText = if (alert.distanceAheadMeters >= 1000f) {
            String.format("%.1f km", alert.distanceAheadMeters / 1000f)
        } else {
            "${alert.distanceAheadMeters.roundToInt()}m"
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(16.dp))
                .border(1.5.dp, accentColor.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
                .clickable { onClick(alert) },
            color = Color(0xFF0F172A).copy(alpha = 0.95f),
            shadowElevation = 8.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Circular icon container
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.2f))
                        .border(1.5.dp, accentColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = iconText,
                        fontSize = 22.sp
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Alert details
                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = alert.alertTitle,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.5.sp
                            ),
                            color = accentColor
                        )
                        if (alert.isDiagnostic) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "[DIAGNOSTIC]",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color.LightGray
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = alert.alertMessage,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            color = Color(0xFFE2E8F0)
                        ),
                        maxLines = 2
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Distance ahead and ETA badge
                Column(
                    horizontalAlignment = Alignment.End
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(accentColor.copy(alpha = 0.25f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = distText,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace
                            ),
                            color = Color.White
                        )
                    }

                    if (alert.estimatedTimeToReachSeconds != null) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "ETA ${alert.estimatedTimeToReachSeconds.roundToInt()}s",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = Color(0xFF94A3B8)
                            )
                        )
                    }
                }
            }
        }
    }
}
