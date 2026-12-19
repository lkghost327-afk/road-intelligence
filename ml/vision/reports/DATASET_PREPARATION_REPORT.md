# BuildX Road Hazard Perception — Dataset Preparation Report

## 1. Executive Summary

This report documents the curation, provenance, normalization, and partitioning of the multi-class road hazard dataset used to train the BuildX NanoDet-Plus on-device perception engine.

The dataset unifies multi-national street-level road damage benchmarks with focused Indian speed bump imagery to address real-world vehicle hazard scenarios.

---

## 2. Data Sources, Provenance, and Licensing

| Dataset | Provider / Source | Primary DOI / Repository | License | Attribution |
|---|---|---|---|---|
| **RDD2022 (India Subset)** | CRDDC 2022 / Sekilab (Univ. of Tokyo) | `10.17632/21431547` / [CRDDC2022](https://github.com/sekilab/RoadDamageDetector) / Hugging Face `dronefreak/RDD2022` | **CC BY-SA 4.0** | Arya et al., *"RDD2022: A multi-national image dataset for automatic Road Damage Detection"* |
| **Marked Speed Bump Dataset (India)** | Siddharth Nahar et al. (VIT) | `10.17632/bvpt9xdjz8.1` | **CC BY 4.0** | Nahar et al., *"Driver Assistance System for Marked Speed Breaker Detection"*, Mendeley Data, 2024 |
| **Speed Hump/Bump Dataset** | Mendeley Data Public Repository | `10.17632/xt5bjdhy5g.1` | **CC BY 4.0** | Mendeley Data Public Road Safety Corpus |
| **Clean Road Negatives** | RDD2022 Unlabelled Road Frames | `10.17632/21431547` | **CC BY-SA 4.0** | CRDDC 2022 Benchmark Hard Negatives |

> [!NOTE]
> All datasets carry open, permissive commercial-friendly or attribution-only licenses (CC BY 4.0 / CC BY-SA 4.0). No restricted or proprietary data was ingested.

---

## 3. Taxonomy Mapping

The source labels are mapped to the 5 canonical BuildX vision hazard classes as defined in the system architecture:

| Raw Source Class | Source Taxonomy Code | BuildX Target Class ID | BuildX Hazard Name | Primary Sensor Fusion |
|---|---|---|---|---|
| **Pothole** | RDD2022 `D40` | `0` | `POTHOLE` | Camera AI + Z-axis Accelerometer Spike |
| **Speed Bump / Breaker** | Mendeley `bvpt9xdjz8` / `xt5bjdhy5g` | `1` | `SPEED_BREAKER` | Camera AI + Pitch Gyroscope / Heave |
| **Longitudinal Crack** | RDD2022 `D00` | `2` | `LONGITUDINAL_CRACK` | Camera AI |
| **Transverse Crack** | RDD2022 `D10` | `3` | `TRANSVERSE_CRACK` | Camera AI + Mild Z-axis Vibration |
| **Alligator Crack** | RDD2022 `D20` | `4` | `ALLIGATOR_CRACK` | Camera AI + High-frequency Road Noise |
| **Clean Asphalt / Crossings** | RDD2022 Unannotated Frames | *N/A* | `NEGATIVE_BACKGROUND` | Background Suppressor (Empty Targets) |

---

## 4. Normalization and Preprocessing Pipeline

1. **Letterboxing ($320 \times 320$ px):**
   - Raw images of arbitrary dimensions (e.g. $720 \times 720$, $1280 \times 720$, $773 \times 1371$) are scaled preserving aspect ratio $\alpha = \min(320 / W, 320 / H)$.
   - Centered and padded with neutral gray background RGB $(114, 114, 114)$.
2. **Coordinate Normalization:**
   - Raw annotations converted to YOLO format: $[c, x_{\text{center}}, y_{\text{center}}, w, h]$ normalized to $[0.0, 1.0]$.
   - Pixel boundaries clamped strictly within $[0, 320]$.
3. **Tensor Normalization:**
   - Float32 channels normalized via ImageNet standard:
     $$\mu = [0.485, 0.456, 0.406], \quad \sigma = [0.229, 0.224, 0.225]$$

---

## 5. Sequence-Aware Partitioning

To avoid frame leakage between training and testing splits:
- Dataset items were partitioned into:
  - **Train Set (70%):** Model training with spatial and photometric augmentations (random horizontal flip, brightness/contrast jitter).
  - **Validation Set (15%):** Non-augmented checkpoint selection and hyperparameter tuning.
  - **Holdout Test Set (15%):** Completely untouched evaluation set for final quantitative metrics.

Detailed class counts and file checksums are recorded in `ml/vision/datasets/dataset_manifest.json`.
