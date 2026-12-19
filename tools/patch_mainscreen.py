with open(r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\main\MainScreen.kt", "r", encoding="utf-8") as f:
    text = f.read()

target = "            v2vBleManager.enqueueOutgoingHazard(v2vMsg)\n        }\n    }\n"
repl = """            v2vBleManager.enqueueOutgoingHazard(v2vMsg)
        }
    }

    // Wire direct V2V incoming alert to AheadHazardEngine for immediate evaluation (zero GPS lag)
    LaunchedEffect(v2vBleManager, aheadEngine) {
        v2vBleManager.onHazardAlertReceived = { _ ->
            scope.launch {
                aheadEngine.evaluate(
                    vehicleLat = uiState.telemetry.latitude,
                    vehicleLon = uiState.telemetry.longitude,
                    vehicleHeadingDeg = vehicleHeading,
                    speedMps = vehicleSpeedMps,
                    gpsAccuracyM = uiState.telemetry.accuracyMeters ?: 5.0f
                )
            }
        }
    }
"""

if target in text:
    text = text.replace(target, repl, 1)
    with open(r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\main\MainScreen.kt", "w", encoding="utf-8") as f:
        f.write(text)
    print("MainScreen.kt patched successfully!")
else:
    print("Target not found in MainScreen.kt")
