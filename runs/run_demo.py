#!/usr/bin/env python3
"""
run_demo.py
Interactive CLI Launcher for the BuildX Demonstration Suite:
Provides judges, evaluators, and engineers an intuitive single-keystroke menu
to execute individual capability demonstrations or the complete judge sequence.
"""

import sys
import os
import argparse

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import print_header, print_info, CYAN, GREEN, YELLOW, BOLD, RESET

DEMOS = [
    ("1", "01_environment_preflight.py", "System Health, Dual Devices & Cloud Pre-Flight"),
    ("2", "02_live_map_demo.py", "Live MapLibre Navigation, Filters & Phone B Layout"),
    ("3", "03_camera_detection_demo.py", "On-Device Camera Perception & AI Detection HUD"),
    ("4", "04_camera_accuracy_evaluation.py", "Model Accuracy, Latency & Temporal Suppression"),
    ("5", "05_offline_v2v_demo.py", "Direct BLE Peer-to-Peer Offline V2V Communication"),
    ("6", "06_ahead_warning_demo.py", "Ahead-of-Vehicle Corridor & 3D NIRA HUD Ribbon"),
    ("7", "07_collision_prevention_simulation.py", "Two-Vehicle Collision Risk Simulation (TTC <= 2.5s)"),
    ("8", "08_junction_reporting_demo.py", "Junction Hazard Reporting to Viper Vision Web App"),
    ("9", "09_field_validation_logger.py", "Controlled Field Validation Test Scoreboard"),
    ("10", "10_full_judge_demonstration.py", "RUN COMPLETE ORCHESTRATED JUDGE DEMONSTRATION")
]

def show_menu():
    print_header("Judge Demonstration Suite — Interactive Menu", "Select demonstration to execute")
    for key, script, desc in DEMOS:
        print(f"  {BOLD}{CYAN}[{key:>2}]{RESET} {desc:<55} {YELLOW}({script}){RESET}")
    print(f"  {BOLD}[ q]{RESET} Quit Launcher\n")

def run_specific(script_name: str):
    import subprocess
    script_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), script_name)
    subprocess.run([sys.executable, script_path], check=False)

def main():
    parser = argparse.ArgumentParser(description="BuildX Judge Demonstration Suite Launcher")
    parser.add_argument("--demo", type=str, help="Demo number (1-10) or 'all' to run immediately")
    args = parser.parse_args()

    if args.demo:
        val = args.demo.strip().lower()
        if val in ("all", "10"):
            run_specific("10_full_judge_demonstration.py")
        else:
            for key, script, _ in DEMOS:
                if key == val:
                    run_specific(script)
                    return
            print(f"Unknown demo option: {args.demo}")
        return

    while True:
        show_menu()
        try:
            choice = input(f"{BOLD}Enter selection (1-10 or q): {RESET}").strip().lower()
        except (KeyboardInterrupt, EOFError):
            print("\nExiting.")
            break

        if choice in ("q", "quit", "exit"):
            print("Exiting BuildX Demonstration Suite.")
            break

        matched = False
        for key, script, _ in DEMOS:
            if choice == key:
                run_specific(script)
                matched = True
                break

        if not matched:
            print(f"{YELLOW}Invalid option. Please choose between 1 and 10.{RESET}")
        
        print("\nPress Enter to return to menu...")
        try:
            input()
        except Exception:
            pass

if __name__ == "__main__":
    main()
