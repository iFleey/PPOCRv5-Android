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

package me.fleey.ppocr.sample

import android.app.Activity
import android.graphics.ImageDecoder
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.fleey.ppocr.ocr.OcrEngine
import me.fleey.ppocr.ocr.OcrImage
import me.fleey.ppocr.ocr.pack.PackKind
import me.fleey.ppocr.ocr.pack.PackStore

class MainActivity : Activity() {
  private val scope = MainScope()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val output = TextView(this).apply {
      gravity = Gravity.CENTER
      textSize = 18f
      setTextIsSelectable(true)
    }
    setContentView(output)

    scope.launch {
      val bitmap = withContext(Dispatchers.IO) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(assets, "page.png")) { decoder, _, _ ->
          decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
      }
      val packs = PackStore(this@MainActivity).list()
      val detector = packs.first { it.info.kind == PackKind.Detector }
      val recognizer = packs.first { it.info.kind == PackKind.Recognizer }
      output.text = OcrEngine.create(detector, recognizer).use { engine ->
        engine.recognize(OcrImage.Bitmap(bitmap)).text
      }
    }
  }

  override fun onDestroy() {
    scope.cancel()
    super.onDestroy()
  }
}
