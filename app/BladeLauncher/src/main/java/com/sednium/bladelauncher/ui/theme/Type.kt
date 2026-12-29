/*
 * Zalith Launcher 2
 * Copyright (C) 2025 MovTery <movtery228@qq.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.sednium.bladelauncher.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.sednium.bladelauncher.R

val urbanistFontFamily = FontFamily(
    Font(R.font.urbanist_regular, FontWeight.Normal),
    Font(R.font.urbanist_medium, FontWeight.Medium),
    Font(R.font.urbanist_semibold, FontWeight.SemiBold),
    Font(R.font.urbanist_bold, FontWeight.Bold),
    Font(R.font.urbanist_extrabold, FontWeight.ExtraBold)
)

/**
 * Enables tabular lining numerals for aligned RAM, FPS, speed, progress, and version readouts.
 */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

private val defaultTypography = Typography()
val AppTypography = Typography(
    displayLarge = defaultTypography.displayLarge.copy(
        fontFamily = urbanistFontFamily,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.5).sp
    ),
    displayMedium = defaultTypography.displayMedium.copy(
        fontFamily = urbanistFontFamily,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp
    ),
    displaySmall = defaultTypography.displaySmall.copy(
        fontFamily = urbanistFontFamily,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp
    ),
    headlineLarge = defaultTypography.headlineLarge.copy(
        fontFamily = urbanistFontFamily,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.25).sp
    ),
    headlineMedium = defaultTypography.headlineMedium.copy(
        fontFamily = urbanistFontFamily,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.15).sp
    ),
    headlineSmall = defaultTypography.headlineSmall.copy(
        fontFamily = urbanistFontFamily,
        fontWeight = FontWeight.SemiBold
    ),
    titleLarge = defaultTypography.titleLarge.copy(
        fontFamily = urbanistFontFamily,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.1).sp
    ),
    titleMedium = defaultTypography.titleMedium.copy(
        fontFamily = urbanistFontFamily,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp
    ),
    titleSmall = defaultTypography.titleSmall.copy(
        fontFamily = urbanistFontFamily,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp
    ),
    bodyLarge = defaultTypography.bodyLarge.copy(
        fontFamily = urbanistFontFamily,
        fontWeight = FontWeight.Normal,
        lineHeight = 23.sp
    ),
    bodyMedium = defaultTypography.bodyMedium.copy(
        fontFamily = urbanistFontFamily,
        fontWeight = FontWeight.Normal,
        lineHeight = 20.sp
    ),
    bodySmall = defaultTypography.bodySmall.copy(
        fontFamily = urbanistFontFamily,
        fontWeight = FontWeight.Normal,
        lineHeight = 16.sp
    ),
    labelLarge = defaultTypography.labelLarge.copy(
        fontFamily = urbanistFontFamily,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp
    ),
    labelMedium = defaultTypography.labelMedium.copy(
        fontFamily = urbanistFontFamily,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp
    ),
    labelSmall = defaultTypography.labelSmall.copy(
        fontFamily = urbanistFontFamily,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.25.sp
    )
)
