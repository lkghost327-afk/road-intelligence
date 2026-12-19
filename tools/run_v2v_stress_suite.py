import time
import subprocess
import re
import json

ADB = r"C:\Users\lrksi\AppData\Local\Android\Sdk\platform-tools\adb.exe"
PHONE_A = "RZ8MC14FFSZ" # Samsung Galaxy M30s (Server / Peripheral)
PHONE_B = "938dd09a"    # OnePlus Nord CE4 (Client / Central)

def adb_sh(device, cmd):
    res = subprocess.run([ADB, "-s", device, "shell", cmd], capture_output=True, text=True)
    return res.stdout.strip()

def run_tap_batch(device, x, y, count=100, delay=0.15):
    print(f"[*] Starting burst of {count} hazard triggers on {device} at ({x}, {y}) with delay {delay}s...")
    for i in range(count):
        # alternate between 3 buttons for hazard variety
        offset_x = x
        if i % 3 == 1:
            offset_x = x + 336 if x < 500 else x
        elif i % 3 == 2:
            offset_x = x + 672 if x < 500 else x
        subprocess.run([ADB, "-s", device, "shell", f"input tap {offset_x} {y}"], capture_output=True)
        time.sleep(delay)
    print(f"[+] Completed burst of {count} triggers on {device}.")

