import json

with open(r"C:\BuildX\streamlit_interactive.json", "r", encoding="utf-8") as f:
    items = json.load(f)

for it in items:
    text = it.get("text", "")
    if any(k in text for k in ["BuildX", "approval", "Permanent", "twin", "Predict", "accident"]):
        print(f"TAG: {it.get('tag')} TESTID: {it.get('testid')} ROLE: {it.get('role')} TEXT: {text[:100]}")
