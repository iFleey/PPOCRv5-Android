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

package me.fleey.ppocr.ui.camera

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import me.fleey.ppocr.R
import me.fleey.ppocr.ocr.OcrResult
import me.fleey.ppocr.ui.icon.AppIcons
import me.fleey.ppocr.ui.settings.acceleratorLabel
import java.util.Locale

@Composable
fun PerformancePanel(performance: Performance, result: OcrResult?, modifier: Modifier = Modifier) {
  var expanded by rememberSaveable { mutableStateOf(false) }
  val locale: Locale = LocalConfiguration.current.locales[0]
  fun format(value: Float) = String.format(locale, "%.1f", value)

  Surface(
    onClick = { expanded = !expanded },
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f),
    modifier = modifier.animateContentSize(),
  ) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(AppIcons.Speed, contentDescription = null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Row(verticalAlignment = Alignment.Bottom) {
          Text(
            format(performance.readsPerSecond),
            style = MaterialTheme.typography.titleLarge,
            fontFamily = FontFamily.Monospace,
          )
          Text(
            stringResource(R.string.performance_rate),
            Modifier.padding(start = 4.dp, bottom = 3.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        performance.accelerator?.let { accelerator ->
          Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
              Icon(AppIcons.Chip, contentDescription = null, Modifier.size(14.dp))
              Text(
                stringResource(R.string.performance_device, acceleratorLabel(accelerator)),
                Modifier.padding(start = 4.dp),
                style = MaterialTheme.typography.labelMedium,
              )
            }
          }
        }
        Icon(
          AppIcons.ExpandMore,
          contentDescription = stringResource(R.string.performance_details),
          Modifier
            .size(20.dp)
            .rotate(if (expanded) 180f else 0f),
        )
      }
      AnimatedVisibility(expanded) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(16.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
          maxItemsInEachRow = 2,
        ) {
          Metric(
            stringResource(R.string.performance_detect),
            stringResource(R.string.performance_ms, format(performance.detectMillis)),
          )
          Metric(
            stringResource(R.string.performance_recognize),
            stringResource(R.string.performance_ms, format(performance.recognizeMillis)),
          )
          Metric(
            stringResource(R.string.performance_total),
            stringResource(R.string.performance_ms, format(performance.totalMillis)),
          )
          Metric(stringResource(R.string.performance_lines), (result?.lines?.size ?: 0).toString())
        }
      }
    }
  }
}

@Composable
private fun Metric(label: String, value: String) {
  Column(Modifier.widthIn(min = 88.dp)) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Monospace)
  }
}
