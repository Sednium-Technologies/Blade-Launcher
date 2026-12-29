/*
 * Blade Launcher — Sednium Design System Tokens
 * Copyright (C) 2026 Sednium Technologies and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.sednium.bladelauncher.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Core Sednium Orange brand palette and Obsidian / Ivory tonal primitives.
 * Contrast pairs are verified against WCAG AA (>= 4.5:1 for normal text).
 */
object BladeBrandColors {
    // Sednium Orange accent family
    val Orange = Color(0xFFFF6B1A)          // Primary vivid accent (dark theme, fills, glows)
    val OrangeStrong = Color(0xFFFF5A00)    // Pressed / high-emphasis fill
    val OrangeSoft = Color(0xFFFF8C4C)      // Secondary / subtle highlight on Obsidian
    val OrangeInk = Color(0xFF120802)       // Dark ink on #FF6B1A (6.94:1) / #FF5A00 (6.33:1)
    val OrangeLightText = Color(0xFFB03900) // Accessible orange text/primary on Ivory (4.54–5.77:1)
    val OrangeContainerDark = Color(0xFF3A1908)
    val OnOrangeContainerDark = Color(0xFFFFD8C2)
    val OrangeContainerLight = Color(0xFFFFE0CF)
    val OnOrangeContainerLight = Color(0xFF381200)

    // Dark Theme — Deep Obsidian / Carbon tonal ladder (Default)
    val ObsidianLowest = Color(0xFF07080B)
    val ObsidianCanvas = Color(0xFF0A0B0E)
    val ObsidianSurface = Color(0xFF12141A)
    val ObsidianElevated = Color(0xFF171A22)
    val ObsidianHigh = Color(0xFF1D212B)
    val ObsidianHighest = Color(0xFF252A36)
    val ObsidianBright = Color(0xFF2B303E)
    val ObsidianOutline = Color(0xFF8A847C)
    val ObsidianOutlineVariant = Color(0xFF2C303A)

    val DarkTextPrimary = Color(0xFFF7F5F2)
    val DarkTextSecondary = Color(0xFFA6A29C)
    val DarkTextMuted = Color(0xFF706C66)

    // Light Theme — Warm Ivory tonal ladder
    val IvoryLowest = Color(0xFFFFFFFF)
    val IvoryCanvas = Color(0xFFFAF8F5)
    val IvoryLow = Color(0xFFF6F2ED)
    val IvorySurface = Color(0xFFF3EFEA)
    val IvoryElevated = Color(0xFFECE7E0)
    val IvoryHigh = Color(0xFFE4DDD4)
    val IvoryHighest = Color(0xFFDCD4CA)
    val IvoryBright = Color(0xFFFDFBF8)
    val IvoryOutline = Color(0xFF7D7369)
    val IvoryOutlineVariant = Color(0xFFD5CBC0)

    val LightTextPrimary = Color(0xFF171411)
    val LightTextSecondary = Color(0xFF575049)
    val LightTextMuted = Color(0xFF736A61)
}

/**
 * Semantic status colors for hardware probes, compatibility badges, and runtime states.
 */
object BladeSemanticColors {
    val SuccessDark = Color(0xFF4ADE80)
    val SuccessLight = Color(0xFF15803D)
    val WarningDark = Color(0xFFFBBF24)
    val WarningLight = Color(0xFFB45309)
    val ErrorDark = Color(0xFFFF8F83)
    val ErrorLight = Color(0xFFBA1A1A)
    val InfoDark = Color(0xFF68C7F0)
    val InfoLight = Color(0xFF006587)
}

/**
 * Unified 4dp-grid spacing scale.
 */
object BladeSpacing {
    val xxs: Dp = 2.dp
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 20.dp
    val xxl: Dp = 24.dp
    val xxxl: Dp = 32.dp

    val screenHorizontal: Dp = 16.dp
    val sectionGap: Dp = 16.dp
    val cardPadding: Dp = 16.dp
    val floatingNavClearance: Dp = 96.dp
}

