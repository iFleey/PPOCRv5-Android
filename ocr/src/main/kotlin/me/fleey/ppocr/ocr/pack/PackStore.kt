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

package me.fleey.ppocr.ocr.pack

import android.content.Context
import android.content.res.AssetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

class PackStore(context: Context) {
  private val assets: AssetManager = context.assets
  private val root = File(context.filesDir, "packs")

  /** Installed packs override matching bundled IDs without changing their position in the list. */
  suspend fun list(): List<ModelPack> = withContext(Dispatchers.IO) {
    val installed = root.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }.orEmpty()
      .map { ModelPack.Installed(ModelPack.parseInfo(it.resolve(ModelPack.SPEC).readBytes()), it) }
      .associateByTo(linkedMapOf()) { it.info.id }
    val defaults = assets.list(ASSETS).orEmpty()
      .filter { ModelPack.SPEC in assets.list("$ASSETS/$it").orEmpty() }
      .map { dir ->
        val spec = assets.open("$ASSETS/$dir/${ModelPack.SPEC}").use { it.readBytes() }
        val info = ModelPack.parseInfo(spec)
        installed.remove(info.id) ?: ModelPack.Bundled(info, assets, "$ASSETS/$dir")
      }
    defaults + installed.values
  }

  suspend fun bundledCatalog(): PackCatalog? = withContext(Dispatchers.IO) {
    if (CATALOG !in assets.list(ASSETS).orEmpty()) null
    else PackCatalog.parse(assets.open("$ASSETS/$CATALOG").use { it.readBytes() })
  }

  /** Imports local pack files and ignores other ZIP entries. */
  suspend fun install(archive: InputStream): ModelPack.Installed = withContext(Dispatchers.IO) {
    root.mkdirs()
    val staging: File = File.createTempFile(".staging", "", root).apply { delete(); mkdir() }
    try {
      ZipInputStream(archive.buffered()).use { zip ->
        generateSequence { zip.nextEntry }
          .filter { it.name in PACK_FILES }
          .forEach { entry -> staging.resolve(entry.name).outputStream().use { zip.copyTo(it) } }
      }
      val info = ModelPack.parseInfo(staging.resolve(ModelPack.SPEC).readBytes())
      val required = if (info.kind == PackKind.Recognizer) PACK_FILES else PACK_FILES - ModelPack.DICTIONARY
      val missing = required.filterNot { staging.resolve(it).isFile }
      if (missing.isNotEmpty()) throw IOException("pack ${info.id} lacks $missing")
      val target = root.resolve(info.id)
      target.deleteRecursively()
      if (!staging.renameTo(target)) throw IOException("cannot move pack ${info.id} into place")
      ModelPack.Installed(info, target)
    } finally {
      staging.deleteRecursively()
    }
  }

  /** Checks the catalog size and SHA-256 before installation. [onProgress] reports bytes received. */
  suspend fun download(entry: CatalogEntry, onProgress: (Long) -> Unit = {}): ModelPack.Installed {
    root.mkdirs()
    val archive: File = File.createTempFile(".download", ".zip", root)
    try {
      var lastError: IOException? = null
      for (url in entry.urls) {
        try {
          withContext(Dispatchers.IO) { fetch(url, entry, archive, onProgress) }
          return archive.inputStream().use { install(it) }
        } catch (e: IOException) {
          lastError = e
        }
      }
      throw lastError ?: IOException("${entry.id} has no download URL")
    } finally {
      archive.delete()
    }
  }

  suspend fun delete(id: String) = withContext(Dispatchers.IO) {
    root.resolve(id).deleteRecursively()
  }

  private suspend fun fetch(url: String, entry: CatalogEntry, file: File, onProgress: (Long) -> Unit) {
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    try {
      if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("$url: HTTP ${connection.responseCode}")
      val digest: MessageDigest = MessageDigest.getInstance("SHA-256")
      var received = 0L
      DigestInputStream(connection.inputStream, digest).use { input ->
        file.outputStream().use { output ->
          val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 8)
          while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            output.write(buffer, 0, n)
            received += n
            onProgress(received)
          }
        }
      }
      val sha256 = digest.digest().toHexString()
      if (received != entry.bytes || sha256 != entry.sha256) {
        throw IOException("$url: got $received bytes with sha256 $sha256, catalog has ${entry.bytes} and ${entry.sha256}")
      }
    } finally {
      connection.disconnect()
    }
  }

  private companion object {
    const val ASSETS = "packs"
    const val CATALOG = "catalog.json"
    val PACK_FILES = setOf(ModelPack.SPEC, ModelPack.MODEL, ModelPack.DICTIONARY)
  }
}
