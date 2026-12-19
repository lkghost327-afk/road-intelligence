path = r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\map\MapScreen.kt"
with open(path, "r", encoding="utf-8") as f:
    c = f.read()

# 1. Update Top Bar to a 2-tier layout so all 4 buttons and coordinates are cleanly visible
old_top_bar = """            // High-Tech Live Location & GPS Status Bar
            Surface(
                color = Color(0xFF0F172A).copy(alpha = 0.94f),
                contentColor = Color.White,
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF334155)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (hasGpsFix) Color(0xFF22C55E) else Color(0xFFEAB308))
                        )
                        Column {
                            Text(
                                text = if (hasGpsFix) "LIVE GPS LOCK" else "STANDBY POSITION",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Black,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.5.sp,
                                    color = if (hasGpsFix) Color(0xFF4ADE80) else Color(0xFFFDE047)
                                )
                            )
                            Text(
                                text = String.format(Locale.US, "%.5f°N, %.5f°E • ±%.0fm", carLat, carLon, accuracyM),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp,
                                    color = Color.LightGray
                                )
                            )
                        }
                    }

                    // Mode, Theme & Junction Reporting Controls
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Basemap Theme Toggle (Dark Matter / Voyager)
                        Surface(
                            color = Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF64748B)),
                            modifier = Modifier.clickable {
                                basemapTheme = if (basemapTheme == BasemapTheme.DARK_MATTER) BasemapTheme.VOYAGER else BasemapTheme.DARK_MATTER
                            }
                        ) {
                            Text(
                                text = if (basemapTheme == BasemapTheme.DARK_MATTER) "🌙 DARK" else "☀️ MAP",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = Color(0xFF38BDF8)
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }

                        // Alignment Selector Pill
                        Surface(
                            color = Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF3B82F6)),
                            modifier = Modifier.clickable {
                                alignmentMode = when (alignmentMode) {
                                    TrackerAlignmentMode.ROAD_ALIGNED -> TrackerAlignmentMode.COMPASS_SENSOR
                                    TrackerAlignmentMode.COMPASS_SENSOR -> TrackerAlignmentMode.NORTH_UP
                                    TrackerAlignmentMode.NORTH_UP -> TrackerAlignmentMode.ROAD_ALIGNED
                                }
                            }
                        ) {
                            Text(
                                text = when (alignmentMode) {
                                    TrackerAlignmentMode.ROAD_ALIGNED -> "🛣️ ROAD"
                                    TrackerAlignmentMode.COMPASS_SENSOR -> "🧭 COMPASS"
                                    TrackerAlignmentMode.NORTH_UP -> "⬆️ NORTH"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = Color(0xFF60A5FA)
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }

                        // Junction Reporting Button Pill
                        Surface(
                            color = if (showJunctionSheet) Color(0xFF0284C7) else Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF38BDF8)),
                            modifier = Modifier.clickable { showJunctionSheet = true }
                        ) {
                            Text(
                                text = "📍 JUNCTION",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = Color.White
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }

                        // Ahead HUD Toggle Button (NIRA Dynamics View)
                        Surface(
                            color = if (showAheadCorridorHud) Color(0xFF4F46E5) else Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF6366F1)),
                            modifier = Modifier.clickable { showAheadCorridorHud = !showAheadCorridorHud }
                        ) {
                            Text(
                                text = "👁️ HUD",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = Color.White
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }"""

new_top_bar = """            // High-Tech Live Location & GPS Status Bar
            Surface(
                color = Color(0xFF0F172A).copy(alpha = 0.94f),
                contentColor = Color.White,
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF334155)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    // Row 1: Status Dot, Lock status & Live coordinates
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (hasGpsFix) Color(0xFF22C55E) else Color(0xFFEAB308))
                            )
                            Text(
                                text = if (hasGpsFix) "LIVE GPS LOCK" else "STANDBY POSITION",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Black,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.5.sp,
                                    color = if (hasGpsFix) Color(0xFF4ADE80) else Color(0xFFFDE047)
                                )
                            )
                        }
                        Text(
                            text = String.format(Locale.US, "%.5f°N, %.5f°E • ±%.0fm", carLat, carLon, accuracyM),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                color = Color.LightGray
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Row 2: Mode, Theme, Junction & HUD Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Basemap Theme Toggle (Dark Matter / Voyager)
                        Surface(
                            color = Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF64748B)),
                            modifier = Modifier.clickable {
                                basemapTheme = if (basemapTheme == BasemapTheme.DARK_MATTER) BasemapTheme.VOYAGER else BasemapTheme.DARK_MATTER
                            }
                        ) {
                            Text(
                                text = if (basemapTheme == BasemapTheme.DARK_MATTER) "🌙 DARK" else "☀️ MAP",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = Color(0xFF38BDF8)
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }

                        // Alignment Selector Pill
                        Surface(
                            color = Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF3B82F6)),
                            modifier = Modifier.clickable {
                                alignmentMode = when (alignmentMode) {
                                    TrackerAlignmentMode.ROAD_ALIGNED -> TrackerAlignmentMode.COMPASS_SENSOR
                                    TrackerAlignmentMode.COMPASS_SENSOR -> TrackerAlignmentMode.NORTH_UP
                                    TrackerAlignmentMode.NORTH_UP -> TrackerAlignmentMode.ROAD_ALIGNED
                                }
                            }
                        ) {
                            Text(
                                text = when (alignmentMode) {
                                    TrackerAlignmentMode.ROAD_ALIGNED -> "🛣️ ROAD"
                                    TrackerAlignmentMode.COMPASS_SENSOR -> "🧭 COMPASS"
                                    TrackerAlignmentMode.NORTH_UP -> "⬆️ NORTH"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = Color(0xFF60A5FA)
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }

                        // Junction Reporting Button Pill
                        Surface(
                            color = if (showJunctionSheet) Color(0xFF0284C7) else Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF38BDF8)),
                            modifier = Modifier.clickable { showJunctionSheet = true }
                        ) {
                            Text(
                                text = "📍 JUNCTION",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = Color.White
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }

                        // Ahead HUD Toggle Button (NIRA Dynamics View)
                        Surface(
                            color = if (showAheadCorridorHud) Color(0xFF4F46E5) else Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF6366F1)),
                            modifier = Modifier.clickable { showAheadCorridorHud = !showAheadCorridorHud }
                        ) {
                            Text(
                                text = if (showAheadCorridorHud) "👁️ HUD [ON]" else "👁️ HUD [OFF]",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = Color.White
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }"""

c = c.replace(old_top_bar.replace("\r\n", "\n"), new_top_bar.replace("\r\n", "\n"))
c = c.replace(old_top_bar, new_top_bar)

# 2. Fix NIRA HUD padding so it doesn't overlap top controls
c = c.replace(
    ".padding(top = if (isLandscape) 12.dp else 94.dp, start = 8.dp)",
    ".padding(top = if (isLandscape) 12.dp else 122.dp, start = 8.dp)"
)

# 3. Make Exit button in NiraAheadCorridorHud easy to tap
c = c.replace(
    'modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)',
    'modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)'
)

with open(path, "w", encoding="utf-8") as f:
    f.write(c)

print("Updated MapScreen.kt layout")
