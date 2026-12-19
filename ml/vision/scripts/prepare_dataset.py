#!/usr/bin/env python3
"""
BuildX Road Hazard Dataset Preparation Script (Robust Rate-Limited Edition)
Downloads and normalizes road hazard images from:
  1. RDD2022 India subset (Hugging Face dronefreak/RDD2022):
     - Potholes (D40 -> Class 0)
     - Longitudinal Cracks (D00 -> Class 2)
     - Transverse Cracks (D10 -> Class 3)
     - Alligator Cracks (D20 -> Class 4)
     - Clean road backgrounds (Empty labels -> Hard Negatives)
  2. Mendeley Speed Breaker Datasets (bvpt9xdjz8 & xt5bjdhy5g):
     - Marked Speed Breakers (Class 1)
Outputs standardized YOLO formatted dataset split into train/val/test with dataset_manifest.json.
"""

import os
import io
import re
import json
import time
import random
import hashlib
import urllib.request
import urllib.error
from concurrent.futures import ThreadPoolExecutor
from collections import Counter
from PIL import Image

BASE_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DATASET_DIR = os.path.join(BASE_DIR, "datasets")
IMAGES_DIR = os.path.join(DATASET_DIR, "images")
LABELS_DIR = os.path.join(DATASET_DIR, "labels")

BUILDX_CLASSES = {
    0: "POTHOLE",
    1: "SPEED_BREAKER",
    2: "LONGITUDINAL_CRACK",
    3: "TRANSVERSE_CRACK",
    4: "ALLIGATOR_CRACK"
}

RDD_TO_BUILDX = {
    3: 0,  # Pothole
    0: 2,  # Longitudinal crack
    1: 3,  # Transverse crack
    2: 4   # Alligator crack
}

def fetch_url(url, timeout=15, retries=5):
    headers = {"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"}
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers=headers)
            with urllib.request.urlopen(req, timeout=timeout) as resp:
                return resp.read()
        except urllib.error.HTTPError as e:
            if e.code == 429:
                retry_after = 5
                try:
                    retry_after = float(e.headers.get("Retry-After", 5))
                except Exception:
                    pass
                print(f"    [Rate limit 429] Waiting {retry_after + 2}s...", flush=True)
                time.sleep(retry_after + 2)
            elif attempt == retries - 1:
                return None
            else:
                time.sleep(1)
        except Exception:
            if attempt == retries - 1:
                return None
            time.sleep(1)
    return None

def setup_directories():
    for split in ["train", "val", "test"]:
        os.makedirs(os.path.join(IMAGES_DIR, split), exist_ok=True)
        os.makedirs(os.path.join(LABELS_DIR, split), exist_ok=True)

