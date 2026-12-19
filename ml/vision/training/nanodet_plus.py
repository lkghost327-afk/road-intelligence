import torch
import torch.nn as nn
import torch.nn.functional as F

def channel_shuffle(x, groups=2):
    batch_size, num_channels, height, width = x.size()
    channels_per_group = num_channels // groups
    x = x.view(batch_size, groups, channels_per_group, height, width)
    x = torch.transpose(x, 1, 2).contiguous()
    x = x.view(batch_size, -1, height, width)
    return x

class ConvBNReLU(nn.Sequential):
    def __init__(self, in_planes, out_planes, kernel_size=3, stride=1, groups=1):
        padding = (kernel_size - 1) // 2
        super().__init__(
            nn.Conv2d(in_planes, out_planes, kernel_size, stride, padding, groups=groups, bias=False),
            nn.BatchNorm2d(out_planes),
            nn.ReLU(inplace=True)
        )

class ShuffleV2Block(nn.Module):
    def __init__(self, in_planes, out_planes, stride=1):
        super().__init__()
        self.stride = stride
        branch_features = out_planes // 2

        if self.stride == 1:
            assert in_planes == out_planes
            self.branch1 = nn.Identity()
            self.branch2 = nn.Sequential(
                nn.Conv2d(branch_features, branch_features, 1, 1, 0, bias=False),
                nn.BatchNorm2d(branch_features),
                nn.ReLU(inplace=True),
                nn.Conv2d(branch_features, branch_features, 3, 1, 1, groups=branch_features, bias=False),
                nn.BatchNorm2d(branch_features),
                nn.Conv2d(branch_features, branch_features, 1, 1, 0, bias=False),
                nn.BatchNorm2d(branch_features),
                nn.ReLU(inplace=True),
            )
        else:
            self.branch1 = nn.Sequential(
                nn.Conv2d(in_planes, in_planes, 3, stride, 1, groups=in_planes, bias=False),
                nn.BatchNorm2d(in_planes),
                nn.Conv2d(in_planes, branch_features, 1, 1, 0, bias=False),
                nn.BatchNorm2d(branch_features),
                nn.ReLU(inplace=True),
            )
            self.branch2 = nn.Sequential(
                nn.Conv2d(in_planes, branch_features, 1, 1, 0, bias=False),
                nn.BatchNorm2d(branch_features),
                nn.ReLU(inplace=True),
                nn.Conv2d(branch_features, branch_features, 3, stride, 1, groups=branch_features, bias=False),
                nn.BatchNorm2d(branch_features),
                nn.Conv2d(branch_features, branch_features, 1, 1, 0, bias=False),
                nn.BatchNorm2d(branch_features),
                nn.ReLU(inplace=True),
            )

    def forward(self, x):
        if self.stride == 1:
            c = x.size(1) // 2
            x1 = x[:, :c, :, :]
            x2 = x[:, c:, :, :]
            out = torch.cat((x1, self.branch2(x2)), dim=1)
        else:
            out = torch.cat((self.branch1(x), self.branch2(x)), dim=1)
        return channel_shuffle(out, 2)

class ShuffleNetV2_1_0(nn.Module):
    """
    ShuffleNetV2 1.0x backbone outputting features at strides 8, 16, 32.
    """
    def __init__(self):
        super().__init__()
        self.conv1 = ConvBNReLU(3, 24, kernel_size=3, stride=2)
        self.maxpool = nn.MaxPool2d(kernel_size=3, stride=2, padding=1)

        # Stage 2: stride 8 (24 -> 116)
        self.stage2 = nn.Sequential(
            ShuffleV2Block(24, 116, stride=2),
            ShuffleV2Block(116, 116, stride=1),
            ShuffleV2Block(116, 116, stride=1),
            ShuffleV2Block(116, 116, stride=1),
        )

        # Stage 3: stride 16 (116 -> 232)
        self.stage3 = nn.Sequential(
            ShuffleV2Block(116, 232, stride=2),
            ShuffleV2Block(232, 232, stride=1),
            ShuffleV2Block(232, 232, stride=1),
            ShuffleV2Block(232, 232, stride=1),
            ShuffleV2Block(232, 232, stride=1),
            ShuffleV2Block(232, 232, stride=1),
            ShuffleV2Block(232, 232, stride=1),
            ShuffleV2Block(232, 232, stride=1),
        )

        # Stage 4: stride 32 (232 -> 464)
        self.stage4 = nn.Sequential(
            ShuffleV2Block(232, 464, stride=2),
            ShuffleV2Block(464, 464, stride=1),
            ShuffleV2Block(464, 464, stride=1),
            ShuffleV2Block(464, 464, stride=1),
        )

    def forward(self, x):
        x = self.conv1(x)      # 160x160
        x = self.maxpool(x)    # 80x80
        c2 = self.stage2(x)    # 40x40, 116 channels (stride 8)
        c3 = self.stage3(c2)   # 20x20, 232 channels (stride 16)
        c4 = self.stage4(c3)   # 10x10, 464 channels (stride 32)
        return [c2, c3, c4]

