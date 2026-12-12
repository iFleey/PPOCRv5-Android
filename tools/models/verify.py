# Copyright (C) 2026 Fleey
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

# /// script
# requires-python = ">=3.13,<3.14"
# dependencies = ["ai-edge-litert==2.4.1", "onnxruntime==1.32.0"]
# ///
"""Compare converted LiteRT models with the upstream ONNX model on ONNX Runtime.

Usage: uv run tools/models/verify.py ID FP32.tflite FINAL.tflite

Test several widths to catch a recognizer frozen at the converter's example width.
These checks compare tensors on random inputs. The Android tests check decoded text.
"""

import json
import sys
from pathlib import Path

import numpy as np
import onnxruntime as ort
from ai_edge_litert.compiled_model import CompiledModel
from ai_edge_litert.hardware_accelerator import HardwareAccelerator
from ai_edge_litert.interpreter import Interpreter

HERE = Path(__file__).resolve().parent
TOLERANCE = {"fp32": 1e-3, "final": 1e-1}
REC_WIDTHS = [*range(8, 129), 160, 320, 641, 961, 1600, 3200]


def run(it: Interpreter, x: np.ndarray) -> np.ndarray:
    it.resize_tensor_input(0, x.shape, strict=False)
    it.allocate_tensors()
    it.set_tensor(it.get_input_details()[0]["index"], x)
    it.invoke()
    return it.get_tensor(it.get_output_details()[0]["index"])


def main() -> None:
    pack_id, fp32, final = sys.argv[1], sys.argv[2], sys.argv[3]
    sources = json.loads((HERE / "sources.json").read_text(encoding="utf-8"))
    kind = "det" if pack_id in sources["det"] else "rec"
    entry = sources[kind][pack_id]
    ref = ort.InferenceSession(HERE / ".cache" / f"{entry['source']['onnx_sha256']}.onnx")
    rng = np.random.default_rng(0)
    if kind == "det":
        h, w = entry["input_size"]
        shapes = [(1, h, w, 3)]
    else:
        height = ref.get_inputs()[0].shape[2]
        shapes = [(1, height, w, 3) for w in REC_WIDTHS]
    models = {"fp32": Interpreter(model_path=fp32), "final": Interpreter(model_path=final)}
    worst = dict.fromkeys(models, 0.0)
    for shape in shapes:
        x = rng.uniform(-1, 1, shape).astype(np.float32)
        want = ref.run(None, {ref.get_inputs()[0].name: x.transpose(0, 3, 1, 2)})[0]
        for name, it in models.items():
            got = run(it, x)
            if kind == "det":
                got = got.transpose(0, 3, 1, 2)
            if got.shape != want.shape:
                sys.exit(f"{pack_id} {name}: shape {got.shape} at input {shape}, expected {want.shape}")
            worst[name] = max(worst[name], float(np.abs(got - want).max()))
    print(f"{pack_id}: {len(shapes)} input shapes, max abs diff " + ", ".join(f"{k} {v:.2e}" for k, v in worst.items()))
    failed = [k for k, v in worst.items() if v > TOLERANCE[k]]
    if failed:
        sys.exit(f"{pack_id}: {', '.join(failed)} above tolerance {TOLERANCE}")
    if kind == "det":
        # This reports the host GPU. The app checks delegation on the phone.
        try:
            full = CompiledModel.from_file(final, hardware_accel=HardwareAccelerator.GPU).is_fully_accelerated()
            print(f"{pack_id}: GPU {'fully delegated' if full else 'partially delegated'}")
        except RuntimeError as e:
            print(f"{pack_id}: GPU not available here ({str(e).splitlines()[0]})")


if __name__ == "__main__":
    main()
