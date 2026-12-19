import asyncio
import json
import subprocess
import time
import urllib.request
import websockets

EDGE_PATH = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
PROFILE_DIR = r"C:\BuildX\tmp_streamlit_cdp3"
PORT = 9227

def main():
    cmd = [
        EDGE_PATH,
        f"--remote-debugging-port={PORT}",
        f"--user-data-dir={PROFILE_DIR}",
        "--headless=new",
        "--disable-gpu",
        "--no-sandbox",
        "--window-size=1280,1800",
        "https://bjowlbhatngdzf5nzuvhsr.streamlit.app/~/+/"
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
                        if "streamlit" in p.get("url", ""):
                            ws_url = p.get("webSocketDebuggerUrl")
                            break
                    if ws_url:
                        break
            except Exception:
                pass

        if not ws_url:
            print("Failed to find target")
            return

        asyncio.run(inspect_app(ws_url))
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=3)
        except Exception:
            proc.kill()

async def inspect_app(ws_url):
    async with websockets.connect(ws_url) as ws:
        await asyncio.sleep(8)

        # Inspect inputs, buttons, textareas, tabs
        inspect_script = """
        (() => {
            return JSON.stringify(Array.from(document.querySelectorAll('input, textarea, button, select, [role="tab"], [data-testid]')).map(el => ({
                tag: el.tagName,
                testid: el.getAttribute('data-testid') || '',
                role: el.getAttribute('role') || '',
                type: el.type || '',
                id: el.id || '',
                name: el.name || '',
                placeholder: el.placeholder || '',
                value: el.value || '',
                text: (el.innerText || '').trim()
            })).filter(x => x.text || x.placeholder || x.value || x.testid || x.tag === 'INPUT' || x.tag === 'BUTTON'));
        })()
        """
        await ws.send(json.dumps({
            "id": 1,
            "method": "Runtime.evaluate",
            "params": {"expression": inspect_script}
        }))
        res = json.loads(await ws.recv())
        val = res.get("result", {}).get("result", {}).get("value", "[]")
        items = json.loads(val)
        
        with open(r"C:\BuildX\streamlit_interactive.json", "w", encoding="utf-8") as f:
            json.dump(items, f, indent=2)

        print(f"Total interactive elements: {len(items)}")
        for it in items:
            if it['tag'] in ('INPUT', 'BUTTON', 'TEXTAREA') or it.get('role') == 'tab':
                print(f"  TAG: {it['tag']:<8} TYPE: {it.get('type',''):<8} TESTID: {it.get('testid',''):<25} TEXT: {it.get('text','')[:30]} VAL: {it.get('value','')[:30]}")

if __name__ == "__main__":
    main()
