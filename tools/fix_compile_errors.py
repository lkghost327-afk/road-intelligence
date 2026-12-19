import os

def fix_errors():
    # 1. Fix MapScreen.kt AndroidView factory
    ms_path = r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\map\MapScreen.kt"
    with open(ms_path, "r", encoding="utf-8") as f:
        ms_text = f.read()

    old_factory = """        // MapLibre Android View with Carto Basemap (Lifecycle-Stable)
        AndroidView(
            factory = { mv ->
                mv.getMapAsync { map ->
                    maplibreMap = map
                    val styleJson = when (basemapTheme) {
                        BasemapTheme.DARK_MATTER -> CARTO_DARK_MAP_STYLE_JSON
                        BasemapTheme.VOYAGER -> CARTO_VOYAGER_MAP_STYLE_JSON
                    }
                    map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                        setupStableMapSourcesAndLayers(style)
                        isMapStyleReady = true
                    }

                    // Suspend auto-follow when user manually drags or touches the map
                    map.addOnCameraMoveStartedListener { reason ->
                        if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                            isFollowingVehicle = false
                        }
                    }
                }
                mv
            },
            modifier = Modifier.fillMaxSize()
        )"""

    new_factory = """        // MapLibre Android View with Carto Basemap (Lifecycle-Stable)
        AndroidView(
            factory = {
                mapView.getMapAsync { map ->
                    maplibreMap = map
                    val styleJson = when (basemapTheme) {
                        BasemapTheme.DARK_MATTER -> CARTO_DARK_MAP_STYLE_JSON
                        BasemapTheme.VOYAGER -> CARTO_VOYAGER_MAP_STYLE_JSON
                    }
                    map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                        setupStableMapSourcesAndLayers(style)
                        isMapStyleReady = true
                    }

                    // Suspend auto-follow when user manually drags or touches the map
                    map.addOnCameraMoveStartedListener { reason ->
                        if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                            isFollowingVehicle = false
                        }
                    }
                }
                mapView
            },
            modifier = Modifier.fillMaxSize()
        )"""

    if old_factory in ms_text:
        ms_text = ms_text.replace(old_factory, new_factory, 1)
        with open(ms_path, "w", encoding="utf-8") as f:
            f.write(ms_text)
        print("Fixed MapScreen.kt AndroidView factory.")
    else:
        print("Could not find old_factory in MapScreen.kt")

    # 2. Fix SimulationScreen.kt constants
    sim_path = r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\simulation\SimulationScreen.kt"
    with open(sim_path, "r", encoding="utf-8") as f:
        sim_text = f.read()

    sim_constants = """// =========================================================================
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

    if "private const val SIM_SRC_ROAD" not in sim_text:
        target_sim_point = "val SIM_ROUTE_WAYPOINTS = listOf("
        if target_sim_point in sim_text:
            sim_text = sim_text.replace(target_sim_point, sim_constants + "\n" + target_sim_point, 1)

    # Also update AndroidView in SimulationScreen.kt to call setupSimLayers
    old_sim_style = """                    map.setStyle(Style.Builder().fromJson(styleJson)) { _ ->
                        isMapStyleReady = true
                    }"""

    new_sim_style = """                    map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                        setupSimLayers(style)
                        isMapStyleReady = true
                    }"""

    if old_sim_style in sim_text:
        sim_text = sim_text.replace(old_sim_style, new_sim_style, 1)

    with open(sim_path, "w", encoding="utf-8") as f:
        f.write(sim_text)
    print("Fixed SimulationScreen.kt constants and setup.")

if __name__ == "__main__":
    fix_errors()
