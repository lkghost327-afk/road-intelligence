import asyncio
import json
import logging
import subprocess
import time
import urllib.request
import websockets

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")

EDGE_PATH = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
PROFILE_DIR = r"C:\BuildX\tmp_streamlit_tab5_verify"
PORT = 9227
TARGET_URL = "https://bjowlbhatngdzf5nzuvhsr.streamlit.app/~/+/"

async def check_tab5(ws_url):
    async with websockets.connect(ws_url) as ws:
        logging.info("Connected to Streamlit. Waiting 6s for page load...")
        await asyncio.sleep(6)

        # Click Tab 5 (Permanent twin) using data-testid="stTab"
        click_tab5 = """
        (() => {
            const tabs = Array.from(document.querySelectorAll('[data-testid="stTab"]'));
            if (tabs.length >= 5) {
                tabs[4].click();
                return "Clicked Tab 5 (index 4): " + tabs[4].innerText;
            } else if (tabs.length > 0) {
                for (let t of tabs) {
                    if (t.innerText.includes('Permanent') || t.innerText.includes('5')) {
                        t.click();
                        return "Clicked Tab: " + t.innerText;
                    }
                }
                return "Tabs found (" + tabs.length + ") but not tab 5: " + tabs.map(t => t.innerText).join(', ');
            }
            return "No stTab elements found";
        })()
        """
        await ws.send(json.dumps({"id": 1, "method": "Runtime.evaluate", "params": {"expression": click_tab5}}))
        res1 = json.loads(await ws.recv())
        logging.info(f"Tab click result: {res1.get('result', {}).get('result', {}).get('value')}")

        await asyncio.sleep(3)

        # Dump text from tab panel
        dump_script = """
        (() => {
            const panel = document.querySelector('div[role="tabpanel"]') || document.querySelector('[data-testid="stMain"]');
            return panel ? panel.innerText : "Panel not found";
        })()
        """
        await ws.send(json.dumps({"id": 2, "method": "Runtime.evaluate", "params": {"expression": dump_script}}))
        res2 = json.loads(await ws.recv())
        val = res2.get('result', {}).get('result', {}).get('value', '')
        
        with open(r"C:\BuildX\streamlit_tab5_live.txt", "w", encoding="utf-8") as f:
            f.write(val)
        logging.info("Tab 5 text saved to C:\\BuildX\\streamlit_tab5_live.txt")
        
        # Take screenshot
        await ws.send(json.dumps({"id": 3, "method": "Page.captureScreenshot", "params": {"format": "png"}}))
        res3 = json.loads(await ws.recv())
        img_b64 = res3.get('result', {}).get('data')
        if img_b64:
            import base64
            with open(r"C:\BuildX\streamlit_tab5_live.png", "wb") as f:
                f.write(base64.b64decode(img_b64))
            logging.info("Screenshot saved to C:\\BuildX\\streamlit_tab5_live.png")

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

        asyncio.run(check_tab5(ws_url))
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=3)
        except Exception:
            proc.kill()

if __name__ == "__main__":
    main()
