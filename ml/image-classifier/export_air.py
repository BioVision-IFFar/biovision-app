"""Reproduce the bundled AIR detector; upstream weights keep their AGPL license."""
import hashlib
import json
from pathlib import Path
import shutil

import ultralytics
from ultralytics import YOLO

root = Path(__file__).resolve().parents[2]
destination = root / "mobile/android/app/src/main/assets/models/air"
destination.mkdir(parents=True, exist_ok=True)
build_directory = root / "ml/image-classifier/artifacts/air"
build_directory.mkdir(parents=True, exist_ok=True)
model = YOLO(str(build_directory / "yolo11n.pt"))
exported = Path(model.export(format="onnx", imgsz=640, batch=1, dynamic=False,
                             simplify=False, opset=17, nms=False, device="cpu"))
target = destination / "yolo11n.onnx"
shutil.copyfile(exported, target)
(destination / "provenance.json").write_text(json.dumps({
    "model": "Ultralytics YOLO11n", "dataset": "COCO (80 classes)",
    "source": "https://github.com/ultralytics/assets/releases",
    "documentation": "https://docs.ultralytics.com/models/yolo11/",
    "license": "AGPL-3.0; not relicensed under BioVision's GPL license",
    "ultralytics_version": ultralytics.__version__,
    "input": "images: float32 [1,3,640,640], RGB letterbox /255",
    "output": "raw COCO boxes [1,84,8400]",
    "sha256": hashlib.sha256(target.read_bytes()).hexdigest(),
    "size_bytes": target.stat().st_size,
}, indent=2) + "\n", encoding="utf-8")
print(target)
