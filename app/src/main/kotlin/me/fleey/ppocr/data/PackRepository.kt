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

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.fleey.ppocr.ocr.pack.CatalogEntry
import me.fleey.ppocr.ocr.pack.ModelPack
import me.fleey.ppocr.ocr.pack.PackStore
import java.io.InputStream

/** @property packs null until first listed. */
data class PackState(
  val packs: List<ModelPack>? = null,
  val catalog: List<CatalogEntry> = emptyList(),
  val downloads: Map<String, Float> = emptyMap(),
)

class PackRepository(private val store: PackStore, scope: CoroutineScope) {
  private val mutableState = MutableStateFlow(PackState())
  val state: StateFlow<PackState> = mutableState.asStateFlow()

  init {
    scope.launch { refresh() }
  }

  private suspend fun refresh() {
    val packs = store.list()
    val catalog = store.bundledCatalog()?.packs.orEmpty()
    mutableState.update { it.copy(packs = packs, catalog = catalog) }
  }

  suspend fun download(entry: CatalogEntry): ModelPack {
    mutableState.update { it.copy(downloads = it.downloads + (entry.id to 0f)) }
    return try {
      store.download(entry) { received ->
        // Whole percents: finer steps would redraw the list for every network read.
        val progress = (received * 100 / entry.bytes) / 100f
        if (mutableState.value.downloads[entry.id] != progress) {
          mutableState.update { it.copy(downloads = it.downloads + (entry.id to progress)) }
        }
      }
    } finally {
      mutableState.update { it.copy(downloads = it.downloads - entry.id) }
      refresh()
    }
  }

  suspend fun import(archive: InputStream): ModelPack {
    val pack = store.install(archive)
    refresh()
    return pack
  }

  suspend fun delete(id: String) {
    store.delete(id)
    refresh()
  }
}
