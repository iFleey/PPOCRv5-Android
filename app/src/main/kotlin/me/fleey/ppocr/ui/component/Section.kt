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

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource

@Composable
fun Section(
  title: String?,
  modifier: Modifier = Modifier,
  supporting: String? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  Column(modifier
    .fillMaxWidth()
    .padding(horizontal = Spacing.Screen)) {
    if (title != null) SectionTitle(title) else Spacer(Modifier.height(Spacing.Section))
    content()
    supporting?.let {
      Text(
        it,
        Modifier.padding(start = Spacing.Title, top = Spacing.Title),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
  Text(
    text,
    modifier.padding(start = Spacing.Title, top = Spacing.Section, bottom = Spacing.Title),
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

fun LazyListScope.sectionTitle(@StringRes text: Int) = item(contentType = "title") {
  SectionTitle(stringResource(text), Modifier.padding(horizontal = Spacing.Screen))
}
