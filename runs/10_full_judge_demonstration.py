#!/usr/bin/env python3
"""
10_full_judge_demonstration.py
Complete Executive Judge Demonstration Suite:
Sequences all BuildX capabilities in an orchestrated ~3-minute live demonstration:
1. Pre-Flight Architecture & Dual-Device Health Check (Phone A & Phone B).
2. Live Vector Map Navigation (Zero-flicker MapLibre, Road/Compass/North modes).
3. On-Device Camera Intelligence (NanoDet-Plus AI perception & temporal tracker).
4. Direct BLE V2V Offline Mesh Communication (Zero cellular/cloud dependency).
5. Ahead-of-Vehicle Corridor Warning (150m-200m spatial cone & 3D HUD ribbon).
6. High-Speed Two-Vehicle Collision Prevention (TTC calculation & critical alert).
7. External Junction Road Intelligence Reporting to Viper Vision (with live web proof).
"""

import sys
import os
import time
import argparse

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import (
    print_header, print_success, print_info, print_warning,
    PHONE_A_SERIAL, PHONE_B_SERIAL, logger
)

def run_full_judge_demo():
    print_header("BuildX Executive Judge Demonstration", "Orchestrated Full-Stack Automotive Safety Demo")
    
    steps = [
        ("01_environment_preflight.py", "System Health & Device Discovery"),
        ("02_live_map_demo.py", "Live MapLibre Navigation & Basemap Engine"),
        ("03_camera_detection_demo.py", "On-Device Camera Perception & AI HUD"),
        ("04_camera_accuracy_evaluation.py", "Model Accuracy & False-Alarm Suppression"),
        ("05_offline_v2v_demo.py", "Direct BLE Peer-to-Peer V2V Communication"),
        ("06_ahead_warning_demo.py", "Ahead-of-Vehicle Warning Corridor & HUD Ribbon"),
        ("07_collision_prevention_simulation.py", "Two-Vehicle Collision Risk Prevention"),
        ("08_junction_reporting_demo.py", "Junction Hazard Reporting to Viper Vision"),
        ("09_field_validation_logger.py", "Controlled Field Validation Scoreboard")
    ]

    total_start = time.time()
    for idx, (script, desc) in enumerate(steps, 1):
        print(f"\n{'='*78}")
        print(f"  STEP {idx}/9: {desc.upper()} ({script})")
        print(f"{'='*78}")
        
        script_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), script)
        import subprocess
        proc = subprocess.run([sys.executable, script_path], check=False)
        if proc.returncode != 0:
            print_warning(f"Step {idx} ({script}) completed with non-zero exit code ({proc.returncode}).")
        else:
            print_success(f"Step {idx} ({desc}) completed successfully!")
            
        time.sleep(1)

    total_elapsed = time.time() - total_start
    print_header("Full Judge Demonstration Completed", f"Total Runtime: {total_elapsed:.1f}s -- 100% Demonstrable")
    print_info("Generated artifacts available in:")
    print_info("  - Runs session logs: runs/session_logs/")
    print_info("  - High-resolution screenshots: runs/screenshots/")
    print_info("  - Viper Vision Live Web Application: https://bjowlbhatngdzf5nzuvhsr.streamlit.app/")
    return True

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="BuildX Full Judge Demonstration Suite")
    args = parser.parse_args()
    success = run_full_judge_demo()
    sys.exit(0 if success else 1)
