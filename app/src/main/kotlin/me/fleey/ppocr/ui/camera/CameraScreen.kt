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

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Rational
import android.util.Size
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.ViewPort
import androidx.camera.viewfinder.compose.MutableCoordinateTransformer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.fleey.ppocr.R
import me.fleey.ppocr.data.OverlayStyle
import me.fleey.ppocr.data.Settings
import me.fleey.ppocr.ocr.OcrException
import me.fleey.ppocr.ocr.OcrResult
import me.fleey.ppocr.ocr.TextLine
import me.fleey.ppocr.ui.appViewModel
import me.fleey.ppocr.ui.common.EmptyState
import me.fleey.ppocr.ui.common.EngineGate
import me.fleey.ppocr.ui.common.LinesPanel
import me.fleey.ppocr.ui.common.OcrOverlay
import me.fleey.ppocr.ui.common.OverlayGeometry
import me.fleey.ppocr.ui.common.rememberTextActions
import me.fleey.ppocr.ui.common.visibleLines
import me.fleey.ppocr.ui.component.Spacing
import me.fleey.ppocr.ui.icon.AppIcons
import me.fleey.ppocr.ui.settings.CameraSections
import me.fleey.ppocr.ui.settings.OverlaySections
import me.fleey.ppocr.ui.settings.RecognitionSections
import me.fleey.ppocr.ui.settings.SettingsViewModel
import android.provider.Settings as SystemSettings
import androidx.compose.ui.geometry.Size as ComposeSize

@Composable
fun CameraScreen(onCaptured: (String) -> Unit, onOpenLanguages: () -> Unit) {
  CameraPermission {
    val viewModel = appViewModel { CameraViewModel(it.engineRepository, it.galleryRepository, it.settingsRepository) }
    val engineState by viewModel.engineState.collectAsStateWithLifecycle()
    val session = remember(viewModel) { CameraSession(viewModel) }
    EngineGate(engineState, onOpenLanguages) {
      key(engineState) { CameraContent(viewModel, session, onCaptured, onOpenLanguages) }
    }
  }
}