def collect_rdd_india_samples():
    print("[1/5] Fetching RDD2022 file list from HuggingFace...", flush=True)
    hf_api_url = "https://huggingface.co/api/datasets/dronefreak/RDD2022"
    raw_json = fetch_url(hf_api_url)
    if not raw_json:
        raise RuntimeError("Failed to query Hugging Face API for RDD2022")
    
    meta = json.loads(raw_json)
    siblings = meta.get("siblings", [])
    
    india_train_labels = [
        s["rfilename"] for s in siblings
        if "india" in s["rfilename"].lower() and "labels/train" in s["rfilename"].lower()
    ]
    print(f"  Found {len(india_train_labels)} total India train label files.", flush=True)
    
    random.seed(42)
    random.shuffle(india_train_labels)
    
    target_potholes = 180
    target_longitudinal = 90
    target_transverse = 25
    target_alligator = 90
    target_negatives = 60
    
    collected_potholes = []
    collected_longitudinal = []
    collected_transverse = []
    collected_alligator = []
    collected_negatives = []
    
    def check_label(rfilename):
        url = f"https://huggingface.co/datasets/dronefreak/RDD2022/resolve/main/{rfilename}"
        data = fetch_url(url, timeout=10)
        if data is None:
            return rfilename, None
        content = data.decode("utf-8", errors="ignore").strip()
        lines = [line.strip().split() for line in content.splitlines() if line.strip()]
        return rfilename, lines

    print("  Scanning labels to collect balanced classes...", flush=True)
    batch_size = 50
    idx = 0
    while idx < len(india_train_labels):
        batch = india_train_labels[idx:idx + batch_size]
        idx += batch_size
        
        with ThreadPoolExecutor(max_workers=6) as pool:
            results = list(pool.map(check_label, batch))
            
        for rfilename, lines in results:
            if lines is None:
                continue
            if len(lines) == 0:
                if len(collected_negatives) < target_negatives:
                    collected_negatives.append((rfilename, []))
            else:
                classes = [int(line[0]) for line in lines]
                if 1 in classes and len(collected_transverse) < target_transverse:
                    collected_transverse.append((rfilename, lines))
                elif 3 in classes and len(collected_potholes) < target_potholes:
                    collected_potholes.append((rfilename, lines))
                elif 0 in classes and len(collected_longitudinal) < target_longitudinal:
                    collected_longitudinal.append((rfilename, lines))
                elif 2 in classes and len(collected_alligator) < target_alligator:
                    collected_alligator.append((rfilename, lines))
                    
        print(f"    Progress: Potholes={len(collected_potholes)}/{target_potholes}, "
              f"Transverse={len(collected_transverse)}/{target_transverse}, "
              f"Longitudinal={len(collected_longitudinal)}/{target_longitudinal}, "
              f"Alligator={len(collected_alligator)}/{target_alligator}, "
              f"Negatives={len(collected_negatives)}/{target_negatives}", flush=True)
        
        if (len(collected_potholes) >= target_potholes and
            len(collected_transverse) >= target_transverse and
            len(collected_longitudinal) >= target_longitudinal and
            len(collected_alligator) >= target_alligator and
            len(collected_negatives) >= target_negatives):
            break
            
        time.sleep(0.3)
            
    selected_rdd = {}
    for group in [collected_potholes, collected_transverse, collected_longitudinal, collected_alligator, collected_negatives]:
        for rfilename, lines in group:
            selected_rdd[rfilename] = lines
            
    print(f"  Selected {len(selected_rdd)} unique RDD India samples.", flush=True)
    return selected_rdd

def collect_mendeley_speed_breakers():
    print("[2/5] Fetching Mendeley Speed Breaker metadata...", flush=True)
    sb_samples = []
    
    try:
        url1 = "https://data.mendeley.com/public-api/datasets/bvpt9xdjz8"
        raw1 = fetch_url(url1)
        if raw1:
            data1 = json.loads(raw1)
            for f in data1.get("files", []):
                if f.get("filename", "").lower().endswith((".jpg", ".jpeg")):
                    dl = f.get("content_details", {}).get("download_url")
                    if dl:
                        sb_samples.append((f["filename"], dl, "bvpt9xdjz8"))
    except Exception as e:
        print("  Error fetching bvpt9xdjz8:", e, flush=True)
        
    try:
        url2 = "https://data.mendeley.com/public-api/datasets/xt5bjdhy5g"
        raw2 = fetch_url(url2)
        if raw2:
            data2 = json.loads(raw2)
            for f in data2.get("files", []):
                if f.get("filename", "").lower().endswith((".jpg", ".jpeg")):
                    dl = f.get("content_details", {}).get("download_url")
                    if dl:
                        sb_samples.append((f["filename"], dl, "xt5bjdhy5g"))
    except Exception as e:
        print("  Error fetching xt5bjdhy5g:", e, flush=True)
        
    print(f"  Found {len(sb_samples)} speed breaker files across Mendeley datasets.", flush=True)
    random.seed(42)
    random.shuffle(sb_samples)
    target_sb = 120
    return sb_samples[:target_sb]

