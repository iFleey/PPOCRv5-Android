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

package me.fleey.ppocr.ui.gallery

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.fleey.ppocr.R
import me.fleey.ppocr.data.GalleryImage
import me.fleey.ppocr.ui.appViewModel
import me.fleey.ppocr.ui.common.EmptyState
import me.fleey.ppocr.ui.common.rememberThumbnail
import me.fleey.ppocr.ui.component.Spacing
import me.fleey.ppocr.ui.icon.AppIcons
import me.fleey.ppocr.ui.navigation.sharedImage

@Composable
fun GalleryScreen(onOpen: (String) -> Unit) {
  val viewModel = appViewModel { GalleryViewModel(it.galleryRepository) }
  val state by viewModel.state.collectAsStateWithLifecycle()
  var confirmDelete by rememberSaveable { mutableStateOf(false) }
  val pick = rememberLauncherForActivityResult(PickMultipleVisualMedia(MAX_IMPORT)) { viewModel.import(it) }
  val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
  BackHandler(state.selecting) { viewModel.clearSelection() }

  Scaffold(
    Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = {
      if (state.selecting) {
        TopAppBar(
          title = { Text(pluralStringResource(R.plurals.gallery_selected, state.selected.size, state.selected.size)) },
          navigationIcon = {
            IconButton(onClick = viewModel::clearSelection) {
              Icon(
                AppIcons.Close,
                stringResource(R.string.action_cancel),
              )
            }
          },
          actions = {
            IconButton(onClick = viewModel::selectAll) {
              Icon(
                AppIcons.SelectAll,
                stringResource(R.string.gallery_select_all),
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
      } else {
        LargeFlexibleTopAppBar(
          title = { Text(stringResource(R.string.destination_gallery)) },
          subtitle = state.images?.let { { Text(pluralStringResource(R.plurals.gallery_count, it.size, it.size)) } },
          scrollBehavior = scroll,
        )
      }
    },
    floatingActionButton = {
      AnimatedVisibility(!state.selecting, enter = scaleIn(), exit = scaleOut()) {
        ExtendedFloatingActionButton(
          onClick = { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
          icon = { Icon(AppIcons.Add, contentDescription = null) },
          text = { Text(stringResource(R.string.gallery_import)) },
        )
      }
    },
  ) { padding ->
    Box(Modifier.fillMaxSize()) {
      val images = state.images
      when {
        images == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
        images.isEmpty() -> EmptyState(
          AppIcons.Gallery,
          stringResource(R.string.gallery_empty),
          body = stringResource(R.string.gallery_empty_hint),
        )

        else -> LazyVerticalGrid(
          columns = GridCells.Adaptive(112.dp),
          contentPadding = PaddingValues(
            start = Spacing.Screen,
            top = padding.calculateTopPadding(),
            end = Spacing.Screen,
            bottom = padding.calculateBottomPadding() + 88.dp,
          ),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
          modifier = Modifier.fillMaxSize(),
        ) {
          itemsIndexed(images, key = { _, image -> image.id }) { index, image ->
            Thumbnail(
              image = image,
              label = stringResource(R.string.gallery_image, index + 1, images.size),
              selecting = state.selecting,
              selected = image.id in state.selected,
              onClick = { if (state.selecting) viewModel.toggle(image.id) else onOpen(image.id) },
              onLongClick = { viewModel.toggle(image.id) },
              modifier = Modifier.animateItem(),
            )
          }
        }
      }
      if (state.importing) LinearProgressIndicator(Modifier
        .align(Alignment.TopCenter)
        .padding(padding))
    }
  }

  if (confirmDelete) {
    AlertDialog(
      onDismissRequest = { confirmDelete = false },
      icon = { Icon(AppIcons.Delete, contentDescription = null) },
      title = { Text(pluralStringResource(R.plurals.gallery_delete_title, state.selected.size, state.selected.size)) },
      text = { Text(stringResource(R.string.gallery_delete_body)) },
      confirmButton = {
        TextButton(
          onClick = {
            confirmDelete = false
            viewModel.deleteSelected()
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
private fun Thumbnail(
  image: GalleryImage,
  label: String,
  selecting: Boolean,
  selected: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val haptics = LocalHapticFeedback.current
  val bitmap by rememberThumbnail(image.file)
  Box(
    modifier
      .aspectRatio(1f)
      .clip(MaterialTheme.shapes.medium)
      .combinedClickable(
        onClick = onClick,
        onLongClickLabel = stringResource(if (selected) R.string.gallery_deselect else R.string.gallery_select),
        onLongClick = {
          haptics.performHapticFeedback(HapticFeedbackType.LongPress)
          onLongClick()
        },
      )
      .semantics {
        contentDescription = label
        if (selecting) this.selected = selected
      },
  ) {
    Box(Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.surfaceContainerHigh))
    bitmap?.let {
      Image(
        it,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
          .fillMaxSize()
          .sharedImage(image.id)
          .padding(if (selected) 10.dp else 0.dp)
          .clip(MaterialTheme.shapes.small),
      )
    }
    if (selecting) {
      Icon(
        if (selected) AppIcons.CheckCircle else AppIcons.Check,
        contentDescription = null,
        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0f),
        modifier = Modifier
          .align(Alignment.TopEnd)
          .padding(6.dp)
          .size(24.dp)
          .background(
            if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.surface.copy(
              alpha = 0.6f,
            ),
            CircleShape,
          ),
      )
    }
  }
}

private const val MAX_IMPORT = 50
