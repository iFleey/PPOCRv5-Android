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

package me.fleey.ppocr.ui.gallery

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.fleey.ppocr.data.GalleryImage
import me.fleey.ppocr.data.GalleryRepository

data class GalleryUiState(
  val images: List<GalleryImage>? = null,
  val selected: Set<String> = emptySet(),
  val importing: Boolean = false,
) {
  val selecting: Boolean get() = selected.isNotEmpty()
}

class GalleryViewModel(private val gallery: GalleryRepository) : ViewModel() {
  private val selected = MutableStateFlow(emptySet<String>())
  private val importing = MutableStateFlow(false)

  private val images = gallery.images.onEach { list ->
    if (list != null && selected.value.isNotEmpty()) {
      selected.update { ids -> list.mapNotNullTo(HashSet()) { it.id.takeIf(ids::contains) } }
    }
  }
  val state: StateFlow<GalleryUiState> = combine(images, selected, importing, ::GalleryUiState)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GalleryUiState())

  fun import(uris: List<Uri>) {
    if (uris.isEmpty()) return
    viewModelScope.launch {
      importing.value = true
      try {
        gallery.import(uris)
      } finally {
        importing.value = false
      }
    }
  }

  fun toggle(id: String) = selected.update { if (id in it) it - id else it + id }

  fun selectAll() = selected.update { state.value.images.orEmpty().mapTo(HashSet()) { it.id } }

  fun clearSelection() = selected.update { emptySet() }

  fun deleteSelected() {
    val ids = selected.value
    selected.value = emptySet()
    viewModelScope.launch { gallery.delete(ids) }
  }
}
