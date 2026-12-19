import urllib.request
import json

urls = [
    "https://data.mendeley.com/public-api/datasets/bvpt9xdjz8",
    "https://data.mendeley.com/public-api/datasets/bvpt9xdjz8?version=1",
    "https://data.mendeley.com/api/datasets-v2/datasets/bvpt9xdjz8",
    "https://data.mendeley.com/api/datasets-v2/datasets/bvpt9xdjz8/1"
]

for u in urls:
    try:
        req = urllib.request.Request(u, headers={'User-Agent': 'Mozilla/5.0'})
        with urllib.request.urlopen(req) as r:
            data = json.loads(r.read())
            print(u, "-> 200, keys:", list(data.keys()) if isinstance(data, dict) else len(data))
            if isinstance(data, dict) and "files" in data:
                print("  files:", len(data["files"]), data["files"][:2])
    except Exception as e:
        print(u, "->", e)
