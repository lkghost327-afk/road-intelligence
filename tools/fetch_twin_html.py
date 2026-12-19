import urllib.request

url = "https://raw.githubusercontent.com/anushalbert/loop-live/main/twin/index.html"
try:
    with urllib.request.urlopen(url, timeout=10) as r:
        html = r.read().decode('utf-8', errors='ignore')
        with open(r"C:\BuildX\twin_index.html", "w", encoding="utf-8") as out:
            out.write(html)
        print("Saved twin_index.html, length:", len(html))
except Exception as e:
    print("Error:", e)
