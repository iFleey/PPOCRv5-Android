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

import android.content.res.AssetFileDescriptor
import android.content.res.AssetManager
import android.os.ParcelFileDescriptor
import android.system.Os
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

enum class PackKind {
  @SerialName("det")
  Detector,

  @SerialName("rec")
  Recognizer,
}

enum class TextDirection {
  @SerialName("ltr")
  LeftToRight,

  @SerialName("rtl")
  RightToLeft,
}

/** [scripts] lists ISO 15924 writing system codes. */
@Serializable
data class PackInfo(
  val id: String,
  val kind: PackKind,
  val name: String,
  val scripts: List<String> = emptyList(),
  @SerialName("text_direction") val textDirection: TextDirection = TextDirection.LeftToRight,
)

sealed class ModelPack {
  abstract val info: PackInfo

  internal abstract fun readSpec(): ByteArray

  internal abstract fun readDictionary(): ByteArray

  /** Opens the model; the caller closes it once the engine has loaded it. */
  internal abstract fun openModel(): ModelFile

  internal class ModelFile(val descriptor: ParcelFileDescriptor, val offset: Long, val size: Long) : AutoCloseable {
    override fun close() = descriptor.close()
  }

  @ConsistentCopyVisibility
  data class Bundled internal constructor(
    override val info: PackInfo,
    private val assets: AssetManager,
    private val path: String,
  ) : ModelPack() {
    override fun readSpec() = assets.open("$path/$SPEC").use { it.readBytes() }

    override fun readDictionary() = assets.open("$path/$DICTIONARY").use { it.readBytes() }

    override fun openModel(): ModelFile {
      val a: AssetFileDescriptor = assets.openFd("$path/$MODEL")
      return ModelFile(a.parcelFileDescriptor, a.startOffset, a.length)
    }
  }

  @ConsistentCopyVisibility
  data class Installed internal constructor(
    override val info: PackInfo,
    val directory: File,
    // Installation renames a fresh directory even when the metadata is unchanged.
    private val inode: Long = Os.stat(directory.path).st_ino,
  ) : ModelPack() {
    override fun readSpec() = directory.resolve(SPEC).readBytes()

    override fun readDictionary() = directory.resolve(DICTIONARY).readBytes()

    override fun openModel(): ModelFile {
      val file = directory.resolve(MODEL)
      return ModelFile(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), 0, file.length())
    }
  }

  internal companion object {
    const val SPEC = "pack.json"
    const val MODEL = "model.tflite"
    const val DICTIONARY = "dict.txt"

    val json = Json { ignoreUnknownKeys = true }

    fun parseInfo(spec: ByteArray): PackInfo = json.decodeFromString(spec.decodeToString())
  }
}
