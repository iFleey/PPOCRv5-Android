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
# dependencies = ["onnx2tf==2.6.9", "pyyaml==6.0.4"]
# ///
"""Convert one upstream PaddleOCR ONNX model from sources.json to an FP32 LiteRT model.

Usage: uv run tools/models/convert.py ID OUT_DIR

Writes OUT_DIR/model.tflite, OUT_DIR/meta.json and, for recognizers, OUT_DIR/dict.txt.
"""

import hashlib
import json
import sys
import tempfile
import urllib.request
from pathlib import Path

import flatbuffers
import numpy as np
import onnx
import onnx2tf
import onnxsim
import yaml
from ai_edge_litert import schema_py_generated as fb
from onnx import numpy_helper
from onnxruntime.tools.symbolic_shape_infer import SymbolicShapeInference

HERE = Path(__file__).resolve().parent
CACHE = HERE / ".cache"
Op = fb.BuiltinOperator


def fetch(source: dict, ext: str) -> Path:
    want = source[f"{ext}_sha256"]
    path = CACHE / f"{want}.{ext}"
    if not path.exists():
        url = f"https://huggingface.co/{source['repo']}/resolve/{source['revision']}/inference.{ext}"
        with urllib.request.urlopen(url) as r:
            data = r.read()
        got = hashlib.sha256(data).hexdigest()
        if got != want:
            sys.exit(f"{url}: sha256 {got}, expected {want}")
        CACHE.mkdir(exist_ok=True)
        path.write_bytes(data)
    return path


def to_tflite(model: onnx.ModelProto) -> fb.ModelT:
    with tempfile.TemporaryDirectory() as tmp:
        src = Path(tmp) / "model.onnx"
        onnx.save(model, src)
        onnx2tf.convert(input_onnx_file_path=str(src), output_folder_path=tmp, non_verbose=True)
        buf = (Path(tmp) / "model_float32.tflite").read_bytes()
    return fb.ModelT.InitFromObj(fb.Model.GetRootAsModel(buf))


def save(m: fb.ModelT, path: Path) -> None:
    b = flatbuffers.Builder(0)
    b.Finish(m.Pack(b), file_identifier=b"TFL3")
    path.write_bytes(b.Output())


class Graph:
    def __init__(self, m: fb.ModelT) -> None:
        self.m = m
        self.g = m.subgraphs[0]

    def code(self, op: fb.OperatorT) -> int:
        return self.m.operatorCodes[op.opcodeIndex].builtinCode

    def opcode(self, builtin: int) -> int:
        for i, c in enumerate(self.m.operatorCodes):
            if c.builtinCode == builtin:
                return i
        c = fb.OperatorCodeT()
        c.builtinCode = builtin
        c.deprecatedBuiltinCode = min(builtin, 127)
        c.version = 1
        self.m.operatorCodes.append(c)
        return len(self.m.operatorCodes) - 1

    def const(self, t: int) -> np.ndarray | None:
        tensor = self.g.tensors[t]
        data = self.m.buffers[tensor.buffer].data
        if data is None or len(data) == 0:
            return None
        dtype = {fb.TensorType.FLOAT32: np.float32, fb.TensorType.INT32: np.int32}[tensor.type]
        return np.frombuffer(bytes(data), dtype).reshape(tensor.shape)

    def tensor(self, name: bytes, shape: list[int], ttype: int, data: np.ndarray | None = None) -> int:
        t = fb.TensorT()
        t.name, t.shape, t.type, t.buffer = name, shape, ttype, 0
        if data is not None:
            buf = fb.BufferT()
            buf.data = np.frombuffer(data.tobytes(), np.uint8)
            self.m.buffers.append(buf)
            t.buffer = len(self.m.buffers) - 1
        self.g.tensors.append(t)
        return len(self.g.tensors) - 1

    def op(self, builtin: int, inputs: list[int], outputs: list[int]) -> fb.OperatorT:
        o = fb.OperatorT()
        o.opcodeIndex, o.inputs, o.outputs = self.opcode(builtin), inputs, outputs
        return o

    def consumers(self, t: int) -> list[fb.OperatorT]:
        return [o for o in self.g.operators if t in o.inputs]

    def bypass(self, op: fb.OperatorT, keep: int) -> None:
        """Remove op, feeding its consumers from input tensor `keep`."""
        for o in self.consumers(op.outputs[0]):
            o.inputs = [keep if t == op.outputs[0] else t for t in o.inputs]
        self.g.operators.remove(op)


