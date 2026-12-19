import json
import os

transcript_path = r"C:\Users\lrksi\.gemini\antigravity\brain\c8f8ce64-947a-4ae0-abe0-b7840c9bdc4c\.system_generated\logs\transcript.jsonl"
print(f"Auditing transcript: {transcript_path}")

found = []
if os.path.exists(transcript_path):
    with open(transcript_path, "r", encoding="utf-8") as f:
        for idx, line in enumerate(f):
            if "RZ8MC14FFSZ" in line:
                try:
                    data = json.loads(line)
                    step = data.get("step_index", idx)
                    tcalls = data.get("tool_calls", [])
                    for tc in tcalls:
                        args = tc.get("args", {})
                        cmd = args.get("CommandLine", "")
                        if "RZ8MC14FFSZ" in cmd:
                            found.append((step, cmd))
                except Exception:
                    pass

print(f"Total commands touching RZ8MC14FFSZ: {len(found)}")
for step, cmd in found[-20:]:  # print last 20
    print(f"Step {step}: {cmd}")
