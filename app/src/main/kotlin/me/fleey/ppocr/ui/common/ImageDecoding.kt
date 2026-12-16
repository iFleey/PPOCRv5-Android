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

package me.fleey.ppocr.ui.common

import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** ImageDecoder applies EXIF orientation. OCR needs CPU-readable pixels. */
fun decodeBitmap(file: File, maxSide: Int): Bitmap =
  ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
    val longest = max(info.size.width, info.size.height)
    if (longest > maxSide) {
      val scale = maxSide.toFloat() / longest
      decoder.setTargetSize((info.size.width * scale).roundToInt(), (info.size.height * scale).roundToInt())
    }
  }

private val thumbnails = object : LruCache<String, ImageBitmap>(32 * 1024 * 1024) {
  override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}

@Composable
fun rememberThumbnail(file: File, cacheOnly: Boolean = false): State<ImageBitmap?> {
  val sizePx = with(LocalDensity.current) { 160.dp.roundToPx() }
  val id = "${file.path}@$sizePx"
  return key(id, cacheOnly) {
    produceState(thumbnails[id]) {
      if (value == null && !cacheOnly) {
        value = runCatching {
          withContext(Dispatchers.IO) { decodeBitmap(file, sizePx).asImageBitmap() }
        }.getOrNull()?.also { thumbnails.put(id, it) }
      }
    }
  }
}