def main():
    print("=== BuildX Stage 1.10.3.1 V2V Physical Stress Test ===")
    
    # 1. Clear logcats
    subprocess.run([ADB, "-s", PHONE_A, "logcat", "-c"])
    subprocess.run([ADB, "-s", PHONE_B, "logcat", "-c"])
    
    # 2. Burst Phone B -> Phone A (100 messages)
    print("\n--- TEST 1: 100 Messages from Phone B (OnePlus) to Phone A (Samsung) ---")
    run_tap_batch(PHONE_B, 204, 1120, count=100, delay=0.12)
    time.sleep(5) # wait for all transmissions and ACKs
    
    # 3. Pull logcat from Phone A to analyze received hazards and persistence latencies
    out_a = subprocess.run([ADB, "-s", PHONE_A, "logcat", "-d", "-s", "V2vBleManager:D"], capture_output=True, text=True).stdout
    rx_hazards_a = re.findall(r"Received Hazard Alert: (\w+) \(Sev: ([\d\.]+)\) from ([\w\-]+)", out_a)
    persist_times_a = [float(m) for m in re.findall(r"persistence latency: ([\d\.]+) ms", out_a)]
    ack_times_a = [float(m) for m in re.findall(r"ACK dispatch duration: ([\d\.]+) ms", out_a)]
    dups_a = len(re.findall(r"Duplicate V2V message ignored", out_a))
    
    out_b = subprocess.run([ADB, "-s", PHONE_B, "logcat", "-d", "-s", "V2vBleManager:D"], capture_output=True, text=True).stdout
    acks_rx_b = len(re.findall(r"Received ACK for reference", out_b))
    rtts_b = [float(m) for m in re.findall(r"Sender-measured RTT: ([\d\.]+) ms", out_b)]
    enqueued_b = len(re.findall(r"Enqueued outgoing V2V message", out_b))
    
    print(f"Results Phone B -> Phone A:")
    print(f"  Enqueued / Sent by Phone B: {enqueued_b}")
    print(f"  Received by Phone A       : {len(rx_hazards_a)}")
    print(f"  Duplicates Suppressed A   : {dups_a}")
    print(f"  ACKs Dispatched by A      : {len(ack_times_a)}")
    print(f"  ACKs Confirmed by B       : {acks_rx_b}")
    if persist_times_a:
        print(f"  Receiver Persistence Latency (Phone A): min={min(persist_times_a):.2f}ms, mean={sum(persist_times_a)/len(persist_times_a):.2f}ms, max={max(persist_times_a):.2f}ms")
    if rtts_b:
        print(f"  Sender Monotonic RTT (Phone B)        : min={min(rtts_b):.2f}ms, mean={sum(rtts_b)/len(rtts_b):.2f}ms, max={max(rtts_b):.2f}ms")

    # 4. Burst Phone A -> Phone B (100 messages)
    print("\n--- TEST 2: 100 Messages from Phone A (Samsung) to Phone B (OnePlus) ---")
    subprocess.run([ADB, "-s", PHONE_A, "logcat", "-c"])
    subprocess.run([ADB, "-s", PHONE_B, "logcat", "-c"])
    
    run_tap_batch(PHONE_A, 201, 1030, count=100, delay=0.12)
    time.sleep(5)
    
    out_b2 = subprocess.run([ADB, "-s", PHONE_B, "logcat", "-d", "-s", "V2vBleManager:D"], capture_output=True, text=True).stdout
    rx_hazards_b2 = re.findall(r"Received Hazard Alert: (\w+) \(Sev: ([\d\.]+)\) from ([\w\-]+)", out_b2)
    persist_times_b2 = [float(m) for m in re.findall(r"persistence latency: ([\d\.]+) ms", out_b2)]
    ack_times_b2 = [float(m) for m in re.findall(r"ACK dispatch duration: ([\d\.]+) ms", out_b2)]
    dups_b2 = len(re.findall(r"Duplicate V2V message ignored", out_b2))
    
    out_a2 = subprocess.run([ADB, "-s", PHONE_A, "logcat", "-d", "-s", "V2vBleManager:D"], capture_output=True, text=True).stdout
    acks_rx_a2 = len(re.findall(r"Received ACK for reference", out_a2))
    rtts_a2 = [float(m) for m in re.findall(r"Sender-measured RTT: ([\d\.]+) ms", out_a2)]
    enqueued_a2 = len(re.findall(r"Enqueued outgoing V2V message", out_a2))
    
    print(f"Results Phone A -> Phone B:")
    print(f"  Enqueued / Sent by Phone A: {enqueued_a2}")
    print(f"  Received by Phone B       : {len(rx_hazards_b2)}")
    print(f"  Duplicates Suppressed B   : {dups_b2}")
    print(f"  ACKs Dispatched by B      : {len(ack_times_b2)}")
    print(f"  ACKs Confirmed by A       : {acks_rx_a2}")
    if persist_times_b2:
        print(f"  Receiver Persistence Latency (Phone B): min={min(persist_times_b2):.2f}ms, mean={sum(persist_times_b2)/len(persist_times_b2):.2f}ms, max={max(persist_times_b2):.2f}ms")
    if rtts_a2:
        print(f"  Sender Monotonic RTT (Phone A)        : min={min(rtts_a2):.2f}ms, mean={sum(rtts_a2)/len(rtts_a2):.2f}ms, max={max(rtts_a2):.2f}ms")

    # Save raw stress results
    results = {
        "test_1_b_to_a": {
            "enqueued_b": enqueued_b,
            "received_a": len(rx_hazards_a),
            "duplicates_a": dups_a,
            "acks_dispatched_a": len(ack_times_a),
            "acks_confirmed_b": acks_rx_b,
            "persist_latencies_a": persist_times_a,
            "rtts_b": rtts_b
        },
        "test_2_a_to_b": {
            "enqueued_a": enqueued_a2,
            "received_b": len(rx_hazards_b2),
            "duplicates_b": dups_b2,
            "acks_dispatched_b": len(ack_times_b2),
            "acks_confirmed_a": acks_rx_a2,
            "persist_latencies_b": persist_times_b2,
            "rtts_a": rtts_a2
        }
    }
    with open("C:/BuildX/diagnostics/v2v_stress_results.json", "w") as f:
        json.dump(results, f, indent=2)
    print("\n[+] Saved stress results to C:/BuildX/diagnostics/v2v_stress_results.json")

if __name__ == "__main__":
    main()
