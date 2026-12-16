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

package me.fleey.ppocr.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import me.fleey.ppocr.R
import me.fleey.ppocr.ui.icon.AppIcons

/** Saved with the back stack, so arguments must be serializable. */
@Serializable
sealed interface Route : NavKey {
  @Serializable
  data object Main : Route

  @Serializable
  data class Viewer(val imageId: String) : Route

  @Serializable
  data object Languages : Route

  @Serializable
  data object About : Route
}

enum class Tab(@StringRes val label: Int, val icon: ImageVector) {
  Camera(R.string.destination_camera, AppIcons.Camera),
  Gallery(R.string.destination_gallery, AppIcons.Gallery),
  Settings(R.string.destination_settings, AppIcons.Settings),
}
