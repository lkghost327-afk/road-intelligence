import urllib.request
import json

queries = [
    'user:anushalbert',
    'bjowlbhatngdzf5nzuvhsr',
    'user:anushalbert "Streamlit"',
    'user:anushalbert "BuildX"'
]

for q in queries:
    url = f"https://api.github.com/search/code?q={urllib.parse.quote(q)}"
    req = urllib.request.Request(url, headers={'User-Agent': 'BuildX-Auditor'})
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            data = json.loads(resp.read().decode())
            print(f"=== Query: {q} (Total: {data.get('total_count')}) ===")
            for item in data.get('items', [])[:5]:
                print(f" - {item.get('name')} in {item.get('repository', {}).get('full_name')}: {item.get('html_url')}")
    except Exception as e:
        print(f"Error {q}: {e}")
