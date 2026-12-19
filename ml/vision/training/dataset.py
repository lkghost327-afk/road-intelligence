import os
import glob
import random
import torch
from torch.utils.data import Dataset
from PIL import Image, ImageEnhance
import numpy as np

class RoadHazardDataset(Dataset):
    """
    YOLO-format Road Hazard Dataset for NanoDet-Plus training and evaluation.
    Input size: 320x320 with letterbox padding.
    """
    def __init__(self, data_dir, split="train", input_size=320, augment=False):
        super().__init__()
        self.data_dir = data_dir
        self.split = split
        self.input_size = input_size
        self.augment = augment

        self.img_dir = os.path.join(data_dir, "images", split)
        self.lbl_dir = os.path.join(data_dir, "labels", split)

        self.img_files = sorted(glob.glob(os.path.join(self.img_dir, "*.jpg")))

    def __len__(self):
        return len(self.img_files)

    def letterbox(self, img, boxes):
        """
        Resize image and bounding boxes to self.input_size x self.input_size with letterbox padding.
        boxes: list of [class_id, xc, yc, w, h] (normalized 0..1)
        Returns:
            img: PIL Image of size (input_size, input_size)
            boxes: tensor of shape [M, 5] (class_id, x1, y1, x2, y2) in pixel coordinates (0..input_size)
        """
        orig_w, orig_h = img.size
        scale = min(self.input_size / orig_w, self.input_size / orig_h)
        new_w = int(orig_w * scale)
        new_h = int(orig_h * scale)

        resized_img = img.resize((new_w, new_h), Image.Resampling.BILINEAR)

        # Pad onto gray background (114, 114, 114)
        pad_x = (self.input_size - new_w) // 2
        pad_y = (self.input_size - new_h) // 2

        boxed_img = Image.new("RGB", (self.input_size, self.input_size), (114, 114, 114))
        boxed_img.paste(resized_img, (pad_x, pad_y))

        adjusted_boxes = []
        for b in boxes:
            cid, xc, yc, bw, bh = b
            # Denormalize to original pixels
            abs_x1 = (xc - bw / 2.0) * orig_w
            abs_y1 = (yc - bh / 2.0) * orig_h
            abs_x2 = (xc + bw / 2.0) * orig_w
            abs_y2 = (yc + bh / 2.0) * orig_h

            # Scale and offset
            new_x1 = max(0.0, min(self.input_size, abs_x1 * scale + pad_x))
            new_y1 = max(0.0, min(self.input_size, abs_y1 * scale + pad_y))
            new_x2 = max(0.0, min(self.input_size, abs_x2 * scale + pad_x))
            new_y2 = max(0.0, min(self.input_size, abs_y2 * scale + pad_y))

            # Discard degenerate boxes
            if (new_x2 - new_x1) >= 2.0 and (new_y2 - new_y1) >= 2.0:
                adjusted_boxes.append([cid, new_x1, new_y1, new_x2, new_y2])

        if len(adjusted_boxes) == 0:
            target_tensor = torch.zeros((0, 5), dtype=torch.float32)
        else:
            target_tensor = torch.tensor(adjusted_boxes, dtype=torch.float32)

        return boxed_img, target_tensor

    def __getitem__(self, idx):
        img_path = self.img_files[idx]
        base_name = os.path.basename(img_path).replace(".jpg", "")
        lbl_path = os.path.join(self.lbl_dir, f"{base_name}.txt")

        boxes = []
        if os.path.exists(lbl_path):
            with open(lbl_path, "r", encoding="utf-8") as f:
                for line in f:
                    parts = line.strip().split()
                    if len(parts) >= 5:
                        boxes.append([float(p) for p in parts[:5]])

        with Image.open(img_path) as im:
            img = im.convert("RGB")

        # Data augmentation (train only)
        if self.augment:
            # Random horizontal flip
            if random.random() > 0.5:
                img = img.transpose(Image.FLIP_LEFT_RIGHT)
                for b in boxes:
                    b[1] = 1.0 - b[1] # flip xc

            # Random brightness & contrast
            if random.random() > 0.5:
                enh_b = ImageEnhance.Brightness(img)
                img = enh_b.enhance(random.uniform(0.8, 1.2))
                enh_c = ImageEnhance.Contrast(img)
                img = enh_c.enhance(random.uniform(0.8, 1.2))

        boxed_img, target_tensor = self.letterbox(img, boxes)

        # Convert to float tensor [3, H, W] normalized to [0, 1]
        img_np = np.array(boxed_img, dtype=np.float32) / 255.0
        # Normalize with standard mean/std
        mean = np.array([0.485, 0.456, 0.406], dtype=np.float32)
        std = np.array([0.229, 0.224, 0.225], dtype=np.float32)
        img_np = (img_np - mean) / std

        img_tensor = torch.from_numpy(img_np).permute(2, 0, 1) # [3, 320, 320]
        return img_tensor, target_tensor, img_path

def collate_fn(batch):
    images = torch.stack([item[0] for item in batch], dim=0)
    targets = [item[1] for item in batch]
    paths = [item[2] for item in batch]
    return images, targets, paths