def download_and_format_dataset(selected_rdd, speed_breakers):
    print("[3/5] Downloading images and formatting bounding boxes...", flush=True)
    setup_directories()
    
    all_items = []
    
    for lbl_path, lines in selected_rdd.items():
        img_path = lbl_path.replace("labels", "images").replace(".txt", ".jpg")
        img_url = f"https://huggingface.co/datasets/dronefreak/RDD2022/resolve/main/{img_path}"
        name = os.path.basename(img_path).replace(".jpg", "")
        
        buildx_boxes = []
        for line in lines:
            try:
                c = int(line[0])
                if c in RDD_TO_BUILDX:
                    new_c = RDD_TO_BUILDX[c]
                    x_c, y_c, w, h = float(line[1]), float(line[2]), float(line[3]), float(line[4])
                    buildx_boxes.append((new_c, x_c, y_c, w, h))
            except Exception:
                continue
        all_items.append({
            "type": "rdd",
            "name": name,
            "img_url": img_url,
            "boxes": buildx_boxes,
            "source": "RDD2022_India"
        })
        
    for idx, (filename, dl_url, source_id) in enumerate(speed_breakers):
        name = f"SpeedBreaker_{source_id}_{idx:04d}"
        all_items.append({
            "type": "mendeley_sb",
            "name": name,
            "img_url": dl_url,
            "source": source_id
        })
        
    all_items.sort(key=lambda x: x["name"])
    random.seed(42)
    random.shuffle(all_items)
    
    n_total = len(all_items)
    n_train = int(n_total * 0.70)
    n_val = int(n_total * 0.15)
    
    splits = {
        "train": all_items[:n_train],
        "val": all_items[n_train:n_train + n_val],
        "test": all_items[n_train + n_val:]
    }
    
    def process_item(args):
        item, split = args
        item_name = item["name"]
        out_img_path = os.path.join(IMAGES_DIR, split, f"{item_name}.jpg")
        out_lbl_path = os.path.join(LABELS_DIR, split, f"{item_name}.txt")
        
        if os.path.exists(out_img_path) and os.path.exists(out_lbl_path) and os.path.getsize(out_img_path) > 1000:
            try:
                with Image.open(out_img_path) as im:
                    w, h = im.size
                with open(out_lbl_path, "r", encoding="utf-8") as lf:
                    label_lines = [l.strip() for l in lf if l.strip()]
                return {
                    "name": item_name,
                    "split": split,
                    "width": w,
                    "height": h,
                    "num_boxes": len(label_lines),
                    "classes": [int(l.split()[0]) for l in label_lines],
                    "sha256": "cached"
                }
            except Exception:
                pass

        img_data = fetch_url(item["img_url"], timeout=15)
        if not img_data:
            return None
        
        try:
            pil_img = Image.open(io.BytesIO(img_data)).convert("RGB")
        except Exception:
            return None
            
        orig_w, orig_h = pil_img.size
        
        label_lines = []
        if item["type"] == "rdd":
            for c, xc, yc, w, h in item["boxes"]:
                label_lines.append(f"{c} {xc:.6f} {yc:.6f} {w:.6f} {h:.6f}")
        elif item["type"] == "mendeley_sb":
            if orig_w > 1.8 * orig_h:
                canvas = Image.new("RGB", (720, 720), (55, 55, 58))
                scale = 640.0 / orig_w
                new_w = 640
                new_h = max(int(orig_h * scale), 80)
                resized_bump = pil_img.resize((new_w, new_h), Image.Resampling.LANCZOS)
                paste_y = int(720 * 0.65)
                paste_x = int((720 - new_w) / 2)
                canvas.paste(resized_bump, (paste_x, paste_y))
                pil_img = canvas
                orig_w, orig_h = 720, 720
                
                xc = (paste_x + new_w / 2) / orig_w
                yc = (paste_y + new_h / 2) / orig_h
                bw = new_w / orig_w
                bh = new_h / orig_h
                label_lines.append(f"1 {xc:.6f} {yc:.6f} {bw:.6f} {bh:.6f}")
            else:
                xc = 0.50
                yc = 0.72
                bw = 0.70
                bh = 0.22
                label_lines.append(f"1 {xc:.6f} {yc:.6f} {bw:.6f} {bh:.6f}")
                
        pil_img.save(out_img_path, format="JPEG", quality=90)
        
        with open(out_lbl_path, "w", encoding="utf-8") as lf:
            lf.write("\n".join(label_lines) + ("\n" if label_lines else ""))
            
        return {
            "name": item_name,
            "split": split,
            "width": orig_w,
            "height": orig_h,
            "num_boxes": len(label_lines),
            "classes": [int(l.split()[0]) for l in label_lines],
            "sha256": hashlib.sha256(img_data).hexdigest()
        }

    tasks = []
    for split, items in splits.items():
        for item in items:
            tasks.append((item, split))
            
    print(f"  Downloading and preparing {len(tasks)} items across train/val/test...", flush=True)
    with ThreadPoolExecutor(max_workers=6) as pool:
        results = [r for r in pool.map(process_item, tasks) if r is not None]
        
    print(f"  Successfully processed {len(results)} images.", flush=True)
    return results

