"""Exports the server's species classifier and checks ONNX parity locally."""

from __future__ import annotations

import argparse
from pathlib import Path

import numpy as np
import onnx
import onnxruntime as ort
import torch

from model import IMAGE_SIZE, load_class_names, load_model


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--checkpoint", type=Path, required=True)
    parser.add_argument("--class-index", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    class_names = load_class_names(args.class_index)
    model = load_model(args.checkpoint, class_names)
    sample = torch.linspace(-2.0, 2.0, 3 * IMAGE_SIZE * IMAGE_SIZE, dtype=torch.float32)
    sample = sample.reshape(1, 3, IMAGE_SIZE, IMAGE_SIZE)

    args.output.parent.mkdir(parents=True, exist_ok=True)
    with torch.inference_mode():
        torch.onnx.export(
            model,
            sample,
            str(args.output),
            input_names=["image"],
            output_names=["logits"],
            opset_version=17,
            dynamo=False,
        )
        expected = model(sample).numpy()

    exported = onnx.load(str(args.output))
    onnx.checker.check_model(exported)
    session = ort.InferenceSession(str(args.output), providers=["CPUExecutionProvider"])
    actual = session.run(["logits"], {"image": sample.numpy()})[0]
    max_difference = float(np.max(np.abs(expected - actual)))
    if not np.allclose(expected, actual, rtol=1e-4, atol=1e-4):
        raise RuntimeError(f"ONNX divergiu do PyTorch; diferenca maxima: {max_difference}")

    print(f"classes={len(class_names)}")
    print(f"onnx={args.output}")
    print(f"onnx_bytes={args.output.stat().st_size}")
    print(f"max_abs_difference={max_difference:.8f}")


if __name__ == "__main__":
    main()
