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

package me.fleey.ppocr.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.fleey.ppocr.R
import me.fleey.ppocr.data.EngineState
import me.fleey.ppocr.ui.icon.AppIcons

@Composable
fun EngineGate(state: EngineState, onOpenLanguages: () -> Unit, content: @Composable () -> Unit) {
  when (state) {
    is EngineState.Ready -> content()
    EngineState.Loading -> Column(
      Modifier.fillMaxSize(),
      Arrangement.Center,
      Alignment.CenterHorizontally,
    ) { CircularProgressIndicator() }

    EngineState.NoPacks -> EmptyState(
      AppIcons.Language,
      stringResource(R.string.engine_no_packs),
      body = stringResource(R.string.engine_no_packs_hint),
    ) {
      Button(onClick = onOpenLanguages) { Text(stringResource(R.string.settings_language)) }
    }

    is EngineState.Failed -> EmptyState(
      AppIcons.Info,
      stringResource(R.string.engine_failed),
      body = state.error.message ?: state.error.javaClass.simpleName,
    ) {
      Button(onClick = onOpenLanguages) { Text(stringResource(R.string.settings_language)) }
    }
  }
}

@Composable
fun EmptyState(
  icon: ImageVector,
  title: String,
  modifier: Modifier = Modifier,
  body: String? = null,
  action: @Composable () -> Unit = {},
) {
  Column(
    modifier
      .fillMaxSize()
      .safeDrawingPadding()
      .padding(32.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Icon(icon, contentDescription = null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
    Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    body?.let {
      Text(
        it,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
    }
    action()
  }
}
