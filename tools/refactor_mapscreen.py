import os
import re

def refactor_mapscreen():
    path = r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\map\MapScreen.kt"
    with open(path, "r", encoding="utf-8") as f:
        content = f.read()

    # 1. Add imports if not present
    new_imports = """import org.maplibre.android.annotations.Marker
import org.maplibre.android.gestures.MoveGestureDetector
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

    # 2. Add layer constants and setup helper before MapScreen
    layer_constants = """// =========================================================================
// STABLE MAPLIBRE GEOJSON SOURCES & LAYERS (Zero-Flicker Architecture)
// =========================================================================
private const val SRC_ROUTE = "buildx-src-route"
private const val SRC_LOOKAHEAD_CORRIDOR = "buildx-src-corridor"
private const val SRC_VISION_BEAM = "buildx-src-vision"
private const val SRC_GPS_ACCURACY = "buildx-src-accuracy"

private const val LAYER_ROUTE_GLOW = "buildx-layer-route-glow"
private const val LAYER_ROUTE_CORE = "buildx-layer-route-core"
private const val LAYER_CORRIDOR_FILL = "buildx-layer-corridor-fill"
private const val LAYER_CORRIDOR_STROKE = "buildx-layer-corridor-stroke"
private const val LAYER_VISION_FILL = "buildx-layer-vision-fill"
private const val LAYER_VISION_STROKE = "buildx-layer-vision-stroke"
private const val LAYER_ACCURACY_FILL = "buildx-layer-accuracy-fill"
private const val LAYER_ACCURACY_STROKE = "buildx-layer-accuracy-stroke"

private fun setupStableMapSourcesAndLayers(style: Style) {
    try {
        if (style.getSource(SRC_ROUTE) == null) {
            style.addSource(GeoJsonSource(SRC_ROUTE))
        }
        if (style.getLayer(LAYER_ROUTE_GLOW) == null) {
            val glow = LineLayer(LAYER_ROUTE_GLOW, SRC_ROUTE).withProperties(
                PropertyFactory.lineColor(AndroidColor.argb(160, 5, 150, 105)),
                PropertyFactory.lineWidth(12f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
            )
            style.addLayer(glow)
        }
        if (style.getLayer(LAYER_ROUTE_CORE) == null) {
            val core = LineLayer(LAYER_ROUTE_CORE, SRC_ROUTE).withProperties(
                PropertyFactory.lineColor(AndroidColor.argb(255, 52, 211, 153)),
                PropertyFactory.lineWidth(6f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
            )
            style.addLayer(core)
        }

        if (style.getSource(SRC_LOOKAHEAD_CORRIDOR) == null) {
            style.addSource(GeoJsonSource(SRC_LOOKAHEAD_CORRIDOR))
        }
        if (style.getLayer(LAYER_CORRIDOR_FILL) == null) {
            val fill = FillLayer(LAYER_CORRIDOR_FILL, SRC_LOOKAHEAD_CORRIDOR).withProperties(
                PropertyFactory.fillColor(AndroidColor.argb(35, 59, 130, 246)),
                PropertyFactory.fillOpacity(0.35f)
            )
            style.addLayer(fill)
        }
        if (style.getLayer(LAYER_CORRIDOR_STROKE) == null) {
            val stroke = LineLayer(LAYER_CORRIDOR_STROKE, SRC_LOOKAHEAD_CORRIDOR).withProperties(
                PropertyFactory.lineColor(AndroidColor.argb(160, 96, 165, 250)),
                PropertyFactory.lineWidth(2f)
            )
            style.addLayer(stroke)
        }

        if (style.getSource(SRC_VISION_BEAM) == null) {
            style.addSource(GeoJsonSource(SRC_VISION_BEAM))
        }
        if (style.getLayer(LAYER_VISION_FILL) == null) {
            val fill = FillLayer(LAYER_VISION_FILL, SRC_VISION_BEAM).withProperties(
                PropertyFactory.fillColor(AndroidColor.argb(90, 56, 189, 248)),
                PropertyFactory.fillOpacity(0.4f)
            )
            style.addLayer(fill)
        }
        if (style.getLayer(LAYER_VISION_STROKE) == null) {
            val stroke = LineLayer(LAYER_VISION_STROKE, SRC_VISION_BEAM).withProperties(
                PropertyFactory.lineColor(AndroidColor.argb(200, 14, 165, 233)),
                PropertyFactory.lineWidth(1.5f)
            )
            style.addLayer(stroke)
        }

        if (style.getSource(SRC_GPS_ACCURACY) == null) {
            style.addSource(GeoJsonSource(SRC_GPS_ACCURACY))
        }
        if (style.getLayer(LAYER_ACCURACY_FILL) == null) {
            val fill = FillLayer(LAYER_ACCURACY_FILL, SRC_GPS_ACCURACY).withProperties(
                PropertyFactory.fillColor(AndroidColor.argb(25, 6, 182, 212)),
                PropertyFactory.fillOpacity(0.25f)
            )
            style.addLayer(fill)
        }
        if (style.getLayer(LAYER_ACCURACY_STROKE) == null) {
            val stroke = LineLayer(LAYER_ACCURACY_STROKE, SRC_GPS_ACCURACY).withProperties(
                PropertyFactory.lineColor(AndroidColor.argb(120, 6, 182, 212)),
                PropertyFactory.lineWidth(1.5f)
            )
            style.addLayer(stroke)
        }
    } catch (e: Exception) {
        android.util.Log.e("MapScreen", "Error setting up stable layers", e)
    }
}
"""
    if "private const val SRC_ROUTE" not in content:
        content = content.replace("/** Basemap visual theme */", layer_constants + "\n/** Basemap visual theme */", 1)

    # 3. Add onTriggerTestV2vHazard parameter to MapScreen signature
    old_sig = """fun MapScreen(
    telemetry: TelemetrySnapshot,
    cachedHazards: List<CachedHazardEntity>,
    aheadAlerts: List<AheadAlert>,
    modifier: Modifier = Modifier,
    onRefreshHazards: () -> Unit = {}
) {"""

    new_sig = """fun MapScreen(
    telemetry: TelemetrySnapshot,
    cachedHazards: List<CachedHazardEntity>,
    aheadAlerts: List<AheadAlert>,
    modifier: Modifier = Modifier,
    onRefreshHazards: () -> Unit = {},
    onTriggerTestV2vHazard: () -> Unit = {}
) {"""

    content = content.replace(old_sig, new_sig, 1)

    # 4. Update style loading to call setupStableMapSourcesAndLayers
    old_set_style = """        map.setStyle(Style.Builder().fromJson(styleJson)) { _ ->
            isMapStyleReady = true
        }"""

    new_set_style = """        map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
            setupStableMapSourcesAndLayers(style)
            isMapStyleReady = true
        }"""

    content = content.replace(old_set_style, new_set_style, 1)

    with open(path, "w", encoding="utf-8") as f:
        f.write(content)
    print("MapScreen.kt part 1 patched successfully.")

if __name__ == "__main__":
    refactor_mapscreen()
