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

package com.sednium.bladelauncher.ui.screens.content.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.sednium.bladelauncher.R
import com.sednium.bladelauncher.game.plugin.driver.Driver
import com.sednium.bladelauncher.game.plugin.driver.DriverPluginManager
import com.sednium.bladelauncher.game.renderer.RendererInterface
import com.sednium.bladelauncher.game.renderer.Renderers
import com.sednium.bladelauncher.game.renderer.renderers.AutoRenderer
import com.sednium.bladelauncher.game.renderer.renderers.LTWRenderer
import com.sednium.bladelauncher.game.renderer.renderers.MobileGluesConfig
import com.sednium.bladelauncher.game.renderer.renderers.MobileGluesRenderer
import com.sednium.bladelauncher.game.renderer.renderers.VulkanZinkRenderer
import com.sednium.bladelauncher.game.version.installed.GraphicsApi
import com.sednium.bladelauncher.path.URL_CLOUD_DRIVE_DRIVER_PLUGINS
import com.sednium.bladelauncher.path.URL_CLOUD_RENDERER_PLUGINS
import com.sednium.bladelauncher.path.URL_GITHUB_DRIVER_PLUGINS
import com.sednium.bladelauncher.path.URL_GITHUB_RENDERER_PLUGINS
import com.sednium.bladelauncher.setting.AllSettings
import com.sednium.bladelauncher.setting.unit.floatRange
import com.sednium.bladelauncher.ui.base.BaseScreen
import com.sednium.bladelauncher.ui.components.AnimatedColumn
import com.sednium.bladelauncher.ui.components.SimpleAlertDialog
import com.sednium.bladelauncher.ui.components.rememberDialogMaxHeight
import com.sednium.bladelauncher.ui.components.verticalScrollWithBar
import com.sednium.bladelauncher.ui.theme.BladeRadii
import com.sednium.bladelauncher.ui.theme.tabular
import com.sednium.bladelauncher.ui.screens.NestedNavKey
import com.sednium.bladelauncher.ui.screens.NormalNavKey
import com.sednium.bladelauncher.ui.screens.TitledNavKey
import com.sednium.bladelauncher.ui.screens.content.settings.layouts.CardPosition
import com.sednium.bladelauncher.ui.screens.content.settings.layouts.IntSliderSettingsCard
import com.sednium.bladelauncher.ui.screens.content.settings.layouts.ListSettingsCard
import com.sednium.bladelauncher.ui.screens.content.settings.layouts.SettingsCardColumn
import com.sednium.bladelauncher.ui.screens.content.settings.layouts.SwitchSettingsCard
import com.sednium.bladelauncher.utils.device.DeviceHardwareProfiler
import com.sednium.bladelauncher.utils.device.checkVulkanSupport
import com.sednium.bladelauncher.utils.isAdrenoGPU
import com.sednium.bladelauncher.viewmodel.EventViewModel
import com.sednium.bladelauncher.viewmodel.sendDLPlugin

