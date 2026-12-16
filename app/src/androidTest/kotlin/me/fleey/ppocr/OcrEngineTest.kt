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

package me.fleey.ppocr

import android.app.Instrumentation
import android.content.ContextWrapper
import android.graphics.ImageDecoder
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import me.fleey.ppocr.ocr.OcrEngine
import me.fleey.ppocr.ocr.OcrImage
import me.fleey.ppocr.ocr.OcrMode
import me.fleey.ppocr.ocr.OcrResult
import me.fleey.ppocr.ocr.pack.ModelPack
import me.fleey.ppocr.ocr.pack.PackKind
import me.fleey.ppocr.ocr.pack.PackStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class OcrEngineTest {
  private val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
  private lateinit var engine: OcrEngine

  @Before
  fun createEngine() = runBlocking {
    val packs = PackStore(instrumentation.targetContext).list()
    engine = OcrEngine.create(
      packs.first { it.info.kind == PackKind.Detector },
      packs.first { it.info.kind == PackKind.Recognizer },
    )
  }

  @After
  fun closeEngine() = engine.close()

  @Test
  fun replacingDefaultKeepsItsSlotAndChangesItsIdentity() = runBlocking {
    val root = kotlin.io.path.createTempDirectory(instrumentation.targetContext.cacheDir.toPath()).toFile()
    val context = object : ContextWrapper(instrumentation.targetContext) {
      override fun getFilesDir() = root
    }
    val store = PackStore(context)
    suspend fun current() = store.list().first { it.info.kind == PackKind.Recognizer }
    try {
      val bundled = current()
      val zip = File(root, "pack.zip")
      ZipOutputStream(zip.outputStream()).use { out ->
        for (name in listOf("pack.json", "model.tflite", "dict.txt")) {
          out.putNextEntry(ZipEntry(name))
          context.assets.open("packs/${bundled.info.id}/$name").use { it.copyTo(out) }
        }
      }
      val installed = store.install(zip.inputStream())
      assertEquals(installed, current())
      assertTrue(current() is ModelPack.Installed)
      store.install(zip.inputStream())
      assertTrue(installed != current())
      store.delete(installed.info.id)
      assertEquals(bundled, current())
    } finally {
      root.deleteRecursively()
    }
  }

  private fun image(name: String) = OcrImage.Bitmap(
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(instrumentation.context.assets, name)) { decoder, _, _ ->
      decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    },
  )

  private fun report(name: String, result: OcrResult) {
    val d = result.diagnostics
    val line =
      "$name: ${d.detectorAccelerator} detect ${d.detectNanos / 1000} us, recognize ${d.recognizeNanos / 1000} us, " +
        "total ${d.totalNanos / 1000} us, ${result.lines.size} lines"
    instrumentation.sendStatus(0, Bundle().apply { putString("stream", line + "\n" + result.text + "\n") })
  }

  @Test
  fun readsPage() = runBlocking {
    val page = image("page.png")
    engine.recognize(page) // The first run compiles GPU kernels and sizes buffers.
    val result = engine.recognize(page, OcrMode.Page)
    report("page", result)
    val text = result.lines.map { it.text }
    assertEquals(5, text.size)
    assertTrue(text.toString(), "The quick brown fox jumps over 13 lazy dogs." in text)
    assertTrue(text.toString(), "東京タワーは高さ333メートルです" in text)
    assertTrue(result.lines.all { it.characters.isNotEmpty() })
  }

  @Test
  fun readsPreview() = runBlocking {
    val page = image("page.png")
    engine.recognize(page, OcrMode.Preview)
    val result = engine.recognize(page, OcrMode.Preview)
    report("preview", result)
    assertEquals(5, result.lines.size)
  }

  @Test
  fun preservesLongLineAcrossBothSeams() = runBlocking {
    val expected = (1..48).joinToString(" ") { it.toString().padStart(2, '0') + "123456" }
    val line = engine.recognize(image("line-long.png"), OcrMode.SingleLine).lines.single()
    assertEquals(expected, line.text)
    assertEquals(expected.length, line.characters.size)
    assertTrue(line.characters.zipWithNext().all { (a, b) -> a.start < b.start })
  }

  @Test
  fun cancellingQueuedWorkDoesNotInterruptOtherPages() = runBlocking {
    val page = image("page.png")
    val first = async(start = CoroutineStart.UNDISPATCHED) { engine.recognize(page) }
    val queued = async(start = CoroutineStart.UNDISPATCHED) { engine.recognize(page) }
    val last = async(start = CoroutineStart.UNDISPATCHED) { engine.recognize(page) }
    queued.cancel()
    val result = first.await()
    assertEquals(5, result.lines.size)
    assertEquals(result.text, last.await().text)
  }

  @Test
  fun cancellingStopsTheEngineAndLeavesItUsable() = runBlocking {
    val page = image("page.png")
    engine.recognize(page)
    val running = async { engine.recognize(page) }
    yield()
    running.cancel()
    val cancelled = runCatching { running.await() }.exceptionOrNull()
    assertTrue("$cancelled", cancelled is CancellationException)
    assertEquals(5, engine.recognize(page).lines.size)
  }
}
