import asyncio
import json
import subprocess
import time
import urllib.request
import websockets

EDGE_PATH = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
PROFILE_DIR = r"C:\BuildX\tmp_streamlit_cdp4"
PORT = 9228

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

        asyncio.run(submit_test(ws_url))
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=3)
        except Exception:
            proc.kill()

async def submit_test(ws_url):
    async with websockets.connect(ws_url) as ws:
        await asyncio.sleep(8)

        # 1. Input coordinates/report into the text input
        test_msg = "{JUNCTION COORDINATES: 12.875500, 80.085100; HAZARD SPOTTED: POTHOLE (2), SPEED BREAKER (1), ROAD DAMAGE (1)}"
        set_val_script = f"""
        (() => {{
            const input = document.querySelector('input[data-testid="stTextInputField"]');
            if (!input) return "Input not found";
            
            // Set value using native setter to trigger React state
            const nativeInputValueSetter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, "value").set;
            nativeInputValueSetter.call(input, {json.dumps(test_msg)});
            
            input.dispatchEvent(new Event('input', {{ bubbles: true }}));
            input.dispatchEvent(new Event('change', {{ bubbles: true }}));
            return "Value set: " + input.value;
        }})()
        """
        await ws.send(json.dumps({"id": 1, "method": "Runtime.evaluate", "params": {"expression": set_val_script}}))
        res = json.loads(await ws.recv())
        print("Set input result:", res.get("result", {}).get("result", {}).get("value"))

        await asyncio.sleep(1)

        # 2. Click the 'Go' button
        click_script = """
        (() => {
            const btn = document.querySelector('button[data-testid="stBaseButton-secondaryFormSubmit"]');
            if (!btn) return "Button not found";
            btn.click();
            return "Clicked Go button";
        })()
        """
        await ws.send(json.dumps({"id": 2, "method": "Runtime.evaluate", "params": {"expression": click_script}}))
        res2 = json.loads(await ws.recv())
        print("Click result:", res2.get("result", {}).get("result", {}).get("value"))

        # 3. Wait for Streamlit to process and update
        print("Waiting 10s for response...")
        await asyncio.sleep(10)

        # 4. Extract updated text
        await ws.send(json.dumps({"id": 3, "method": "Runtime.evaluate", "params": {"expression": "document.body.innerText"}}))
        res3 = json.loads(await ws.recv())
        updated_text = res3.get("result", {}).get("result", {}).get("value", "")
        print("=== STREAMLIT AFTER SUBMIT TEXT ===")
        for line in updated_text.splitlines():
            if line.strip():
                print("  ", line.strip()[:100])

        # 5. Capture screenshot
        import base64
        await ws.send(json.dumps({"id": 4, "method": "Page.captureScreenshot", "params": {"format": "png"}}))
        res4 = json.loads(await ws.recv())
        img_b64 = res4.get("result", {}).get("data", "")
        if img_b64:
            art_path = r"C:\Users\lrksi\.gemini\antigravity\brain\c8f8ce64-947a-4ae0-abe0-b7840c9bdc4c\streamlit_after_submit.png"
            with open(art_path, "wb") as f:
                f.write(base64.b64decode(img_b64))
            print("Saved screenshot to:", art_path)

if __name__ == "__main__":
    main()
