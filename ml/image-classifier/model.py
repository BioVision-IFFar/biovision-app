"""Exact PyTorch architecture used by the BioVision image service."""

from __future__ import annotations

import json
from pathlib import Path

import timm
import torch
from torch import nn

BACKBONE = "tf_efficientnetv2_m.in21k_ft_in1k"
IMAGE_SIZE = 384
MEAN = (0.485, 0.456, 0.406)
STD = (0.229, 0.224, 0.225)


class BioVisionSpeciesModel(nn.Module):
    def __init__(self, total_classes: int) -> None:
        super().__init__()
        self.backbone = timm.create_model(
            BACKBONE,
            pretrained=False,
            num_classes=0,
            global_pool="avg",
        )
        self.head = nn.Sequential(
            nn.Linear(self.backbone.num_features, 1024),
            nn.BatchNorm1d(1024),
            nn.ReLU(inplace=True),
            nn.Dropout(0.4),
            nn.Linear(1024, 512),
            nn.ReLU(inplace=True),
            nn.Dropout(0.3),
            nn.Linear(512, total_classes),
        )

    def forward(self, image: torch.Tensor) -> torch.Tensor:
        return self.head(self.backbone(image))


def load_class_names(path: Path) -> list[str]:
    data = json.loads(path.read_text(encoding="utf-8"))
    return [data[str(index)] for index in range(len(data))]


def load_model(checkpoint_path: Path, class_names: list[str]) -> BioVisionSpeciesModel:
    checkpoint = torch.load(checkpoint_path, map_location="cpu", weights_only=False)
    state = checkpoint.get("state_dict", checkpoint) if isinstance(checkpoint, dict) else checkpoint
    if not isinstance(state, dict):
        raise RuntimeError("Checkpoint PyTorch invalido.")

    normalized_state = {
        key.replace("model.", "", 1): value
        for key, value in state.items()
        if key.startswith("model.")
    } or state

    model = BioVisionSpeciesModel(len(class_names))
    missing, unexpected = model.load_state_dict(normalized_state, strict=False)
    if missing or unexpected:
        raise RuntimeError(
            "Checkpoint nao combina exatamente com a arquitetura. "
            f"Camadas ausentes: {missing[:5]}; camadas extras: {unexpected[:5]}"
        )
    model.eval()
    return model
