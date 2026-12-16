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

/**
 * [width] and [height] describe the view in which [TextLine.corners] are measured.
 * [partial] is true if any detector tile exceeded its candidate limit.
 */
data class OcrResult(
  val width: Int,
  val height: Int,
  val lines: List<TextLine>,
  val partial: Boolean,
  val diagnostics: Diagnostics,
) {
  val text: String get() = lines.joinToString("\n") { it.text }
}

/**
 * @property corners x, y pairs of the line's corners, clockwise from the top-left of the text.
 * @property confidence mean of the peak probabilities of the decoded characters.
 * @property detectionScore mean detector probability inside the box.
 */
class TextLine(
  val text: String,
  val corners: FloatArray,
  val confidence: Float,
  val detectionScore: Float,
  val characters: List<TextChar>,
)

/** A character's span along its line, as fractions of the line's length. */
data class TextChar(val text: String, val start: Float, val end: Float)

/** [totalNanos] ends before native result packing, Kotlin parsing and display. */
data class Diagnostics(
  val detectorAccelerator: Accelerator,
  val recognizerAccelerator: Accelerator,
  val detectNanos: Long,
  val recognizeNanos: Long,
  val totalNanos: Long,
)
