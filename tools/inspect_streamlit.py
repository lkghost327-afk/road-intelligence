import asyncio
import base64
import json
import os
import subprocess
import time
import urllib.request
import websockets

EDGE_PATH = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
PROFILE_DIR = r"C:\BuildX\tmp_streamlit_edge"
PORT = 9223

def main():
    cmd = [
        EDGE_PATH,
        f"--remote-debugging-port={PORT}",
        f"--user-data-dir={PROFILE_DIR}",
        "--headless=new",
        "--disable-gpu",
        "--no-sandbox",
        "https://bjowlbhatngdzf5nzuvhsr.streamlit.app/"
    ]
    proc = subprocess.Popen(cmd)
    try:
        # Wait for port to open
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

        print("Connected to CDP:", ws_url)
        asyncio.run(inspect_page(ws_url))

    finally:
        proc.terminate()
        try:
            proc.wait(timeout=3)
        except Exception:
            proc.kill()

async def inspect_page(ws_url):
    async with websockets.connect(ws_url) as ws:
        # Wait 8 seconds for Streamlit to load completely
        print("Waiting 8s for Streamlit app to render...")
        await asyncio.sleep(8)

        # 1. Get innerText
        await ws.send(json.dumps({
            "id": 1,
            "method": "Runtime.evaluate",
            "params": {"expression": "document.body.innerText"}
        }))
        res = json.loads(await ws.recv())
        text = res.get("result", {}).get("result", {}).get("value", "")
        print("=== STREAMLIT APP BODY TEXT ===")
        print(text)
        print("================================")

        # 2. Inspect all input elements, buttons, text areas
        inspect_script = """
        (() => {
            const inputs = Array.from(document.querySelectorAll('input, textarea, button, select, [data-testid]')).map(el => ({
                tag: el.tagName,
                type: el.type || '',
                id: el.id || '',
                placeholder: el.placeholder || '',
                name: el.name || '',
                testid: el.getAttribute('data-testid') || '',
                ariaLabel: el.getAttribute('aria-label') || '',
                text: el.innerText || el.value || ''
            }));
            return JSON.stringify(inputs);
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
        print(f"Found {len(elements)} interactive/test elements:")
        for el in elements:
            if el.get('text') or el.get('placeholder') or el.get('testid'):
                print("  ", el)

        # 3. Capture screenshot
        await ws.send(json.dumps({
            "id": 3,
            "method": "Page.captureScreenshot",
            "params": {"format": "png"}
        }))
        res3 = json.loads(await ws.recv())
        img_b64 = res3.get("result", {}).get("data", "")
        if img_b64:
            art_path = r"C:\Users\lrksi\.gemini\antigravity\brain\c8f8ce64-947a-4ae0-abe0-b7840c9bdc4c\streamlit_website_verified.png"
            with open(art_path, "wb") as f:
                f.write(base64.b64decode(img_b64))
            print("Saved screenshot to:", art_path)

if __name__ == "__main__":
    main()
