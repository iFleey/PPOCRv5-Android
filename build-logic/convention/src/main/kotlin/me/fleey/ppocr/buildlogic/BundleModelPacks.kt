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

package me.fleey.ppocr.buildlogic

import groovy.json.JsonSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.util.zip.ZipInputStream

@CacheableTask
abstract class BundleModelPacks : DefaultTask() {
  @get:InputFile
  @get:PathSensitive(PathSensitivity.NONE)
  abstract val catalog: RegularFileProperty

  // The catalog digest identifies the ZIP regardless of its local path.
  @get:Internal
  abstract val localDirectory: DirectoryProperty

  @get:OutputDirectory
  abstract val outputDirectory: DirectoryProperty

  @get:Input
  @set:Option(option = "verify-downloads", description = "Fetch every pack from the published catalog.")
  var verifyDownloads = false

  init {
    outputs.upToDateWhen { !verifyDownloads }
  }

  @Suppress("UNCHECKED_CAST")
  @TaskAction
  fun bundle() {
    val catalogFile = catalog.get().asFile
    val manifest = JsonSlurper().parse(catalogFile) as Map<String, Any>
    val bundled = manifest["bundled"] as List<String>
    val entries = (manifest["packs"] as List<Map<String, Any>>).associateBy { it["id"] as String }
    val root = outputDirectory.get().asFile.resolve("packs")
    root.deleteRecursively()
    root.mkdirs()
    catalogFile.copyTo(root.resolve("catalog.json"))
    val local = localDirectory.orNull.takeUnless { verifyDownloads }
    val client by lazy { HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build() }
    val ids = if (verifyDownloads) bundled union entries.keys else bundled
    for (id in ids) {
      val entry = entries.getValue(id)
      val archive = local?.file("$id.zip")?.asFile?.takeIf(File::isFile)?.readBytes() ?: client.download(id, entry)
      val digest = MessageDigest.getInstance("SHA-256").digest(archive).toHexString()
      if (archive.size != entry["bytes"] || digest != entry["sha256"]) {
        throw GradleException(
          "$id: got ${archive.size} bytes with sha256 $digest, expected ${entry["bytes"]} and ${entry["sha256"]}",
        )
      }
      if (id in bundled) unzip(archive, root.resolve(id))
    }
  }

  private fun HttpClient.download(id: String, entry: Map<String, Any>): ByteArray {
    @Suppress("UNCHECKED_CAST")
    val urls = entry["urls"] as List<String>? ?: emptyList()
    for (url in urls) {
      val response = send(HttpRequest.newBuilder(URI(url)).build(), HttpResponse.BodyHandlers.ofByteArray())
      if (response.statusCode() == 200) return response.body()
      logger.warn("$url: HTTP ${response.statusCode()}")
    }
    throw GradleException("$id: no URL served the pack")
  }

  private fun unzip(archive: ByteArray, directory: File) {
    directory.mkdirs()
    ZipInputStream(archive.inputStream()).use { zip ->
      generateSequence { zip.nextEntry }.forEach { directory.resolve(it.name).outputStream().use(zip::copyTo) }
    }
  }
}
