path_v2v_ui = r'C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\v2v\V2vScreen.kt'
with open(path_v2v_ui, 'r', encoding='utf-8') as f:
    text_v2v_ui = f.read()

old_btn_block = """                        val isConnectedToThis = v2vState.connectedPeerAddress == peer.deviceAddress
                        if (isConnectedToThis) {
                            Button(
                                onClick = onDisconnectPeer,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                            ) {
                                Text("Disconnect", style = MaterialTheme.typography.labelSmall)
                            }
                        } else {
                            Button(
                                onClick = { onConnectPeer(peer.deviceAddress) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A))
                            ) {
                                Text("Connect", style = MaterialTheme.typography.labelSmall)
                            }
                        }"""

new_btn_block = """                        val isConnectedToThis = v2vState.connectedPeerAddress == peer.deviceAddress && v2vState.connectionState == V2vConnectionState.CONNECTED
                        val isConnectingToThis = v2vState.connectedPeerAddress == peer.deviceAddress && v2vState.connectionState == V2vConnectionState.CONNECTING
                        if (isConnectedToThis) {
                            Button(
                                onClick = onDisconnectPeer,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                            ) {
                                Text("Disconnect", style = MaterialTheme.typography.labelSmall)
                            }
                        } else if (isConnectingToThis) {
                            Button(
                                onClick = {},
                                enabled = false,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFD97706),
                                    disabledContainerColor = Color(0xFFD97706)
                                )
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Connecting...", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                }
                            }
                        } else {
                            Button(
                                onClick = { onConnectPeer(peer.deviceAddress) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A))
                            ) {
                                Text("Connect", style = MaterialTheme.typography.labelSmall)
                            }
                        }"""

if old_btn_block in text_v2v_ui:
    text_v2v_ui = text_v2v_ui.replace(old_btn_block, new_btn_block)
    print("Updated peer connection button states in V2vScreen.kt")
else:
    print("old_btn_block not found in V2vScreen.kt")

with open(path_v2v_ui, 'w', encoding='utf-8') as f:
    f.write(text_v2v_ui)
print("Finished patching V2vScreen.kt")
