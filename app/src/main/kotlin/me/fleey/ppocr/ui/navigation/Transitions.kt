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

package me.fleey.ppocr.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigationevent.NavigationEvent

val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

@Composable
fun Modifier.sharedImage(key: String): Modifier {
  val shared = LocalSharedTransitionScope.current ?: return this
  val animated = LocalNavAnimatedContentScope.current
  return with(shared) { sharedElement(rememberSharedContentState("image-$key"), animated) }
}

// Transition specs cannot read MaterialTheme.motionScheme. Match its expressive springs.
private val spatial: FiniteAnimationSpec<IntOffset> = spring(dampingRatio = 0.9f, stiffness = 700f)
private val effects: FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 1600f)

private fun Int.shift() = this / 6

fun <T : Any> AnimatedContentTransitionScope<Scene<T>>.pushTransition() = ContentTransform(
  slideInHorizontally(spatial) { it.shift() } + fadeIn(effects),
  slideOutHorizontally(spatial) { -it.shift() } + fadeOut(effects),
)

fun <T : Any> AnimatedContentTransitionScope<Scene<T>>.popTransition() = ContentTransform(
  slideInHorizontally(spatial) { -it.shift() } + fadeIn(effects),
  slideOutHorizontally(spatial) { it.shift() } + fadeOut(effects),
  targetContentZIndex = -1f,
)

// Linear easing keeps the page under the finger during predictive back.
private const val GESTURE_MILLIS = 400
private val gestureMove: FiniteAnimationSpec<IntOffset> = tween(GESTURE_MILLIS, easing = LinearEasing)
private val gestureScale: FiniteAnimationSpec<Float> = tween(GESTURE_MILLIS, easing = LinearEasing)
private val gestureFade: FiniteAnimationSpec<Float> =
  tween(120, delayMillis = GESTURE_MILLIS - 120, easing = LinearEasing)

fun <T : Any> AnimatedContentTransitionScope<Scene<T>>.predictivePopTransition(edge: Int): ContentTransform {
  val away = if (edge == NavigationEvent.EDGE_RIGHT) -1 else 1
  return ContentTransform(
    slideInHorizontally(gestureMove) { -it / 10 },
    scaleOut(gestureScale, targetScale = 0.9f) + slideOutHorizontally(gestureMove) { away * it / 10 } + fadeOut(
      gestureFade,
    ),
    targetContentZIndex = -1f,
  )
}

fun <T : Any> exitCornersDecorator(): NavEntryDecorator<T> = NavEntryDecorator { entry ->
  val radius by LocalNavAnimatedContentScope.current.transition.animateDp(label = "corners") {
    if (it == EnterExitState.PostExit) 32.dp else 0.dp
  }
  Box(Modifier.graphicsLayer { shape = RoundedCornerShape(radius); clip = radius > 0.dp }) { entry.Content() }
}

/** For pages with their own exit gesture, where a slide would fight the gesture's offset. */
fun AnimatedContentTransitionScope<Scene<*>>.fadeTransition() =
  ContentTransform(fadeIn(effects), fadeOut(effects), targetContentZIndex = -1f)
