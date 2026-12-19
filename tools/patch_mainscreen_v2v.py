import os

def patch_main():
    # 1. Patch MainScreen.kt
    ms_path = r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\main\MainScreen.kt"
    with open(ms_path, "r", encoding="utf-8") as f:
        ms_text = f.read()

    old_loc_effect = """            orientationTracker.startListening { orientation ->
                viewModel.updateDeviceOrientation(orientation)
            }
        } else if (isSimulationActive) {"""

    new_loc_effect = """            orientationTracker.startListening { orientation ->
                viewModel.updateDeviceOrientation(orientation)
            }
            // Normal-Mode Direct V2V Auto-Start
            try {
                v2vBleManager.startV2v()
            } catch (e: Exception) {
                android.util.Log.w("MainScreen", "Could not auto-start normal-mode V2V: ${e.message}")
            }
        } else if (isSimulationActive) {"""

    if old_loc_effect in ms_text:
        ms_text = ms_text.replace(old_loc_effect, new_loc_effect, 1)

    old_map_call = """                    AutomotiveNavTab.MAP -> {
                        MapScreen(
                            telemetry = uiState.telemetry,
                            cachedHazards = cachedHazards,
                            aheadAlerts = aheadAlerts,
                            onRefreshHazards = {
                                // Refresh cached hazards
                            }
                        )
                    }"""

    new_map_call = """                    AutomotiveNavTab.MAP -> {
                        MapScreen(
                            telemetry = uiState.telemetry,
                            cachedHazards = cachedHazards,
                            aheadAlerts = aheadAlerts,
                            onRefreshHazards = {
                                // Refresh cached hazards
                            },
                            onTriggerTestV2vHazard = {
                                val heading = uiState.telemetry.courseOverGroundDegrees
                                    ?: uiState.telemetry.deviceHeadingDegrees
                                    ?: 28.5f
                                val headingRad = Math.toRadians(heading.toDouble())
                                val carLat = uiState.telemetry.latitude ?: 12.875560
                                val carLon = uiState.telemetry.longitude ?: 80.085130
                                val dM = 45.0
                                val mLat = 111139.0
                                val mLon = 111139.0 * Math.cos(Math.toRadians(carLat))
                                val targetLat = carLat + (dM * Math.cos(headingRad)) / mLat
                                val targetLon = carLon + (dM * Math.sin(headingRad)) / mLon

                                viewModel.logDiagnosticEvent(
                                    eventType = "POTHOLE",
                                    severity = 0.88,
                                    confidence = 0.95,
                                    sourceDeviceId = "USER_REPORTED",
                                    overrideLat = targetLat,
                                    overrideLon = targetLon
                                )
                            }
                        )
                    }"""

    if old_map_call in ms_text:
        ms_text = ms_text.replace(old_map_call, new_map_call, 1)

    with open(ms_path, "w", encoding="utf-8") as f:
        f.write(ms_text)
    print("MainScreen.kt patched successfully.")

    # 2. Patch MainScreenViewModel.kt
    vm_path = r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\main\MainScreenViewModel.kt"
    with open(vm_path, "r", encoding="utf-8") as f:
        vm_text = f.read()

    old_is_diag = 'isDiagnostic = (sourceDeviceId != "CAMERA_AI"),'
    new_is_diag = 'isDiagnostic = (sourceDeviceId != "CAMERA_AI" && sourceDeviceId != "USER_REPORTED" && sourceDeviceId != "SENSOR_DERIVED"),'

    if old_is_diag in vm_text:
        vm_text = vm_text.replace(old_is_diag, new_is_diag, 1)

    with open(vm_path, "w", encoding="utf-8") as f:
        f.write(vm_text)
    print("MainScreenViewModel.kt patched successfully.")

if __name__ == "__main__":
    patch_main()
