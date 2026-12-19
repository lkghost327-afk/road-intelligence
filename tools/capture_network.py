import asyncio
import json
import logging
import subprocess
import time
import urllib.request
import websockets

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")

EDGE_PATH = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
PROFILE_DIR = r"C:\BuildX\tmp_streamlit_net"
PORT = 9224
TARGET_URL = "https://bjowlbhatngdzf5nzuvhsr.streamlit.app/~/+/"

async def monitor(ws_url):
    requests = []
    async with websockets.connect(ws_url) as ws:
        logging.info("Connected to Streamlit. Enabling Network...")
        await ws.send(json.dumps({"id": 1, "method": "Network.enable"}))
        
        async def listen():
            while True:
                msg = await ws.recv()
                data = json.loads(msg)
                if data.get("method") == "Network.requestWillBeSent":
                    req = data.get("params", {}).get("request", {})
                    url = req.get("url", "")
                    if not url.endswith((".js", ".css", ".png", ".woff2", ".ico")):
                        requests.append({
                            "url": url,
                            "method": req.get("method"),
                            "headers": req.get("headers"),
                            "postData": req.get("postData")
                        })
                        logging.info(f"REQ: {req.get('method')} {url}")

        listener_task = asyncio.create_task(listen())

        # Wait 8 seconds for initial load
        await asyncio.sleep(8)

        # Click Tab 5
        click_script = """
        (() => {
            const tabs = Array.from(document.querySelectorAll('[data-testid="stTab"]'));
            for (const t of tabs) {
                if (t.innerText.includes('5') || t.innerText.includes('Permanent')) {
                    t.click();
                    return true;
                }
            }
            return false;
        })()
        """
        await ws.send(json.dumps({"id": 2, "method": "Runtime.evaluate", "params": {"expression": click_script}}))
        await asyncio.sleep(6)

        listener_task.cancel()
        with open(r"C:\BuildX\streamlit_requests.json", "w", encoding="utf-8") as f:
            json.dump(requests, f, indent=2)
        logging.info(f"Captured {len(requests)} non-static requests")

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

        asyncio.run(monitor(ws_url))
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=3)
        except Exception:
            proc.kill()

if __name__ == "__main__":
    main()
