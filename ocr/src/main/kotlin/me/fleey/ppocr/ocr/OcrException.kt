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

/** A failure inside the engine. [reason] names the native error, for example `ModelSpecMismatch`. */
class OcrException(val stage: Stage, val reason: String) : Exception("$stage failed: $reason") {
  enum class Stage { Load, Recognize }

  /** Called from native code with the stage's ordinal. */
  internal constructor(stage: Int, reason: String) : this(Stage.entries[stage], reason)
}
