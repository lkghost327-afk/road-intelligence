import urllib.request
import json

for fname in ["README.md", "index.html", "twin/index.html", "twin/app.js", "live.js"]:
    url = f"https://raw.githubusercontent.com/anushalbert/loop-live/main/{fname}"
    try:
        with urllib.request.urlopen(url, timeout=5) as r:
            text = r.read().decode('utf-8', errors='ignore')
            safe = text.encode('ascii', 'replace').decode()
            print(f"=== {fname} ({len(text)} chars) ===")
            print(safe[:600])
    except Exception as e:
        print(f"Error {fname}: {e}")
