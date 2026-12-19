import json

with open(r'C:\Users\lrksi\.gemini\antigravity\brain\c8f8ce64-947a-4ae0-abe0-b7840c9bdc4c\.system_generated\logs\transcript_full.jsonl', 'r', encoding='utf-8') as f:
    for line in f:
        if '"step_index": 11133' in line or '"step_index":11133' in line:
            data = json.loads(line)
            with open(r'C:\BuildX\stage_1_10_3_1_prompt.txt', 'w', encoding='utf-8') as out:
                out.write(data.get('content', ''))
            print("Wrote prompt to C:\\BuildX\\stage_1_10_3_1_prompt.txt, length:", len(data.get('content', '')))
            break
