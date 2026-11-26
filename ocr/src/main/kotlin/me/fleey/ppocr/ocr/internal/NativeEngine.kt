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

import android.graphics.Bitmap
import java.nio.ByteBuffer

/** Parse the result buffer before the next recognition reuses its storage. */
internal object NativeEngine {
  init {
    System.loadLibrary("ppocr")
  }

  @JvmStatic
  external fun create(
    detectorFd: Int,
    detectorOffset: Long,
    detectorSize: Long,
    detectorSpec: ByteArray,
    recognizerFd: Int,
    recognizerOffset: Long,
    recognizerSize: Long,
    recognizerSpec: ByteArray,
    dictionary: ByteArray,
    detectorAccelerator: Int,
  ): Long

  @JvmStatic
  external fun recognizeYuv(
    handle: Long,
    y: ByteBuffer,
    u: ByteBuffer,
    v: ByteBuffer,
    yRowStride: Int,
    uvRowStride: Int,
    uvPixelStride: Int,
    width: Int,
    height: Int,
    cropLeft: Int,
    cropTop: Int,
    cropWidth: Int,
    cropHeight: Int,
    quarterTurns: Int,
    mirrored: Boolean,
    mode: Int,
  ): ByteBuffer

  @JvmStatic
  external fun recognizeBitmap(
    handle: Long,
    bitmap: Bitmap,
    quarterTurns: Int,
    mirrored: Boolean,
    mode: Int,
  ): ByteBuffer

  @JvmStatic
  external fun setCancelled(handle: Long, cancelled: Boolean)

  @JvmStatic
  external fun trim(handle: Long)

  @JvmStatic
  external fun detectorAccelerator(handle: Long): Int

  @JvmStatic
  external fun destroy(handle: Long)
}
