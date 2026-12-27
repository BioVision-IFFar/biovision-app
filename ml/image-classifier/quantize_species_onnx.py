"""Creates a CPU-friendly INT8 ONNX model and validates top-1 stability."""

from __future__ import annotations

import argparse
from pathlib import Path

import numpy as np
import onnxruntime as ort
from onnxruntime.quantization import QuantType, quantize_dynamic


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
    quantize_dynamic(
        model_input=str(args.input),
        model_output=str(args.output),
        weight_type=QuantType.QInt8,
        per_channel=True,
        reduce_range=False,
    )

    reference = ort.InferenceSession(str(args.input), providers=["CPUExecutionProvider"])
    quantized = ort.InferenceSession(str(args.output), providers=["CPUExecutionProvider"])
    rng = np.random.default_rng(20260905)
    agreements = 0
    for _ in range(5):
        image = rng.normal(0.0, 1.0, size=(1, 3, 384, 384)).astype(np.float32)
        reference_index = int(np.argmax(predict(reference, image)))
        quantized_index = int(np.argmax(predict(quantized, image)))
        agreements += reference_index == quantized_index

    print(f"quantized_onnx={args.output}")
    print(f"quantized_onnx_bytes={args.output.stat().st_size}")
    print(f"random_top1_agreement={agreements}/5")


if __name__ == "__main__":
    main()
