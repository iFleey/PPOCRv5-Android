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

package me.fleey.ppocr.ui

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import me.fleey.ppocr.data.Settings
import me.fleey.ppocr.data.SettingsRepository
import me.fleey.ppocr.ui.about.AboutScreen
import me.fleey.ppocr.ui.languages.LanguagesScreen
import me.fleey.ppocr.ui.navigation.LocalSharedTransitionScope
import me.fleey.ppocr.ui.navigation.Route
import me.fleey.ppocr.ui.navigation.exitCornersDecorator
import me.fleey.ppocr.ui.navigation.fadeTransition
import me.fleey.ppocr.ui.navigation.popTransition
import me.fleey.ppocr.ui.navigation.predictivePopTransition
import me.fleey.ppocr.ui.navigation.pushTransition
import me.fleey.ppocr.ui.theme.PpocrTheme
import me.fleey.ppocr.ui.viewer.ViewerScreen

class AppShellViewModel(settings: SettingsRepository) : ViewModel() {
  val settings: StateFlow<Settings?> = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
}

@Composable
fun PpocrApp() {
  val shell = appViewModel { AppShellViewModel(it.settingsRepository) }
  val settings by shell.settings.collectAsStateWithLifecycle()
  val current = settings ?: return
  PpocrTheme(current.themeMode, current.dynamicColor) {
    val backStack = rememberNavBackStack(Route.Main)
    val back: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
    // The window background can differ from the selected theme during a crossfade.
    SharedTransitionLayout(Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.surface)) {
      CompositionLocalProvider(LocalSharedTransitionScope provides this) {
        NavDisplay(
          backStack = backStack,
          onBack = back,
          entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
            remember { exitCornersDecorator() },
          ),
          transitionSpec = { pushTransition() },
          popTransitionSpec = { popTransition() },
          predictivePopTransitionSpec = { predictivePopTransition(it) },
          entryProvider = entryProvider {
            entry<Route.Main> {
              MainScreen(
                onOpenViewer = { backStack.add(Route.Viewer(it)) },
                onOpenLanguages = { backStack.add(Route.Languages) },
                onOpenAbout = { backStack.add(Route.About) },
              )
            }
            entry<Route.Viewer>(metadata = NavDisplay.popTransitionSpec { fadeTransition() }) { route ->
              // A swipe and the deletion of the last image may both ask to leave; pop only once.
              ViewerScreen(route.imageId, onBack = { if (backStack.lastOrNull() == route) back() })
            }
            entry<Route.Languages> { LanguagesScreen(onBack = back) }
            entry<Route.About> { AboutScreen(onBack = back) }
          },
        )
      }
    }
  }
}
