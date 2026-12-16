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

package me.fleey.ppocr.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import me.fleey.ppocr.ocr.Accelerator

enum class ThemeMode { System, Light, Dark }

enum class Lens { Back, Front }

enum class CameraDetail(val width: Int, val height: Int) {
  Fast(640, 480),
  Balanced(1280, 960),
  Detailed(1920, 1440),
}

/** [minConfidence] filters the overlay, list, clipboard and shared text together. */
data class OverlayStyle(
  val showText: Boolean = true,
  val showConfidence: Boolean = true,
  val minConfidence: Float = 0.5f,
)

/** A null [recognizerId] selects the default pack, including an installed replacement. */
data class Settings(
  val recognizerId: String? = null,
  val detectorAccelerator: Accelerator = Accelerator.Gpu,
  val cameraDetail: CameraDetail = CameraDetail.Balanced,
  val cameraReadsSmallText: Boolean = false,
  val lens: Lens = Lens.Back,
  val overlay: OverlayStyle = OverlayStyle(),
  val showPerformance: Boolean = true,
  val themeMode: ThemeMode = ThemeMode.System,
  val dynamicColor: Boolean = true,
)

class SettingsRepository(private val store: DataStore<Preferences>) {
  val settings: Flow<Settings> = store.data.map { p ->
    val defaults = Settings()
    Settings(
      recognizerId = p[RECOGNIZER],
      detectorAccelerator = p[DETECTOR_ACCELERATOR].toEnum(defaults.detectorAccelerator),
      cameraDetail = p[CAMERA_DETAIL].toEnum(defaults.cameraDetail),
      cameraReadsSmallText = p[CAMERA_SMALL_TEXT] ?: defaults.cameraReadsSmallText,
      lens = p[LENS].toEnum(defaults.lens),
      overlay = OverlayStyle(
        showText = p[OVERLAY_TEXT] ?: defaults.overlay.showText,
        showConfidence = p[OVERLAY_CONFIDENCE] ?: defaults.overlay.showConfidence,
        minConfidence = p[MIN_CONFIDENCE] ?: defaults.overlay.minConfidence,
      ),
      showPerformance = p[SHOW_PERFORMANCE] ?: defaults.showPerformance,
      themeMode = p[THEME_MODE].toEnum(defaults.themeMode),
      dynamicColor = p[DYNAMIC_COLOR] ?: defaults.dynamicColor,
    )
  }.distinctUntilChanged()

  suspend fun setRecognizer(id: String) = store.edit { it[RECOGNIZER] = id }

  suspend fun setDetectorAccelerator(value: Accelerator) = store.edit { it[DETECTOR_ACCELERATOR] = value.name }

  suspend fun setCameraDetail(value: CameraDetail) = store.edit { it[CAMERA_DETAIL] = value.name }

  suspend fun setCameraReadsSmallText(value: Boolean) = store.edit { it[CAMERA_SMALL_TEXT] = value }

  suspend fun setLens(value: Lens) = store.edit { it[LENS] = value.name }

  suspend fun setOverlay(value: OverlayStyle) = store.edit {
    it[OVERLAY_TEXT] = value.showText
    it[OVERLAY_CONFIDENCE] = value.showConfidence
    it[MIN_CONFIDENCE] = value.minConfidence
  }

  suspend fun setShowPerformance(value: Boolean) = store.edit { it[SHOW_PERFORMANCE] = value }

  suspend fun setThemeMode(value: ThemeMode) = store.edit { it[THEME_MODE] = value.name }

  suspend fun setDynamicColor(value: Boolean) = store.edit { it[DYNAMIC_COLOR] = value }

  private companion object {
    val RECOGNIZER = stringPreferencesKey("recognizer")
    val DETECTOR_ACCELERATOR = stringPreferencesKey("detector_accelerator")
    val CAMERA_DETAIL = stringPreferencesKey("camera_detail")
    val CAMERA_SMALL_TEXT = booleanPreferencesKey("camera_small_text")
    val LENS = stringPreferencesKey("lens")
    val OVERLAY_TEXT = booleanPreferencesKey("overlay_text")
    val OVERLAY_CONFIDENCE = booleanPreferencesKey("overlay_confidence")
    val MIN_CONFIDENCE = floatPreferencesKey("min_confidence")
    val SHOW_PERFORMANCE = booleanPreferencesKey("show_performance")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")

    inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
      this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default
  }
}