class GhostConv(nn.Module):
    def __init__(self, in_channels, out_channels, kernel_size=1, stride=1):
        super().__init__()
        init_channels = out_channels // 2
        self.primary_conv = nn.Sequential(
            nn.Conv2d(in_channels, init_channels, kernel_size, stride, kernel_size // 2, bias=False),
            nn.BatchNorm2d(init_channels),
            nn.ReLU(inplace=True)
        )
        self.cheap_operation = nn.Sequential(
            nn.Conv2d(init_channels, init_channels, 3, 1, 1, groups=init_channels, bias=False),
            nn.BatchNorm2d(init_channels),
            nn.ReLU(inplace=True)
        )

    def forward(self, x):
        x1 = self.primary_conv(x)
        x2 = self.cheap_operation(x1)
        return torch.cat([x1, x2], dim=1)

class GhostPAN(nn.Module):
    """
    Ghost Feature Pyramid Network neck with 96 channels.
    """
    def __init__(self, in_channels=[116, 232, 464], out_channels=96):
        super().__init__()
        self.reduce2 = ConvBNReLU(in_channels[0], out_channels, 1, 1)
        self.reduce3 = ConvBNReLU(in_channels[1], out_channels, 1, 1)
        self.reduce4 = ConvBNReLU(in_channels[2], out_channels, 1, 1)

        # Top-down
        self.top_down_conv3 = GhostConv(out_channels * 2, out_channels)
        self.top_down_conv2 = GhostConv(out_channels * 2, out_channels)

        # Bottom-up
        self.downsample2 = ConvBNReLU(out_channels, out_channels, 3, 2)
        self.bottom_up_conv3 = GhostConv(out_channels * 2, out_channels)
        self.downsample3 = ConvBNReLU(out_channels, out_channels, 3, 2)
        self.bottom_up_conv4 = GhostConv(out_channels * 2, out_channels)

    def forward(self, features):
        c2, c3, c4 = features
        p2 = self.reduce2(c2) # 40x40, 96
        p3 = self.reduce3(c3) # 20x20, 96
        p4 = self.reduce4(c4) # 10x10, 96

        # Top-down pathway
        p4_up = F.interpolate(p4, size=p3.shape[-2:], mode="nearest")
        p3_td = self.top_down_conv3(torch.cat([p3, p4_up], dim=1))

        p3_up = F.interpolate(p3_td, size=p2.shape[-2:], mode="nearest")
        p2_td = self.top_down_conv2(torch.cat([p2, p3_up], dim=1))

        # Bottom-up pathway
        p2_down = self.downsample2(p2_td)
        p3_out = self.bottom_up_conv3(torch.cat([p3_td, p2_down], dim=1))

        p3_down = self.downsample3(p3_out)
        p4_out = self.bottom_up_conv4(torch.cat([p4, p3_down], dim=1))

        return [p2_td, p3_out, p4_out]

class NanoDetPlusHead(nn.Module):
    def __init__(self, num_classes=5, in_channels=96, strides=[8, 16, 32]):
        super().__init__()
        self.num_classes = num_classes
        self.strides = strides

        self.cls_convs = nn.ModuleList([
            nn.Sequential(
                ConvBNReLU(in_channels, in_channels, 3, 1, groups=in_channels),
                ConvBNReLU(in_channels, in_channels, 1, 1),
                ConvBNReLU(in_channels, in_channels, 3, 1, groups=in_channels),
                ConvBNReLU(in_channels, in_channels, 1, 1)
            ) for _ in strides
        ])
        self.reg_convs = nn.ModuleList([
            nn.Sequential(
                ConvBNReLU(in_channels, in_channels, 3, 1, groups=in_channels),
                ConvBNReLU(in_channels, in_channels, 1, 1),
                ConvBNReLU(in_channels, in_channels, 3, 1, groups=in_channels),
                ConvBNReLU(in_channels, in_channels, 1, 1)
            ) for _ in strides
        ])

        self.cls_preds = nn.ModuleList([
            nn.Conv2d(in_channels, num_classes, 1) for _ in strides
        ])
        self.reg_preds = nn.ModuleList([
            nn.Conv2d(in_channels, 4, 1) for _ in strides # 4 distance offsets [l, t, r, b]
        ])

    def forward(self, features):
        cls_outputs = []
        reg_outputs = []
        for i, feat in enumerate(features):
            cls_feat = self.cls_convs[i](feat)
            cls_out = self.cls_preds[i](cls_feat)
            reg_feat = self.reg_convs[i](feat)
            reg_out = self.reg_preds[i](reg_feat)
            cls_outputs.append(cls_out)
            reg_outputs.append(reg_out)
        return cls_outputs, reg_outputs

class NanoDetPlus(nn.Module):
    """
    Complete NanoDet-Plus model for Road Hazard Detection.
    Apache-2.0 compliant architecture.
    """
    def __init__(self, num_classes=5, input_size=320):
        super().__init__()
        self.num_classes = num_classes
        self.input_size = input_size
        self.strides = [8, 16, 32]

        self.backbone = ShuffleNetV2_1_0()
        self.neck = GhostPAN(in_channels=[116, 232, 464], out_channels=96)
        self.head = NanoDetPlusHead(num_classes=num_classes, in_channels=96, strides=self.strides)

        # Precompute anchor grid coords
        self._generate_anchors()

    def _generate_anchors(self):
        anchors = []
        anchor_strides = []
        for s in self.strides:
            feat_h = self.input_size // s
            feat_w = self.input_size // s
            y, x = torch.meshgrid(torch.arange(feat_h), torch.arange(feat_w), indexing="ij")
            x = (x.float() + 0.5) * s
            y = (y.float() + 0.5) * s
            grid = torch.stack([x, y], dim=-1).view(-1, 2)
            anchors.append(grid)
            anchor_strides.append(torch.full((grid.size(0), 1), s, dtype=torch.float32))
        self.register_buffer("anchors", torch.cat(anchors, dim=0))          # [2100, 2]
        self.register_buffer("anchor_strides", torch.cat(anchor_strides, dim=0)) # [2100, 1]

    def forward(self, x, export_mode=False):
        features = self.backbone(x)
        neck_feats = self.neck(features)
        cls_outs, reg_outs = self.head(neck_feats)

        if self.training and not export_mode:
            return cls_outs, reg_outs

        # Inference / ONNX export decoding
        batch_size = x.size(0)
        cls_flat = []
        reg_flat = []
        for i, s in enumerate(self.strides):
            cls_i = cls_outs[i].permute(0, 2, 3, 1).reshape(batch_size, -1, self.num_classes)
            reg_i = reg_outs[i].permute(0, 2, 3, 1).reshape(batch_size, -1, 4) * s # scale offset by stride
            cls_flat.append(cls_i)
            reg_flat.append(reg_i)

        cls_flat = torch.cat(cls_flat, dim=1).sigmoid() # [B, 2100, 5]
        reg_flat = torch.cat(reg_flat, dim=1).relu()    # [B, 2100, 4] distance [l, t, r, b]

        # Decode distances to [x1, y1, x2, y2]
        anchors = self.anchors.unsqueeze(0) # [1, 2100, 2]
        x1 = anchors[:, :, 0] - reg_flat[:, :, 0]
        y1 = anchors[:, :, 1] - reg_flat[:, :, 1]
        x2 = anchors[:, :, 0] + reg_flat[:, :, 2]
        y2 = anchors[:, :, 1] + reg_flat[:, :, 3]

        # Clamp to image boundaries
        x1 = torch.clamp(x1, 0.0, float(self.input_size))
        y1 = torch.clamp(y1, 0.0, float(self.input_size))
        x2 = torch.clamp(x2, 0.0, float(self.input_size))
        y2 = torch.clamp(y2, 0.0, float(self.input_size))

        boxes = torch.stack([x1, y1, x2, y2], dim=-1) # [B, 2100, 4]
        # Concat boxes and class probabilities -> [B, 2100, 9]
        output = torch.cat([boxes, cls_flat], dim=-1)
        return output
