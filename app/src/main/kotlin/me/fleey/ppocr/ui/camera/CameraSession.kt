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

package me.fleey.ppocr.ui.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.core.takePicture
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.fleey.ppocr.data.Lens
import me.fleey.ppocr.ocr.Accelerator
import me.fleey.ppocr.ocr.Diagnostics
import me.fleey.ppocr.ocr.OcrImage
import me.fleey.ppocr.ocr.OcrResult

/** Rolling averages over completed OCR reads. */
data class Performance(
  val readsPerSecond: Float = 0f,
  val detectMillis: Float = 0f,
  val recognizeMillis: Float = 0f,
  val totalMillis: Float = 0f,
  val accelerator: Accelerator? = null,
) {
  companion object {
    const val WINDOW = 30
  }
}

data class CameraUiState(
  val surfaceRequest: SurfaceRequest? = null,
  val frozen: Boolean = false,
  val snapshot: Bitmap? = null,
  val mirrored: Boolean = false,
  val canSwitch: Boolean = false,
  val capturing: Boolean = false,
  val hasTorch: Boolean = false,
  val torch: Boolean = false,
  val zoom: Float = 1f,
  val zoomRange: ClosedFloatingPointRange<Float> = 1f..1f,
)

class CameraSession(private val viewModel: CameraViewModel) {
  var state by mutableStateOf(CameraUiState())
    private set
  var result by mutableStateOf<OcrResult?>(null)
    private set
  var performance by mutableStateOf(Performance())
    private set

  private val binding = Mutex()
  private var camera: Camera? = null
  private var capture: ImageCapture? = null
  private var meteringFactory: SurfaceOrientedMeteringPointFactory? = null

