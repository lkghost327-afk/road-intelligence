path = r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\main\MainScreen.kt"
with open(path, "r", encoding="utf-8") as f:
    c = f.read()

# Add val coroutineScope = rememberCoroutineScope() near top of MainScreen
c = c.replace(
    "    val context = LocalContext.current",
    "    val context = LocalContext.current\n    val coroutineScope = rememberCoroutineScope()"
)

# Fix scope.launch -> coroutineScope.launch
c = c.replace("scope.launch {", "coroutineScope.launch {")

# Fix cancelActiveSimulation -> engine.reset()
c = c.replace("com.example.roadintelligence.simulation.VehicleSimulationCoordinator.cancelActiveSimulation(context)", "com.example.roadintelligence.simulation.VehicleSimulationCoordinator.engine.reset()")

with open(path, "w", encoding="utf-8") as f:
    f.write(c)

print("Successfully fixed MainScreen.kt")
