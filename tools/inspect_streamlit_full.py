import asyncio
import base64
import json
import os
import subprocess
import time
import urllib.request
import websockets

EDGE_PATH = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
PROFILE_DIR = r"C:\BuildX\tmp_streamlit_edge2"
PORT = 9224

def main():
    cmd = [
        EDGE_PATH,
        f"--remote-debugging-port={PORT}",
        f"--user-data-dir={PROFILE_DIR}",
        "--headless=new",
        "--disable-gpu",
        "--no-sandbox",
        "--window-size=1280,1800",
        "https://bjowlbhatngdzf5nzuvhsr.streamlit.app/"
    ]
    proc = subprocess.Popen(cmd)
    try:
        ws_url = None
        for _ in range(30):
            time.sleep(1)
            try:
                with urllib.request.urlopen(f"http://localhost:{PORT}/json", timeout=2) as r:
                    pages = json.loads(r.read().decode())
                    for p in pages:
                        if "streamlit.app" in p.get("url", ""):
                            ws_url = p.get("webSocketDebuggerUrl")
                            break
                    if ws_url:
                        break
            except Exception:
                pass

        if not ws_url:
            print("Failed to find Streamlit page in CDP!")
            return

        asyncio.run(inspect_full_page(ws_url))

    finally:
        proc.terminate()
        try:
            proc.wait(timeout=3)
        except Exception:
            proc.kill()

async def inspect_full_page(ws_url):
    async with websockets.connect(ws_url) as ws:
        await asyncio.sleep(8)

        # 1. Full text extraction
        await ws.send(json.dumps({
            "id": 1,
            "method": "Runtime.evaluate",
            "params": {"expression": "document.body.innerText"}
        }))
        res = json.loads(await ws.recv())
        text = res.get("result", {}).get("result", {}).get("value", "")
        with open(r"C:\BuildX\streamlit_full_text.txt", "w", encoding="utf-8") as f:
            f.write(text)
        print("=== STREAMLIT BODY TEXT SNIPPET ===")
        for line in text.splitlines()[:40]:
            if line.strip():
                print("  ", line.strip()[:100])

        # 2. Extract all inputs, textareas, buttons, labels
        inspect_script = """
        (() => {
            return JSON.stringify(Array.from(document.querySelectorAll('input, textarea, button, select, p, h1, h2, h3, [role="tab"]')).map(el => ({
                tag: el.tagName,
                role: el.getAttribute('role') || '',
                type: el.type || '',
                id: el.id || '',
                placeholder: el.placeholder || '',
                value: el.value || '',
                text: el.innerText || ''
            })).filter(x => x.text || x.placeholder || x.value || x.role));
        })()
        """
        await ws.send(json.dumps({
            "id": 2,
            "method": "Runtime.evaluate",
            "params": {"expression": inspect_script}
        }))
        res2 = json.loads(await ws.recv())
        elements_json = res2.get("result", {}).get("result", {}).get("value", "[]")
        elements = json.loads(elements_json)
        with open(r"C:\BuildX\streamlit_elements.json", "w", encoding="utf-8") as f:
            json.dump(elements, f, indent=2)
        print(f"Dumped {len(elements)} elements to streamlit_elements.json")

        # 3. Capture full screenshot
        await ws.send(json.dumps({
            "id": 3,
            "method": "Page.captureScreenshot",
            "params": {"format": "png", "captureBeyondViewport": True}
        }))
        res3 = json.loads(await ws.recv())
        img_b64 = res3.get("result", {}).get("data", "")
        if img_b64:
            art_path = r"C:\Users\lrksi\.gemini\antigravity\brain\c8f8ce64-947a-4ae0-abe0-b7840c9bdc4c\streamlit_full_page.png"
            with open(art_path, "wb") as f:
                f.write(base64.b64decode(img_b64))
            print("Full page screenshot saved to:", art_path)

if __name__ == "__main__":
    main()