  suspend fun bind(context: Context, owner: LifecycleOwner, viewPort: ViewPort, lens: Lens, detail: Size) =
    binding.withLock {
      val provider = ProcessCameraProvider.awaitInstance(context)
      val back = provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
      val front = provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
      check(front || back) { "No camera available" }
      val useFront = !back || (front && lens == Lens.Front)
      val selector = if (useFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
      val preview: Preview = Preview.Builder().build().apply {
        setSurfaceProvider { request ->
          meteringFactory =
            SurfaceOrientedMeteringPointFactory(request.resolution.width.toFloat(), request.resolution.height.toFloat())
          state = state.copy(surfaceRequest = request)
        }
      }
      val analysis: ImageAnalysis = ImageAnalysis.Builder()
        .setResolutionSelector(
          ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(
              ResolutionStrategy(
                detail,
                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
              ),
            )
            .build(),
        )
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
        .build()
      val capture: ImageCapture =
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
      val group: UseCaseGroup =
        UseCaseGroup.Builder().setViewPort(viewPort).addUseCase(preview).addUseCase(analysis).addUseCase(capture)
          .build()

      val camera: Camera = provider.bindToLifecycle(owner, selector, group)
      this.camera = camera
      this.capture = capture
      val zoom: ZoomState? = camera.cameraInfo.zoomState.value
      state = state.copy(
        mirrored = useFront,
        canSwitch = front && back,
        hasTorch = camera.cameraInfo.hasFlashUnit(),
        torch = false,
        zoom = zoom?.zoomRatio ?: 1f,
        zoomRange = (zoom?.minZoomRatio ?: 1f)..(zoom?.maxZoomRatio ?: 1f),
      )
      try {
        snapshotFlow { state.frozen && result != null }.collectLatest { paused ->
          if (!paused) analyze(context, analysis)
        }
      } finally {
        // CameraX invalidates outstanding frames on unbind. Wait for the reader first.
        provider.unbind(preview, analysis, capture)
        state = CameraUiState(capturing = state.capturing)
        result = null
        performance = Performance()
        meteringFactory = null
        this.camera = null
        this.capture = null
      }
    }

  fun setFrozen(frozen: Boolean) {
    result = null
    state = state.copy(frozen = frozen, snapshot = null)
  }

  fun setTorch(on: Boolean) {
    camera?.cameraControl?.enableTorch(on)
    state = state.copy(torch = on)
  }

  fun zoomBy(factor: Float) = setZoom(state.zoom * factor)

  fun setZoom(ratio: Float) {
    val clamped = ratio.coerceIn(state.zoomRange)
    camera?.cameraControl?.setZoomRatio(clamped)
    state = state.copy(zoom = clamped)
  }

  /** [point] is in the viewfinder's surface coordinates. */
  fun focus(point: Offset) {
    val factory = meteringFactory ?: return
    camera?.cameraControl?.startFocusAndMetering(
      FocusMeteringAction.Builder(factory.createPoint(point.x, point.y)).build(),
    )
  }

  suspend fun capture(): String? {
    val capture = capture ?: return null
    if (state.capturing || state.frozen) return null
    state = state.copy(capturing = true)
    return try {
      viewModel.saveCapture { file ->
        capture.takePicture(ImageCapture.OutputFileOptions.Builder(file).build())
      }
    } catch (_: ImageCaptureException) {
      null
    } finally {
      state = state.copy(capturing = false)
    }
  }

  private suspend fun analyze(context: Context, analysis: ImageAnalysis): Unit = coroutineScope {
    var timings: Timings? = null
    analysis.setAnalyzer(context.mainExecutor) { frame ->
      launch(start = CoroutineStart.UNDISPATCHED) {
        frame.use {
          if (!isActive || state.snapshot != null) return@launch
          val frozen = state.frozen
          val image = if (frozen) {
            val bitmap = withContext(Dispatchers.Default) { frame.snapshot() }
            if (!state.frozen) return@launch
            state = state.copy(snapshot = bitmap)
            OcrImage.Bitmap(bitmap)
          } else frame.yuv()
          val reading = viewModel.recognize(image) ?: return@launch
          if (image is OcrImage.Bitmap && state.snapshot !== image.bitmap) return@launch
          if (state.frozen != frozen) return@launch
          result = reading
          if (viewModel.settings.value.showPerformance) {
            val window = timings ?: Timings().also { timings = it }
            performance = window.add(reading.diagnostics)
          } else {
            timings = null
          }
        }
      }
    }
    try {
      awaitCancellation()
    } finally {
      analysis.clearAnalyzer()
    }
  }

  private fun ImageProxy.snapshot(): Bitmap {
    val r = cropRect
    val rotation = Matrix().apply { setRotate(imageInfo.rotationDegrees.toFloat()) }
    return Bitmap.createBitmap(toBitmap(), r.left, r.top, r.width(), r.height(), rotation, false)
  }

  private fun ImageProxy.yuv(): OcrImage.Yuv {
    val [y, u, v] = planes
    return OcrImage.Yuv(
      y = y.buffer,
      u = u.buffer,
      v = v.buffer,
      yRowStride = y.rowStride,
      uvRowStride = u.rowStride,
      uvPixelStride = u.pixelStride,
      width = width,
      height = height,
      crop = cropRect,
      quarterTurns = imageInfo.rotationDegrees / 90,
    )
  }

  private class Timings {
    private val samples = ArrayDeque<Pair<Long, Diagnostics>>(Performance.WINDOW)

    fun add(d: Diagnostics): Performance {
      val now = System.nanoTime()
      if (samples.size == Performance.WINDOW) samples.removeFirst()
      samples.addLast(now to d)
      val span = (now - samples.first().first) / 1e9f
      val divisor = samples.size * 1e6f
      return Performance(
        readsPerSecond = if (span > 0) (samples.size - 1) / span else 0f,
        detectMillis = samples.sumOf { it.second.detectNanos } / divisor,
        recognizeMillis = samples.sumOf { it.second.recognizeNanos } / divisor,
        totalMillis = samples.sumOf { it.second.totalNanos } / divisor,
        accelerator = d.detectorAccelerator,
      )
    }
  }
}
