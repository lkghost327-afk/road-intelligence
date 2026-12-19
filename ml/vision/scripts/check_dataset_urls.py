import urllib.request
import re

urls = [
    "https://data.mendeley.com/datasets/bvpt9xdjz8/1",
    "https://data.mendeley.com/datasets/xt5bjdhy5g/1",
    "https://raw.githubusercontent.com/sekilab/RoadDamageDetector/master/README.md"
]

for url in urls:
    print(f"\n--- Checking {url} ---")
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
        with urllib.request.urlopen(req, timeout=10) as resp:
            text = resp.read().decode('utf-8', errors='ignore')
            found = re.findall(r'https?://[^\s"\'<>]+', text)
            print("Status:", resp.status)
            zips = [f for f in found if any(k in f.lower() for k in ['.zip', 'download', 'figshare', 'rdd2022', 'files'])]
            for z in zips[:5]:
                print("  Candidate link:", z)
    except Exception as e:
        print("Error:", e)
