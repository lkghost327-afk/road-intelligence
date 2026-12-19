import os

def patch_simulation_screen():
    path = r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\simulation\SimulationScreen.kt"
    with open(path, "r", encoding="utf-8") as f:
        content = f.read()

    # 1. Add imports if not present
    new_imports = """import org.maplibre.android.annotations.Marker
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon"""

    if "import org.maplibre.geojson.Point" not in content:
        content = content.replace("import org.maplibre.android.maps.Style", "import org.maplibre.android.maps.Style\n" + new_imports, 1)

    # 2. Add stable simulation layer constants and setup helper
    layer_constants = """// =========================================================================
// STABLE SIMULATION MAP SOURCES & LAYERS (Zero-Flicker Architecture)
// =========================================================================
private const val SIM_SRC_ROAD = "sim-src-road"
private const val SIM_SRC_DIVIDER = "sim-src-divider"
private const val SIM_SRC_CORRIDOR = "sim-src-corridor"
private const val SIM_SRC_GAP = "sim-src-gap"

private const val SIM_LAYER_ROAD = "sim-layer-road"
private const val SIM_LAYER_DIVIDER = "sim-layer-divider"
private const val SIM_LAYER_CORRIDOR = "sim-layer-corridor"
private const val SIM_LAYER_GAP = "sim-layer-gap"

private fun setupSimLayers(style: Style) {
    try {
        val roadPoints = SIM_ROUTE_WAYPOINTS.map { Point.fromLngLat(it.longitude, it.latitude) }

        if (style.getSource(SIM_SRC_ROAD) == null) {
            style.addSource(GeoJsonSource(SIM_SRC_ROAD, Feature.fromGeometry(LineString.fromLngLats(roadPoints))))
        }
        if (style.getLayer(SIM_LAYER_ROAD) == null) {
            val road = LineLayer(SIM_LAYER_ROAD, SIM_SRC_ROAD).withProperties(
                PropertyFactory.lineColor(AndroidColor.argb(255, 30, 41, 59)),
                PropertyFactory.lineWidth(26f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
            )
            style.addLayer(road)
        }

        if (style.getSource(SIM_SRC_DIVIDER) == null) {
            style.addSource(GeoJsonSource(SIM_SRC_DIVIDER, Feature.fromGeometry(LineString.fromLngLats(roadPoints))))
        }
        if (style.getLayer(SIM_LAYER_DIVIDER) == null) {
            val divider = LineLayer(SIM_LAYER_DIVIDER, SIM_SRC_DIVIDER).withProperties(
                PropertyFactory.lineColor(AndroidColor.argb(255, 252, 211, 77)),
                PropertyFactory.lineWidth(3f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND)
            )
            style.addLayer(divider)
        }

        if (style.getSource(SIM_SRC_CORRIDOR) == null) {
            style.addSource(GeoJsonSource(SIM_SRC_CORRIDOR))
        }
        if (style.getLayer(SIM_LAYER_CORRIDOR) == null) {
            val corridor = FillLayer(SIM_LAYER_CORRIDOR, SIM_SRC_CORRIDOR).withProperties(
                PropertyFactory.fillColor(AndroidColor.argb(40, 56, 189, 248)),
                PropertyFactory.fillOpacity(0.4f)
            )
            style.addLayer(corridor)
        }

        if (style.getSource(SIM_SRC_GAP) == null) {
            style.addSource(GeoJsonSource(SIM_SRC_GAP))
        }
        if (style.getLayer(SIM_LAYER_GAP) == null) {
            val gap = LineLayer(SIM_LAYER_GAP, SIM_SRC_GAP).withProperties(
                PropertyFactory.lineColor(AndroidColor.argb(255, 16, 185, 129)),
                PropertyFactory.lineWidth(6f)
            )
            style.addLayer(gap)
        }
    } catch (e: Exception) {
        android.util.Log.e("SimulationScreen", "Error setting up simulation layers", e)
    }
}
"""
    if "private const val SIM_SRC_ROAD" not in content:
        content = content.replace("private val SIM_ROUTE_WAYPOINTS = listOf(", layer_constants + "\nprivate val SIM_ROUTE_WAYPOINTS = listOf(", 1)

    # 3. Update style loading callback in AndroidView
    old_sim_style = """                    map.setStyle(Style.Builder().fromJson(styleJson)) { _ ->
                        isMapStyleReady = true
                    }"""

    new_sim_style = """                    map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                        setupSimLayers(style)
                        isMapStyleReady = true
                    }"""

    if old_sim_style in content:
        content = content.replace(old_sim_style, new_sim_style, 1)

    # 4. Refactor updateMapVisuals to use GeoJsonSource & persistent Markers without map.clear()
    old_update_fn = """fun updateMapVisuals(
    map: MapLibreMap?,
    carALatLng: LatLng,
    carBLatLng: LatLng,
    hazardLatLng: LatLng,
    hazardDetected: Boolean,
    riskLevel: CollisionRiskLevel,
    distanceGap: Double,
    closingSpeed: Float = 0.0f,
    ttc: Double? = null,
    cameraMode: CameraFollowMode = CameraFollowMode.AUTO_FIT
) {
    if (map == null) return
    try {
        map.clear()"""

    new_update_fn = """// Persistent marker cache for zero-flicker simulation updates
private var simMarkerHazard: Marker? = null
private var simMarkerCarA: Marker? = null
private var simMarkerCarB: Marker? = null
private var simLastCameraUpdateMs = 0L

fun updateMapVisuals(
    map: MapLibreMap?,
    carALatLng: LatLng,
    carBLatLng: LatLng,
    hazardLatLng: LatLng,
    hazardDetected: Boolean,
    riskLevel: CollisionRiskLevel,
    distanceGap: Double,
    closingSpeed: Float = 0.0f,
    ttc: Double? = null,
    cameraMode: CameraFollowMode = CameraFollowMode.AUTO_FIT
) {
    if (map == null) return
    try {
        val style = map.style"""

    if old_update_fn in content:
        content = content.replace(old_update_fn, new_update_fn, 1)

        # Replace road & divider drawing with GeoJSON source updates
        target_poly_draw = """        // 1. Draw Virtual Road Asphalt Base
        map.addPolyline(
            PolylineOptions()
                .addAll(SIM_ROUTE_WAYPOINTS)
                .color(AndroidColor.argb(255, 30, 41, 59)) // Dark Slate Asphalt Road
                .width(26f)
        )

        // 2. Draw Center Lane Divider
        map.addPolyline(
            PolylineOptions()
                .addAll(SIM_ROUTE_WAYPOINTS)
                .color(AndroidColor.argb(255, 252, 211, 77)) // Yellow Lane Markings
                .width(3f)
        )

        // 3. Draw Forward Lookahead Corridor Polygon for Car A & Car B
        val headingRad = Math.toRadians(28.5)
        val cosH = cos(headingRad)
        val sinH = sin(headingRad)
        val mLat = 111139.0
        val mLon = 111139.0 * cos(Math.toRadians(carALatLng.latitude))
        val halfW = 12.0 / mLon // 12m corridor half-width
        val lookahead = 70.0 / mLat // 70m lookahead distance

        val corridorPoly = PolygonOptions()
            .add(LatLng(carALatLng.latitude, carALatLng.longitude - halfW))
            .add(LatLng(carALatLng.latitude + lookahead * cosH, carALatLng.longitude + lookahead * sinH - halfW))
            .add(LatLng(carALatLng.latitude + lookahead * cosH, carALatLng.longitude + lookahead * sinH + halfW))
            .add(LatLng(carALatLng.latitude, carALatLng.longitude + halfW))
            .fillColor(AndroidColor.argb(40, 56, 189, 248)) // Cyan semi-transparent corridor
            .strokeColor(AndroidColor.argb(120, 56, 189, 248))

        map.addPolygon(corridorPoly)

        // 4. Inter-Vehicle Gap Line connecting Car B to Car A
        val connectorWidth = when (riskLevel) {
            CollisionRiskLevel.CRITICAL -> 10f
            CollisionRiskLevel.HIGH_RISK -> 8f
            CollisionRiskLevel.CAUTION -> 6f
            else -> 4f
        }
        map.addPolyline(
            PolylineOptions()
                .add(carBLatLng, carALatLng)
                .color(riskLevel.hexInt)
                .width(connectorWidth)
        )"""

        repl_geo_draw = """        // 1 & 2: Road & Divider are persistent GL layers (setupSimLayers)

        // 3. Forward Lookahead Corridor GeoJSON Update
        if (style != null) {
            val headingRad = Math.toRadians(28.5)
            val cosH = cos(headingRad)
            val sinH = sin(headingRad)
            val mLat = 111139.0
            val mLon = 111139.0 * cos(Math.toRadians(carALatLng.latitude))
            val halfW = 12.0 / mLon
            val lookahead = 70.0 / mLat

            val polyPoints = listOf(
                Point.fromLngLat(carALatLng.longitude - halfW, carALatLng.latitude),
                Point.fromLngLat(carALatLng.longitude + lookahead * sinH - halfW, carALatLng.latitude + lookahead * cosH),
                Point.fromLngLat(carALatLng.longitude + lookahead * sinH + halfW, carALatLng.latitude + lookahead * cosH),
                Point.fromLngLat(carALatLng.longitude + halfW, carALatLng.latitude),
                Point.fromLngLat(carALatLng.longitude - halfW, carALatLng.latitude)
            )
            style.getSourceAs<GeoJsonSource>(SIM_SRC_CORRIDOR)?.setGeoJson(Feature.fromGeometry(Polygon.fromLngLats(listOf(polyPoints))))

            // 4. Inter-Vehicle Gap Line GeoJSON Update
            val gapPoints = listOf(
                Point.fromLngLat(carBLatLng.longitude, carBLatLng.latitude),
                Point.fromLngLat(carALatLng.longitude, carALatLng.latitude)
            )
            style.getSourceAs<GeoJsonSource>(SIM_SRC_GAP)?.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(gapPoints)))

            val connectorWidth = when (riskLevel) {
                CollisionRiskLevel.CRITICAL -> 10f
                CollisionRiskLevel.HIGH_RISK -> 8f
                CollisionRiskLevel.CAUTION -> 6f
                else -> 4f
            }
            style.getLayer(SIM_LAYER_GAP)?.setProperties(
                PropertyFactory.lineColor(riskLevel.hexInt),
                PropertyFactory.lineWidth(connectorWidth)
            )
        }"""

        if target_poly_draw in content:
            content = content.replace(target_poly_draw, repl_geo_draw, 1)

        # Replace marker recreation with persistent marker updates
        target_markers = """        // 5. Simulated Hazard Marker
        map.addMarker(
            MarkerOptions()
                .position(hazardLatLng)
                .title("⚠️ POTHOLE HAZARD")
                .snippet(if (hazardDetected) "DETECTED BY CAR A — V2V ALERT BROADCAST" else "AHEAD IN FORWARD CORRIDOR")
        )

        // 6. Car A Marker (Lead Vehicle)
        map.addMarker(
            MarkerOptions()
                .position(carALatLng)
                .title("🚗 CAR A (LEAD VEHICLE — BLUE)")
                .snippet("Heading 29° | Spots hazards & initiates V2V broadcast")
        )

        // 7. Car B Marker (Approaching Vehicle)
        val ttcStr = if (ttc != null) String.format(Locale.US, "%.1fs", ttc) else "SAFE"
        map.addMarker(
            MarkerOptions()
                .position(carBLatLng)
                .title("🚙 CAR B (APPROACHING — PURPLE)")
                .snippet("Gap: ${String.format(Locale.US, "%.1fm", distanceGap)} | Close: ${String.format(Locale.US, "%.1fkm/h", closingSpeed)} | TTC: $ttcStr")
        )"""

        repl_markers = """        // 5. Hazard Marker: Persistent in-place update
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

        if target_markers in content:
            content = content.replace(target_markers, repl_markers, 1)

    with open(path, "w", encoding="utf-8") as f:
        f.write(content)
    print("SimulationScreen.kt patched successfully.")

if __name__ == "__main__":
    patch_simulation_screen()
