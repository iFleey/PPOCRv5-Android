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

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import me.fleey.ppocr.ui.camera.CameraScreen
import me.fleey.ppocr.ui.gallery.GalleryScreen
import me.fleey.ppocr.ui.navigation.Tab
import me.fleey.ppocr.ui.settings.SettingsScreen

@Composable
fun MainScreen(onOpenViewer: (String) -> Unit, onOpenLanguages: () -> Unit, onOpenAbout: () -> Unit) {
  var tab by rememberSaveable { mutableStateOf(Tab.Camera) }
  BackHandler(tab != Tab.Camera) { tab = Tab.Camera }
  val states = rememberSaveableStateHolder()
  val fadeIn = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
  val fadeOut = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

  NavigationSuiteScaffold(
    navigationSuiteItems = {
      Tab.entries.forEach {
        item(
          selected = it == tab,
          onClick = { tab = it },
          icon = { Icon(it.icon, contentDescription = null) },
          label = { Text(stringResource(it.label)) },
        )
      }
    },
  ) {
    AnimatedContent(
      tab,
      transitionSpec = { (fadeIn(fadeIn) + scaleIn(fadeIn, initialScale = 0.96f)) togetherWith fadeOut(fadeOut) },
    ) {
      states.SaveableStateProvider(it) {
        when (it) {
          Tab.Camera -> CameraScreen(
            onCaptured = { if (tab == Tab.Camera) onOpenViewer(it) },
            onOpenLanguages = onOpenLanguages,
          )

          Tab.Gallery -> GalleryScreen(onOpen = onOpenViewer)
          Tab.Settings -> SettingsScreen(onOpenLanguages = onOpenLanguages, onOpenAbout = onOpenAbout)
        }
      }
    }
  }
}
