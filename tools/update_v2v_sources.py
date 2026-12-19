import re

# 1. Update V2vScreen.kt
file_v2v = r'C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\v2v\V2vScreen.kt'
with open(file_v2v, 'r', encoding='utf-8') as f:
    c = f.read()

has_crlf = '\r\n' in c
c = c.replace('\r\n', '\n')

old_sig = 'onLogDiagnosticHazard: (eventType: String, severity: Double, confidence: Double) -> Unit,'
new_sig = 'onLogDiagnosticHazard: (eventType: String, severity: Double, confidence: Double, sourceDeviceId: String) -> Unit,'
c = c.replace(old_sig, new_sig)

old_buttons = """                Button(
                    onClick = {
                        onLogDiagnosticHazard("POTHOLE_DIAGNOSTIC", 0.85, 0.92)
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEA580C))
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Log & Send Pothole", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                        Text("(Room → BLE)", style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp))
                    }
                }

                Button(
                    onClick = {
                        onLogDiagnosticHazard("COLLISION_WARNING_DIAGNOSTIC", 0.95, 0.98)
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Log & Send Collision", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                        Text("(Room → BLE)", style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp))
                    }
                }"""

new_buttons = """                Button(
                    onClick = {
                        onLogDiagnosticHazard("POTHOLE", 0.88, 0.95, "USER_REPORTED")
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("User Report", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                        Text("(Pothole)", style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp))
                    }
                }

                Button(
                    onClick = {
                        onLogDiagnosticHazard("ROAD_DAMAGE", 0.90, 0.94, "CAMERA_AI")
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669))
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Camera AI", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                        Text("(Vision ML)", style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp))
                    }
                }

                Button(
                    onClick = {
                        onLogDiagnosticHazard("COLLISION_WARNING_DIAGNOSTIC", 0.95, 0.98, "CONTROLLED_DIAGNOSTIC")
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Diagnostic", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                        Text("(Collision)", style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp))
                    }
                }"""
c = c.replace(old_buttons, new_buttons)

if has_crlf:
    c = c.replace('\n', '\r\n')

with open(file_v2v, 'w', encoding='utf-8') as f:
    f.write(c)
print("Updated V2vScreen.kt with 3 distinct hazard source buttons!")

# 2. Update MainScreen.kt
file_main = r'C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\main\MainScreen.kt'
with open(file_main, 'r', encoding='utf-8') as f:
    cm = f.read()

has_crlf_m = '\r\n' in cm
cm = cm.replace('\r\n', '\n')

old_main_call = 'onLogDiagnosticHazard = { type, sev, conf -> viewModel.logDiagnosticEvent(type, sev, conf) }'
new_main_call = 'onLogDiagnosticHazard = { type, sev, conf, src -> viewModel.logDiagnosticEvent(eventType = type, severity = sev, confidence = conf, sourceDeviceId = src) }'
cm = cm.replace(old_main_call, new_main_call)

if has_crlf_m:
    cm = cm.replace('\n', '\r\n')

with open(file_main, 'w', encoding='utf-8') as f:
    f.write(cm)
print("Updated MainScreen.kt wiring for distinct sourceDeviceId!")
