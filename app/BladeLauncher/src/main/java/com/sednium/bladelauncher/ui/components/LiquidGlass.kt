/*
 * Blade Launcher — True 4-Layer Liquid Glass System (Haze 2.0.0-alpha02)
 * Copyright (C) 2026 Sednium Technologies and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.sednium.bladelauncher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sednium.bladelauncher.setting.AllSettings
import com.sednium.bladelauncher.setting.enums.isLauncherInDarkTheme
import com.sednium.bladelauncher.ui.theme.BladeBrandColors
import com.sednium.bladelauncher.ui.theme.BladeElevation
import com.sednium.bladelauncher.ui.theme.BladeGlassTokens
import com.sednium.bladelauncher.ui.theme.BladeRadii
import com.sednium.bladelauncher.ui.theme.BladeStroke
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurDefaults
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.blurEffect
import dev.chrisbanes.haze.hazeEffect

/**
 * Provides the nearest backdrop [HazeState] to floating liquid-glass chrome and overlays.
 * Keep `Modifier.hazeSource(hazeState)` strictly on content behind glass surfaces (never nested).
 */
val LocalHazeState = compositionLocalOf<HazeState?> { null }

/**
 * Optical presets for Blade liquid-glass surfaces.
 */
enum class BladeGlassStyle {
    /** Floating navigation bar, top chrome, and pill toolbars. */
    Chrome,
    /** Dialogs, bottom sheets, menus, and transient overlays. */
    Overlay,
    /** High-density list cards (translucent depth + rim; avoids nested Haze blur cost). */
    Card
}

/**
 * True 4-layer liquid glass modifier for floating chrome and overlays:
 * 1. Live Haze 2.0.0-alpha02 backdrop blur (RenderEffect on API 31+).
 * 2. Multi-stop translucent gradient fallback via `fallbackTint` (pre-API 31 / blur off / no source).
 * 3. Directional asymmetric specular rim lighting (top-left bright highlight -> subtle shaded corner).
 * 4. Subtle inner top-edge luminous gradient sheen + soft directional depth shadow.
 *
 * Avoid placing an opaque `.background(...)` before this modifier so live backdrop blur stays visible.
 */
