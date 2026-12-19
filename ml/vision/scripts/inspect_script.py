import urllib.request
import re

jreq = urllib.request.Request('https://static.data.mendeley.com/scripts/script-v2.0.7.min.js', headers={'User-Agent': 'Mozilla/5.0'})
with urllib.request.urlopen(jreq) as jr:
    content = jr.read().decode('utf-8', errors='ignore')
    # search for files or download url patterns
    matches = re.findall(r'/public-api/[a-zA-Z0-9_\-\?\/]+', content)
    print('public-api matches:', list(set(matches))[:15])
    matches2 = re.findall(r'/api/datasets-v2/[a-zA-Z0-9_\-\?\/]+', content)
    print('datasets-v2 matches:', list(set(matches2))[:15])
    matches3 = re.findall(r'download[a-zA-Z0-9_\-\?\/]*', content)
    print('download matches:', list(set(matches3))[:15])