@Composable
fun RendererSettingsScreen(
    key: NestedNavKey.Settings,
    settingsScreenKey: TitledNavKey?,
    mainScreenKey: TitledNavKey?,
    eventViewModel: EventViewModel,
) {
    BaseScreen(
        Triple(key, mainScreenKey, false),
        Triple(NormalNavKey.Settings.Renderer, settingsScreenKey, false)
    ) { isVisible ->
        val context = LocalContext.current
        val hasVulkan = remember(context) { checkVulkanSupport(context.packageManager) }
        val is64BitAdreno = remember { DeviceHardwareProfiler.is64BitAdreno() }
        val canUseZink = is64BitAdreno && hasVulkan
        var showMobileGluesDialog by remember { mutableStateOf(false) }

        if (showMobileGluesDialog) {
            MobileGluesSettingsDialog(
                onDismiss = { showMobileGluesDialog = false }
            )
        }

        AnimatedColumn(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScrollWithBar(state = rememberScrollState())
                .padding(
                    start = 12.dp,
                    top = 12.dp,
                    end = 12.dp,
                    bottom = com.sednium.bladelauncher.ui.theme.BladeSpacing.floatingNavClearance
                ),
            isVisible = isVisible
        ) { scope ->
            AnimatedItem(scope) { yOffset ->
                GraphicsQuickFixCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset { IntOffset(x = 0, y = yOffset.roundToPx()) },
                    currentRendererId = AllSettings.renderer.state,
                    autoSummary = remember(context) { AutoRenderer.getResolvedSummary(context) },
                    zinkSupported = canUseZink,
                    onSelectPreset = { targetId ->
                        AllSettings.renderer.save(targetId)
                    }
                )
            }

            AnimatedItem(scope) { yOffset ->
                SettingsCardColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset { IntOffset(x = 0, y = yOffset.roundToPx()) }
                ) {
                    ListSettingsCard(
                        modifier = Modifier.fillMaxWidth(),
                        position = CardPosition.Top,
                        unit = AllSettings.renderer,
                        items = Renderers.getCompatibleRenderers(context).second,
                        title = stringResource(R.string.settings_renderer_global_renderer_title),
                        summary = stringResource(R.string.settings_renderer_global_renderer_summary),
                        getItemText = { it.getRendererName() },
                        getItemId = { it.getUniqueIdentifier() },
                        getItemSummary = {
                            RendererSummaryLayout(it)
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    eventViewModel.sendDLPlugin(
                                        githubLink = URL_GITHUB_RENDERER_PLUGINS,
                                        cloudDrives = listOf(
                                            EventViewModel.Event.DownloadPlugins.CloudDrive(
                                                language = "zh",
                                                link = URL_CLOUD_RENDERER_PLUGINS
                                            )
                                        )
                                    )
                                }
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_download_2_filled),
                                    contentDescription = stringResource(R.string.generic_download)
                                )
                            }
                        }
                    )

                    ListSettingsCard(
                        modifier = Modifier.fillMaxWidth(),
                        position = CardPosition.Middle,
                        unit = AllSettings.vulkanDriver,
                        items = DriverPluginManager.getDriverList(),
                        title = stringResource(R.string.settings_renderer_global_vulkan_driver_title),
                        getItemText = { it.name },
                        getItemId = { it.id },
                        getItemSummary = {
                            DriverSummaryLayout(it)
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    eventViewModel.sendDLPlugin(
                                        githubLink = URL_GITHUB_DRIVER_PLUGINS,
                                        cloudDrives = listOf(
                                            EventViewModel.Event.DownloadPlugins.CloudDrive(
                                                language = "zh",
                                                link = URL_CLOUD_DRIVE_DRIVER_PLUGINS
                                            )
                                        )
                                    )
                                }
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_download_2_filled),
                                    contentDescription = stringResource(R.string.generic_download)
                                )
                            }
                        }
                    )

                    ListSettingsCard(
                        modifier = Modifier.fillMaxWidth(),
                        position = CardPosition.Middle,
                        unit = AllSettings.graphicsApi,
                        items = GraphicsApi.entries,
                        title = stringResource(R.string.settings_game_graphics_api_title),
                        summary = stringResource(R.string.settings_game_graphics_api_summary),
                        getItemText = {
                            when (it) {
                                GraphicsApi.DEFAULT -> stringResource(R.string.settings_game_graphics_api_default)
                                GraphicsApi.DEFAULT_OPENGL -> stringResource(R.string.settings_game_graphics_api_default_opengl)
                                else -> it.displayName
                            }
                        }
                    )

                    IntSliderSettingsCard(
                        modifier = Modifier.fillMaxWidth(),
                        position = CardPosition.Middle,
                        unit = AllSettings.resolutionRatio,
                        title = stringResource(R.string.settings_renderer_resolution_scale_title),
                        summary = stringResource(R.string.settings_renderer_resolution_scale_summary),
                        valueRange = AllSettings.resolutionRatio.floatRange,
                        suffix = "%",
                        fineTuningControl = true
                    )

                    SwitchSettingsCard(
                        modifier = Modifier.fillMaxWidth(),
                        position = CardPosition.Bottom,
                        unit = AllSettings.gameFullScreen,
                        title = stringResource(R.string.settings_renderer_full_screen_title),
                        summary = stringResource(R.string.settings_renderer_full_screen_summary)
                    )
                }
            }

            AnimatedItem(scope) { yOffset ->
                val mgSettings = remember(context, showMobileGluesDialog) { MobileGluesConfig.load(context) }
                val isMgSelected = AllSettings.renderer.state == MobileGluesRenderer.getUniqueIdentifier()
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset { IntOffset(x = 0, y = yOffset.roundToPx()) },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isMgSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    ),
                    onClick = { showMobileGluesDialog = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "MobileGlues Settings",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Cache ${mgSettings.maxGlslCacheSize} MB \u00B7 ANGLE ${if (mgSettings.enableAngle) "On" else "Off"} \u00B7 MultiDraw: ${mgSettings.multidrawOrder}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "Configure",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            AnimatedItem(scope) { yOffset ->
                SettingsCardColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset { IntOffset(x = 0, y = yOffset.roundToPx()) }
                ) {
                    SwitchSettingsCard(
                        modifier = Modifier.fillMaxWidth(),
                        position = CardPosition.Top,
                        unit = AllSettings.sustainedPerformance,
                        title = stringResource(R.string.settings_renderer_sustained_performance_title),
                        summary = stringResource(R.string.settings_renderer_sustained_performance_summary)
                    )

                    if (canUseZink) {
                        var adrenoGPUAlert by remember { mutableStateOf(false) }

                        SwitchSettingsCard(
                            modifier = Modifier.fillMaxWidth(),
                            position = CardPosition.Middle,
                            unit = AllSettings.zinkPreferSystemDriver,
                            title = stringResource(R.string.settings_renderer_vulkan_driver_system_title),
                            summary = stringResource(R.string.settings_renderer_vulkan_driver_system_summary),
                            onCheckedChange = { checked ->
                                if (checked && isAdrenoGPU()) adrenoGPUAlert = true
                            }
                        )

                        if (adrenoGPUAlert) {
                            SimpleAlertDialog(
                                title = stringResource(R.string.generic_warning),
                                text = stringResource(R.string.settings_renderer_zink_driver_adreno),
                                onConfirm = {
                                    AllSettings.zinkPreferSystemDriver.save(true)
                                    adrenoGPUAlert = false
                                },
                                onDismiss = {
                                    AllSettings.zinkPreferSystemDriver.save(false)
                                    adrenoGPUAlert = false
                                }
                            )
                        }

                        SwitchSettingsCard(
                            modifier = Modifier.fillMaxWidth(),
                            position = CardPosition.Middle,
                            unit = AllSettings.vsyncInZink,
                            title = stringResource(R.string.settings_renderer_vsync_in_zink_title),
                            summary = stringResource(R.string.settings_renderer_vsync_in_zink_summary)
                        )
                    } else {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        ) {
                            Text(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                text = stringResource(R.string.settings_renderer_zink_unsupported_note),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    SwitchSettingsCard(
                        modifier = Modifier.fillMaxWidth(),
                        position = CardPosition.Middle,
                        unit = AllSettings.autoVulkanChecker,
                        title = stringResource(R.string.settings_renderer_auto_vulkan_checker_title),
                        summary = stringResource(R.string.settings_renderer_auto_vulkan_checker_summary)
                    )

                    SwitchSettingsCard(
                        modifier = Modifier.fillMaxWidth(),
                        position = CardPosition.Middle,
                        unit = AllSettings.sdlAutoShowIme,
                        title = stringResource(R.string.settings_renderer_sdl_auto_ime_title),
                        summary = stringResource(R.string.settings_renderer_sdl_auto_ime_summary)
                    )

                    SwitchSettingsCard(
                        modifier = Modifier.fillMaxWidth(),
                        position = CardPosition.Middle,
                        unit = AllSettings.bigCoreAffinity,
                        title = stringResource(R.string.settings_renderer_force_big_core_title),
                        summary = stringResource(R.string.settings_renderer_force_big_core_summary)
                    )

                    SwitchSettingsCard(
                        modifier = Modifier.fillMaxWidth(),
                        position = CardPosition.Middle,
                        unit = AllSettings.useSurfaceView,
                        title = stringResource(R.string.settings_renderer_surface_title),
                        summary = stringResource(R.string.settings_renderer_surface_summary)
                    )

                    SwitchSettingsCard(
                        modifier = Modifier.fillMaxWidth(),
                        position = CardPosition.Bottom,
                        unit = AllSettings.dumpShaders,
                        title = stringResource(R.string.settings_renderer_shader_dump_title),
                        summary = stringResource(R.string.settings_renderer_shader_dump_summary)
                    )
                }
            }
        }
    }
}