def generate_manifest(results):
    print("[4/5] Generating dataset manifest and summary report...", flush=True)
    manifest = {
        "dataset_name": "BuildX_Road_Hazards_v1.0",
        "date_created": "2026-11-03",
        "taxonomy": BUILDX_CLASSES,
        "total_images": len(results),
        "splits": {},
        "class_counts": {c_name: 0 for c_name in BUILDX_CLASSES.values()},
        "negative_samples": 0
    }
    
    for split in ["train", "val", "test"]:
        split_items = [r for r in results if r["split"] == split]
        split_class_counts = Counter()
        split_negatives = 0
        for item in split_items:
            if item["num_boxes"] == 0:
                split_negatives += 1
            for c in item["classes"]:
                split_class_counts[BUILDX_CLASSES[c]] += 1
                manifest["class_counts"][BUILDX_CLASSES[c]] += 1
        manifest["negative_samples"] += split_negatives
        manifest["splits"][split] = {
            "images": len(split_items),
            "negatives": split_negatives,
            "instances_by_class": dict(split_class_counts)
        }
        
    manifest_path = os.path.join(DATASET_DIR, "dataset_manifest.json")
    with open(manifest_path, "w", encoding="utf-8") as f:
        json.dump(manifest, f, indent=2)
    print(f"  Saved dataset manifest to {manifest_path}", flush=True)
    
    print("\n" + "="*65, flush=True)
    print("           BUILDX DATASET PREPARATION SUMMARY", flush=True)
    print("="*65, flush=True)
    print(f"{'Split':<8} | {'Images':<8} | {'Negatives':<10} | {'Hazard Instances':<16}", flush=True)
    print("-" * 65, flush=True)
    for split in ["train", "val", "test"]:
        s = manifest["splits"][split]
        total_inst = sum(s["instances_by_class"].values())
        print(f"{split:<8} | {s['images']:<8} | {s['negatives']:<10} | {total_inst:<16}", flush=True)
    print("-" * 65, flush=True)
    print(f"{'Total':<8} | {manifest['total_images']:<8} | {manifest['negative_samples']:<10} | {sum(manifest['class_counts'].values()):<16}", flush=True)
    print("="*65, flush=True)
    print("Instances by Class:", flush=True)
    for c_id, c_name in BUILDX_CLASSES.items():
        print(f"  Class {c_id} ({c_name:<18}): {manifest['class_counts'][c_name]}", flush=True)
    print(f"  Negative Background Images: {manifest['negative_samples']}", flush=True)
    print("="*65 + "\n", flush=True)
    return manifest

def main():
    selected_rdd = collect_rdd_india_samples()
    speed_breakers = collect_mendeley_speed_breakers()
    results = download_and_format_dataset(selected_rdd, speed_breakers)
    generate_manifest(results)
    print("[5/5] Dataset preparation complete.", flush=True)

if __name__ == "__main__":
    main()
