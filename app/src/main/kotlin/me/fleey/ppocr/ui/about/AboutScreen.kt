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

package me.fleey.ppocr.ui.about

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.fleey.ppocr.R
import me.fleey.ppocr.ui.component.ItemGroup
import me.fleey.ppocr.ui.component.LinkRow
import me.fleey.ppocr.ui.component.Section
import me.fleey.ppocr.ui.component.Spacing
import me.fleey.ppocr.ui.component.itemGroup
import me.fleey.ppocr.ui.component.sectionTitle
import me.fleey.ppocr.ui.icon.AppIcons

private val components = listOf(
  "PaddleOCR" to "https://github.com/PaddlePaddle/PaddleOCR",
  "LiteRT" to "https://github.com/google-ai-edge/LiteRT",
  "Zig" to "https://ziglang.org",
  "Jetpack Compose" to "https://developer.android.com/compose",
  "CameraX" to "https://developer.android.com/media/camera/camerax",
  "Material Symbols" to "https://fonts.google.com/icons",
)

private const val REPOSITORY = "https://github.com/iFleey/PPOCRv5-Android"

@Composable
fun rememberAppVersion(): String {
  val context = LocalContext.current
  return remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
  val uri = LocalUriHandler.current
  val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
  Scaffold(
    Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = {
      LargeFlexibleTopAppBar(
        title = { Text(stringResource(R.string.about_title)) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(AppIcons.Back, stringResource(R.string.action_back)) } },
        scrollBehavior = scroll,
      )
    },
  ) { padding ->
    LazyColumn(contentPadding = padding) {
      item {
        Row(
          Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.Screen + Spacing.Title, vertical = Spacing.Small),
          horizontalArrangement = Arrangement.spacedBy(Spacing.Screen),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(shape = MaterialShapes.Cookie9Sided.toShape(), color = MaterialTheme.colorScheme.primaryContainer) {
            Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, Modifier.size(72.dp))
          }
          Column {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
            Text(
              stringResource(R.string.about_version, rememberAppVersion()),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              stringResource(R.string.about_description),
              Modifier.padding(top = 4.dp),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
      item {
        Section(stringResource(R.string.about_project)) {
          ItemGroup {
            item {
              LinkRow(
                it,
                stringResource(R.string.about_source),
                { uri.openUri(REPOSITORY) },
                "github.com/iFleey/PPOCRv5-Android",
                AppIcons.Code,
                AppIcons.OpenInNew,
              )
            }
            item {
              LinkRow(
                it,
                stringResource(R.string.about_author),
                { uri.openUri("https://github.com/iFleey") },
                "Fleey",
                AppIcons.Person,
                AppIcons.OpenInNew,
              )
            }
            item {
              LinkRow(
                it,
                stringResource(R.string.about_license),
                { uri.openUri("$REPOSITORY/blob/main/LICENSE") },
                stringResource(R.string.about_license_name),
                AppIcons.License,
                AppIcons.OpenInNew,
              )
            }
          }
        }
      }
      sectionTitle(R.string.about_acknowledgements)
      itemGroup(components, key = { it.first }) { [name, url], shapes ->
        LinkRow(shapes, name, { uri.openUri(url) }, url.removePrefix("https://"), trailing = AppIcons.OpenInNew)
      }
      item { Spacer(Modifier.height(Spacing.Section)) }
    }
  }
}
