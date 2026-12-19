import urllib.request
import re

req = urllib.request.Request('https://data.mendeley.com/datasets/bvpt9xdjz8/1', headers={'User-Agent': 'Mozilla/5.0'})
with urllib.request.urlopen(req) as r:
    html = r.read().decode('utf-8')
    js_files = re.findall(r'src=["\']([^"\']+\.js)["\']', html)
    print('JS files:', js_files)
    
for js_url in js_files:
    if not js_url.startswith('http'):
        js_url = 'https://data.mendeley.com' + js_url
    print('Checking JS:', js_url)
    try:
        jreq = urllib.request.Request(js_url, headers={'User-Agent': 'Mozilla/5.0'})
        with urllib.request.urlopen(jreq) as jr:
            content = jr.read().decode('utf-8', errors='ignore')
            endpoints = re.findall(r'["\'](/public-api/[^"\']+)["\']', content) + re.findall(r'["\'](/api/[^"\']+)["\']', content)
            if endpoints:
                print('  Found endpoints:', list(set(endpoints))[:10])
    except Exception as e:
        print('  Failed:', e)
