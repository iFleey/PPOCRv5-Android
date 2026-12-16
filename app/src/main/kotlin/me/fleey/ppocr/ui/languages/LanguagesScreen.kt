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

package me.fleey.ppocr.ui.languages

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.fleey.ppocr.R
import me.fleey.ppocr.ocr.pack.ModelPack
import me.fleey.ppocr.ocr.pack.TextDirection
import me.fleey.ppocr.ui.appViewModel
import me.fleey.ppocr.ui.component.ItemGroupDefaults
import me.fleey.ppocr.ui.component.RadioRow
import me.fleey.ppocr.ui.component.Spacing
import me.fleey.ppocr.ui.component.itemGroup
import me.fleey.ppocr.ui.component.sectionTitle
import me.fleey.ppocr.ui.icon.AppIcons
import java.util.Locale

@Composable
fun LanguagesScreen(onBack: () -> Unit) {
  val viewModel = appViewModel {
    LanguagesViewModel(
      it.packRepository,
      it.settingsRepository,
      it.engineRepository,
      it.contentResolver,
    )
  }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val snackbar = remember { SnackbarHostState() }
  val resources = LocalResources.current
  var deleting by remember { mutableStateOf<ModelPack?>(null) }
  LaunchedEffect(viewModel, resources) {
    viewModel.events.collect { event ->
      snackbar.showSnackbar(
        when (event) {
          is LanguagesEvent.Installed -> resources.getString(R.string.languages_installed, event.name)
          is LanguagesEvent.Failed -> resources.getString(R.string.languages_install_failed, event.message)
        },
      )
    }
  }
  // Some document providers report ZIPs as application/octet-stream.
  val import = rememberLauncherForActivityResult(OpenDocument()) { uri -> uri?.let(viewModel::import) }
  val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

  Scaffold(
    Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = {
      LargeFlexibleTopAppBar(
        title = { Text(stringResource(R.string.languages_title)) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(AppIcons.Back, stringResource(R.string.action_back)) } },
        scrollBehavior = scroll,
      )
    },
    snackbarHost = { SnackbarHost(snackbar) },
    floatingActionButton = {
      ExtendedFloatingActionButton(
        onClick = { import.launch(arrayOf("application/zip", "application/octet-stream")) },
        icon = { Icon(AppIcons.Add, contentDescription = null) },
        text = { Text(stringResource(R.string.languages_import)) },
      )
    },
  ) { padding ->
    val installed = state.installed
    if (installed == null) {
      Column(
        Modifier
          .fillMaxSize()
          .padding(padding),
        Arrangement.Center,
        Alignment.CenterHorizontally,
      ) { CircularProgressIndicator() }
      return@Scaffold
    }
    LazyColumn(contentPadding = padding) {
      sectionTitle(R.string.languages_on_device)
      itemGroup(installed, key = { it.info.id }) { pack, shapes ->
        val selected = pack.info.id == state.activeId
        RadioRow(
          shapes,
          pack.info.name,
          selected,
          onClick = { viewModel.select(pack) },
          supporting = {
            PackLabels(
              pack.info.scripts,
              pack.info.textDirection,
              bundled = pack is ModelPack.Bundled,
              size = null,
            )
          },
          trailing = if (pack is ModelPack.Installed && !selected) {
            {
              IconButton(onClick = { deleting = pack }) {
                Icon(
                  AppIcons.Delete,
                  stringResource(R.string.action_delete),
                )
              }
            }
          } else {
            null
          },
        )
      }
      if (state.available.isNotEmpty()) {
        sectionTitle(R.string.languages_available)
        itemGroup(state.available, key = { "catalog:" + it.id }) { entry, shapes ->
          val progress = state.downloads[entry.id]
          SegmentedListItem(
            onClick = { viewModel.download(entry) },
            enabled = progress == null,
            shapes = shapes,
            colors = ItemGroupDefaults.colors(),
            supportingContent = {
              Column {
                PackLabels(entry.scripts, entry.textDirection, bundled = false, size = entry.bytes)
                if (progress != null) LinearWavyProgressIndicator(
                  progress = { progress },
                  Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.Small),
                )
              }
            },
            trailingContent = { Icon(AppIcons.Download, stringResource(R.string.languages_download)) },
          ) {
            Text(entry.name)
          }
        }
      }
      item {
        Text(
          stringResource(R.string.languages_import_hint),
          Modifier.padding(horizontal = Spacing.Screen + Spacing.Title, vertical = Spacing.Screen),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }

  deleting?.let { pack ->
    AlertDialog(
      onDismissRequest = { deleting = null },
      icon = { Icon(AppIcons.Delete, contentDescription = null) },
      title = { Text(stringResource(R.string.languages_delete_title, pack.info.name)) },
      text = { Text(stringResource(R.string.languages_delete_body)) },
      confirmButton = {
        TextButton(
          onClick = {
            deleting = null
            viewModel.delete(pack)
          },
        ) { Text(stringResource(R.string.action_delete)) }
      },
      dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.action_cancel)) } },
    )
  }
}

/** Scripts are ISO 15924 codes, shown in the user's language. */
@Composable
private fun PackLabels(scripts: List<String>, direction: TextDirection, bundled: Boolean, size: Long?) {
  val locale: Locale = LocalConfiguration.current.locales[0]
  val context = LocalContext.current
  FlowRow(
    Modifier.padding(top = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    scripts.forEach { Label(Locale.Builder().setScript(it).build().getDisplayScript(locale)) }
    if (direction == TextDirection.RightToLeft) Label(stringResource(R.string.languages_right_to_left))
    if (bundled) Label(stringResource(R.string.languages_bundled))
    size?.let { Label(Formatter.formatShortFileSize(context, it)) }
  }
}

@Composable
private fun Label(text: String) {
  Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
    Text(text, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium)
  }
}
