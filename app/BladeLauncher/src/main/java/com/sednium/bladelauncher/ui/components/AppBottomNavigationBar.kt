/*
 * Zalith Launcher 2
 * Copyright (C) 2025 MovTery <movtery228@qq.com> and contributors
 * Blade Launcher Liquid-Glass Navigation Bar
 * Copyright (C) 2026 Sednium Technologies and contributors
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

package com.sednium.bladelauncher.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sednium.bladelauncher.R
import com.sednium.bladelauncher.setting.enums.isLauncherInDarkTheme
import com.sednium.bladelauncher.ui.screens.TitledNavKey
import com.sednium.bladelauncher.ui.screens.content.elements.CategoryItem
import com.sednium.bladelauncher.ui.theme.BladeElevation
import com.sednium.bladelauncher.ui.theme.BladeMotion
import com.sednium.bladelauncher.ui.theme.BladeRadii
import com.sednium.bladelauncher.ui.theme.BladeStroke
import com.sednium.bladelauncher.ui.theme.rememberReduceMotion
import dev.chrisbanes.haze.HazeState

/**
 * Floating morphing liquid-glass capsule bottom navigation dock.
 * Displays up to [primaryCount] primary destinations plus a "More" overflow sheet when needed.
 *
 * Pass the scrolling content's [hazeState] (strictly from a sibling behind this dock)
 * for live backdrop refraction.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBottomNavigationBar(
    items: List<CategoryItem>,
    currentKey: TitledNavKey?,
    onNavigate: (TitledNavKey) -> Unit,
    modifier: Modifier = Modifier,
    primaryCount: Int = 4,
    hazeState: HazeState? = null
) {
    val primaryItems = items.take(primaryCount)
    val overflowItems = items.drop(primaryCount)
    val isOverflowSelected = overflowItems.any { it.key == currentKey }
    val reduceMotion = rememberReduceMotion()
    val haptic = LocalHapticFeedback.current
    val isDark = isLauncherInDarkTheme()

    var showMoreSheet by remember { mutableStateOf(false) }

    val dockShape = RoundedCornerShape(32.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .liquidGlass(
                    shape = dockShape,
                    style = BladeGlassStyle.Chrome,
                    hazeState = hazeState,
                    active = false,
                    elevation = BladeElevation.chrome
                )
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            primaryItems.forEach { item ->
                val isSelected = currentKey == item.key
                val tabWeight by animateFloatAsState(
                    targetValue = if (isSelected) 1.55f else 1.0f,
                    animationSpec = BladeMotion.maybeSpring(reduceMotion, BladeMotion.morphSpring()),
                    label = "nav_tab_weight"
                )
                MorphingNavPill(
                    selected = isSelected,
                    label = stringResource(item.textRes),
                    icon = { item.icon() },
                    reduceMotion = reduceMotion,
                    isDark = isDark,
                    onClick = {
                        if (!isSelected) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onNavigate(item.key)
                        }
                    },
                    modifier = Modifier
                        .weight(tabWeight)
                        .fillMaxHeight()
                )
            }

            if (overflowItems.isNotEmpty()) {
                val overflowWeight by animateFloatAsState(
                    targetValue = if (isOverflowSelected) 1.55f else 1.0f,
                    animationSpec = BladeMotion.maybeSpring(reduceMotion, BladeMotion.morphSpring()),
                    label = "nav_overflow_weight"
                )
                MorphingNavPill(
                    selected = isOverflowSelected,
                    label = stringResource(R.string.generic_more),
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_more_horiz),
                            contentDescription = stringResource(R.string.generic_more),
                            modifier = Modifier.size(22.dp)
                        )
                    },
                    reduceMotion = reduceMotion,
                    isDark = isDark,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showMoreSheet = true
                    },
                    modifier = Modifier
                        .weight(overflowWeight)
                        .fillMaxHeight()
                )
            }
        }
    }

    if (showMoreSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val sheetShape = RoundedCornerShape(topStart = BladeRadii.xl, topEnd = BladeRadii.xl)
        val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.72f).dp

        ModalBottomSheet(
            onDismissRequest = { showMoreSheet = false },
            sheetState = sheetState,
            shape = sheetShape,
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            dragHandle = null
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxSheetHeight)
                    .liquidGlassCard(
                        shape = sheetShape,
                        active = false,
                        drawFill = true,
                        elevation = BladeElevation.overlay
                    )
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp)
                    .padding(top = 12.dp, bottom = 16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 6.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f))
                )

                Text(
                    text = stringResource(R.string.generic_more),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )

                Spacer(modifier = Modifier.height(2.dp))

                overflowItems.forEach { item ->
                    val isSelected = currentKey == item.key
                    val rowShape = BladeRadii.largeShape
                    val rowModifier = if (isSelected) {
                        Modifier
                            .fillMaxWidth()
                            .liquidGlassCard(
                                shape = rowShape,
                                active = true,
                                accentColor = MaterialTheme.colorScheme.primary,
                                drawFill = true
                            )
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                    }
                    Row(
                        modifier = rowModifier
                            .clickable(role = Role.Tab) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNavigate(item.key)
                                showMoreSheet = false
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val tint = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        CompositionLocalProvider(LocalContentColor provides tint) {
                            Box(
                                modifier = Modifier.size(22.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                item.icon()
                            }
                        }
                        Text(
                            text = stringResource(item.textRes),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Icon(
                                painter = painterResource(R.drawable.ic_check),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MorphingNavPill(
    selected: Boolean,
    label: String,
    icon: @Composable () -> Unit,
    reduceMotion: Boolean,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) BladeMotion.TapScale else 1f,
        animationSpec = BladeMotion.maybeSpring(reduceMotion, BladeMotion.snappySpring()),
        label = "nav_press_scale"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.10f else 1f,
        animationSpec = BladeMotion.maybeSpring(reduceMotion, BladeMotion.morphSpring()),
        label = "nav_icon_scale"
    )
    val activeFraction by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = BladeMotion.maybeSpring(reduceMotion, BladeMotion.morphSpring()),
        label = "nav_active_fraction"
    )
    val contentTint by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = BladeMotion.maybeSpring(reduceMotion, BladeMotion.snappySpring()),
        label = "nav_content_tint"
    )

    val primary = MaterialTheme.colorScheme.primary
    val pillShape = CircleShape
    val fillStartAlpha = if (isDark) 0.22f else 0.16f
    val fillEndAlpha = if (isDark) 0.08f else 0.06f

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(pillShape)
            .drawWithContent {
                if (activeFraction > 0.01f) {
                    val fillBrush = Brush.linearGradient(
                        colors = listOf(
                            primary.copy(alpha = fillStartAlpha * activeFraction),
                            primary.copy(alpha = fillEndAlpha * activeFraction)
                        )
                    )
                    drawRect(brush = fillBrush)
                }
                drawContent()
                if (activeFraction > 0.01f) {
                    val strokePx = BladeStroke.rimActive.toPx()
                    val outline = pillShape.createOutline(size, layoutDirection, this)
                    val rimBrush = Brush.linearGradient(
                        colors = listOf(
                            primary.copy(alpha = 0.42f * activeFraction),
                            primary.copy(alpha = 0.08f * activeFraction)
                        )
                    )
                    drawOutline(
                        outline = outline,
                        brush = rimBrush,
                        style = Stroke(width = strokePx)
                    )
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides contentTint) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        },
                    contentAlignment = Alignment.Center
                ) {
                    icon()
                }
                AnimatedVisibility(
                    visible = selected,
                    enter = if (reduceMotion) {
                        fadeIn()
                    } else {
                        fadeIn(animationSpec = BladeMotion.maybeSpring(false, BladeMotion.snappySpring())) +
                            expandHorizontally(animationSpec = BladeMotion.maybeSpring(false, BladeMotion.contentSizeSpring()))
                    },
                    exit = if (reduceMotion) {
                        fadeOut()
                    } else {
                        fadeOut(animationSpec = BladeMotion.maybeSpring(false, BladeMotion.snappySpring())) +
                            shrinkHorizontally(animationSpec = BladeMotion.maybeSpring(false, BladeMotion.contentSizeSpring()))
                    }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = contentTint,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
