import json

with open('C:/BuildX/streamlit_requests.json', 'r', encoding='utf-8') as f:
    reqs = json.load(f)

print(f"Total requests: {len(reqs)}")
for r in reqs:
    url = r.get('url', '')
    method = r.get('method', '')
    print(f"{method} {url}")
