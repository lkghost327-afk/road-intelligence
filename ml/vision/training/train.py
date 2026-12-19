import os
import sys
import time
import json
import torch
from torch.utils.data import DataLoader

# Add root directory to sys.path
BASE_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
if BASE_DIR not in sys.path:
    sys.path.insert(0, BASE_DIR)

from ml.vision.training.nanodet_plus import NanoDetPlus
from ml.vision.training.dataset import RoadHazardDataset, collate_fn
from ml.vision.training.loss import NanoDetLoss

def train(
    data_dir,
    output_dir,
    num_classes=5,
    input_size=320,
    epochs=15,
    batch_size=16,
    lr=5e-4,
    weight_decay=5e-4,
    resume_checkpoint=None
):
    os.makedirs(output_dir, exist_ok=True)
    if hasattr(os, "cpu_count") and os.cpu_count():
        threads = min(12, os.cpu_count())
        torch.set_num_threads(threads)
        print(f"Configured PyTorch CPU threads: {threads}", flush=True)

    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    print(f"=== Starting BuildX NanoDet-Plus Training on {device} ===", flush=True)

    # 1. Dataset & Loaders
    train_dataset = RoadHazardDataset(data_dir, split="train", input_size=input_size, augment=True)
    val_dataset = RoadHazardDataset(data_dir, split="val", input_size=input_size, augment=False)

    print(f"Dataset summary: Train={len(train_dataset)} images, Val={len(val_dataset)} images", flush=True)

    train_loader = DataLoader(
        train_dataset,
        batch_size=batch_size,
        shuffle=True,
        num_workers=0, # Windows safe
        collate_fn=collate_fn,
        drop_last=True
    )
    val_loader = DataLoader(
        val_dataset,
        batch_size=batch_size,
        shuffle=False,
        num_workers=0,
        collate_fn=collate_fn
    )

    # 2. Model & Loss
    model = NanoDetPlus(num_classes=num_classes, input_size=input_size).to(device)
    criterion = NanoDetLoss(num_classes=num_classes, input_size=input_size, strides=model.strides).to(device)

    start_epoch = 1
    best_val_loss = float("inf")

    # Resume from checkpoint if requested
    if resume_checkpoint and os.path.exists(resume_checkpoint):
        print(f"Resuming weights from checkpoint: {resume_checkpoint}", flush=True)
        ckpt = torch.load(resume_checkpoint, map_location=device, weights_only=False)
        model.load_state_dict(ckpt["model_state_dict"])
        if "val_loss" in ckpt:
            best_val_loss = ckpt["val_loss"]
        if "epoch" in ckpt:
            start_epoch = ckpt["epoch"] + 1
        print(f"  Resumed from epoch {start_epoch - 1} with previous best val loss {best_val_loss:.4f}", flush=True)

    # 3. Optimizer & Scheduler
    optimizer = torch.optim.AdamW(model.parameters(), lr=lr, weight_decay=weight_decay)
    scheduler = torch.optim.lr_scheduler.CosineAnnealingLR(optimizer, T_max=epochs, eta_min=1e-5)

    history = []
    start_train_time = time.time()

    total_epochs = start_epoch + epochs - 1
    for epoch in range(start_epoch, total_epochs + 1):
        epoch_start = time.time()
        model.train()
        train_loss = 0.0
        train_cls_loss = 0.0
        train_reg_loss = 0.0
        num_batches = 0

        for images, targets, _ in train_loader:
            images = images.to(device)
            targets = [t.to(device) for t in targets]

            optimizer.zero_grad()
            cls_preds, reg_preds = model(images)

            loss, loss_cls, loss_reg = criterion(
                cls_preds, reg_preds, targets, model.anchors, model.anchor_strides
            )

            loss.backward()
            torch.nn.utils.clip_grad_norm_(model.parameters(), max_norm=10.0)
            optimizer.step()

            train_loss += loss.item()
            train_cls_loss += loss_cls.item()
            train_reg_loss += loss_reg.item()
            num_batches += 1

        scheduler.step()
        avg_train_loss = train_loss / max(num_batches, 1)
        avg_cls_loss = train_cls_loss / max(num_batches, 1)
        avg_reg_loss = train_reg_loss / max(num_batches, 1)

        # Validation
        model.eval()
        val_loss = 0.0
        val_cls_loss = 0.0
        val_reg_loss = 0.0
        val_batches = 0

        with torch.no_grad():
            for images, targets, _ in val_loader:
                images = images.to(device)
                targets = [t.to(device) for t in targets]

                features = model.backbone(images)
                neck_feats = model.neck(features)
                cls_preds, reg_preds = model.head(neck_feats)

                loss, loss_cls, loss_reg = criterion(
                    cls_preds, reg_preds, targets, model.anchors, model.anchor_strides
                )
                val_loss += loss.item()
                val_cls_loss += loss_cls.item()
                val_reg_loss += loss_reg.item()
                val_batches += 1

        avg_val_loss = val_loss / max(val_batches, 1)
        epoch_time = time.time() - epoch_start
        current_lr = scheduler.get_last_lr()[0]

        print(
            f"Epoch [{epoch:02d}/{total_epochs:02d}] ({epoch_time:.1f}s) - "
            f"LR: {current_lr:.6f} | "
            f"Train Loss: {avg_train_loss:.4f} (Cls: {avg_cls_loss:.4f}, Reg: {avg_reg_loss:.4f}) | "
            f"Val Loss: {avg_val_loss:.4f} (Cls: {val_cls_loss / max(val_batches, 1):.4f}, Reg: {val_reg_loss / max(val_batches, 1):.4f})",
            flush=True
        )

        epoch_record = {
            "epoch": epoch,
            "lr": current_lr,
            "train_loss": avg_train_loss,
            "train_cls_loss": avg_cls_loss,
            "train_reg_loss": avg_reg_loss,
            "val_loss": avg_val_loss,
            "val_cls_loss": val_cls_loss / max(val_batches, 1),
            "val_reg_loss": val_reg_loss / max(val_batches, 1),
            "epoch_time_seconds": epoch_time
        }
        history.append(epoch_record)

        # Save latest checkpoint
        latest_path = os.path.join(output_dir, "latest_model.pth")
        torch.save({
            "epoch": epoch,
            "model_state_dict": model.state_dict(),
            "optimizer_state_dict": optimizer.state_dict(),
            "val_loss": avg_val_loss,
            "num_classes": num_classes,
            "input_size": input_size
        }, latest_path)

        # Save best checkpoint
        if avg_val_loss < best_val_loss:
            best_val_loss = avg_val_loss
            best_path = os.path.join(output_dir, "best_model.pth")
            torch.save({
                "epoch": epoch,
                "model_state_dict": model.state_dict(),
                "val_loss": best_val_loss,
                "num_classes": num_classes,
                "input_size": input_size
            }, best_path)
            print(f"  --> Saved new best model checkpoint (Val Loss: {best_val_loss:.4f})", flush=True)

    total_training_time = time.time() - start_train_time
    print(f"\nTraining completed in {total_training_time / 60:.2f} minutes. Best Val Loss: {best_val_loss:.4f}", flush=True)

    # Save history
    history_path = os.path.join(output_dir, "training_history.json")
    with open(history_path, "w", encoding="utf-8") as f:
        json.dump({
            "total_training_time_seconds": total_training_time,
            "epochs": epochs,
            "best_val_loss": best_val_loss,
            "history": history
        }, f, indent=2)
    print(f"Saved training history to {history_path}", flush=True)
    return best_path

if __name__ == "__main__":
    DATA_DIR = os.path.join(BASE_DIR, "ml", "vision", "datasets")
    CHECKPOINT_DIR = os.path.join(BASE_DIR, "ml", "vision", "training", "checkpoints")
    best_ckpt = os.path.join(CHECKPOINT_DIR, "best_model.pth")
    resume_path = best_ckpt if os.path.exists(best_ckpt) else None
    train(
        DATA_DIR,
        CHECKPOINT_DIR,
        epochs=10,
        lr=3e-4 if resume_path else 1e-3,
        resume_checkpoint=resume_path
    )
