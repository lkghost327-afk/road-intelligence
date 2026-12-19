import urllib.request
import json

url = 'https://api.github.com/users/anushalbert/repos'
req = urllib.request.Request(url, headers={'User-Agent': 'BuildX-Auditor'})
try:
    with urllib.request.urlopen(req, timeout=10) as resp:
        repos = json.loads(resp.read().decode())
        print(f"Found {len(repos)} repos for anushalbert:")
        for r in repos:
            name = r.get("name")
            html_url = r.get("html_url")
            desc = r.get("description")
            print(f" - {name}: {html_url} ({desc})")
except Exception as e:
    print("Error:", e)
