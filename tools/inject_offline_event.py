import base64, json, subprocess

payload = {
    'protocol_version': 'buildx.sim.v1',
    'source': 'SIMULATOR',
    'is_simulated': True,
    'vehicle_id': 'CAR_A',
    'command': 'INJECT_EVENT',
    'event_id': 'offline-resilience-test-001',
    'event_type': 'POTHOLE',
    'severity': 0.88,
    'confidence': 0.96,
    'lat': 12.97165,
    'lon': 77.59462,
    'heading': 90.0,
    'is_diagnostic': True
}
b64 = base64.b64encode(json.dumps(payload).encode()).decode()
adb = r'C:\Users\lrksi\AppData\Local\Android\Sdk\platform-tools\adb.exe'
res = subprocess.run([adb, '-s', 'RZ8MC14FFSZ', 'shell', 'am', 'broadcast', '-a', 'com.buildx.DEBUG_SIMULATION', '-n', 'com.example.roadintelligence/.simulation.SimulationBroadcastReceiver', '--es', 'payload_b64', b64], capture_output=True, text=True)
print(res.stdout)
