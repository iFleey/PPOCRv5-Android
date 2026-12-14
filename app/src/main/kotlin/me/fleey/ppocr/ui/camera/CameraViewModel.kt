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

package me.fleey.ppocr.ui.camera

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.fleey.ppocr.data.EngineRepository
import me.fleey.ppocr.data.GalleryRepository
import me.fleey.ppocr.data.Lens
import me.fleey.ppocr.data.Settings
import me.fleey.ppocr.data.SettingsRepository
import me.fleey.ppocr.ocr.OcrImage
import me.fleey.ppocr.ocr.OcrMode
import java.io.File

class CameraViewModel(
  private val engines: EngineRepository,
  private val gallery: GalleryRepository,
  private val settingsRepository: SettingsRepository,
) : ViewModel() {
  val engineState = engines.state
  val settings = settingsRepository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

  fun switchLens() = viewModelScope.launch {
    settingsRepository.setLens(if (settings.value.lens == Lens.Back) Lens.Front else Lens.Back)
  }

  suspend fun recognize(image: OcrImage) =
    engines.recognize(image, if (settings.value.cameraReadsSmallText) OcrMode.Page else OcrMode.Preview)

  // Saving survives a tab switch. Only the camera screen waits to open the photo.
  suspend fun saveCapture(write: suspend (File) -> Unit) =
    viewModelScope.async { gallery.saveCapture(write) }.await()
}