@Composable
private fun GraphicsQuickFixCard(
    modifier: Modifier = Modifier,
    currentRendererId: String,
    autoSummary: String,
    zinkSupported: Boolean,
    onSelectPreset: (String) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val autoId = AutoRenderer.getUniqueIdentifier()
    val compatId = LTWRenderer.getUniqueIdentifier()
    val vulkanId = VulkanZinkRenderer.getUniqueIdentifier()

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_renderer_quick_fix_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.settings_renderer_quick_fix_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))

            val presets = listOf(
                Triple(autoId, stringResource(R.string.settings_renderer_preset_auto_title), autoSummary),
                Triple(compatId, stringResource(R.string.settings_renderer_preset_compat_title), stringResource(R.string.settings_renderer_preset_compat_summary)),
                Triple(vulkanId, stringResource(R.string.settings_renderer_preset_vulkan_title), stringResource(R.string.settings_renderer_preset_vulkan_summary))
            )

            presets.forEach { (id, title, desc) ->
                val selected = currentRendererId == id
                val enabled = id != vulkanId || zinkSupported
                Surface(
                    onClick = { if (enabled) onSelectPreset(id) },
                    enabled = enabled,
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) accent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (enabled) 1f else 0.5f)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun RendererSummaryLayout(
    renderer: RendererInterface,
    minecraftVersion: String? = null
) {
    val context = LocalContext.current
    FlowRow(
        modifier = Modifier.alpha(0.85f),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        with(renderer) {
            if (this is AutoRenderer) {
                val resolvedSummary = remember(context, minecraftVersion) {
                    AutoRenderer.getResolvedSummary(context, minecraftVersion)
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                ) {
                    Text(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        text = resolvedSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
            } else {
                getRendererSummary()?.let { summary ->
                    Text(text = summary, style = MaterialTheme.typography.labelSmall)
                }
            }

            val compat = remember(context, renderer, minecraftVersion) {
                Renderers.assessCompatibility(context, renderer, minecraftVersion)
            }
            if (this !is AutoRenderer) {
                val (badgeLabel, badgeColor) = when (compat.tier) {
                    com.sednium.bladelauncher.game.renderer.CompatibilityTier.RECOMMENDED ->
                        "Recommended" to Color(0xFF15803D)
                    com.sednium.bladelauncher.game.renderer.CompatibilityTier.COMPATIBLE ->
                        "Compatible" to Color(0xFF1D4ED8)
                    com.sednium.bladelauncher.game.renderer.CompatibilityTier.EXPERIMENTAL ->
                        "Experimental" to Color(0xFFB45309)
                    com.sednium.bladelauncher.game.renderer.CompatibilityTier.UNSUPPORTED ->
                        "Unsupported" to Color(0xFFB91C1C)
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = badgeColor.copy(alpha = 0.12f)
                ) {
                    Text(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Text(
                    text = compat.reason,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            val minVer = getMinMCVersion()
            val maxVer = getMaxMCVersion()

            if (minVer != null || maxVer != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(text = stringResource(R.string.renderer_version_support), style = MaterialTheme.typography.labelSmall)

                    minVer?.let {
                        Text(text = ">= $it", style = MaterialTheme.typography.labelSmall)
                    }

                    maxVer?.let {
                        Text(text = "<= $it", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
fun DriverSummaryLayout(driver: Driver) {
    with(driver) {
        summary?.let { text ->
            Text(
                modifier = Modifier.alpha(0.7f),
                text = text, style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MobileGluesSettingsDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf(MobileGluesConfig.load(context)) }

    val dialogMaxHeight = rememberDialogMaxHeight()
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding(),
        shape = BladeRadii.extraLargeShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = {
            Text(
                text = "MobileGlues Settings",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = (dialogMaxHeight * 0.65f).coerceAtLeast(220.dp))
                    .verticalScrollWithBar(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MobileGluesToggleRow(
                    title = "ARB_compute_shader",
                    summary = "Enable compute shader extension",
                    checked = draft.enableExtComputeShader,
                    onCheckedChange = { draft = draft.copy(enableExtComputeShader = it) }
                )
                MobileGluesToggleRow(
                    title = "timer_query",
                    summary = "Enable GL timer query extension",
                    checked = draft.enableExtTimerQuery,
                    onCheckedChange = { draft = draft.copy(enableExtTimerQuery = it) }
                )
                MobileGluesToggleRow(
                    title = "Use ANGLE",
                    summary = "Keep off unless system driver fails",
                    checked = draft.enableAngle,
                    onCheckedChange = { draft = draft.copy(enableAngle = it) }
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Error Handling",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val options = listOf(
                            MobileGluesConfig.IGNORE_ERROR_NONE to "None",
                            MobileGluesConfig.IGNORE_ERROR_PARTIAL to "Partial (Safe)",
                            MobileGluesConfig.IGNORE_ERROR_FULL to "Ignore All"
                        )
                        options.forEach { (value, label) ->
                            FilterChip(
                                selected = draft.ignoreError == value,
                                onClick = { draft = draft.copy(ignoreError = value) },
                                label = { Text(label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "MultiDraw Order (v2.0.1.1)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MobileGluesConfig.MULTIDRAW_PRESETS.forEach { (key, label) ->
                            FilterChip(
                                selected = draft.multidrawOrder == key,
                                onClick = { draft = draft.copy(multidrawOrder = key) },
                                label = { Text(label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "GLSL Cache Size",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${draft.maxGlslCacheSize} MB",
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Slider(
                        value = draft.maxGlslCacheSize.toFloat(),
                        onValueChange = { draft = draft.copy(maxGlslCacheSize = it.toInt()) },
                        valueRange = 0f..256f
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Cancel",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    MobileGluesConfig.save(context, draft)
                    onDismiss()
                }
            ) {
                Text(
                    text = "Save",
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    )
}

@Composable
private fun MobileGluesToggleRow(
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}