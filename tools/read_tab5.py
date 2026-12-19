import json

with open('C:/BuildX/streamlit_interactive.json', 'r', encoding='utf-8') as f:
    items = json.load(f)

for it in items:
    text = it.get('text', '')
    if 'BuildX' in text or 'approval' in text or 'waiting' in text:
        tag = it.get('tag')
        testid = it.get('testid')
        print(f"TAG: {tag} TESTID: {testid}")
        print(text)
        print("="*60)
