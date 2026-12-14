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

package me.fleey.ppocr.ui.viewer

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.fleey.ppocr.data.EngineRepository
import me.fleey.ppocr.data.EngineState
import me.fleey.ppocr.data.GalleryImage
import me.fleey.ppocr.data.GalleryRepository
import me.fleey.ppocr.data.Settings
import me.fleey.ppocr.data.SettingsRepository
import me.fleey.ppocr.ocr.OcrImage
import me.fleey.ppocr.ocr.OcrResult
import me.fleey.ppocr.ui.common.decodeBitmap

data class PageState(
  val id: String? = null,
  val image: ImageBitmap? = null,
  val result: OcrResult? = null,
  val noPacks: Boolean = false,
  val error: String? = null,
)

class ViewerViewModel(
  private val gallery: GalleryRepository,
  private val engines: EngineRepository,
  settings: SettingsRepository,
) : ViewModel() {
  val images: StateFlow<List<GalleryImage>?> = gallery.images
  val settings: StateFlow<Settings> = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
  private val selected = MutableStateFlow<GalleryImage?>(null)
  private val current = MutableStateFlow(PageState())
  val page = current.asStateFlow()

  init {
    viewModelScope.launch { selected.filterNotNull().collectLatest { load(it) } }
  }

  fun show(image: GalleryImage) {
    selected.value = image
  }

  fun delete(image: GalleryImage) {
    viewModelScope.launch { gallery.delete(listOf(image.id)) }
  }

  private suspend fun load(image: GalleryImage) {
    current.value = PageState(id = image.id)
    val bitmap = try {
      withContext(Dispatchers.IO) { decodeBitmap(image.file, MAX_SIDE) }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      current.value = PageState(id = image.id, error = e.message ?: e.javaClass.simpleName)
      return
    }
    val page = PageState(id = image.id, image = bitmap.asImageBitmap())
    engines.state.collectLatest { engine ->
      current.value = when (engine) {
        EngineState.Loading -> page
        EngineState.NoPacks -> page.copy(noPacks = true)
        is EngineState.Failed -> page.copy(error = engine.error.message ?: engine.error.javaClass.simpleName)
        is EngineState.Ready -> {
          current.value = page
          try {
            page.copy(result = engines.recognize(OcrImage.Bitmap(bitmap)))
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            page.copy(error = e.message ?: e.javaClass.simpleName)
          }
        }
      }
    }
  }

  private companion object {
    const val MAX_SIDE = 4000
  }
}
