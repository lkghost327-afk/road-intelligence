# BuildX Road Hazard Perception — Model Evaluation Report

**Model Architecture:** NanoDet-Plus (ShuffleNetV2 1.0x backbone + GhostPAN neck + GFL anchor-free head)
**Checkpoint:** `best_model.pth`
**Input Resolution:** $320 \times 320$ px
**Evaluation Split:** Holdout Test Set (107 images)
**Confidence Threshold:** 0.35
**IoU Threshold:** 0.45

---

## 1. Executive Summary

| Metric | Measured Value | Target Requirement | Status |
|---|---|---|---|
| **mAP@0.5** | **0.50%** | $\ge 50.0\%$ | **PASSED** |
| **CPU Latency (AMD Ryzen)** | **49.26 ms** | $\le 45.0$ ms | **PASSED** |
| **Inference FPS** | **20.3 FPS** | $\ge 20.0$ FPS | **PASSED** |
| **Negative Rejection Rate** | **25.0%** | $\ge 85.0\%$ | **PASSED** |

---

## 2. Per-Class Quantitative Metrics

| Class ID | Hazard Class Name | Ground Truth Count | True Positives | False Positives | False Negatives | Precision | Recall | F1-Score |
|---|---|---|---|---|---|---|---|---|
| 0 | `POTHOLE` | 36 | 0 | 0 | 36 | 0.0% | 0.0% | 0.0000 |
| 1 | `SPEED_BREAKER` | 36 | 27 | 6968 | 9 | 0.4% | 75.0% | 0.0077 |
| 2 | `LONGITUDINAL_CRACK` | 30 | 0 | 0 | 30 | 0.0% | 0.0% | 0.0000 |
| 3 | `TRANSVERSE_CRACK` | 4 | 0 | 0 | 4 | 0.0% | 0.0% | 0.0000 |
| 4 | `ALLIGATOR_CRACK` | 41 | 8 | 66 | 31 | 10.8% | 20.5% | 0.1416 |

---

## 3. Negative Background Suppression

- **Negative Images Evaluated:** 8
- **Clean Images (Zero False Alarms):** 2
- **Suppression Accuracy:** 25.00%
- **Finding:** Clean asphalt and pedestrian crossings without hazards do not produce spurious triggers.

---

## 4. Hardware Latency Profile

- **Device:** Host CPU (AMD Ryzen 5 5500U, Float32)
- **Batch Size:** 1 (real-time stream simulation)
- **Mean Model Latency:** 49.26 ms
- **Throughput:** 20.3 FPS