def split_relu_0_to_1(g: Graph) -> None:
    """Use RELU and MINIMUM so HardSigmoid does not split the delegate's graph."""
    one = g.tensor(b"relu_0_to_1_one", [], fb.TensorType.FLOAT32, np.float32(1.0))
    ops = []
    for op in g.g.operators:
        if g.code(op) != Op.RELU_0_TO_1:
            ops.append(op)
            continue
        out = g.g.tensors[op.outputs[0]]
        mid = g.tensor(out.name + b"_relu", list(out.shape), out.type)
        ops += [g.op(Op.RELU, list(op.inputs), [mid]), g.op(Op.MINIMUM, [mid, one], list(op.outputs))]
    g.g.operators = ops


def pin_rec_shapes(m: onnx.ModelProto) -> onnx.ModelProto:
    """Keep width symbolic (-1) in reshape targets before onnx2tf traces a fixed example."""
    dims = m.graph.input[0].type.tensor_type.shape.dim
    dims[0].Clear()
    dims[0].dim_value = 1
    dims[3].Clear()
    dims[3].dim_param = "width"
    m, _ = onnxsim.simplify(m)
    m = SymbolicShapeInference.infer_shapes(m, auto_merge=True)
    g = m.graph
    shapes = {
        vi.name: [d.dim_value if d.HasField("dim_value") else -1 for d in vi.type.tensor_type.shape.dim]
        for vi in [*g.value_info, *g.output]
    }
    for n in g.node:
        if n.op_type in ("Reshape", "Squeeze", "Unsqueeze"):
            name = n.output[0] + "_pinned_shape"
            g.initializer.append(numpy_helper.from_array(np.array(shapes[n.output[0]], np.int64), name))
            n.op_type = "Reshape"
            del n.input[1:], n.attribute[:]
            n.input.append(name)
    del g.value_info[:]
    m, _ = onnxsim.simplify(m)
    return m


def drop_pool_padding(g: Graph) -> None:
    """Remove the PADV2 and compensating MUL that onnx2tf adds around an unpadded pool."""
    for pad in [o for o in g.g.operators if g.code(o) == Op.PADV2]:
        (pool,) = g.consumers(pad.outputs[0])
        g.bypass(pad, pad.inputs[0])
        (mul,) = g.consumers(pool.outputs[0])
        g.bypass(mul, pool.outputs[0])


