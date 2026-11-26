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

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import me.fleey.ppocr.ocr.internal.NativeEngine
import me.fleey.ppocr.ocr.internal.ResultParser
import me.fleey.ppocr.ocr.pack.ModelPack
import me.fleey.ppocr.ocr.pack.PackKind
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Each engine serializes recognition on its own thread. */
class OcrEngine private constructor(
  private val handle: Long,
  private val thread: ExecutorService,
  val detector: ModelPack,
  val recognizer: ModelPack,
  val detectorAccelerator: Accelerator,
) : AutoCloseable {
  private val dispatcher = thread.asCoroutineDispatcher()

  private val lifecycle = Any()
  private var active: CancellableContinuation<OcrResult>? = null

  /** Release [image] only after this call finishes, even if the caller cancels it. */
  suspend fun recognize(image: OcrImage, mode: OcrMode = OcrMode.Page): OcrResult {
    check(!thread.isShutdown) { "engine is closed" }
    return withContext(dispatcher) {
      // Install the interrupt only while this request owns the native session.
      suspendCancellableCoroutine { request ->
        synchronized(lifecycle) {
          check(!thread.isShutdown) { "engine is closed" }
          active = request
        }
        request.invokeOnCancellation {
          synchronized(lifecycle) {
            if (active === request) NativeEngine.setCancelled(handle, true)
          }
        }
        try {
          if (request.isActive) request.resumeWith(runCatching { read(image, mode) })
        } finally {
          synchronized(lifecycle) {
            active = null
            if (request.isCancelled) NativeEngine.setCancelled(handle, false)
          }
        }
      }
    }
  }

  private fun read(image: OcrImage, mode: OcrMode): OcrResult {
    val buffer = when (image) {
      is OcrImage.Bitmap ->
        NativeEngine.recognizeBitmap(handle, image.bitmap, image.quarterTurns, image.mirrored, mode.ordinal)

      is OcrImage.Yuv -> NativeEngine.recognizeYuv(
        handle, image.y, image.u, image.v, image.yRowStride, image.uvRowStride, image.uvPixelStride,
        image.width, image.height, image.crop.left, image.crop.top, image.crop.width(), image.crop.height(),
        image.quarterTurns, image.mirrored, mode.ordinal,
      )
    }
    return ResultParser.parse(buffer)
  }

  /** Release reusable buffers without unloading the models. */
  suspend fun trim() = withContext(dispatcher) {
    if (!synchronized(lifecycle) { thread.isShutdown }) NativeEngine.trim(handle)
  }

  /** Releases the session asynchronously. Later calls to [recognize] fail with [IllegalStateException]. */
  override fun close() = synchronized(lifecycle) {
    if (thread.isShutdown) return@synchronized
    thread.execute { NativeEngine.destroy(handle) }
    thread.shutdown()
  }

  companion object {
    suspend fun create(detector: ModelPack, recognizer: ModelPack, options: OcrOptions = OcrOptions()): OcrEngine {
      require(detector.info.kind == PackKind.Detector) { "${detector.info.id} is not a detector pack" }
      require(recognizer.info.kind == PackKind.Recognizer) { "${recognizer.info.id} is not a recognizer pack" }
      val thread: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "ppocr-engine") }
      var handle = 0L
      try {
        return withContext(thread.asCoroutineDispatcher()) {
          detector.openModel().use { det ->
            recognizer.openModel().use { rec ->
              handle = NativeEngine.create(
                det.descriptor.fd, det.offset, det.size, detector.readSpec(),
                rec.descriptor.fd, rec.offset, rec.size, recognizer.readSpec(), recognizer.readDictionary(),
                options.detectorAccelerator.code,
              )
            }
          }
          OcrEngine(handle, thread, detector, recognizer, Accelerator.of(NativeEngine.detectorAccelerator(handle)))
        }
      } catch (e: Throwable) {
        if (handle != 0L) thread.execute { NativeEngine.destroy(handle) }
        thread.shutdown()
        throw e
      }
    }
  }
}
