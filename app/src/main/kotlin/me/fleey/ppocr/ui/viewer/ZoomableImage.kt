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

package me.fleey.ppocr.ui.viewer

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * At rest scale, horizontal swipes go to the enclosing pager and a vertical drag past
 * [dismissDistance] calls [onDismiss]. [onTap] receives unzoomed content coordinates.
 */
@Composable
fun ZoomableBox(
  onTap: (Offset) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  dismissDistance: Float = 400f,
  content: @Composable () -> Unit,
) {
  var scale by remember { mutableFloatStateOf(1f) }
  var offset by remember { mutableStateOf(Offset.Zero) }
  var size by remember { mutableStateOf(IntSize.Zero) }
  val drag = remember { Animatable(0f) }
  val scope = rememberCoroutineScope()
  val tap by rememberUpdatedState(onTap)

  fun clamp(o: Offset): Offset {
    val maxX = size.width * (scale - 1) / 2
    val maxY = size.height * (scale - 1) / 2
    return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
  }

  Box(
    modifier
      .onSizeChanged { size = it }
      .pointerInput(Unit) {
        awaitEachGesture {
          awaitFirstDown(requireUnconsumed = false)
          var dismissing = false
          var decided = false
          var travel = Offset.Zero
          do {
            val event = awaitPointerEvent()
            val zoom = event.calculateZoom()
            val pan = event.calculatePan()
            if (event.changes.size > 1 || scale > 1f) {
              scale = (scale * zoom).coerceIn(1f, MAX_SCALE)
              offset = clamp(offset + pan)
              event.changes.forEach { if (it.positionChanged()) it.consume() }
            } else {
              travel += pan
              if (!decided && travel.getDistance() > viewConfiguration.touchSlop) {
                decided = true
                dismissing = abs(travel.y) > abs(travel.x) * 1.5f
              }
              if (dismissing) {
                scope.launch { drag.snapTo(drag.value + pan.y) }
                event.changes.forEach { if (it.positionChanged()) it.consume() }
              }
            }
          } while (event.changes.any { it.pressed })
          if (scale <= 1f) offset = Offset.Zero
          if (dismissing) {
            if (abs(drag.value) > dismissDistance) onDismiss() else scope.launch { drag.animateTo(0f) }
          }
        }
      }
      .pointerInput(Unit) {
        detectTapGestures(
          onDoubleTap = { point ->
            if (scale > 1f) {
              scale = 1f
              offset = Offset.Zero
            } else {
              scale = DOUBLE_TAP_SCALE
              val center = Offset(size.width / 2f, size.height / 2f)
              offset = clamp((center - point) * (DOUBLE_TAP_SCALE - 1))
            }
          },
          onTap = { point ->
            val center = Offset(size.width / 2f, size.height / 2f)
            tap((point - center - offset) / scale + center)
          },
        )
      },
  ) {
    Box(
      Modifier.graphicsLayer {
        scaleX = scale * (1 - abs(drag.value) / 4000f)
        scaleY = scaleX
        translationX = offset.x
        translationY = offset.y + drag.value
        alpha = 1 - (abs(drag.value) / (dismissDistance * 3)).coerceAtMost(0.5f)
      },
    ) { content() }
  }
}

private const val MAX_SCALE = 6f
private const val DOUBLE_TAP_SCALE = 2.5f
