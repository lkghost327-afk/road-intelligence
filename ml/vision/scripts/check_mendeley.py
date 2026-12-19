import urllib.request
import re
import json

for ds in ['bvpt9xdjz8', 'xt5bjdhy5g']:
    url = f"https://data.mendeley.com/datasets/{ds}/1"
    req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0'})
    try:
        with urllib.request.urlopen(req, timeout=10) as r:
            html = r.read().decode('utf-8')
            # Look for JSON state in HTML or direct download links
            matches = re.findall(r'https?://[^\s"\'<>]+download[^\s"\'<>]*', html)
            print(f"=== {ds} matches ({len(matches)}) ===")
            for m in list(set(matches))[:5]:
                print(" ", m)
            # Look for window.__INITIAL_STATE__ or similar
            init_state = re.findall(r'window\.__INITIAL_STATE__\s*=\s*({.+?});', html)
            if init_state:
                try:
                    state = json.loads(init_state[0])
                    print("  Found initial state keys:", list(state.keys()))
                except Exception as e:
                    print("  JSON parse err:", e)
    except Exception as e:
        print(f"Error {ds}:", e)
