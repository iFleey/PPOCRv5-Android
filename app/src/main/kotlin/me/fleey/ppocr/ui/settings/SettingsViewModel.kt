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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.fleey.ppocr.data.CameraDetail
import me.fleey.ppocr.data.EngineRepository
import me.fleey.ppocr.data.OverlayStyle
import me.fleey.ppocr.data.Settings
import me.fleey.ppocr.data.SettingsRepository
import me.fleey.ppocr.data.ThemeMode
import me.fleey.ppocr.ocr.Accelerator
import me.fleey.ppocr.ocr.pack.PackInfo

/** [detectorRunsOn] is unknown until the first OCR session starts. */
data class SettingsUiState(
  val settings: Settings = Settings(),
  val recognizer: PackInfo? = null,
  val detectorRunsOn: Accelerator? = null,
)

class SettingsViewModel(private val repository: SettingsRepository, engines: EngineRepository) : ViewModel() {
  val state = combine(repository.settings, engines.recognizer, engines.detectorRunsOn, ::SettingsUiState)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

  fun setDetectorAccelerator(value: Accelerator) = launch { repository.setDetectorAccelerator(value) }

  fun setCameraDetail(value: CameraDetail) = launch { repository.setCameraDetail(value) }

  fun setCameraReadsSmallText(value: Boolean) = launch { repository.setCameraReadsSmallText(value) }

  fun setOverlay(value: OverlayStyle) = launch { repository.setOverlay(value) }

  fun setShowPerformance(value: Boolean) = launch { repository.setShowPerformance(value) }

  fun setThemeMode(value: ThemeMode) = launch { repository.setThemeMode(value) }

  fun setDynamicColor(value: Boolean) = launch { repository.setDynamicColor(value) }

  private fun launch(block: suspend () -> Unit) {
    viewModelScope.launch { block() }
  }
}
