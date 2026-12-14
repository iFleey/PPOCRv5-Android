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

package me.fleey.ppocr.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.fleey.ppocr.R
import me.fleey.ppocr.data.ThemeMode
import me.fleey.ppocr.ui.about.rememberAppVersion
import me.fleey.ppocr.ui.appViewModel
import me.fleey.ppocr.ui.component.ConnectedChoice
import me.fleey.ppocr.ui.component.ItemGroup
import me.fleey.ppocr.ui.component.LinkRow
import me.fleey.ppocr.ui.component.Section
import me.fleey.ppocr.ui.component.Spacing
import me.fleey.ppocr.ui.component.SwitchRow
import me.fleey.ppocr.ui.icon.AppIcons

@Composable
fun SettingsScreen(onOpenLanguages: () -> Unit, onOpenAbout: () -> Unit) {
  val viewModel = appViewModel { SettingsViewModel(it.settingsRepository, it.engineRepository) }
  val ui by viewModel.state.collectAsStateWithLifecycle()
  val settings = ui.settings
  val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

  Scaffold(
    Modifier.nestedScroll(scroll.nestedScrollConnection),
    topBar = {
      LargeFlexibleTopAppBar(
        title = { Text(stringResource(R.string.destination_settings)) },
        scrollBehavior = scroll,
      )
    },
  ) { padding ->
    Column(Modifier
      .padding(padding)
      .verticalScroll(rememberScrollState())
      .padding(bottom = Spacing.Section)) {
      RecognitionSections(ui, onOpenLanguages, viewModel::setDetectorAccelerator)
      CameraSections(
        detail = settings.cameraDetail,
        readsSmallText = settings.cameraReadsSmallText,
        showPerformance = settings.showPerformance,
        onDetail = viewModel::setCameraDetail,
        onReadsSmallText = viewModel::setCameraReadsSmallText,
        onShowPerformance = viewModel::setShowPerformance,
      )
      OverlaySections(settings.overlay, viewModel::setOverlay)
      Section(stringResource(R.string.settings_section_appearance)) {
        ConnectedChoice(
          ThemeMode.entries,
          settings.themeMode,
          viewModel::setThemeMode,
          label = {
            stringResource(
              when (it) {
                ThemeMode.System -> R.string.theme_system
                ThemeMode.Light -> R.string.theme_light
                ThemeMode.Dark -> R.string.theme_dark
              },
            )
          },
          icon = {
            when (it) {
              ThemeMode.System -> AppIcons.Contrast
              ThemeMode.Light -> AppIcons.LightMode
              ThemeMode.Dark -> AppIcons.DarkMode
            }
          },
        )
        Spacer(Modifier.height(Spacing.Small))
        ItemGroup {
          item {
            SwitchRow(
              it,
              stringResource(R.string.settings_dynamic_color),
              settings.dynamicColor,
              viewModel::setDynamicColor,
              summary = stringResource(R.string.settings_dynamic_color_summary),
              icon = AppIcons.Palette,
            )
          }
        }
      }
      Section(null) {
        ItemGroup {
          item {
            LinkRow(
              it,
              stringResource(R.string.about_title),
              onOpenAbout,
              summary = stringResource(R.string.about_version, rememberAppVersion()),
              icon = AppIcons.Info,
            )
          }
        }
      }
    }
  }
}
