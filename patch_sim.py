import re

path = r'C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\simulation\SimulationScreen.kt'
with open(path, 'r', encoding='utf-8') as f:
    text = f.read()

# 1. Imports
imports_to_add = """import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import org.maplibre.android.annotations.Icon
import org.maplibre.android.annotations.IconFactory
import org.maplibre.android.maps.MapLibreMapOptions
"""

if 'import org.maplibre.android.maps.MapLibreMapOptions' not in text:
    text = text.replace('import org.maplibre.android.MapLibre', imports_to_add + 'import org.maplibre.android.MapLibre')

# 2. Icon helpers
helper_code = """// Persistent marker cache for zero-flicker simulation updates
private var simMarkerHazard: Marker? = null
private var simMarkerCarA: Marker? = null
private var simMarkerCarB: Marker? = null
private var simLastCameraUpdateMs = 0L

private var iconCarA: Icon? = null
private var iconCarB: Icon? = null
private var iconHazard: Icon? = null

private fun createVehicleMarkerBitmap(label: String, fillColor: Int, strokeColor: Int): Bitmap {
    val size = 80
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(100, 0, 0, 0)
    }
    canvas.drawCircle(size / 2f, size / 2f + 4f, 34f, shadowPaint)

    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = strokeColor
        style = Paint.Style.FILL
    }
    canvas.drawCircle(size / 2f, size / 2f, 32f, strokePaint)

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fillColor
        style = Paint.Style.FILL
    }
    canvas.drawCircle(size / 2f, size / 2f, 26f, fillPaint)

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = 30f
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }
    val textY = (size / 2f) - ((textPaint.descent() + textPaint.ascent()) / 2f)
    canvas.drawText(label, size / 2f, textY, textPaint)

    return bitmap
}

private fun createHazardMarkerBitmap(): Bitmap {
    val size = 80
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(100, 0, 0, 0)
    }
    canvas.drawCircle(size / 2f, size / 2f + 4f, 34f, shadowPaint)

    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        style = Paint.Style.FILL
    }
    canvas.drawCircle(size / 2f, size / 2f, 32f, borderPaint)

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(239, 68, 68)
        style = Paint.Style.FILL
    }
    canvas.drawCircle(size / 2f, size / 2f, 26f, fillPaint)

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = 34f
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }
    val textY = (size / 2f) - ((textPaint.descent() + textPaint.ascent()) / 2f)
    canvas.drawText("!", size / 2f, textY, textPaint)

    return bitmap
}

private fun ensureSimIcons(context: Context) {
    try {
        if (iconCarA == null) {
            val iconFactory = IconFactory.getInstance(context)
            iconCarA = iconFactory.fromBitmap(createVehicleMarkerBitmap("A", AndroidColor.rgb(37, 99, 235), AndroidColor.WHITE))
            iconCarB = iconFactory.fromBitmap(createVehicleMarkerBitmap("B", AndroidColor.rgb(124, 58, 237), AndroidColor.WHITE))
            iconHazard = iconFactory.fromBitmap(createHazardMarkerBitmap())
        }
    } catch (e: Exception) {
        // Fallback
    }
}
"""

old_marker_decl = """// Persistent marker cache for zero-flicker simulation updates
private var simMarkerHazard: Marker? = null
private var simMarkerCarA: Marker? = null
private var simMarkerCarB: Marker? = null
private var simLastCameraUpdateMs = 0L"""

if old_marker_decl in text:
    text = text.replace(old_marker_decl, helper_code.strip())
    print("Replaced marker declarations and added icon generation helpers")
else:
    print("old_marker_decl not found!")

# 3. Update updateMapVisuals to use icons
old_haz = """        // 5. Hazard Marker: Persistent in-place update
        val hazSnippet = if (hazardDetected) "DETECTED BY CAR A — V2V ALERT BROADCAST" else "AHEAD IN FORWARD CORRIDOR"
        if (simMarkerHazard == null) {
            simMarkerHazard = map.addMarker(
                MarkerOptions()
                    .position(hazardLatLng)
                    .title("⚠️ POTHOLE HAZARD")
                    .snippet(hazSnippet)
            )
        } else {
            simMarkerHazard?.position = hazardLatLng
            simMarkerHazard?.snippet = hazSnippet
        }

        // 6. Car A Marker: Persistent in-place update
        if (simMarkerCarA == null) {
            simMarkerCarA = map.addMarker(
                MarkerOptions()
                    .position(carALatLng)
                    .title("🚗 CAR A (LEAD VEHICLE — BLUE)")
                    .snippet("Heading 29° | Spots hazards & initiates V2V broadcast")
            )
        } else {
            simMarkerCarA?.position = carALatLng
        }

        // 7. Car B Marker: Persistent in-place update
        val ttcStr = if (ttc != null) String.format(Locale.US, "%.1fs", ttc) else "SAFE"
        val carBSnippet = "Gap: ${String.format(Locale.US, "%.1fm", distanceGap)} | Close: ${String.format(Locale.US, "%.1fkm/h", closingSpeed)} | TTC: $ttcStr"
        if (simMarkerCarB == null) {
            simMarkerCarB = map.addMarker(
                MarkerOptions()
                    .position(carBLatLng)
                    .title("🚙 CAR B (APPROACHING — PURPLE)")
                    .snippet(carBSnippet)
            )
        } else {
            simMarkerCarB?.position = carBLatLng
            simMarkerCarB?.snippet = carBSnippet
        }"""

