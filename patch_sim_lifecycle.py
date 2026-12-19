path = r'C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\simulation\SimulationScreen.kt'
with open(path, 'r', encoding='utf-8') as f:
    text = f.read()

target = "    val scope = rememberCoroutineScope()"
replacement = """    val scope = rememberCoroutineScope()
    var mapViewInstance by remember { mutableStateOf<MapView?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapViewInstance?.onStart()
                Lifecycle.Event.ON_RESUME -> mapViewInstance?.onResume()
                Lifecycle.Event.ON_PAUSE -> mapViewInstance?.onPause()
                Lifecycle.Event.ON_STOP -> mapViewInstance?.onStop()
                Lifecycle.Event.ON_DESTROY -> mapViewInstance?.onDestroy()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapViewInstance?.onDestroy()
        }
    }"""

if target in text:
    text = text.replace(target, replacement)
    print("Added mapViewInstance lifecycle observer")
else:
    print("target not found")

target_view = """                        val options = MapLibreMapOptions.createFromAttributes(ctx).textureMode(true)
                        MapView(ctx, options).apply {"""

replacement_view = """                        val options = MapLibreMapOptions.createFromAttributes(ctx).textureMode(true)
                        MapView(ctx, options).apply {
                            mapViewInstance = this"""

if target_view in text:
    text = text.replace(target_view, replacement_view)
    print("Attached mapViewInstance = this")
else:
    print("target_view not found")

with open(path, 'w', encoding='utf-8') as f:
    f.write(text)
print("Updated SimulationScreen lifecycle")
