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

import java.nio.ByteBuffer

/** Result coordinates follow the crop, clockwise rotation and horizontal mirror, in that order. */
sealed interface OcrImage {
  /** Clockwise quarter turns. */
  val quarterTurns: Int

  val mirrored: Boolean

  /** A software `ARGB_8888` bitmap. With ImageDecoder, select ALLOCATOR_SOFTWARE. */
  class Bitmap(
    val bitmap: android.graphics.Bitmap,
    override val quarterTurns: Int = 0,
    override val mirrored: Boolean = false,
  ) : OcrImage

  /**
   * Direct `YUV_420_888` plane buffers. Keep the camera frame open until recognition returns.
   * [crop] uses source pixels. Pass the original planes even when the crop starts at an odd pixel.
   */
  class Yuv(
    val y: ByteBuffer,
    val u: ByteBuffer,
    val v: ByteBuffer,
    val yRowStride: Int,
    val uvRowStride: Int,
    val uvPixelStride: Int,
    val width: Int,
    val height: Int,
    val crop: android.graphics.Rect = android.graphics.Rect(0, 0, width, height),
    override val quarterTurns: Int = 0,
    override val mirrored: Boolean = false,
  ) : OcrImage
}