@Composable
private fun CameraPermission(content: @Composable () -> Unit) {
  val context = LocalContext.current
  var granted by remember { mutableStateOf(false) }
  var asked by rememberSaveable { mutableStateOf(false) }
  LifecycleResumeEffect(Unit) {
    granted =
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    onPauseOrDispose {}
  }
  val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
    granted = it
    asked = true
  }
  if (granted) {
    content()
    return
  }
  Column(
    Modifier
      .fillMaxSize()
      .safeDrawingPadding()
      .padding(32.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Icon(AppIcons.Camera, contentDescription = null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
    Text(stringResource(R.string.camera_permission_title), style = MaterialTheme.typography.headlineSmall)
    Text(
      stringResource(R.string.camera_permission_rationale),
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
    Button(onClick = { request.launch(Manifest.permission.CAMERA) }) { Text(stringResource(R.string.camera_permission_grant)) }
    if (asked) {
      TextButton(
        onClick = {
          context.startActivity(
            Intent(
              SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
              Uri.fromParts("package", context.packageName, null),
            ),
          )
        },
      ) { Text(stringResource(R.string.camera_permission_settings)) }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CameraContent(
  viewModel: CameraViewModel,
  session: CameraSession,
  onCaptured: (String) -> Unit,
  onOpenLanguages: () -> Unit,
) {
  val state = session.state
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  var showSettings by rememberSaveable { mutableStateOf(false) }
  var selected by remember(state.frozen, settings.overlay.minConfidence) { mutableStateOf<Int?>(null) }
  val snackbar = remember { SnackbarHostState() }
  val resources = LocalResources.current
  val flash = remember { Animatable(0f) }
  val scope = rememberCoroutineScope()
  val actions = rememberTextActions()

  val owner = LocalLifecycleOwner.current
  var failure by remember { mutableStateOf<Int?>(null) }
  failure?.let {
    EmptyState(AppIcons.Camera, stringResource(it)) {
      Button(onClick = { failure = null }) { Text(stringResource(R.string.action_retry)) }
    }
    return
  }
  val frozen = if (state.frozen) session.result else null
  val lines = frozen.visibleLines(settings.overlay)

  BoxWithConstraints(Modifier
    .fillMaxSize()
    .background(Color.Black)) {
    val landscape = maxWidth > maxHeight
    val panelMaxHeight = maxHeight * 0.4f
    Viewfinder(
      session, state, settings, lines, selected, onFailure = { failure = it },
      onSelect = { index, text ->
        selected = index
        actions.copy(text)
      },
    )
    if (state.frozen && frozen == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
    Box(Modifier
      .fillMaxSize()
      .graphicsLayer { alpha = flash.value }
      .background(Color.White))

    Column(
      Modifier
        .fillMaxWidth()
        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
        .safeDrawingPadding()
        .padding(12.dp),
    ) {
      AnimatedVisibility(settings.showPerformance) { PerformancePanel(session.performance, session.result) }
    }

    val controls = @Composable { modifier: Modifier ->
      CameraControls(
        state = state,
        landscape = landscape,
        onSettings = { showSettings = true },
        onFreeze = { session.setFrozen(!state.frozen) },
        onCapture = {
          scope.launch {
            flash.snapTo(0.8f)
            flash.animateTo(0f, tween(250))
          }
          scope.launch {
            val id = session.capture()
            if (!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
            if (id != null) onCaptured(id) else snackbar.showSnackbar(resources.getString(R.string.camera_capture_failed))
          }
        },
        onSwitchLens = viewModel::switchLens,
        onTorch = { session.setTorch(!state.torch) },
        onZoom = session::setZoom,
        modifier = modifier,
      )
    }
    if (landscape) {
      Row(Modifier
        .align(Alignment.CenterEnd)
        .fillMaxHeight()
        .safeDrawingPadding()) {
        AnimatedVisibility(frozen != null, enter = fadeIn(), exit = fadeOut()) {
          LinesCard(
            frozen,
            lines,
            selected,
            { selected = it },
            Modifier
              .widthIn(max = 360.dp)
              .fillMaxHeight()
              .padding(12.dp),
          )
        }
        controls(Modifier.fillMaxHeight())
      }
    } else {
      Column(Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth()
        .safeDrawingPadding()) {
        AnimatedVisibility(
          frozen != null,
          enter = slideInVertically { it } + fadeIn(),
          exit = slideOutVertically { it } + fadeOut(),
        ) {
          LinesCard(
            frozen,
            lines,
            selected,
            { selected = it },
            Modifier
              .fillMaxWidth()
              .heightIn(max = panelMaxHeight)
              .padding(horizontal = 12.dp),
          )
        }
        controls(Modifier.fillMaxWidth())
      }
    }
    SnackbarHost(snackbar, Modifier
      .align(Alignment.TopCenter)
      .safeDrawingPadding())
  }

  if (showSettings) {
    val settingsViewModel = appViewModel { SettingsViewModel(it.settingsRepository, it.engineRepository) }
    val ui by settingsViewModel.state.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = { showSettings = false }) {
      Column(Modifier
        .verticalScroll(rememberScrollState())
        .padding(bottom = Spacing.Section)) {
        RecognitionSections(
          ui,
          onOpenLanguages = {
            showSettings = false
            onOpenLanguages()
          },
          onAccelerator = settingsViewModel::setDetectorAccelerator,
        )
        CameraSections(
          detail = ui.settings.cameraDetail,
          readsSmallText = ui.settings.cameraReadsSmallText,
          showPerformance = ui.settings.showPerformance,
          onDetail = settingsViewModel::setCameraDetail,
          onReadsSmallText = settingsViewModel::setCameraReadsSmallText,
          onShowPerformance = settingsViewModel::setShowPerformance,
        )
        OverlaySections(ui.settings.overlay, settingsViewModel::setOverlay)
      }
    }
  }
}

@Composable
private fun Viewfinder(
  session: CameraSession,
  state: CameraUiState,
  settings: Settings,
  lines: List<TextLine>,
  selected: Int?,
  onFailure: (Int) -> Unit,
  onSelect: (Int, String) -> Unit,
) {
  val context = LocalContext.current.applicationContext
  val owner = LocalLifecycleOwner.current
  val rotation = LocalView.current.display?.rotation ?: Surface.ROTATION_0
  val transformer = remember { MutableCoordinateTransformer() }
  var focus by remember { mutableStateOf<Offset?>(null) }
  val mirrored = state.mirrored

  BoxWithConstraints(Modifier.fillMaxSize()) {
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    LaunchedEffect(owner, settings.lens, settings.cameraDetail, width, height, rotation) {
      if (width == 0 || height == 0) return@LaunchedEffect
      val viewPort: ViewPort = ViewPort.Builder(Rational(width, height), rotation).build()
      try {
        session.bind(
          context,
          owner,
          viewPort,
          settings.lens,
          Size(settings.cameraDetail.width, settings.cameraDetail.height),
        )
      } catch (e: CancellationException) {
        throw e
      } catch (_: OcrException) {
        onFailure(R.string.camera_read_failed)
      } catch (_: Exception) {
        onFailure(R.string.camera_unavailable)
      }
    }
    val frozenResult = if (state.frozen) session.result else null
    Box(
      Modifier
        .fillMaxSize()
        .pointerInput(state.frozen, frozenResult, settings.overlay.minConfidence, mirrored) {
          detectTapGestures { point ->
            if (frozenResult != null) {
              OverlayGeometry(
                frozenResult,
                lines,
                ComposeSize(size.width.toFloat(), size.height.toFloat()),
                ContentScale.Crop,
                mirrored,
              )
                .hit(point)?.let { onSelect(it, lines[it].text) }
            } else if (!state.frozen) {
              focus = point
              session.focus(with(transformer) { point.transform() })
            }
          }
        }
        .pointerInput(state.frozen) {
          if (!state.frozen) detectTransformGestures { _, _, zoom, _ -> if (zoom != 1f) session.zoomBy(zoom) }
        },
    ) {
      state.surfaceRequest?.let {
        CameraXViewfinder(
          surfaceRequest = it,
          coordinateTransformer = transformer,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
      }
      state.snapshot?.let {
        Image(
          remember(it) { it.asImageBitmap() }, null,
          Modifier
            .fillMaxSize()
            .graphicsLayer { scaleX = if (mirrored) -1f else 1f },
          contentScale = ContentScale.Crop,
        )
      }
      if (state.frozen) {
        OcrOverlay(frozenResult, lines, settings.overlay, ContentScale.Crop, Modifier.fillMaxSize(), mirrored, selected)
      } else {
        LiveOverlay(session, settings.overlay, mirrored)
      }
      focus?.let { FocusRing(it) { focus = null } }
    }
  }
}

@Composable
private fun LiveOverlay(session: CameraSession, style: OverlayStyle, mirrored: Boolean) {
  val result = session.result
  OcrOverlay(result, result.visibleLines(style), style, ContentScale.Crop, Modifier.fillMaxSize(), mirrored)
}

@Composable
private fun FocusRing(at: Offset, onDone: () -> Unit) {
  val progress = remember(at) { Animatable(0f) }
  LaunchedEffect(at) {
    progress.animateTo(1f, tween(900))
    onDone()
  }
  val color = MaterialTheme.colorScheme.primaryContainer
  val radius = with(LocalDensity.current) { 36.dp.toPx() }
  Canvas(Modifier.fillMaxSize()) {
    val p = progress.value
    drawCircle(
      color.copy(alpha = 1f - p),
      radius = radius * (1.2f - 0.2f * p),
      center = at,
      style = Stroke(width = 2.dp.toPx()),
    )
  }
}

@Composable
private fun LinesCard(
  result: OcrResult?,
  lines: List<TextLine>,
  selected: Int?,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (result == null) return
  Surface(
    modifier,
    shape = MaterialTheme.shapes.extraLarge,
    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f),
  ) {
    LinesPanel(result, lines, selected, onSelect, Modifier.padding(top = 12.dp))
  }
}

@Composable
private fun CameraControls(
  state: CameraUiState,
  landscape: Boolean,
  onSettings: () -> Unit,
  onFreeze: () -> Unit,
  onCapture: () -> Unit,
  onSwitchLens: () -> Unit,
  onTorch: () -> Unit,
  onZoom: (Float) -> Unit,
  modifier: Modifier = Modifier,
) {
  val scrimBrush = if (landscape) {
    Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f)))
  } else {
    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f)))
  }
  val buttons = @Composable {
    val tonal = IconButtonDefaults.filledTonalIconButtonColors(
      containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.75f),
    )
    FilledTonalIconButton(onClick = onSettings, colors = tonal) {
      Icon(
        AppIcons.Tune,
        stringResource(R.string.camera_settings),
      )
    }
    FilledIconToggleButton(checked = state.frozen, onCheckedChange = { onFreeze() }) {
      Icon(
        if (state.frozen) AppIcons.Play else AppIcons.Pause,
        stringResource(if (state.frozen) R.string.camera_resume else R.string.camera_freeze),
      )
    }
    if (!state.frozen) {
      Shutter(state.capturing, onCapture)
      if (state.canSwitch) {
        FilledTonalIconButton(onClick = onSwitchLens, colors = tonal) {
          Icon(
            AppIcons.SwitchCamera,
            stringResource(R.string.camera_switch),
          )
        }
      }
      FilledIconToggleButton(checked = state.torch, onCheckedChange = { onTorch() }, enabled = state.hasTorch) {
        Icon(if (state.torch) AppIcons.FlashOn else AppIcons.FlashOff, stringResource(R.string.camera_torch))
      }
    }
  }
  val zoom = @Composable { if (!state.frozen) ZoomPill(state.zoom, state.zoomRange, onZoom) }
  if (landscape) {
    Column(
      modifier
        .background(scrimBrush)
        .padding(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.SpaceEvenly,
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      zoom()
      buttons()
    }
  } else {
    Column(
      modifier
        .background(scrimBrush)
        .padding(top = 12.dp, bottom = 20.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      zoom()
      Row(
        Modifier
          .fillMaxWidth()
          .padding(top = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        buttons()
      }
    }
  }
}

@Composable
private fun Shutter(capturing: Boolean, onClick: () -> Unit) {
  val label = stringResource(if (capturing) R.string.camera_capturing else R.string.camera_capture)
  Surface(
    onClick = onClick,
    enabled = !capturing,
    shape = CircleShape,
    color = Color.White,
    border = BorderStroke(4.dp, MaterialTheme.colorScheme.primaryContainer),
    modifier = Modifier
      .size(76.dp)
      .semantics { contentDescription = label },
  ) {
    Box(contentAlignment = Alignment.Center) {
      if (capturing) CircularProgressIndicator(Modifier.size(32.dp))
    }
  }
}

@Composable
private fun ZoomPill(zoom: Float, range: ClosedFloatingPointRange<Float>, onZoom: (Float) -> Unit) {
  val stops = listOf(1f, 2f, 5f).filter { it in range }
  if (stops.size < 2) return
  OutlinedButton(
    onClick = { onZoom(stops.firstOrNull { it > zoom + 0.05f } ?: stops.first()) },
    colors = ButtonDefaults.outlinedButtonColors(
      containerColor = Color.Black.copy(alpha = 0.35f),
      contentColor = Color.White,
    ),
  ) {
    Text(stringResource(R.string.camera_zoom, zoom))
  }
}
