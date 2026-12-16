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

package me.fleey.ppocr.ui.viewer

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.fleey.ppocr.R
import me.fleey.ppocr.data.GalleryImage
import me.fleey.ppocr.data.OverlayStyle
import me.fleey.ppocr.ocr.TextLine
import me.fleey.ppocr.ui.appViewModel
import me.fleey.ppocr.ui.common.LinesPanel
import me.fleey.ppocr.ui.common.OcrOverlay
import me.fleey.ppocr.ui.common.OverlayGeometry
import me.fleey.ppocr.ui.common.rememberTextActions
import me.fleey.ppocr.ui.common.rememberThumbnail
import me.fleey.ppocr.ui.common.visibleLines
import me.fleey.ppocr.ui.icon.AppIcons
import me.fleey.ppocr.ui.navigation.sharedImage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(imageId: String, onBack: () -> Unit) {
  val viewModel = appViewModel { ViewerViewModel(it.galleryRepository, it.engineRepository, it.settingsRepository) }
  val images by viewModel.images.collectAsStateWithLifecycle()
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val list =
    images ?: return Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }
  if (list.isEmpty()) {
    LaunchedEffect(Unit) { onBack() }
    return
  }

  val pager = rememberPagerState(initialPage = list.indexOfFirst { it.id == imageId }.coerceAtLeast(0)) { list.size }
  val index = pager.settledPage.coerceAtMost(list.lastIndex)
  val current = list[index]
  LaunchedEffect(current.id) { viewModel.show(current) }
  val loaded by viewModel.page.collectAsStateWithLifecycle()
  val page = loaded.takeIf { it.id == current.id } ?: PageState()
  var showOverlay by rememberSaveable { mutableStateOf(true) }
  var selected by remember(page.result, settings.overlay.minConfidence) { mutableStateOf<Int?>(null) }
  var confirmDelete by rememberSaveable(current.id) { mutableStateOf(false) }
  val actions = rememberTextActions()
  val result = page.result
  val lines = result.visibleLines(settings.overlay)

  BottomSheetScaffold(
    sheetPeekHeight = 168.dp,
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.viewer_position, index + 1, list.size)) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(AppIcons.Back, stringResource(R.string.action_back)) } },
        actions = {
          IconToggleButton(checked = showOverlay, onCheckedChange = { showOverlay = it }) {
            Icon(
              if (showOverlay) AppIcons.Visibility else AppIcons.VisibilityOff,
              stringResource(if (showOverlay) R.string.viewer_hide_boxes else R.string.viewer_show_boxes),
            )
          }
          IconButton(onClick = { confirmDelete = true }) {
            Icon(
              AppIcons.Delete,
              stringResource(R.string.action_delete),
            )
          }
        },
      )
    },
    sheetContent = {
      when {
        page.noPacks -> Text(stringResource(R.string.engine_no_packs), Modifier.padding(20.dp))
        page.error != null -> Text(
          stringResource(R.string.viewer_failed, page.error.orEmpty()),
          Modifier
            .fillMaxWidth()
            .padding(20.dp),
          color = MaterialTheme.colorScheme.error,
        )

        result == null -> Row(
          Modifier
            .fillMaxWidth()
            .padding(20.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
          Text(stringResource(R.string.viewer_reading), style = MaterialTheme.typography.titleMedium)
        }

        else -> LinesPanel(
          result,
          lines,
          selected,
          { selected = it },
          Modifier
            .fillMaxHeight(0.7f)
            .navigationBarsPadding(),
        )
      }
    },
  ) { padding ->
    HorizontalPager(pager, Modifier
      .fillMaxSize()
      .padding(padding), key = { list[it].id }) { position ->
      val image = list[position]
      if (position != index) {
        val thumbnail by rememberThumbnail(image.file, cacheOnly = pager.targetPage != position)
        thumbnail?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        return@HorizontalPager
      }
      ViewerPage(
        state = page,
        lines = lines,
        image = image,
        style = settings.overlay,
        showOverlay = showOverlay,
        selected = selected,
        onSelect = { line, text ->
          selected = line
          actions.copy(text)
        },
        onDismiss = onBack,
      )
    }
  }

  if (confirmDelete) {
    AlertDialog(
      onDismissRequest = { confirmDelete = false },
      icon = { Icon(AppIcons.Delete, contentDescription = null) },
      title = { Text(stringResource(R.string.viewer_delete_title)) },
      text = { Text(stringResource(R.string.gallery_delete_body)) },
      confirmButton = {
        TextButton(
          onClick = {
            confirmDelete = false
            viewModel.delete(current)
          },
        ) { Text(stringResource(R.string.action_delete)) }
      },
      dismissButton = {
        TextButton(
          onClick = {
            confirmDelete = false
          },
        ) { Text(stringResource(R.string.action_cancel)) }
      },
    )
  }
}

@Composable
private fun ViewerPage(
  state: PageState,
  lines: List<TextLine>,
  image: GalleryImage,
  style: OverlayStyle,
  showOverlay: Boolean,
  selected: Int?,
  onSelect: (Int, String) -> Unit,
  onDismiss: () -> Unit,
) {
  var size by remember { mutableStateOf(Size.Zero) }
  Box(Modifier.fillMaxSize()) {
    ZoomableBox(
      onTap = { point ->
        val result = state.result ?: return@ZoomableBox
        if (!showOverlay) return@ZoomableBox
        OverlayGeometry(result, lines, size, ContentScale.Fit, mirrored = false).hit(point)?.let {
          onSelect(it, lines[it].text)
        }
      },
      onDismiss = onDismiss,
      modifier = Modifier
        .fillMaxSize()
        .onSizeChanged { size = it.toSize() },
    ) {
      Box(Modifier.fillMaxSize()) {
        val bitmap = state.image ?: rememberThumbnail(image.file, cacheOnly = true).value
        bitmap?.let {
          Image(
            it,
            contentDescription = null,
            Modifier
              .fillMaxSize()
              .sharedImage(image.id),
            contentScale = ContentScale.Fit,
          )
        }
        if (showOverlay) OcrOverlay(
          state.result,
          lines,
          style,
          ContentScale.Fit,
          Modifier.fillMaxSize(),
          selected = selected,
        )
      }
    }
    if (state.image != null && state.result == null && state.error == null && !state.noPacks) {
      LinearProgressIndicator(Modifier
        .fillMaxWidth()
        .align(Alignment.TopCenter))
    }
  }
}
