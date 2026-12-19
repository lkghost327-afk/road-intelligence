import asyncio
import json
import logging
import subprocess
import time
import urllib.request
import websockets

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")

EDGE_PATH = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
PROFILE_DIR = r"C:\BuildX\tmp_streamlit_deep"
PORT = 9225
TARGET_URL = "https://bjowlbhatngdzf5nzuvhsr.streamlit.app/~/+/"

async def inspect(ws_url):
    async with websockets.connect(ws_url) as ws:
        logging.info("Connected to Streamlit. Enabling Network...")
        await ws.send(json.dumps({"id": 1, "method": "Network.enable"}))
        await ws.recv()

        await asyncio.sleep(6)

        # Let's inspect window, document, scripts, and any metadata
        script = """
        (() => {
            const scripts = Array.from(document.querySelectorAll('script')).map(s => s.src || s.innerText);
            let streamlitData = null;
            for (let k in window) {
                if (k.toLowerCase().includes('streamlit') || k.toLowerCase().includes('viper')) {
                    try {
                        streamlitData = { key: k, type: typeof window[k] };
                    } catch(e){}
                }
            }
            return JSON.stringify({
                title: document.title,
                scripts: scripts.filter(s => s.length > 0 && s.length < 200),
                streamlitData: streamlitData,
                textSample: document.body.innerText.substring(0, 1000)
            });
        })()
        """
        await ws.send(json.dumps({"id": 2, "method": "Runtime.evaluate", "params": {"expression": script}}))
        res = json.loads(await ws.recv())
        val = res.get('result', {}).get('result', {}).get('value')
        print("Page Info:\n", val)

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
