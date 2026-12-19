import torch
import torch.nn as nn
import torch.nn.functional as F

def bbox_iou(box1, box2, eps=1e-7):
    """
    box1: [N, 4] (x1, y1, x2, y2)
    box2: [N, 4] (x1, y1, x2, y2)
    returns: iou [N], giou [N]
    """
    b1_x1, b1_y1, b1_x2, b1_y2 = box1[:, 0], box1[:, 1], box1[:, 2], box1[:, 3]
    b2_x1, b2_y1, b2_x2, b2_y2 = box2[:, 0], box2[:, 1], box2[:, 2], box2[:, 3]

    inter_x1 = torch.max(b1_x1, b2_x1)
    inter_y1 = torch.max(b1_y1, b2_y1)
    inter_x2 = torch.min(b1_x2, b2_x2)
    inter_y2 = torch.min(b1_y2, b2_y2)

    inter_w = (inter_x2 - inter_x1).clamp(0)
    inter_h = (inter_y2 - inter_y1).clamp(0)
    inter_area = inter_w * inter_h

    b1_area = (b1_x2 - b1_x1).clamp(0) * (b1_y2 - b1_y1).clamp(0)
    b2_area = (b2_x2 - b2_x1).clamp(0) * (b2_y2 - b2_y1).clamp(0)
    union_area = b1_area + b2_area - inter_area + eps

    iou = inter_area / union_area

    # Enclosing box for GIoU
    c_x1 = torch.min(b1_x1, b2_x1)
    c_y1 = torch.min(b1_y1, b2_y1)
    c_x2 = torch.max(b1_x2, b2_x2)
    c_y2 = torch.max(b1_y2, b2_y2)
    c_area = (c_x2 - c_x1).clamp(0) * (c_y2 - c_y1).clamp(0) + eps

    giou = iou - (c_area - union_area) / c_area
    return iou, giou

class NanoDetLoss(nn.Module):
    def __init__(self, num_classes=5, input_size=320, strides=[8, 16, 32]):
        super().__init__()
        self.num_classes = num_classes
        self.input_size = input_size
        self.strides = strides

    def focal_loss(self, preds, targets, alpha=0.25, gamma=2.0):
        """
        preds: [N, num_classes] (logits)
        targets: [N, num_classes] (binary or soft IoU targets 0..1)
        """
        p = torch.sigmoid(preds)
        ce_loss = F.binary_cross_entropy_with_logits(preds, targets, reduction="none")
        p_t = p * targets + (1 - p) * (1 - targets)
        alpha_t = alpha * targets + (1 - alpha) * (1 - targets)
        loss = alpha_t * ((1 - p_t) ** gamma) * ce_loss
        return loss.sum()

    def forward(self, cls_preds, reg_preds, targets, anchors, anchor_strides):
        """
        cls_preds: list of [B, num_classes, H_i, W_i]
        reg_preds: list of [B, 4, H_i, W_i]
        targets: list of B tensors, each [M, 5] (class_id, x1, y1, x2, y2) in pixel coords
        anchors: [2100, 2] (grid centers in pixel coords)
        anchor_strides: [2100, 1]
        """
        batch_size = len(targets)
        device = cls_preds[0].device

        # Flatten predictions across all scales
        all_cls = []
        all_reg = []
        for i, s in enumerate(self.strides):
            c = cls_preds[i].permute(0, 2, 3, 1).reshape(batch_size, -1, self.num_classes)
            r = reg_preds[i].permute(0, 2, 3, 1).reshape(batch_size, -1, 4) * s
            all_cls.append(c)
            all_reg.append(r)
        all_cls = torch.cat(all_cls, dim=1) # [B, 2100, 5]
        all_reg = torch.cat(all_reg, dim=1).relu() # [B, 2100, 4]

        num_anchors = anchors.size(0)
        total_cls_loss = torch.tensor(0.0, device=device)
        total_reg_loss = torch.tensor(0.0, device=device)
        total_positives = 0

        # Decode predicted boxes: [B, 2100, 4]
        anc_x = anchors[:, 0].unsqueeze(0) # [1, 2100]
        anc_y = anchors[:, 1].unsqueeze(0) # [1, 2100]

        pred_x1 = anc_x - all_reg[:, :, 0]
        pred_y1 = anc_y - all_reg[:, :, 1]
        pred_x2 = anc_x + all_reg[:, :, 2]
        pred_y2 = anc_y + all_reg[:, :, 3]
        pred_boxes = torch.stack([pred_x1, pred_y1, pred_x2, pred_y2], dim=-1)

        for b in range(batch_size):
            gt = targets[b] # [M, 5] (class, x1, y1, x2, y2)
            cls_targets = torch.zeros((num_anchors, self.num_classes), device=device)

            if len(gt) == 0:
                # Negative background sample: all anchors target 0
                cls_loss_b = self.focal_loss(all_cls[b], cls_targets)
                total_cls_loss = total_cls_loss + cls_loss_b
                continue

            gt_classes = gt[:, 0].long()
            gt_boxes = gt[:, 1:5] # [M, 4]

            # Center sampling: find anchors inside gt boxes
            # anchors: [2100, 2]
            # gt_boxes: [M, 4]
            ax = anchors[:, 0].unsqueeze(1) # [2100, 1]
            ay = anchors[:, 1].unsqueeze(1) # [2100, 1]

            in_x = (ax >= gt_boxes[:, 0].unsqueeze(0)) & (ax <= gt_boxes[:, 2].unsqueeze(0))
            in_y = (ay >= gt_boxes[:, 1].unsqueeze(0)) & (ay <= gt_boxes[:, 3].unsqueeze(0))
            inside_gt = in_x & in_y # [2100, M]

            pos_anchor_idx, pos_gt_idx = torch.where(inside_gt)

            if len(pos_anchor_idx) == 0:
                # If no anchor falls strictly inside (very small box), take nearest anchor center
                dists = ((ax - (gt_boxes[:, 0] + gt_boxes[:, 2]) / 2) ** 2 +
                         (ay - (gt_boxes[:, 1] + gt_boxes[:, 3]) / 2) ** 2) # [2100, M]
                pos_anchor_idx = torch.argmin(dists, dim=0) # [M]
                pos_gt_idx = torch.arange(len(gt), device=device)

            # Assign targets
            matched_gt_boxes = gt_boxes[pos_gt_idx]
            matched_gt_classes = gt_classes[pos_gt_idx]
            matched_pred_boxes = pred_boxes[b, pos_anchor_idx]

            iou, giou = bbox_iou(matched_pred_boxes, matched_gt_boxes)
            reg_loss_b = (1.0 - giou).clamp(min=0.0).sum()

            for a_idx, c_id in zip(pos_anchor_idx, matched_gt_classes):
                cls_targets[a_idx, c_id] = 1.0

            cls_loss_b = self.focal_loss(all_cls[b], cls_targets)

            total_cls_loss = total_cls_loss + cls_loss_b
            total_reg_loss = total_reg_loss + reg_loss_b
            total_positives += len(pos_anchor_idx)

        num_pos = max(total_positives, 1)
        # Normalize
        loss_cls = total_cls_loss / (num_pos * self.num_classes)
        loss_reg = total_reg_loss / num_pos
        total_loss = 2.0 * loss_cls + 1.5 * loss_reg

        return total_loss, loss_cls, loss_reg
