/*
 * Copyright (C) 2026 Fleey
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package me.fleey.ppocr.ocr

enum class Accelerator(internal val code: Int) {
  Cpu(1),
  Gpu(2);

  internal companion object {
    fun of(code: Int): Accelerator = entries.first { it.code == code }
  }
}

/** If the GPU cannot run the entire detector, detection falls back to the CPU. Recognition always uses the CPU. */
data class OcrOptions(
  val detectorAccelerator: Accelerator = Accelerator.Gpu,
)

enum class OcrMode {
  /** Detects small text using overlapping tiles. */
  Page,

  /** Fit the entire view into one detector input. Small print may disappear at this scale. */
  Preview,

  /** Skip detection and read the entire view as one line. */
  SingleLine,
}
