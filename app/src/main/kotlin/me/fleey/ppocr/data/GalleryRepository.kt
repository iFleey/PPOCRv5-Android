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

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class GalleryImage(val id: String, val file: File, val addedAt: Long)

class GalleryRepository(private val resolver: ContentResolver, private val directory: File, scope: CoroutineScope) {
  private val current = MutableStateFlow<List<GalleryImage>?>(null)
  private val initial = scope.async(Dispatchers.IO, start = CoroutineStart.LAZY) {
    directory.mkdirs()
    current.value = directory.listFiles().orEmpty()
      .filter { it.isFile }
      .map { it.image() }
      .sortedByDescending { it.addedAt }
  }

  val images by lazy {
    initial.start()
    current.asStateFlow()
  }

  private fun File.image() = GalleryImage(name, this, lastModified())

  private fun newFile() = directory.resolve("${UUID.randomUUID()}.jpg")

  suspend fun saveCapture(write: suspend (File) -> Unit): String {
    initial.await()
    val file = newFile()
    try {
      write(file)
    } catch (e: Exception) {
      file.delete()
      throw e
    }
    withContext(Dispatchers.IO) { insert(listOf(file.image())) }
    return file.name
  }

  suspend fun import(uris: List<Uri>) = withContext(Dispatchers.IO) {
    initial.await()
    val added = mutableListOf<GalleryImage>()
    try {
      for (uri in uris) {
        ensureActive()
        val file = newFile()
        try {
          checkNotNull(resolver.openInputStream(uri)).use { input -> file.outputStream().use(input::copyTo) }
          added += file.image()
        } catch (_: Exception) {
          file.delete()
          ensureActive()
        }
      }
    } finally {
      insert(added.sortedByDescending { it.addedAt })
    }
  }

  private fun insert(added: List<GalleryImage>) {
    if (added.isEmpty()) return
    current.update { images ->
      val existing = images.orEmpty()
      buildList(existing.size + added.size) {
        var i = 0
        for (image in added) {
          while (i < existing.size && existing[i].addedAt > image.addedAt) add(existing[i++])
          add(image)
        }
        addAll(existing.subList(i, existing.size))
      }
    }
  }

  suspend fun delete(ids: Collection<String>) = withContext(Dispatchers.IO) {
    initial.await()
    val removed = ids.filterTo(HashSet()) { id ->
      val file = directory.resolve(id)
      file.delete() || !file.exists()
    }
    current.update { images -> images?.filterNot { it.id in removed } }
  }
}
