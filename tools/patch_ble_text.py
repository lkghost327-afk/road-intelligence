path = r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\main\MainScreen.kt"
with open(path, "r", encoding="utf-8") as f:
    content = f.read()
target = 'text = "BLE: ${v2vState.connectionState.name}",'
replacement = 'text = "BLE: ${v2vState.connectionState.name}",\n                                    maxLines = 1,\n                                    softWrap = false,'
assert target in content, "Target not found"
new_content = content.replace(target, replacement, 1)
with open(path, "w", encoding="utf-8") as f:
    f.write(new_content)
print("Updated successfully!")
