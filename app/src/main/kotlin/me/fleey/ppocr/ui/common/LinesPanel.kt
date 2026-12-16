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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import me.fleey.ppocr.R
import me.fleey.ppocr.ocr.OcrResult
import me.fleey.ppocr.ocr.TextLine
import me.fleey.ppocr.ui.component.ItemGroupDefaults
import me.fleey.ppocr.ui.component.Spacing
import me.fleey.ppocr.ui.component.itemGroup
import me.fleey.ppocr.ui.icon.AppIcons
import me.fleey.ppocr.ui.theme.LocalConfidenceColors
import kotlin.math.roundToInt

@Composable
fun LinesPanel(
  result: OcrResult,
  lines: List<TextLine>,
  selected: Int?,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val actions = rememberTextActions()
  val total = result.lines.size
  fun visibleText() = lines.joinToString("\n") { it.text }
  val listState = rememberLazyListState()
  LaunchedEffect(selected) { selected?.let { listState.animateScrollToItem(it) } }
  Column(modifier) {
    Row(
      Modifier
        .fillMaxWidth()
        .padding(start = Spacing.Screen + Spacing.Title, end = Spacing.Screen, bottom = Spacing.Small),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(Spacing.Small),
    ) {
      Text(
        when {
          total == 0 -> stringResource(R.string.result_empty)
          lines.isEmpty() -> stringResource(R.string.result_hidden)
          lines.size < total -> stringResource(R.string.result_filtered, lines.size, total)
          else -> pluralStringResource(R.plurals.result_lines, total, total)
        },
        Modifier.weight(1f),
        style = MaterialTheme.typography.titleMedium,
      )
      FilledTonalIconButton(onClick = { actions.share(visibleText()) }, enabled = lines.isNotEmpty()) {
        Icon(AppIcons.Share, stringResource(R.string.result_share))
      }
      Button(
        onClick = { actions.copy(visibleText()) },
        enabled = lines.isNotEmpty(),
        shapes = ButtonDefaults.shapes(),
      ) {
        Icon(AppIcons.Copy, contentDescription = null, Modifier.size(ButtonDefaults.IconSize))
        Text(
          stringResource(if (lines.size < total) R.string.result_copy_visible else R.string.result_copy_all),
          Modifier.padding(start = ButtonDefaults.IconSpacing),
        )
      }
    }
    if (result.partial) {
      Text(
        stringResource(R.string.result_partial),
        Modifier.padding(horizontal = Spacing.Screen),
        color = MaterialTheme.colorScheme.error,
      )
    }
    LazyColumn(state = listState, contentPadding = PaddingValues(bottom = Spacing.Screen)) {
      itemGroup(lines.indices.toList(), key = { it }) { index, shapes ->
        val line = lines[index]
        SegmentedListItem(
          selected = index == selected,
          onClick = {
            onSelect(index)
            actions.copy(line.text)
          },
          shapes = shapes,
          colors = ItemGroupDefaults.colors(),
          trailingContent = { ConfidenceChip(line.confidence) },
        ) {
          Text(line.text, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
        }
      }
    }
  }
}

@Composable
fun ConfidenceChip(confidence: Float, modifier: Modifier = Modifier) {
  val color = LocalConfidenceColors.current.of(confidence)
  Surface(modifier, shape = CircleShape, color = color.fill, contentColor = color.text) {
    Text(
      stringResource(R.string.result_confidence, (confidence * 100).roundToInt()),
      Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
      style = MaterialTheme.typography.labelMedium,
    )
  }
}
