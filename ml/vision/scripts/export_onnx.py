import os
import sys
import shutil
import hashlib
import json
import torch
import numpy as np
import onnx
import onnxruntime as ort

BASE_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
if BASE_DIR not in sys.path:
    sys.path.insert(0, BASE_DIR)

from ml.vision.training.nanodet_plus import NanoDetPlus

BUILDX_CLASSES = [
    "POTHOLE",
    "SPEED_BREAKER",
    "LONGITUDINAL_CRACK",
    "TRANSVERSE_CRACK",
    "ALLIGATOR_CRACK"
]

def export_and_verify(
    checkpoint_path,
    output_onnx_path,
    android_assets_dir,
    input_size=320,
    num_classes=5
):
    os.makedirs(os.path.dirname(output_onnx_path), exist_ok=True)
    os.makedirs(android_assets_dir, exist_ok=True)

    print(f"Loading checkpoint from: {checkpoint_path}", flush=True)
    device = torch.device("cpu")
    checkpoint = torch.load(checkpoint_path, map_location=device, weights_only=False)

    model = NanoDetPlus(num_classes=num_classes, input_size=input_size)
    model.load_state_dict(checkpoint["model_state_dict"])
    model.eval()

    dummy_input = torch.randn(1, 3, input_size, input_size, dtype=torch.float32)

    # PyTorch reference output
    with torch.no_grad():
        pt_output = model(dummy_input).numpy()

    print(f"Exporting PyTorch model to ONNX: {output_onnx_path}...", flush=True)
    torch.onnx.export(
        model,
        dummy_input,
        output_onnx_path,
        export_params=True,
        opset_version=14,
        dynamo=False,
        do_constant_folding=True,
        input_names=["input"],
        output_names=["output"],
        dynamic_axes={
            "input": {0: "batch_size"},
            "output": {0: "batch_size"}
        }
    )
    print("Export successful.", flush=True)

    # Verify ONNX model with protobuf checker
    onnx_model = onnx.load(output_onnx_path)
    onnx.checker.check_model(onnx_model)
    print("ONNX checker passed.", flush=True)

    # Verify with ONNX Runtime
    session = ort.InferenceSession(output_onnx_path, providers=["CPUExecutionProvider"])
    ort_inputs = {session.get_inputs()[0].name: dummy_input.numpy()}
    ort_output = session.run(None, ort_inputs)[0]

    # Verify numeric parity
    max_diff = np.max(np.abs(pt_output - ort_output))
    mean_diff = np.mean(np.abs(pt_output - ort_output))
    print(f"Numeric parity check: Max abs diff = {max_diff:.6e}, Mean abs diff = {mean_diff:.6e}", flush=True)
    assert max_diff < 1e-3, f"Parity check failed: max diff {max_diff} exceeds tolerance 1e-3"
    print("ONNX Runtime parity verified successfully!", flush=True)

    # Calculate SHA256 and size
    with open(output_onnx_path, "rb") as f:
        file_bytes = f.read()
        sha256_hash = hashlib.sha256(file_bytes).hexdigest()
        file_size_mb = len(file_bytes) / (1024 * 1024)

    print(f"ONNX Model Size: {file_size_mb:.2f} MB")
    print(f"SHA-256 Checksum: {sha256_hash}")

    # Copy to Android assets
    dest_onnx = os.path.join(android_assets_dir, "nanodet_plus_m320_road_hazards.onnx")
    shutil.copy2(output_onnx_path, dest_onnx)
    print(f"Copied ONNX model to Android assets: {dest_onnx}")

    # Write labels file
    labels_file = os.path.join(android_assets_dir, "hazard_labels.txt")
    with open(labels_file, "w", encoding="utf-8") as f:
        f.write("\n".join(BUILDX_CLASSES) + "\n")
    print(f"Wrote labels to: {labels_file}")

    # Write metadata
    metadata = {
        "model_name": "nanodet_plus_m320_road_hazards",
        "architecture": "NanoDet-Plus (ShuffleNetV2 1.0x + GhostPAN + GFL Head)",
        "license": "Apache-2.0",
        "input_tensor": "input",
        "input_shape": [1, 3, input_size, input_size],
        "input_mean": [0.485, 0.456, 0.406],
        "input_std": [0.229, 0.224, 0.225],
        "output_tensor": "output",
        "output_shape": [1, 2100, 9],
        "num_classes": num_classes,
        "classes": BUILDX_CLASSES,
        "sha256": sha256_hash,
        "size_bytes": len(file_bytes),
        "exported_at": "2026-11-03",
        "conf_threshold": 0.35,
        "iou_threshold": 0.45
    }
    meta_path = os.path.join(android_assets_dir, "model_metadata.json")
    with open(meta_path, "w", encoding="utf-8") as f:
        json.dump(metadata, f, indent=2)
    print(f"Wrote model metadata to: {meta_path}")

    # Also save metadata to exports directory
    with open(os.path.join(os.path.dirname(output_onnx_path), "model_metadata.json"), "w", encoding="utf-8") as f:
        json.dump(metadata, f, indent=2)

    return metadata

if __name__ == "__main__":
    CHECKPOINT = os.path.join(BASE_DIR, "ml", "vision", "training", "checkpoints", "best_model.pth")
    ONNX_OUT = os.path.join(BASE_DIR, "ml", "vision", "exports", "nanodet_plus_m320_road_hazards.onnx")
    ASSETS = os.path.join(BASE_DIR, "android", "app", "src", "main", "assets", "models")
    export_and_verify(CHECKPOINT, ONNX_OUT, ASSETS)
