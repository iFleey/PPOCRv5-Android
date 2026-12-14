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

package me.fleey.ppocr.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.fleey.ppocr.ui.icon.AppIcons

object ItemGroupDefaults {
  @Composable
  fun colors(): ListItemColors = ListItemDefaults.segmentedColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
  )
}

class ItemGroupScope internal constructor() {
  internal val items = ArrayList<@Composable (ListItemShapes) -> Unit>()

  fun item(content: @Composable (shapes: ListItemShapes) -> Unit) {
    items += content
  }
}

@Composable
fun ItemGroup(modifier: Modifier = Modifier, content: ItemGroupScope.() -> Unit) {
  val items = ItemGroupScope().apply(content).items
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
    items.forEachIndexed { index, item -> item(ListItemDefaults.segmentedShapes(index, items.size)) }
  }
}

fun <T> LazyListScope.itemGroup(
  items: List<T>,
  key: (T) -> Any,
  contentType: Any? = null,
  content: @Composable LazyItemScope.(item: T, shapes: ListItemShapes) -> Unit,
) = itemsIndexed(items, key = { _, item -> key(item) }, contentType = { _, _ -> contentType }) { index, item ->
  Row(
    Modifier
      .animateItem()
      .padding(horizontal = Spacing.Screen)
      .padding(top = if (index > 0) ListItemDefaults.SegmentedGap else 0.dp),
  ) {
    content(item, ListItemDefaults.segmentedShapes(index, items.size))
  }
}

@Composable
fun SwitchRow(
  shapes: ListItemShapes,
  title: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  summary: String? = null,
  icon: ImageVector? = null,
) {
  SegmentedListItem(
    onClick = { onCheckedChange(!checked) },
    shapes = shapes,
    modifier = Modifier.semantics(mergeDescendants = true) { role = Role.Switch },
    colors = ItemGroupDefaults.colors(),
    leadingContent = icon?.let { { Icon(it, contentDescription = null) } },
    supportingContent = summary?.let { { Text(it) } },
    trailingContent = { Switch(checked = checked, onCheckedChange = null) },
  ) { Text(title) }
}

@Composable
fun LinkRow(
  shapes: ListItemShapes,
  title: String,
  onClick: () -> Unit,
  summary: String? = null,
  icon: ImageVector? = null,
  trailing: ImageVector? = AppIcons.ChevronRight,
) {
  SegmentedListItem(
    onClick = onClick,
    shapes = shapes,
    colors = ItemGroupDefaults.colors(),
    leadingContent = icon?.let { { Icon(it, contentDescription = null) } },
    supportingContent = summary?.let { { Text(it) } },
    trailingContent = trailing?.let { { Icon(it, contentDescription = null) } },
  ) { Text(title) }
}

@Composable
fun RadioRow(
  shapes: ListItemShapes,
  title: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  supporting: @Composable (() -> Unit)? = null,
  trailing: @Composable (() -> Unit)? = null,
) {
  SegmentedListItem(
    selected = selected,
    onClick = onClick,
    shapes = shapes,
    modifier = modifier,
    colors = ItemGroupDefaults.colors(),
    leadingContent = { RadioButton(selected = selected, onClick = null) },
    supportingContent = supporting,
    trailingContent = trailing,
  ) { Text(title) }
}

@Composable
fun SliderRow(
  shapes: ListItemShapes,
  title: String,
  value: Float,
  format: @Composable (Float) -> String,
  onValueChange: (Float) -> Unit,
  range: ClosedFloatingPointRange<Float>,
  steps: Int,
  summary: String? = null,
) {
  val state = rememberSliderState(value, steps, range)
  LaunchedEffect(value) { state.value = value }
  SegmentedListItem(
    shapes = shapes,
    colors = ItemGroupDefaults.colors(),
    supportingContent = {
      Column {
        summary?.let { Text(it) }
        Slider(state, onValueChange = { state.value = it }, onValueChangeFinished = { onValueChange(state.value) })
      }
    },
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(title, Modifier.weight(1f))
      Text(format(state.value), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
  }
}
