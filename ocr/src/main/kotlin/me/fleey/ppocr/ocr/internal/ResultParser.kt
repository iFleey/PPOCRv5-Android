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

package me.fleey.ppocr.ocr.internal

import me.fleey.ppocr.ocr.Accelerator
import me.fleey.ppocr.ocr.Diagnostics
import me.fleey.ppocr.ocr.OcrResult
import me.fleey.ppocr.ocr.TextChar
import me.fleey.ppocr.ocr.TextLine
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer

/** Matches the little-endian layout in `ocr/native/src/engine/result.zig`. */
internal object ResultParser {
  private const val VERSION = 1
  private const val LINE_SIZE = 56
  private const val CHAR_SIZE = 16

  fun parse(buffer: ByteBuffer): OcrResult {
    val b: ByteBuffer = buffer.order(ByteOrder.LITTLE_ENDIAN)
    check(b.getInt(0) == VERSION) { "result layout ${b.getInt(0)}, expected $VERSION" }
    val flags = b.getInt(4)
    val lineCount = b.getInt(16)
    val linesOffset = b.getInt(24)
    val charsOffset = b.getInt(28)
    val textOffset = b.getInt(32)
    val textSize = b.getInt(36)
    val text = ByteArray(textSize).also { b.duplicate().apply { position(textOffset) }.get(it) }

    val lines = List(lineCount) { i ->
      val o = linesOffset + i * LINE_SIZE
      val corners = FloatArray(8) { k -> b.getFloat(o + 4 * k) }
      val lineText = o + 40
      val start = b.getInt(lineText)
      val size = b.getInt(lineText + 4)
      val firstChar = b.getInt(lineText + 8)
      val charCount = b.getInt(lineText + 12)
      val characters = List(charCount) { k ->
        val c = charsOffset + (firstChar + k) * CHAR_SIZE
        TextChar(
          text = String(text, start + b.getInt(c + 8), b.getInt(c + 12), Charsets.UTF_8),
          start = b.getFloat(c),
          end = b.getFloat(c + 4),
        )
      }
      TextLine(
        // NFC can combine characters. Spans still refer to the original decoded units.
        text = Normalizer.normalize(String(text, start, size, Charsets.UTF_8), Normalizer.Form.NFC),
        corners = corners,
        confidence = b.getFloat(o + 32),
        detectionScore = b.getFloat(o + 36),
        characters = characters,
      )
    }
    return OcrResult(
      width = b.getInt(8),
      height = b.getInt(12),
      lines = lines,
      partial = flags and 1 != 0,
      diagnostics = Diagnostics(
        detectorAccelerator = Accelerator.of(b.getInt(40)),
        recognizerAccelerator = Accelerator.of(b.getInt(44)),
        detectNanos = b.getLong(48),
        recognizeNanos = b.getLong(56),
        totalNanos = b.getLong(64),
      ),
    )
  }
}
