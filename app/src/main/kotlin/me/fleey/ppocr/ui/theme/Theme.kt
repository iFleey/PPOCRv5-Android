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

package me.fleey.ppocr.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import me.fleey.ppocr.data.ThemeMode

@Immutable
data class ConfidenceTone(val fill: Color, val text: Color = Color.Black)

@Immutable
data class ConfidenceColors(val high: ConfidenceTone, val medium: ConfidenceTone, val low: ConfidenceTone) {
  fun of(confidence: Float): ConfidenceTone = when {
    confidence >= HIGH -> high
    confidence >= MEDIUM -> medium
    else -> low
  }

  private companion object {
    const val HIGH = 0.85f
    const val MEDIUM = 0.6f
  }
}

private val LightConfidence = ConfidenceColors(
  ConfidenceTone(Color(0xFF2E7D32), Color.White),
  ConfidenceTone(Color(0xFFB26A00)),
  ConfidenceTone(Color(0xFFC62828), Color.White),
)
private val DarkConfidence = ConfidenceColors(
  ConfidenceTone(Color(0xFF81C784)), ConfidenceTone(Color(0xFFFFCA28)), ConfidenceTone(Color(0xFFEF9A9A)),
)
val LocalConfidenceColors = staticCompositionLocalOf { LightConfidence }

private val LightScheme = lightColorScheme(
  primary = Color(0xFF3557A8),
  onPrimary = Color.White,
  primaryContainer = Color(0xFFDAE2FF),
  onPrimaryContainer = Color(0xFF001848),
  secondary = Color(0xFF575E71),
  secondaryContainer = Color(0xFFDCE2F9),
  onSecondaryContainer = Color(0xFF141B2C),
  tertiary = Color(0xFF715573),
  tertiaryContainer = Color(0xFFFBD7FC),
  onTertiaryContainer = Color(0xFF29132D),
)

private val DarkScheme = darkColorScheme(
  primary = Color(0xFFB1C5FF),
  onPrimary = Color(0xFF002B73),
  primaryContainer = Color(0xFF173F8F),
  onPrimaryContainer = Color(0xFFDAE2FF),
  secondary = Color(0xFFC0C6DC),
  secondaryContainer = Color(0xFF3F4759),
  onSecondaryContainer = Color(0xFFDCE2F9),
  tertiary = Color(0xFFDEBCDF),
  tertiaryContainer = Color(0xFF583E5B),
  onTertiaryContainer = Color(0xFFFBD7FC),
)

@Composable
fun PpocrTheme(themeMode: ThemeMode, dynamicColor: Boolean, content: @Composable () -> Unit) {
  val dark = when (themeMode) {
    ThemeMode.System -> isSystemInDarkTheme()
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
  }
  val context = LocalContext.current
  val colors = when {
    dynamicColor && dark -> dynamicDarkColorScheme(context)
    dynamicColor -> dynamicLightColorScheme(context)
    dark -> DarkScheme
    else -> LightScheme
  }
  CompositionLocalProvider(LocalConfidenceColors provides if (dark) DarkConfidence else LightConfidence) {
    MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive(), content = content)
  }
}