def lower_constant_matmul(g: Graph) -> None:
    """Fold constant matrix products and biases into FULLY_CONNECTED for XNNPACK."""
    for op in [o for o in g.g.operators if g.code(o) == Op.BATCH_MATMUL]:
        w = g.const(op.inputs[1])
        if w is None or w.ndim != 2:
            continue
        opts = op.builtinOptions
        if not opts.adjY:  # FULLY_CONNECTED wants [out, in]
            rhs = g.g.tensors[op.inputs[1]]
            g.m.buffers[rhs.buffer].data = np.frombuffer(np.ascontiguousarray(w.T).tobytes(), np.uint8)
            rhs.shape = list(w.T.shape)
        lhs = op.inputs[0]
        if opts.adjX:  # [1, K, T] -> [1, T, K]
            src = g.g.tensors[lhs]
            b, k, t = (int(d) for d in (src.shapeSignature if src.shapeSignature is not None else src.shape))
            perm = g.tensor(src.name + b"_perm", [3], fb.TensorType.INT32, np.array([0, 2, 1], np.int32))
            lhs = g.tensor(src.name + b"_t", [b, max(t, 1), k], src.type)
            g.g.tensors[lhs].shapeSignature = [b, t, k]
            g.g.operators.insert(g.g.operators.index(op), g.op(Op.TRANSPOSE, [op.inputs[0], perm], [lhs]))
        bias = -1
        users = g.consumers(op.outputs[0])
        if len(users) == 1 and g.code(users[0]) == Op.ADD and users[0].builtinOptions.fusedActivationFunction == 0:
            add = users[0]
            other = add.inputs[1] if add.inputs[0] == op.outputs[0] else add.inputs[0]
            vec = g.const(other)
            if vec is not None and vec.shape == (w.shape[0] if opts.adjY else w.shape[1],):
                bias = other
                op.outputs = list(add.outputs)
                g.g.operators.remove(add)
        op.opcodeIndex = g.opcode(Op.FULLY_CONNECTED)
        op.builtinOptionsType = fb.BuiltinOptions.FullyConnectedOptions
        op.builtinOptions = fb.FullyConnectedOptionsT()
        op.builtinOptions.keepNumDims = True
        op.inputs = [lhs, op.inputs[1], bias]


def convert_det(entry: dict, out: Path) -> dict:
    cfg = yaml.safe_load(fetch(entry["source"], "yml").read_text(encoding="utf-8"))
    h, w = entry["input_size"]
    m = onnx.load(fetch(entry["source"], "onnx"))
    m, _ = onnxsim.simplify(m, overwrite_input_shapes={m.graph.input[0].name: [1, 3, h, w]})
    g = Graph(to_tflite(m))
    split_relu_0_to_1(g)
    save(g.m, out / "model.tflite")
    norm = next(op["NormalizeImage"] for op in cfg["PreProcess"]["transform_ops"] if "NormalizeImage" in op)
    post = {k: v for k, v in cfg["PostProcess"].items() if k != "name"}
    return {"input": {"size": [h, w], "mean": norm["mean"], "std": norm["std"]}, "postprocess": post}


def convert_rec(entry: dict, out: Path) -> dict:
    cfg = yaml.safe_load(fetch(entry["source"], "yml").read_text(encoding="utf-8"))
    m = onnx.load(fetch(entry["source"], "onnx"))
    height = m.graph.input[0].type.tensor_type.shape.dim[2].dim_value
    g = Graph(to_tflite(pin_rec_shapes(m)))
    drop_pool_padding(g)
    lower_constant_matmul(g)
    split_relu_0_to_1(g)
    save(g.m, out / "model.tflite")
    chars = cfg["PostProcess"]["character_dict"]
    (out / "dict.txt").write_text("".join(c + "\n" for c in chars), encoding="utf-8")
    shapes = cfg["Hpi"]["backend_configs"]["paddle_infer"]["trt_dynamic_shapes"]["x"]
    return {
        "input": {"height": height, "max_width": shapes[-1][3], "mean": [0.5] * 3, "std": [0.5] * 3},
        "dictionary": {"entries": len(chars), "append_space": True},
        "text_direction": entry.get("text_direction", "ltr"),
    }


def main() -> None:
    pack_id, out = sys.argv[1], Path(sys.argv[2])
    sources = json.loads((HERE / "sources.json").read_text(encoding="utf-8"))
    kind = "det" if pack_id in sources["det"] else "rec"
    entry = sources[kind][pack_id]
    out.mkdir(parents=True, exist_ok=True)
    meta = (convert_det if kind == "det" else convert_rec)(entry, out)
    meta = {"kind": kind, "id": pack_id, "name": entry["name"], "source": entry["source"]} | meta
    if kind == "rec":
        meta["scripts"] = entry["scripts"]
    (out / "meta.json").write_text(json.dumps(meta, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
