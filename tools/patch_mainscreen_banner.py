import re

path = r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\main\MainScreen.kt"
with open(path, "r", encoding="utf-8") as f:
    content = f.read()

# 1. Update LaunchedEffect(Unit) to auto-request permissions if missing
old_perm = """    // Check permissions on initial load
    LaunchedEffect(Unit) {
        val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        viewModel.updatePermissions(hasCam, hasLoc)
    }"""

new_perm = """    // Check permissions on initial load and prompt if missing
    LaunchedEffect(Unit) {
        val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        viewModel.updatePermissions(hasCam, hasLoc)
        if (!hasCam || !hasLoc) {
            permissionLauncher.launch(permissionsToRequest)
        }
    }"""

content = content.replace(old_perm.replace("\r\n", "\n"), new_perm.replace("\r\n", "\n"))
content = content.replace(old_perm, new_perm)

# 2. Make simulation banner compact on non-simulation tabs
pattern = r"[ \t]*// Prominent simulation mode indicator banner across other tabs\s*if \(isSimulationActive && simulatedVehicle != null && selectedTab != AutomotiveNavTab\.SIMULATION\.ordinal\) \{.*?\n            \}"

compact_banner = """            // Compact simulation mode indicator banner across other tabs
            if (isSimulationActive && simulatedVehicle != null && selectedTab != AutomotiveNavTab.SIMULATION.ordinal) {
                val v = simulatedVehicle!!
                Surface(
                    color = Color(0xFFC2410C),
                    contentColor = Color.White,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "SIM: ${v.vehicleId}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp
                                )
                            )
                            Text(
                                text = String.format(Locale.US, "%.0f km/h • %s", v.speedKmh, v.movementState.name),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, color = Color.White.copy(alpha = 0.9f))
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                color = if (v2vState.connectionState == com.example.roadintelligence.v2v.V2vConnectionState.CONNECTED)
                                    Color(0xFF16A34A) else Color(0xFF4B5563),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = "BLE: ${v2vState.connectionState.name}",
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 9.sp
                                    )
                                )
                            }

                            // Exit Simulation Button
                            Surface(
                                color = Color(0xFF7F1D1D),
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier.clickable {
                                    com.example.roadintelligence.simulation.VehicleSimulationCoordinator.cancelActiveSimulation(context)
                                    viewModel.updateSimulationState(false, null)
                                }
                            ) {
                                Text(
                                    text = "EXIT SIM",
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Black,
                                        fontSize = 9.sp,
                                        color = Color.White
                                    )
                                )
                            }
                        }
                    }
                }
            }"""

content = re.sub(pattern, compact_banner, content, flags=re.DOTALL)
with open(path, "w", encoding="utf-8") as f:
    f.write(content)
print("Successfully patched MainScreen.kt")
