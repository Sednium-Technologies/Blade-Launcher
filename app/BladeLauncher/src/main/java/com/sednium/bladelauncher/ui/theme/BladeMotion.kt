/*
 * Blade Launcher — Sednium Motion System
 * Copyright (C) 2026 Sednium Technologies and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.sednium.bladelauncher.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Shared interruptible springs and transition helpers respecting system reduce-motion settings.
 */
object BladeMotion {
    const val TapScale: Float = 0.95f
    const val PressAlpha: Float = 0.88f

    const val SnappyDurationMs: Int = 180
    const val StandardDurationMs: Int = 260
    const val EmphasizedDurationMs: Int = 340

    fun <T> snappySpring(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.82f,
        stiffness = 520f
    )

    fun <T> morphSpring(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.78f,
        stiffness = 380f
    )

    fun <T> sheetSpring(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.86f,
        stiffness = 340f
    )

    fun contentSizeSpring(): FiniteAnimationSpec<IntSize> = spring(
        dampingRatio = 0.80f,
        stiffness = 380f
    )

    fun <T> maybeSpring(
        reduceMotion: Boolean,
        spec: FiniteAnimationSpec<T> = morphSpring()
    ): FiniteAnimationSpec<T> = if (reduceMotion) snap() else spec

    fun tabEnter(reduceMotion: Boolean): EnterTransition {
        if (reduceMotion) return fadeIn(animationSpec = tween(durationMillis = 80))
        return fadeIn(animationSpec = tween(SnappyDurationMs, easing = FastOutSlowInEasing)) +
            slideInVertically(
                animationSpec = morphSpring<IntOffset>(),
                initialOffsetY = { (it * 0.04f).toInt() }
            )
    }

    fun tabExit(reduceMotion: Boolean): ExitTransition {
        if (reduceMotion) return fadeOut(animationSpec = tween(durationMillis = 60))
        return fadeOut(animationSpec = tween(140, easing = FastOutSlowInEasing))
    }

    fun screenEnter(forward: Boolean, reduceMotion: Boolean): EnterTransition {
        if (reduceMotion) return fadeIn(animationSpec = tween(durationMillis = 80))
        val sign = if (forward) 1 else -1
        return fadeIn(animationSpec = tween(StandardDurationMs, easing = FastOutSlowInEasing)) +
            slideInHorizontally(
                animationSpec = morphSpring<IntOffset>(),
                initialOffsetX = { sign * (it * 0.08f).toInt() }
            ) +
            scaleIn(
                initialScale = 0.985f,
                animationSpec = morphSpring()
            )
    }

    fun screenExit(forward: Boolean, reduceMotion: Boolean): ExitTransition {
        if (reduceMotion) return fadeOut(animationSpec = tween(durationMillis = 60))
        val sign = if (forward) -1 else 1
        return fadeOut(animationSpec = tween(SnappyDurationMs, easing = FastOutSlowInEasing)) +
            slideOutHorizontally(
                animationSpec = snappySpring<IntOffset>(),
                targetOffsetX = { sign * (it * 0.05f).toInt() }
            )
    }

    fun modalEnter(reduceMotion: Boolean): EnterTransition {
        if (reduceMotion) return fadeIn(animationSpec = tween(durationMillis = 80))
        return fadeIn(animationSpec = tween(SnappyDurationMs, easing = FastOutSlowInEasing)) +
            scaleIn(
                initialScale = 0.94f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = 400f
                )
            )
    }

    fun modalExit(reduceMotion: Boolean): ExitTransition {
        if (reduceMotion) return fadeOut(animationSpec = tween(durationMillis = 60))
        return fadeOut(animationSpec = tween(140, easing = FastOutSlowInEasing)) +
            scaleOut(
                targetScale = 0.96f,
                animationSpec = snappySpring()
            )
    }
}

/**
 * Checks whether the user disabled system animations (ANIMATOR_DURATION_SCALE == 0f).
 * Refreshes automatically when returning from Accessibility / Developer Options.
 */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var reduceMotion by remember(context) { mutableStateOf(isReduceMotionEnabled(context)) }

    DisposableEffect(context, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reduceMotion = isReduceMotionEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    return reduceMotion
}

private fun isReduceMotionEnabled(context: Context): Boolean {
    return runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    }.getOrDefault(false)
}