fun Modifier.liquidGlass(
    shape: Shape = BladeRadii.extraLargeShape,
    style: BladeGlassStyle = BladeGlassStyle.Chrome,
    hazeState: HazeState? = null,
    active: Boolean = false,
    blurEnabled: Boolean = true,
    elevation: Dp = when (style) {
        BladeGlassStyle.Chrome -> BladeElevation.chrome
        BladeGlassStyle.Overlay -> BladeElevation.overlay
        BladeGlassStyle.Card -> BladeElevation.card
    },
    accentColor: Color = BladeBrandColors.Orange,
    customBlurRadius: Dp? = null,
): Modifier = composed {
    val isDark = isLauncherInDarkTheme()
    val effectiveHazeState = hazeState ?: LocalHazeState.current
    val configuredBlur = AllSettings.backgroundBlur.state
    val canBlur = blurEnabled &&
        effectiveHazeState != null &&
        configuredBlur > 0 &&
        HazeBlurDefaults.blurEnabled()

    val blurRadius = customBlurRadius ?: when (style) {
        BladeGlassStyle.Chrome -> BladeGlassTokens.blurChrome
        BladeGlassStyle.Overlay -> BladeGlassTokens.blurOverlay
        BladeGlassStyle.Card -> BladeGlassTokens.blurCard
    }
    val noiseFactor = when (style) {
        BladeGlassStyle.Chrome -> BladeGlassTokens.noiseFactorChrome
        BladeGlassStyle.Overlay -> BladeGlassTokens.noiseFactorOverlay
        BladeGlassStyle.Card -> BladeGlassTokens.noiseFactorCard
    }
    val inputScale = remember(style) {
        val scale = when (style) {
            BladeGlassStyle.Chrome -> BladeGlassTokens.inputScaleChrome
            BladeGlassStyle.Overlay -> BladeGlassTokens.inputScaleOverlay
            BladeGlassStyle.Card -> BladeGlassTokens.inputScaleCard
        }
        HazeInputScale.Fixed(scale)
    }

    val baseTint = remember(isDark, active, accentColor) {
        val surface = if (isDark) BladeBrandColors.ObsidianSurface else BladeBrandColors.IvoryCanvas
        val alpha = if (isDark) BladeGlassTokens.darkTintAlpha else BladeGlassTokens.lightTintAlpha
        val tinted = if (active) {
            lerp(surface, accentColor, if (isDark) BladeGlassTokens.darkActiveTintAlpha else BladeGlassTokens.lightActiveTintAlpha)
        } else surface
        tinted.copy(alpha = alpha)
    }

    val fallbackColor = remember(isDark, active, accentColor) {
        val surface = if (isDark) BladeBrandColors.ObsidianElevated else BladeBrandColors.IvorySurface
        val tinted = if (active) lerp(surface, accentColor, if (isDark) 0.14f else 0.08f) else surface
        tinted.copy(alpha = if (isDark) BladeGlassTokens.darkFallbackStartAlpha else BladeGlassTokens.lightFallbackStartAlpha)
    }

    val fallbackBrush = remember(isDark, active, accentColor) {
        liquidGlassFillBrush(isDark = isDark, active = active, accentColor = accentColor, isCard = false)
    }

    val rimBrush = remember(isDark, active, accentColor) {
        liquidGlassRimBrush(isDark = isDark, active = active, accentColor = accentColor)
    }

    val sheenBrush = remember(isDark, active, accentColor) {
        liquidGlassSheenBrush(isDark = isDark, active = active, accentColor = accentColor)
    }

    val rimWidth = if (active) BladeStroke.rimActive else BladeStroke.rim

    val ambientShadow = remember(isDark, active, accentColor) {
        when {
            active -> accentColor.copy(alpha = BladeGlassTokens.shadowActiveOrangeAlpha)
            isDark -> Color.Black.copy(alpha = BladeGlassTokens.shadowDarkAmbientAlpha)
            else -> Color(0xFF1A140F).copy(alpha = BladeGlassTokens.shadowLightAmbientAlpha)
        }
    }
    val spotShadow = remember(isDark, active, accentColor) {
        when {
            active -> accentColor.copy(alpha = BladeGlassTokens.shadowActiveOrangeAlpha)
            isDark -> Color.Black.copy(alpha = BladeGlassTokens.shadowDarkSpotAlpha)
            else -> Color(0xFF1A140F).copy(alpha = BladeGlassTokens.shadowLightSpotAlpha)
        }
    }

    val base = this
        .then(
            if (elevation > 0.dp) {
                Modifier.shadow(
                    elevation = elevation,
                    shape = shape,
                    clip = false,
                    ambientColor = ambientShadow,
                    spotColor = spotShadow
                )
            } else Modifier
        )
        .clip(shape)

    val backdropLayer = if (canBlur && effectiveHazeState != null) {
        val colorEffects = remember(baseTint, isDark, active, accentColor) {
            buildList {
                add(HazeColorEffect.tint(baseTint, BlendMode.SrcOver))
                if (active) {
                    add(
                        HazeColorEffect.tint(
                            accentColor.copy(alpha = if (isDark) 0.10f else 0.06f),
                            BlendMode.Softlight
                        )
                    )
                } else {
                    add(
                        HazeColorEffect.tint(
                            Color.White.copy(alpha = if (isDark) 0.05f else 0.12f),
                            BlendMode.Softlight
                        )
                    )
                }
            }
        }
        base.hazeEffect(effectiveHazeState) {
            this.inputScale = inputScale
            blurEffect {
                this.blurEnabled = true
                this.blurRadius = blurRadius
                this.noiseFactor = noiseFactor
                this.backgroundColor = if (isDark) BladeBrandColors.ObsidianCanvas else BladeBrandColors.IvoryCanvas
                this.colorEffects = colorEffects
                this.fallbackTint = HazeColorEffect.tint(fallbackColor, BlendMode.SrcOver)
            }
        }
    } else {
        base.background(brush = fallbackBrush, shape = shape)
    }

    backdropLayer.specularGlassOverlay(
        shape = shape,
        rimBrush = rimBrush,
        sheenBrush = sheenBrush,
        rimWidth = rimWidth
    )
}

