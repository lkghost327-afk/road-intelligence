import os

def patch_v2v():
    path = r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\v2v\V2vBleManager.kt"
    with open(path, "r", encoding="utf-8") as f:
        text = f.read()

    target1 = "    private var retryJob: Job? = null"
    repl1 = "    private var retryJob: Job? = null\n    private var lastAutoConnectAttemptMs: Long = 0L"
    if target1 in text and "lastAutoConnectAttemptMs" not in text:
        text = text.replace(target1, repl1, 1)

    target2 = "                state.copy(discoveredPeers = currentPeers)\n            }\n        }"
    repl2 = """                state.copy(discoveredPeers = currentPeers)
            }

            // Normal-Mode Direct V2V Auto-Connection:
            // Automatically establish bidirectional GATT link when a BuildX peer is discovered
            if (clientGatt == null && connectedCentralDevice == null && _uiState.value.connectionState != V2vConnectionState.CONNECTING) {
                val now = System.currentTimeMillis()
                if (now - lastAutoConnectAttemptMs > 3000L) {
                    lastAutoConnectAttemptMs = now
                    Log.i(TAG, "Normal-Mode Auto-Connecting to BuildX peer: ${device.address}")
                    scope.launch {
                        connectToPeer(device.address)
                    }
                }
            }
        }"""
    if target2 in text and "Normal-Mode Direct V2V Auto-Connection" not in text:
        text = text.replace(target2, repl2, 1)

    with open(path, "w", encoding="utf-8") as f:
        f.write(text)
    print("V2vBleManager patched successfully.")

if __name__ == "__main__":
    patch_v2v()
