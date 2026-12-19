import urllib.request
import http.cookiejar

cj = http.cookiejar.CookieJar()
opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cj))
req = urllib.request.Request(
    "https://bjowlbhatngdzf5nzuvhsr.streamlit.app/",
    headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"}
)
with opener.open(req) as resp:
    html = resp.read().decode("utf-8", errors="ignore")
    with open(r"C:\BuildX\streamlit_raw.html", "w", encoding="utf-8") as f:
        f.write(html)
    print("Saved streamlit_raw.html, length:", len(html))
