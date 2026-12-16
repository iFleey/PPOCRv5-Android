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

package me.fleey.ppocr

import android.content.ContentResolver
import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import me.fleey.ppocr.data.EngineRepository
import me.fleey.ppocr.data.GalleryRepository
import me.fleey.ppocr.data.PackRepository
import me.fleey.ppocr.data.SettingsRepository
import me.fleey.ppocr.ocr.pack.PackStore

private val Context.settingsStore by preferencesDataStore(name = "settings")

class AppContainer(context: Context) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  val contentResolver: ContentResolver = context.contentResolver
  val settingsRepository = SettingsRepository(context.settingsStore)
  val packRepository by lazy { PackRepository(PackStore(context), scope) }
  private val engines = lazy { EngineRepository(packRepository, settingsRepository, scope) }
  val engineRepository by engines
  val galleryRepository by lazy { GalleryRepository(contentResolver, context.filesDir.resolve("gallery"), scope) }

  fun trim() {
    if (engines.isInitialized()) engineRepository.trim()
  }
}