/**
 * Performance-safe liquid glass card modifier for dense scrolling lists (`LazyColumn`).
 * Applies multi-stop translucent Obsidian/Ivory gradient depth, inner top-edge luminous sheen,
 * and asymmetric specular rim lighting without stacking nested Haze blur passes.
 */
fun Modifier.liquidGlassCard(
    shape: Shape = BladeRadii.largeShape,
    active: Boolean = false,
    accentColor: Color = BladeBrandColors.Orange,
    drawFill: Boolean = true,
    elevation: Dp = 0.dp
): Modifier = composed {
    val isDark = isLauncherInDarkTheme()
    val fillBrush = remember(isDark, active, accentColor) {
        liquidGlassFillBrush(isDark = isDark, active = active, accentColor = accentColor, isCard = true)
    }
    val rimBrush = remember(isDark, active, accentColor) {
        liquidGlassRimBrush(isDark = isDark, active = active, accentColor = accentColor)
    }
    val sheenBrush = remember(isDark, active, accentColor) {
        liquidGlassSheenBrush(isDark = isDark, active = active, accentColor = accentColor)
    }
    val rimWidth = if (active) BladeStroke.rimActive else BladeStroke.rim

    this
        .then(
            if (elevation > 0.dp) {
                val shadowColor = if (active) {
                    accentColor.copy(alpha = 0.24f)
                } else if (isDark) {
                    Color.Black.copy(alpha = 0.34f)
                } else {
                    Color(0xFF1A140F).copy(alpha = 0.08f)
                }
                Modifier.shadow(
                    elevation = elevation,
                    shape = shape,
                    clip = false,
                    ambientColor = shadowColor,
                    spotColor = shadowColor
                )
            } else Modifier
        )
        .clip(shape)
        .then(if (drawFill) Modifier.background(fillBrush, shape) else Modifier)
        .specularGlassOverlay(
            shape = shape,
            rimBrush = rimBrush,
            sheenBrush = sheenBrush,
            rimWidth = rimWidth
        )
}

/**
 * Draws a luminous inner top-edge sheen behind content and a directional specular rim stroke on top.
 */
internal fun Modifier.specularGlassOverlay(
    shape: Shape,
    rimBrush: Brush,
    sheenBrush: Brush,
    rimWidth: Dp
): Modifier = this.drawWithContent {
    val sheenHeight = size.height * BladeGlassTokens.innerSheenHeightFraction
    if (sheenHeight > 0f && size.width > 0f) {
        drawRect(
            brush = sheenBrush,
            topLeft = Offset.Zero,
            size = Size(size.width, sheenHeight)
        )
    }
    drawContent()
    val strokePx = rimWidth.toPx()
    if (strokePx > 0f && size.width > strokePx && size.height > strokePx) {
        val outline = shape.createOutline(size, layoutDirection, this)
        drawOutline(
            outline = outline,
            brush = rimBrush,
            style = Stroke(width = strokePx)
        )
    }
}

/**
 * Multi-stop translucent diagonal gradient for glass fallback and non-blurring depth cards.
 */
internal fun liquidGlassFillBrush(
    isDark: Boolean,
    active: Boolean,
    accentColor: Color = BladeBrandColors.Orange,
    isCard: Boolean = false
): Brush {
    val startBase = if (isDark) Color(0xFF1B1F29) else BladeBrandColors.IvoryBright
    val endBase = if (isDark) BladeBrandColors.ObsidianSurface else BladeBrandColors.IvorySurface
    val startColor = if (active) lerp(startBase, accentColor, if (isDark) 0.16f else 0.10f) else startBase
    val endColor = if (active) lerp(endBase, accentColor, if (isDark) 0.08f else 0.05f) else endBase
    val startAlpha = when {
        isCard && isDark -> BladeGlassTokens.darkCardStartAlpha
        isCard -> BladeGlassTokens.lightCardStartAlpha
        isDark -> BladeGlassTokens.darkFallbackStartAlpha
        else -> BladeGlassTokens.lightFallbackStartAlpha
    }
    val endAlpha = when {
        isCard && isDark -> BladeGlassTokens.darkCardEndAlpha
        isCard -> BladeGlassTokens.lightCardEndAlpha
        isDark -> BladeGlassTokens.darkFallbackEndAlpha
        else -> BladeGlassTokens.lightFallbackEndAlpha
    }
    return Brush.linearGradient(
        colors = listOf(
            startColor.copy(alpha = startAlpha),
            endColor.copy(alpha = endAlpha)
        )
    )
}