/**
 * Consistent corner radii & shared shapes for cards, dialogs, pills, and floating chrome.
 */
object BladeRadii {
    val xs: Dp = 8.dp
    val sm: Dp = 12.dp
    val md: Dp = 16.dp
    val lg: Dp = 20.dp
    val xl: Dp = 28.dp
    val capsule: Dp = 999.dp

    val xsShape = RoundedCornerShape(xs)
    val smallShape = RoundedCornerShape(sm)
    val mediumShape = RoundedCornerShape(md)
    val largeShape = RoundedCornerShape(lg)
    val extraLargeShape = RoundedCornerShape(xl)
    val capsuleShape = CircleShape
}

/**
 * Hairline and specular glass rim stroke widths.
 */
object BladeStroke {
    val hairline: Dp = 0.75.dp
    val rim: Dp = 1.dp
    val rimActive: Dp = 1.25.dp
    val focus: Dp = 2.dp
}

/**
 * Elevation hierarchy for cards, floating navigation chrome, and modal overlays.
 */
object BladeElevation {
    val none: Dp = 0.dp
    val card: Dp = 4.dp
    val floating: Dp = 10.dp
    val chrome: Dp = 14.dp
    val overlay: Dp = 18.dp
}

/**
 * Tuned optical parameters for the 4-layer liquid glass system (Haze 2.0.0-alpha02).
 */
object BladeGlassTokens {
    val blurChrome: Dp = 24.dp
    val blurOverlay: Dp = 18.dp
    val blurCard: Dp = 14.dp

    const val noiseFactorChrome: Float = 0.07f
    const val noiseFactorOverlay: Float = 0.06f
    const val noiseFactorCard: Float = 0.05f

    const val inputScaleChrome: Float = 0.75f
    const val inputScaleOverlay: Float = 0.70f
    const val inputScaleCard: Float = 0.68f

    // Translucent glass tint alphas (live Haze blur)
    const val darkTintAlpha: Float = 0.56f
    const val lightTintAlpha: Float = 0.72f
    const val darkActiveTintAlpha: Float = 0.14f
    const val lightActiveTintAlpha: Float = 0.10f

    // Fallback multi-stop gradient alphas (pre-API 31 / blur off / no haze source)
    const val darkFallbackStartAlpha: Float = 0.90f
    const val darkFallbackEndAlpha: Float = 0.84f
    const val lightFallbackStartAlpha: Float = 0.94f
    const val lightFallbackEndAlpha: Float = 0.88f

    // Card depth fill alphas (non-blurring list cards)
    const val darkCardStartAlpha: Float = 0.96f
    const val darkCardEndAlpha: Float = 0.92f
    const val lightCardStartAlpha: Float = 0.98f
    const val lightCardEndAlpha: Float = 0.94f

    // Directional asymmetric specular rim lighting (top-left -> bottom-right)
    const val rimTopLeftDark: Float = 0.42f
    const val rimMidDark: Float = 0.10f
    const val rimBottomRightDark: Float = 0.05f
    const val rimTopLeftLight: Float = 0.72f
    const val rimMidLight: Float = 0.22f
    const val rimBottomRightLight: Float = 0.08f
    const val rimActiveOrangeAlpha: Float = 0.42f

    // Inner top-edge luminous gradient sheen
    const val innerSheenDark: Float = 0.11f
    const val innerSheenLight: Float = 0.36f
    const val innerSheenHeightFraction: Float = 0.42f

    // Soft directional depth shadow tints
    const val shadowDarkAmbientAlpha: Float = 0.48f
    const val shadowDarkSpotAlpha: Float = 0.55f
    const val shadowLightAmbientAlpha: Float = 0.12f
    const val shadowLightSpotAlpha: Float = 0.16f
    const val shadowActiveOrangeAlpha: Float = 0.32f
}
