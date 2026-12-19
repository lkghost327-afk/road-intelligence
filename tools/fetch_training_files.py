import urllib.request

for fname in ["README.md", "DEPLOY.md", "render.yaml", "docker-compose.yml"]:
    url = f"https://raw.githubusercontent.com/anushalbert/training/main/{fname}"
    try:
        with urllib.request.urlopen(url, timeout=5) as r:
            text = r.read().decode('utf-8', errors='ignore')
            print(f"=== {fname} ({len(text)} chars) ===")
            print(text[:500])
    except Exception as e:
        print(f"Error {fname}: {e}")
