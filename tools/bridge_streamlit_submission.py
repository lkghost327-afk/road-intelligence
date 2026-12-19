import argparse
import asyncio
import base64
import json
import logging
import os
import subprocess
import sys
import time
import urllib.request
import websockets

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")

EDGE_PATH = r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
PROFILE_DIR = r"C:\BuildX\tmp_streamlit_bridge"
PORT = 9229
TARGET_URL = "https://bjowlbhatngdzf5nzuvhsr.streamlit.app/~/+/"

async def submit_report(ws_url, report_id, message):
    async with websockets.connect(ws_url) as ws:
        logging.info("Connected to Streamlit CDP. Waiting for UI...")
        await asyncio.sleep(6)

        # 1. Set input text
        script_set = f"""
        (() => {{
            const input = document.querySelector('input[data-testid="stTextInputField"]');
            if (!input) return false;
            const nativeSetter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, "value").set;
            nativeSetter.call(input, {json.dumps(message)});
            input.dispatchEvent(new Event('input', {{ bubbles: true }}));
            input.dispatchEvent(new Event('change', {{ bubbles: true }}));
            return true;
        }})()
        """
        await ws.send(json.dumps({"id": 1, "method": "Runtime.evaluate", "params": {"expression": script_set}}))
        res1 = json.loads(await ws.recv())
        success_set = res1.get("result", {}).get("result", {}).get("value", False)
        if not success_set:
            logging.error("Failed to find or set stTextInputField")
            return False

        await asyncio.sleep(1)

        # 2. Click Go button
        script_click = """
        (() => {
            const btn = document.querySelector('button[data-testid="stBaseButton-secondaryFormSubmit"]');
            if (!btn) return false;
            btn.click();
            return true;
        })()
        """
        await ws.send(json.dumps({"id": 2, "method": "Runtime.evaluate", "params": {"expression": script_click}}))
        res2 = json.loads(await ws.recv())
        success_click = res2.get("result", {}).get("result", {}).get("value", False)
        if not success_click:
            logging.error("Failed to click submit button")
            return False

        # 3. Wait for Streamlit to reflect the submission
        logging.info("Clicked Go. Waiting 6s for Streamlit app response...")
        await asyncio.sleep(6)

        # 4. Capture screenshot proof
        await ws.send(json.dumps({"id": 3, "method": "Page.captureScreenshot", "params": {"format": "png"}}))
        res3 = json.loads(await ws.recv())
        img_b64 = res3.get("result", {}).get("data", "")
        if img_b64:
            art_dir = r"C:\Users\lrksi\.gemini\antigravity\brain\c8f8ce64-947a-4ae0-abe0-b7840c9bdc4c"
            out_file = os.path.join(art_dir, f"streamlit_report_{report_id}.png")
            with open(out_file, "wb") as f:
                f.write(base64.b64decode(img_b64))
            logging.info(f"Saved submission proof screenshot to {out_file}")
            
            # Also save latest
            latest_file = os.path.join(art_dir, "streamlit_latest_submission.png")
            with open(latest_file, "wb") as f:
                f.write(base64.b64decode(img_b64))

        return True

def main():
    parser = argparse.ArgumentParser(description="BuildX to Streamlit submission bridge")
    parser.add_argument("--report-id", required=True, help="Report ID e.g. JUNC-REP-12345")
    parser.add_argument("--message", required=True, help="Exact formatted report message")
    args = parser.parse_args()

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
            logging.error("Failed to connect to browser CDP for Streamlit")
            sys.exit(1)

        ok = asyncio.run(submit_report(ws_url, args.report_id, args.message))
        sys.exit(0 if ok else 1)
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=3)
        except Exception:
            proc.kill()

if __name__ == "__main__":
    main()