new_haz = """        // 5. Hazard Marker: Persistent in-place update with high-visibility icon
        val hazSnippet = if (hazardDetected) "DETECTED BY CAR A — V2V ALERT BROADCAST" else "AHEAD IN FORWARD CORRIDOR"
        if (simMarkerHazard == null) {
            val opt = MarkerOptions()
                .position(hazardLatLng)
                .title("⚠️ POTHOLE HAZARD")
                .snippet(hazSnippet)
            iconHazard?.let { opt.icon = it }
            simMarkerHazard = map.addMarker(opt)
        } else {
            simMarkerHazard?.position = hazardLatLng
            simMarkerHazard?.snippet = hazSnippet
        }

        // 6. Car A Marker: Persistent in-place update with Blue Lead Car pin icon
        if (simMarkerCarA == null) {
            val opt = MarkerOptions()
                .position(carALatLng)
                .title("🚗 CAR A (LEAD VEHICLE — BLUE)")
                .snippet("Heading 29° | Spots hazards & initiates V2V broadcast")
            iconCarA?.let { opt.icon = it }
            simMarkerCarA = map.addMarker(opt)
        } else {
            simMarkerCarA?.position = carALatLng
        }

        // 7. Car B Marker: Persistent in-place update with Purple Follower Car pin icon
        val ttcStr = if (ttc != null) String.format(Locale.US, "%.1fs", ttc) else "SAFE"
        val carBSnippet = "Gap: ${String.format(Locale.US, "%.1fm", distanceGap)} | Close: ${String.format(Locale.US, "%.1fkm/h", closingSpeed)} | TTC: $ttcStr"
        if (simMarkerCarB == null) {
            val opt = MarkerOptions()
                .position(carBLatLng)
                .title("🚙 CAR B (APPROACHING — PURPLE)")
                .snippet(carBSnippet)
            iconCarB?.let { opt.icon = it }
            simMarkerCarB = map.addMarker(opt)
        } else {
            simMarkerCarB?.position = carBLatLng
            simMarkerCarB?.snippet = carBSnippet
        }"""

if old_haz in text:
    text = text.replace(old_haz, new_haz)
    print("Replaced marker options in updateMapVisuals")
else:
    print("old_haz not found!")

# 4. Update MapView in SimulationScreen with lifecycle & TextureView & setupSimLayers
old_mapview_block = """            // 2. MapLibre Virtual Simulation Map
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.0f)
            ) {
                AndroidView(
                    factory = { ctx ->
                        MapLibre.getInstance(ctx)
                        MapView(ctx).apply {
                            onCreate(null)
                            getMapAsync { map ->
                                mapLibreMapInstance = map
                                map.setStyle(Style.Builder().fromJson(SIM_MAP_STYLE_JSON)) { _ ->
                                    isMapStyleReady = true
                                    map.uiSettings.isLogoEnabled = false
                                    map.uiSettings.isAttributionEnabled = true
                                    map.uiSettings.isRotateGesturesEnabled = true
                                    map.uiSettings.isTiltGesturesEnabled = true

                                    // Initial camera center
                                    map.cameraPosition = CameraPosition.Builder()
                                        .target(LatLng(12.875600, 80.085150))
                                        .zoom(17.8)
                                        .bearing(28.5)
                                        .build()

                                    updateMapVisuals(
                                        map = map,
                                        carALatLng = LatLng(carALat, carALon),
                                        carBLatLng = LatLng(carBLat, carBLon),
                                        hazardLatLng = LatLng(hazardLat, hazardLon),
                                        hazardDetected = hazardDetectedByA,
                                        riskLevel = currentRiskLevel,
                                        distanceGap = distanceGapM,
                                        closingSpeed = closingSpeedKmh,
                                        ttc = ttcSeconds,
                                        cameraMode = cameraMode
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )"""

new_mapview_block = """            // 2. MapLibre Virtual Simulation Map (TextureView mode eliminates Samsung blackout)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.0f)
            ) {
                AndroidView(
                    factory = { ctx ->
                        ensureSimIcons(ctx)
                        MapLibre.getInstance(ctx)
                        val options = MapLibreMapOptions.createFromAttributes(ctx).textureMode(true)
                        MapView(ctx, options).apply {
                            onCreate(null)
                            getMapAsync { map ->
                                mapLibreMapInstance = map
                                map.setStyle(Style.Builder().fromJson(SIM_MAP_STYLE_JSON)) { style ->
                                    setupSimLayers(style)
                                    isMapStyleReady = true
                                    simMarkerHazard = null
                                    simMarkerCarA = null
                                    simMarkerCarB = null
                                    map.clear()

                                    map.uiSettings.isLogoEnabled = false
                                    map.uiSettings.isAttributionEnabled = true
                                    map.uiSettings.isRotateGesturesEnabled = true
                                    map.uiSettings.isTiltGesturesEnabled = true

                                    // Initial camera center
                                    map.cameraPosition = CameraPosition.Builder()
                                        .target(LatLng(12.875600, 80.085150))
                                        .zoom(17.8)
                                        .bearing(28.5)
                                        .build()

                                    updateMapVisuals(
                                        map = map,
                                        carALatLng = LatLng(carALat, carALon),
                                        carBLatLng = LatLng(carBLat, carBLon),
                                        hazardLatLng = LatLng(hazardLat, hazardLon),
                                        hazardDetected = hazardDetectedByA,
                                        riskLevel = currentRiskLevel,
                                        distanceGap = distanceGapM,
                                        closingSpeed = closingSpeedKmh,
                                        ttc = ttcSeconds,
                                        cameraMode = cameraMode
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )"""

if old_mapview_block in text:
    text = text.replace(old_mapview_block, new_mapview_block)
    print("Replaced MapView block with TextureView and setupSimLayers")
else:
    print("old_mapview_block not found!")

with open(path, 'w', encoding='utf-8') as f:
    f.write(text)
print("Finished patching SimulationScreen.kt")
