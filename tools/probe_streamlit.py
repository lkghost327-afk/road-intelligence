import urllib.request
import http.cookiejar
import re

cj = http.cookiejar.CookieJar()
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj))
req = urllib.request.Request(
    "https://bjowlbhatngdzf5nzuvhsr.streamlit.app/",
    headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"}
)
try:
    with opener.open(req) as resp:
        html = resp.read().decode("utf-8", errors="ignore")
        print("HTML length:", len(html))
        # Find iframes or standalone app url
        urls = re.findall(r'https?://[^\s"\'<>]+', html)
        print("Streamlit related URLs:")
        for u in set(urls):
            if any(k in u.lower() for k in ["streamlit", "github", "blob", "aws", "hosted"]):
                print("  ", u)
        titles = re.findall(r'<title>(.*?)</title>', html, re.I)
        print("Title:", titles)
except Exception as e:
    print("Error:", e)
