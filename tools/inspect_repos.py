import urllib.request
import json

for repo in ["loop-live", "rider-safety", "scene", "training"]:
    url = f"https://api.github.com/repos/anushalbert/{repo}/contents"
    req = urllib.request.Request(url, headers={'User-Agent': 'BuildX-Auditor'})
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            contents = json.loads(resp.read().decode())
            print(f"=== {repo} ===")
            for item in contents:
                print(f" - {item.get('name')} ({item.get('type')})")
    except Exception as e:
        print(f"Error {repo}: {e}")
