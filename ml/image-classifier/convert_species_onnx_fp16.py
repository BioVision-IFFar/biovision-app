"""Halves ONNX weight precision while preserving FP32 input/output contracts."""

from __future__ import annotations

import argparse
from pathlib import Path
import warnings

import numpy as np
import onnx
import onnxruntime as ort
from onnxconverter_common import float16


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    return parser.parse_args()


def predict(session: ort.InferenceSession, image: np.ndarray) -> np.ndarray:
    return session.run(["logits"], {"image": image})[0]


def main() -> None:
    args = parse_args()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    warnings.filterwarnings("ignore", module="onnxconverter_common.float16")
    converted = float16.convert_float_to_float16(
        onnx.load(str(args.input)),
        keep_io_types=True,
        disable_shape_infer=True,
        # EfficientNet's shape/padding arithmetic must stay FP32. Convolution
        # weights still become FP16, which supplies almost all size savings.
        op_block_list=[
            "Add", "Sub", "Mul", "Div", "Pow", "Sqrt", "ReduceMean", "Softmax",
            "Clip", "Ceil", "Floor", "Max", "Min",
        ],
    )
    onnx.save(converted, str(args.output))
    onnx.checker.check_model(onnx.load(str(args.output)))

    reference = ort.InferenceSession(str(args.input), providers=["CPUExecutionProvider"])
    fp16 = ort.InferenceSession(str(args.output), providers=["CPUExecutionProvider"])
    rng = np.random.default_rng(20260905)
    max_difference = 0.0
    agreements = 0
    for _ in range(5):
        image = rng.normal(0.0, 1.0, size=(1, 3, 384, 384)).astype(np.float32)
        expected = predict(reference, image)
        actual = predict(fp16, image)
        max_difference = max(max_difference, float(np.max(np.abs(expected - actual))))
        agreements += int(np.argmax(expected)) == int(np.argmax(actual))

    print(f"fp16_onnx={args.output}")
    print(f"fp16_onnx_bytes={args.output.stat().st_size}")
    print(f"random_top1_agreement={agreements}/5")
    print(f"max_abs_difference={max_difference:.8f}")


if __name__ == "__main__":
    main()
