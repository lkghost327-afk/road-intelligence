import asyncio
import json
import subprocess
import time
import urllib.request
import websockets

EDGE_PATH = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
PROFILE_DIR = r"C:\BuildX\tmp_streamlit_cdp"
PORT = 9225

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
        ws_url = None
        for _ in range(30):
            time.sleep(1)
            try:
                with urllib.request.urlopen(f"http://localhost:{PORT}/json", timeout=2) as r:
                    pages = json.loads(r.read().decode())
                    print("All CDP targets:", [p.get("url") for p in pages])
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

        asyncio.run(inspect_targets(ws_url))
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=3)
        except Exception:
            proc.kill()

async def inspect_targets(ws_url):
    async with websockets.connect(ws_url) as ws:
        await asyncio.sleep(6)
        # Enable Target domain to discover iframes/workers
        await ws.send(json.dumps({"id": 1, "method": "Target.getTargets"}))
        res = json.loads(await ws.recv())
        targets = res.get("result", {}).get("targetInfos", [])
        print("TargetInfos:")
        for t in targets:
            print(f"  type={t.get('type')}, url={t.get('url')}, title={t.get('title')}")

        # Let's inspect FrameTree
        await ws.send(json.dumps({"id": 2, "method": "Page.getFrameTree"}))
        res2 = json.loads(await ws.recv())
        print("FrameTree:", json.dumps(res2.get("result", {}), indent=2)[:1000])

if __name__ == "__main__":
    main()
