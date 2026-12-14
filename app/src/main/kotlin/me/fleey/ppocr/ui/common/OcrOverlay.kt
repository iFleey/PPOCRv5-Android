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

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotateRad
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.fleey.ppocr.data.OverlayStyle
import me.fleey.ppocr.ocr.OcrResult
import me.fleey.ppocr.ocr.TextLine
import me.fleey.ppocr.ui.theme.ConfidenceTone
import me.fleey.ppocr.ui.theme.LocalConfidenceColors
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun OcrResult?.visibleLines(style: OverlayStyle): List<TextLine> = remember(this, style.minConfidence) {
  this?.lines?.filter { it.confidence >= style.minConfidence }.orEmpty()
}

/** Line positions for an image drawn centered in [size] with [contentScale]. */
class OverlayGeometry(
  result: OcrResult,
  lines: List<TextLine>,
  size: Size,
  contentScale: ContentScale,
  mirrored: Boolean,
) {
  /** Screen corners per line, clockwise from the start of the text: x0, y0, ... x3, y3. */
  val quads: List<FloatArray>

  init {
    val source = Size(result.width.toFloat(), result.height.toFloat())
    val scale = if (source.isEmpty()) null else contentScale.computeScaleFactor(source, size)
    quads = if (scale == null) emptyList() else {
      val dx = (size.width - source.width * scale.scaleX) / 2
      val dy = (size.height - source.height * scale.scaleY) / 2
      lines.map { line ->
        val c = line.corners
        val q = FloatArray(8) { k -> if (k % 2 == 0) dx + c[k] * scale.scaleX else dy + c[k] * scale.scaleY }
        if (mirrored) {
          for (k in 0 until 8 step 2) q[k] = size.width - q[k]
          // Mirroring reverses the winding; swap corners so the text still starts at corner 0.
          floatArrayOf(q[2], q[3], q[0], q[1], q[6], q[7], q[4], q[5])
        } else {
          q
        }
      }
    }
  }

  fun hit(point: Offset): Int? = quads.indexOfLast { contains(it, point) }.takeIf { it >= 0 }

  private fun contains(q: FloatArray, p: Offset): Boolean {
    var inside = false
    var j = 3
    for (i in 0 until 4) {
      val [xi, yi] = q[2 * i] to q[2 * i + 1]
      val [xj, yj] = q[2 * j] to q[2 * j + 1]
      if ((yi > p.y) != (yj > p.y) && p.x < (xj - xi) * (p.y - yi) / (yj - yi) + xi) inside = !inside
      j = i
    }
    return inside
  }
}

/** [selected] indexes the filtered [lines] list. */
@Composable
fun OcrOverlay(
  result: OcrResult?,
  lines: List<TextLine>,
  style: OverlayStyle,
  contentScale: ContentScale,
  modifier: Modifier = Modifier,
  mirrored: Boolean = false,
  selected: Int? = null,
) {
  if (result == null || lines.isEmpty()) return
  val confidence = LocalConfidenceColors.current
  val surface = MaterialTheme.colorScheme.surface
  val onSurface = MaterialTheme.colorScheme.onSurface
  val measurer = rememberTextMeasurer(cacheSize = 128)
  Spacer(
    modifier.drawWithCache {
      val geometry = OverlayGeometry(result, lines, size, contentScale, mirrored)
      val stroke = Stroke(width = 1.5.dp.toPx())
      val badgeStyle = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
      val badgePad = 3.dp.toPx()
      val badgeGap = 1.dp.toPx()
      // Earlier lines take priority when badges overlap.
      val placed = ArrayList<Rect>()
      val labels = geometry.quads.mapIndexed { i, q ->
        val line = lines[i]
        val color = confidence.of(line.confidence)
        val path = Path().apply {
          moveTo(q[0], q[1])
          for (k in 2 until 8 step 2) lineTo(q[k], q[k + 1])
          close()
        }
        val width = hypot(q[2] - q[0], q[3] - q[1])
        val height = hypot(q[6] - q[0], q[7] - q[1])
        val text = if (style.showText && height >= 6.dp.toPx()) {
          val measured = measurer.measure(
            line.text,
            TextStyle(fontSize = (height * 0.7f).toSp(), color = onSurface),
            softWrap = false,
            maxLines = 1,
          )
          measured to minOf(1f, width * 0.94f / measured.size.width.coerceAtLeast(1))
        } else {
          null
        }
        val badge = if (style.showConfidence) {
          measurer.measure("${(line.confidence * 100).roundToInt()}%", badgeStyle).takeIf {
            val h = it.size.height
            val rect = Rect(q[0], q[1] - h - badgeGap, q[0] + it.size.width + badgePad * 2, q[1] - badgeGap)
            placed.none(rect::overlaps).also { free -> if (free) placed += rect }
          }
        } else {
          null
        }
        Label(path, color, q, atan2(q[3] - q[1], q[2] - q[0]), text?.first, text?.second ?: 1f, badge)
      }

      onDrawBehind {
        labels.forEachIndexed { i, label ->
          val isSelected = i == selected
          val fillAlpha = when {
            isSelected -> 0.55f
            label.text != null -> 0.78f
            else -> 0.18f
          }
          drawPath(
            label.path,
            if (label.text != null && !isSelected) surface.copy(alpha = fillAlpha) else label.color.fill.copy(alpha = fillAlpha),
          )
          drawPath(label.path, label.color.fill, style = if (isSelected) Stroke(width = stroke.width * 2) else stroke)
          val q = label.corners
          label.text?.let { text ->
            val cx = (q[0] + q[2] + q[4] + q[6]) / 4
            val cy = (q[1] + q[3] + q[5] + q[7]) / 4
            rotateRad(label.angle, Offset(cx, cy)) {
              scale(label.textScale, 1f, Offset(cx, cy)) {
                drawText(text, topLeft = Offset(cx - text.size.width / 2f, cy - text.size.height / 2f))
              }
            }
          }
          label.badge?.let { badge ->
            val w = badge.size.width + badgePad * 2
            val h = badge.size.height.toFloat()
            rotateRad(label.angle, Offset(q[0], q[1])) {
              translate(q[0], q[1] - h - badgeGap) {
                drawRoundRect(label.color.fill, size = Size(w, h), cornerRadius = CornerRadius(h / 2))
                drawText(badge, color = label.color.text, topLeft = Offset(badgePad, 0f))
              }
            }
          }
        }
      }
    },
  )
}

private class Label(
  val path: Path,
  val color: ConfidenceTone,
  val corners: FloatArray,
  val angle: Float,
  val text: TextLayoutResult?,
  val textScale: Float,
  val badge: TextLayoutResult?,
)
