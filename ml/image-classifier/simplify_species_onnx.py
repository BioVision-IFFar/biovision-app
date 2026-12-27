"""Freezes the exported classifier graph for the Android input shape."""

from __future__ import annotations

import argparse
from pathlib import Path

import onnx
import onnxruntime as ort
from onnxsim import simplify


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    model, check = simplify(
        onnx.load(str(args.input)),
        overwrite_input_shapes={"image": [1, 3, 384, 384]},
        providers=["CPUExecutionProvider"],
    )
    if not check:
        raise RuntimeError("O ONNX simplificado falhou na validacao do onnx-simplifier.")

    onnx.save(model, str(args.output))
    onnx.checker.check_model(onnx.load(str(args.output)))
    # The runtime is the final portability check before this becomes an APK asset.
    ort.InferenceSession(str(args.output), providers=["CPUExecutionProvider"])
    print(f"simplified_onnx={args.output}")
    print(f"simplified_onnx_bytes={args.output.stat().st_size}")


if __name__ == "__main__":
    main()
