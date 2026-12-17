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

package com.sednium.bladelauncher.game.plugin

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.sednium.bladelauncher.game.plugin.driver.DriverPluginManager
import com.sednium.bladelauncher.game.plugin.ffmpeg.FFmpegPluginManager
import com.sednium.bladelauncher.game.plugin.natives.NativePluginManager
import com.sednium.bladelauncher.game.plugin.renderer.RendererPluginManager
import com.sednium.bladelauncher.game.renderer.Renderers
import com.sednium.bladelauncher.game.renderer.toInterface
import com.sednium.bladelauncher.utils.logging.Logger

/**
 * 统一插件的加载，保证仅获取一次应用列表
 */
object PluginLoader {
    private const val TAG = "PluginLoader"
    private var isInitialized: Boolean = false
    private const val PACKAGE_FLAGS =
        PackageManager.GET_META_DATA or PackageManager.GET_SHARED_LIBRARY_FILES

    /**
     * 所有已加载的应用插件
     */
    var allPlugins: List<ApkPlugin> = emptyList()
        private set

    @JvmStatic
    @Synchronized
    @SuppressLint("QueryPermissionsNeeded")
    fun loadAllPlugins(context: Context, force: Boolean = false) {
        if (isInitialized && !force) return
        // Mark incomplete until every plugin manager and registry is refreshed.
        // A failed scan can then be retried on the next call.
        isInitialized = false
        // Do not leave stale UI/plugin metadata visible if a forced refresh fails
        // after the managers have started clearing their previous state.
        allPlugins = emptyList()

        val apkPluginList: MutableList<ApkPlugin> = mutableListOf()

        DriverPluginManager.initDriver(context)

        // Remove old adapter instances from the central registry before the
        // plugin manager discards them. Otherwise force-refresh sees duplicate
        // identifiers and silently keeps stale paths / metadata.
        RendererPluginManager.getRendererList()
            .map { it.uniqueIdentifier }
            .let { identifiers -> Renderers.removeRenderers(identifiers) }
        RendererPluginManager.clearPlugin()
        NativePluginManager.clearPlugin()

        val queryIntentActivities =
            context.packageManager.queryIntentActivities(
                Intent("android.intent.action.MAIN"),
                PACKAGE_FLAGS
            )
        queryIntentActivities.forEach { resolve ->
            val applicationInfo = resolve.activityInfo.applicationInfo
            val packageName = applicationInfo.packageName

            // A broken third-party plugin must not abort discovery of every other
            // installed plugin. Keep failures visible in the launcher log.
            runCatching {
                DriverPluginManager.parseApkPlugin(context, applicationInfo) { apkPluginList.add(it) }
            }.onFailure {
                Logger.warning(TAG, "Failed to parse driver plugin from $packageName: ${it.message}")
            }
            runCatching {
                RendererPluginManager.parseApkPlugin(context, applicationInfo) { apkPluginList.add(it) }
            }.onFailure {
                Logger.warning(TAG, "Failed to parse renderer plugin from $packageName: ${it.message}")
            }
            runCatching {
                NativePluginManager.parseApkPlugin(context, applicationInfo) { apkPluginList.add(it) }
            }.onFailure {
                Logger.warning(TAG, "Failed to parse native plugin from $packageName: ${it.message}")
            }
        }
        runCatching {
            FFmpegPluginManager.loadPlugin(context) { apkPluginList.add(it) }
        }.onFailure {
            Logger.warning(TAG, "Failed to load FFmpeg plugin: ${it.message}")
        }

        if (RendererPluginManager.isAvailable()) {
            RendererPluginManager.getRendererList().filter { plugin ->
                !Renderers.addRenderer(plugin.toInterface())
            }.takeIf {
                it.isNotEmpty()
            }?.let { failedToLoadList ->
                RendererPluginManager.removeRenderer(failedToLoadList)
            }
        }

        //全部已加载的插件
        allPlugins = apkPluginList.sortedBy { it.appName }
        isInitialized = true
    }
}