/**
 * Directional asymmetric specular rim brush angled top-left -> bottom-right.
 * Bright lit white/warm edge tapers smoothly down to a soft opposing shadow rim.
 */
internal fun liquidGlassRimBrush(
    isDark: Boolean,
    active: Boolean,
    accentColor: Color = BladeBrandColors.Orange
): Brush {
    val litColor = if (active) {
        accentColor.copy(alpha = BladeGlassTokens.rimActiveOrangeAlpha)
    } else if (isDark) {
        Color.White.copy(alpha = BladeGlassTokens.rimTopLeftDark)
    } else {
        Color.White.copy(alpha = BladeGlassTokens.rimTopLeftLight)
    }
    val midColor = if (active) {
        lerp(Color.White, accentColor, 0.4f).copy(alpha = if (isDark) 0.16f else 0.28f)
    } else if (isDark) {
        Color.White.copy(alpha = BladeGlassTokens.rimMidDark)
    } else {
        Color.White.copy(alpha = BladeGlassTokens.rimMidLight)
    }
    val shadedColor = if (isDark) {
        Color.White.copy(alpha = BladeGlassTokens.rimBottomRightDark)
    } else {
        Color(0xFF171411).copy(alpha = BladeGlassTokens.rimBottomRightLight)
    }
    return Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to litColor,
            0.42f to midColor,
            1.0f to shadedColor
        )
    )
}

/**
 * Subtle inner top-edge luminous gradient sheen drawn behind foreground content.
 */
internal fun liquidGlassSheenBrush(
    isDark: Boolean,
    active: Boolean,
    accentColor: Color = BladeBrandColors.Orange
): Brush {
    val sheenColor = if (active) {
        lerp(Color.White, accentColor, 0.5f).copy(alpha = if (isDark) BladeGlassTokens.innerSheenDark + 0.04f else 0.26f)
    } else {
        Color.White.copy(alpha = if (isDark) BladeGlassTokens.innerSheenDark else BladeGlassTokens.innerSheenLight)
    }
    return Brush.verticalGradient(
        colors = listOf(sheenColor, Color.Transparent)
    )
}

/**
 * Reusable floating liquid-glass container for bars, sheets, overlays, and feature panels.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = BladeRadii.extraLargeShape,
    style: BladeGlassStyle = BladeGlassStyle.Chrome,
    hazeState: HazeState? = null,
    active: Boolean = false,
    blurEnabled: Boolean = true,
    elevation: Dp = when (style) {
        BladeGlassStyle.Chrome -> BladeElevation.chrome
        BladeGlassStyle.Overlay -> BladeElevation.overlay
        BladeGlassStyle.Card -> BladeElevation.card
    },
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Box(
            modifier = modifier
                .liquidGlass(
                    shape = shape,
                    style = style,
                    hazeState = hazeState,
                    active = active,
                    blurEnabled = blurEnabled,
                    elevation = elevation
                )
                .padding(contentPadding),
            contentAlignment = contentAlignment,
            content = content
        )
    }
}

/**
 * Capsule liquid-glass pill for chips, status badges, floating toolbars, and action buttons.
 */
@Composable
fun LiquidGlassPill(
    modifier: Modifier = Modifier,
    active: Boolean = false,
    hazeState: HazeState? = null,
    blurEnabled: Boolean = true,
    contentColor: Color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    LiquidGlassSurface(
        modifier = modifier,
        shape = BladeRadii.capsuleShape,
        style = BladeGlassStyle.Chrome,
        hazeState = hazeState,
        active = active,
        blurEnabled = blurEnabled,
        elevation = if (active) BladeElevation.card else BladeElevation.none,
        contentColor = contentColor,
        contentPadding = contentPadding,
        contentAlignment = contentAlignment,
        content = content
    )
}
