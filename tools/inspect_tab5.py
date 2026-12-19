import asyncio
import base64
import json
import logging
import os
import subprocess
import time
import urllib.request
import websockets

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")

EDGE_PATH = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
PROFILE_DIR = r"C:\BuildX\tmp_streamlit_tab5"
PORT = 9226
TARGET_URL = "https://bjowlbhatngdzf5nzuvhsr.streamlit.app/~/+/"

async def inspect(ws_url):
    async with websockets.connect(ws_url) as ws:
        logging.info("Connected to Streamlit. Waiting 6s...")
        await asyncio.sleep(6)

        # 1. Click on Tab 5
        click_tab_script = """
        (() => {
            const tabs = Array.from(document.querySelectorAll('[data-testid="stTab"]'));
            for (const t of tabs) {
                if (t.innerText.includes('Permanent') || t.innerText.includes('5')) {
                    t.click();
                    return "Clicked tab: " + t.innerText;
                }
            }
            return "Tab not found";
        })()
        """
        await ws.send(json.dumps({"id": 1, "method": "Runtime.evaluate", "params": {"expression": click_tab_script}}))
        res1 = json.loads(await ws.recv())
        logging.info(f"Tab click result: {res1.get('result', {}).get('result', {}).get('value')}")

        await asyncio.sleep(3)

        # 2. Get text of TabPanel
        panel_text_script = """
        (() => {
            const panel = document.querySelector('[data-testid="stTabPanel"]');
            return panel ? panel.innerText : "No panel";
        })()
        """
        await ws.send(json.dumps({"id": 2, "method": "Runtime.evaluate", "params": {"expression": panel_text_script}}))
        res2 = json.loads(await ws.recv())
        panel_text = res2.get('result', {}).get('result', {}).get('value')
        logging.info(f"Panel text:\n{panel_text}")

        # 3. Get all elements inside TabPanel
        panel_elements_script = """
        (() => {
            const panel = document.querySelector('[data-testid="stTabPanel"]');
            if (!panel) return "[]";
            return JSON.stringify(Array.from(panel.querySelectorAll('*')).map(el => ({
                tag: el.tagName,
                testid: el.getAttribute('data-testid') || '',
                text: el.innerText ? el.innerText.trim() : ''
            })).filter(x => x.text));
        })()
        """
        await ws.send(json.dumps({"id": 3, "method": "Runtime.evaluate", "params": {"expression": panel_elements_script}}))
        res3 = json.loads(await ws.recv())
        elements_val = res3.get('result', {}).get('result', {}).get('value')
        with open(r"C:\BuildX\tab5_elements.json", "w", encoding="utf-8") as f:
            f.write(elements_val)

        # 4. Take screenshot
        await ws.send(json.dumps({"id": 4, "method": "Page.captureScreenshot", "params": {"format": "png"}}))
        res4 = json.loads(await ws.recv())
        img_b64 = res4.get("result", {}).get("data", "")
        if img_b64:
            out_file = r"C:\Users\lrksi\.gemini\antigravity\brain\c8f8ce64-947a-4ae0-abe0-b7840c9bdc4c\streamlit_tab5_view.png"
            with open(out_file, "wb") as f:
                f.write(base64.b64decode(img_b64))
            logging.info(f"Saved tab 5 screenshot to {out_file}")

def main():
    cmd = [
        EDGE_PATH,
        f"--remote-debugging-port={PORT}",
        f"--user-data-dir={PROFILE_DIR}",
        "--headless=new",
        "--disable-gpu",
        "--no-sandbox",
        "--window-size=1280,1800",
        TARGET_URL
    ]
    proc = subprocess.Popen(cmd)
    try:
        ws_url = None
        for _ in range(25):
            time.sleep(1)
            try:
                with urllib.request.urlopen(f"http://localhost:{PORT}/json", timeout=2) as r:
                    pages = json.loads(r.read().decode())
                    for p in pages:
                        if "streamlit" in p.get("url", ""):
                            ws_url = p.get("webSocketDebuggerUrl")
                            break
                    if ws_url:
                        break
            except Exception:
                pass

        if not ws_url:
            logging.error("Failed to find CDP target")
            return

        asyncio.run(inspect(ws_url))
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=3)
        except Exception:
            proc.kill()

if __name__ == "__main__":
    main()
