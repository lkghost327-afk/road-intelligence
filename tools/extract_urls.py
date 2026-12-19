import re

with open('C:/BuildX/streamlit_raw.html', 'r', encoding='utf-8') as f:
    html = f.read()

urls = re.findall(r'https?://[a-zA-Z0-9_\-\./]+', html)
for u in sorted(set(urls)):
    if not any(x in u for x in ['w3.org', 'streamlit.io', 'google.com', 'gstatic.com']):
        print(u)
