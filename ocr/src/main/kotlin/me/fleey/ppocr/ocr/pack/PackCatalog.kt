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

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [CatalogEntry.urls] lists mirrors in retry order for the same archive digest. */
@Serializable
data class PackCatalog(val schema: Int, val packs: List<CatalogEntry>) {
  companion object {
    fun parse(bytes: ByteArray): PackCatalog = ModelPack.json.decodeFromString(bytes.decodeToString())
  }
}

@Serializable
data class CatalogEntry(
  val id: String,
  val kind: PackKind,
  val name: String,
  val scripts: List<String> = emptyList(),
  @SerialName("text_direction") val textDirection: TextDirection = TextDirection.LeftToRight,
  val bytes: Long,
  val sha256: String,
  val urls: List<String> = emptyList(),
)
