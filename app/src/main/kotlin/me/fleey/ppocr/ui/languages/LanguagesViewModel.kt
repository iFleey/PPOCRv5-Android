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

package me.fleey.ppocr.ui.languages

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.fleey.ppocr.data.EngineRepository
import me.fleey.ppocr.data.PackRepository
import me.fleey.ppocr.data.SettingsRepository
import me.fleey.ppocr.ocr.pack.CatalogEntry
import me.fleey.ppocr.ocr.pack.ModelPack
import me.fleey.ppocr.ocr.pack.PackKind

data class LanguagesUiState(
  val installed: List<ModelPack>? = null,
  val activeId: String? = null,
  val available: List<CatalogEntry> = emptyList(),
  val downloads: Map<String, Float> = emptyMap(),
)

sealed interface LanguagesEvent {
  data class Installed(val name: String) : LanguagesEvent
  data class Failed(val message: String) : LanguagesEvent
}

class LanguagesViewModel(
  private val packs: PackRepository,
  private val settings: SettingsRepository,
  engines: EngineRepository,
  private val resolver: ContentResolver,
) : ViewModel() {
  val state: StateFlow<LanguagesUiState> = combine(packs.state, engines.recognizer) { p, recognizer ->
    val onDevice = p.packs
    val ids = onDevice.orEmpty().mapTo(HashSet()) { it.info.id }
    LanguagesUiState(
      installed = onDevice?.filter { it.info.kind == PackKind.Recognizer },
      activeId = recognizer?.id,
      available = p.catalog.filter { it.kind == PackKind.Recognizer && it.id !in ids },
      downloads = p.downloads,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LanguagesUiState())

  private val eventChannel = Channel<LanguagesEvent>(Channel.BUFFERED)
  val events: Flow<LanguagesEvent> = eventChannel.receiveAsFlow()

  fun select(pack: ModelPack) = viewModelScope.launch { settings.setRecognizer(pack.info.id) }

  fun delete(pack: ModelPack) = viewModelScope.launch { packs.delete(pack.info.id) }

  fun download(entry: CatalogEntry) = report { packs.download(entry).info.name }

  fun import(uri: Uri) = report {
    val stream = withContext(Dispatchers.IO) { checkNotNull(resolver.openInputStream(uri)) { uri.toString() } }
    stream.use { packs.import(it).info.name }
  }

  private fun report(install: suspend () -> String) = viewModelScope.launch {
    val event = try {
      LanguagesEvent.Installed(install())
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      LanguagesEvent.Failed(e.message ?: e.javaClass.simpleName)
    }
    eventChannel.send(event)
  }
}
