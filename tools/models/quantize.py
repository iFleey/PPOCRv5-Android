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
# dependencies = ["litert-quantizer==0.12.0"]
# ///
"""Store supported weights as FP16 and insert DEQUANTIZE before their consumers.

Usage: uv run tools/models/quantize.py IN.tflite OUT.tflite

The graph keeps floating-point inputs and outputs. The delegate chooses the
arithmetic precision at runtime.
"""

import sys

from litert_quantizer import qtyping, quantizer
from litert_quantizer.algorithm_manager import AlgorithmName

q = quantizer.Quantizer(sys.argv[1])
q.update_quantization_recipe(
    regex=".*",
    operation_name=qtyping.TFLOperationName.ALL_SUPPORTED,
    algorithm_key=AlgorithmName.FLOAT_CASTING,
    op_config=qtyping.OpQuantizationConfig(
        weight_tensor_config=qtyping.TensorQuantizationConfig(num_bits=16, dtype=qtyping.TensorDataType.FLOAT),
        compute_precision=qtyping.ComputePrecision.FLOAT,
        explicit_dequantize=True,
    ),
)
q.quantize().export_model(sys.argv[2], overwrite=True)
