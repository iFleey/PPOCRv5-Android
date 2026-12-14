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

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import me.fleey.ppocr.ocr.Accelerator
import me.fleey.ppocr.ocr.OcrEngine
import me.fleey.ppocr.ocr.OcrImage
import me.fleey.ppocr.ocr.OcrMode
import me.fleey.ppocr.ocr.OcrOptions
import me.fleey.ppocr.ocr.OcrResult
import me.fleey.ppocr.ocr.pack.ModelPack
import me.fleey.ppocr.ocr.pack.PackKind

sealed interface EngineState {
  data object Loading : EngineState
  data object NoPacks : EngineState
  sealed interface Ready : EngineState
  data class Failed(val error: Throwable) : EngineState
}

class EngineRepository(packs: PackRepository, settings: SettingsRepository, private val scope: CoroutineScope) {
  private data class Selection(val detector: ModelPack, val recognizer: ModelPack, val accelerator: Accelerator)
  private class Session(val engine: OcrEngine) : EngineState.Ready

  private val installed = packs.state.mapNotNull { it.packs }.distinctUntilChanged()
  private val selection = combine(installed, settings.settings) { list, s ->
    val detector = list.firstOrNull { it.info.kind == PackKind.Detector }
    val recognizer = list.firstOrNull { it.info.kind == PackKind.Recognizer && it.info.id == s.recognizerId }
      ?: list.firstOrNull { it.info.kind == PackKind.Recognizer }
    if (detector == null || recognizer == null) null else Selection(detector, recognizer, s.detectorAccelerator)
  }.distinctUntilChanged()

  private val current = MutableStateFlow<EngineState>(EngineState.Loading)
  val recognizer = selection.map { it?.recognizer?.info }.distinctUntilChanged()
  val detectorRunsOn = current.map { (it as? Session)?.engine?.detectorAccelerator }.distinctUntilChanged()

  val state by lazy {
    scope.launch { selection.collectLatest(::runSession) }
    current.asStateFlow()
  }

  private suspend fun runSession(selected: Selection?) {
    if (selected == null) {
      current.value = EngineState.NoPacks
      return
    }
    current.value = EngineState.Loading
    val engine = try {
      OcrEngine.create(selected.detector, selected.recognizer, OcrOptions(selected.accelerator))
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      current.value = EngineState.Failed(e)
      return
    }
    try {
      current.value = Session(engine)
      awaitCancellation()
    } finally {
      current.value = EngineState.Loading
      engine.close()
    }
  }

  // A model switch can close the executor while a frame is queued.
  suspend fun recognize(image: OcrImage, mode: OcrMode = OcrMode.Page): OcrResult? {
    val session = state.value as? Session ?: return null
    return try {
      session.engine.recognize(image, mode).takeIf { current.value === session }
    } catch (e: Exception) {
      currentCoroutineContext().ensureActive()
      if (current.value === session) throw e
      null
    }
  }

  fun trim() {
    val session = current.value as? Session ?: return
    scope.launch { session.engine.trim() }
  }
}
