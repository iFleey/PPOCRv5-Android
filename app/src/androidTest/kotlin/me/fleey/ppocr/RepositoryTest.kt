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

import android.graphics.ImageDecoder
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.fleey.ppocr.data.EngineRepository
import me.fleey.ppocr.data.EngineState
import me.fleey.ppocr.data.GalleryRepository
import me.fleey.ppocr.data.PackRepository
import me.fleey.ppocr.data.SettingsRepository
import me.fleey.ppocr.ocr.Accelerator
import me.fleey.ppocr.ocr.OcrImage
import me.fleey.ppocr.ocr.pack.PackStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.io.path.createTempDirectory

@RunWith(AndroidJUnit4::class)
class RepositoryTest {
  private val instrumentation = InstrumentationRegistry.getInstrumentation()
  private val context = instrumentation.targetContext
  private val root = createTempDirectory(context.cacheDir.toPath()).toFile()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  @After
  fun cleanUp() {
    runBlocking { scope.coroutineContext.job.cancelAndJoin() }
    root.deleteRecursively()
  }

  @Test
  fun galleryReadsOnceAndMergesCompletedWrites() = runBlocking {
    val dir = File(root, "gallery").apply { mkdir() }
    val gallery = GalleryRepository(context.contentResolver, dir, scope)
    val source = File(root, "source.jpg")
    instrumentation.context.assets.open("page.png").use { input -> source.outputStream().use { input.copyTo(it) } }
    val old = source.copyTo(File(dir, "old.jpg")).apply { setLastModified(1000) }
    assertEquals(listOf(old), gallery.images.filterNotNull().first().map { it.file })
    val capture = gallery.saveCapture { file ->
      source.copyTo(file)
      file.setLastModified(2000)
      gallery.import(listOf(Uri.fromFile(source), Uri.fromFile(File(root, "missing"))))
      assertFalse(gallery.images.value!!.any { it.file == file })
    }
    val images = gallery.images.value!!
    assertEquals(3, images.size)
    assertEquals(capture, images[1].id)
    assertEquals(old, images.last().file)
    gallery.delete(listOf(capture, old.name))
    assertEquals(images.take(1), gallery.images.value)
    assertFalse(old.exists())
  }

  @Test
  fun switchingAcceleratorsDuringReadsKeepsTheNewEngineUsable() = runBlocking {
    withTimeout(30_000) {
      val store = PreferenceDataStoreFactory.create(scope = scope) { File(root, "test.preferences_pb") }
      val settings = SettingsRepository(store)
      val engines = EngineRepository(PackRepository(PackStore(context), scope), settings, scope)
      assertTrue(engines.recognizer.first() != null)
      engines.trim()
      assertNull(engines.detectorRunsOn.first())
      val image = OcrImage.Bitmap(
        ImageDecoder.decodeBitmap(
          ImageDecoder.createSource(
            instrumentation.context.assets,
            "page.png",
          ),
        ) { decoder, _, _ ->
          decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        },
      )
      val first = engines.state.filterIsInstance<EngineState.Ready>().first()
      val pending = List(3) { async { engines.recognize(image) } }
      settings.setDetectorAccelerator(Accelerator.Cpu)
      engines.state.filterIsInstance<EngineState.Ready>().first { it !== first }
      assertEquals(Accelerator.Cpu, engines.detectorRunsOn.first())
      for (read in pending) read.await()?.let { assertEquals(5, it.lines.size) }
      assertEquals(5, engines.recognize(image)?.lines?.size)
    }
  }
}
