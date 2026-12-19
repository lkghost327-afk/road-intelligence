import asyncio
import json
import logging
import subprocess
import time
import urllib.request
import websockets

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")

EDGE_PATH = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
PROFILE_DIR = r"C:\BuildX\tmp_streamlit_menu"
PORT = 9223
TARGET_URL = "https://bjowlbhatngdzf5nzuvhsr.streamlit.app/~/+/"

async def click_menu(ws_url):
    async with websockets.connect(ws_url) as ws:
        logging.info("Connected to Streamlit. Waiting 6s...")
        await asyncio.sleep(6)

        # 1. Click MainMenu button
        click_script = """
        (() => {
            const btn = document.querySelector('button[data-testid="stMainMenuButton"]');
            if (!btn) return "Button not found";
            btn.click();
            return "Clicked button";
        })()
        """
        await ws.send(json.dumps({"id": 1, "method": "Runtime.evaluate", "params": {"expression": click_script}}))
        res1 = json.loads(await ws.recv())
        logging.info(f"Menu click: {res1.get('result', {}).get('result', {}).get('value')}")

        await asyncio.sleep(1)

        # 2. Inspect menu items
        menu_items_script = """
        (() => {
            const items = Array.from(document.querySelectorAll('[role="menuitem"], [role="menu"] *, li, a')).map(el => ({
                tag: el.tagName,
                role: el.getAttribute('role'),
                href: el.getAttribute('href'),
                text: el.innerText ? el.innerText.trim() : ''
            })).filter(x => x.text || x.href);
            return JSON.stringify(items);
        })()
        """
        await ws.send(json.dumps({"id": 2, "method": "Runtime.evaluate", "params": {"expression": menu_items_script}}))
        res2 = json.loads(await ws.recv())
        items_str = res2.get('result', {}).get('result', {}).get('value')
        with open(r"C:\BuildX\streamlit_menu_items.json", "w", encoding="utf-8") as f:
            f.write(items_str if items_str else "[]")
        print("Menu items written to C:\\BuildX\\streamlit_menu_items.json")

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

        asyncio.run(click_menu(ws_url))
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=3)
        except Exception:
            proc.kill()

if __name__ == "__main__":
    main()
