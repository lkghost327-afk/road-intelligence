import urllib.request
import re

url = "https://bjowlbhatngdzf5nzuvhsr.streamlit.app/"
try:
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    html = urllib.request.urlopen(req, timeout=10).read().decode("utf-8", errors="ignore")
    matches = re.findall(r"github\.com[^\s\"\'\<\>]+", html)
    print("GitHub URLs in main page:", set(matches))
except Exception as e:
    print("Error:", e)
