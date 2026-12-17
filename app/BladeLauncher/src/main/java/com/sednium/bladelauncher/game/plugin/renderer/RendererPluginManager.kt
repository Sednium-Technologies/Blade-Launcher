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

package com.sednium.bladelauncher.game.plugin.renderer

import android.content.Context
import android.content.pm.ApplicationInfo
import com.sednium.bladelauncher.R
import com.sednium.bladelauncher.game.plugin.ApkPlugin
import com.sednium.bladelauncher.game.plugin.ApkPluginManager
import com.sednium.bladelauncher.game.plugin.cacheAppIcon
import com.sednium.bladelauncher.game.renderer.Renderers

/**
 * FCL、ZalithLauncher 渲染器插件，同时支持使用本地渲染器插件
 * [FCL Renderer Plugin](https://github.com/FCL-Team/FCLRendererPlugin)
 */
object RendererPluginManager: ApkPluginManager() {
    private val rendererPluginList: MutableList<RendererPlugin> = mutableListOf()
    private val apkRendererPluginList: MutableList<ApkRendererPlugin> = mutableListOf()

    /**
     * 获取当前渲染器插件加载的所有渲染器
     */
    @Synchronized
    @Synchronized
    fun getRendererList(): List<RendererPlugin> = rendererPluginList.toList()

    /**
     * 移除某些已加载的渲染器
     */
    @Synchronized
    @Synchronized
    fun removeRenderer(rendererPlugins: Collection<RendererPlugin>) {
        rendererPluginList.removeAll(rendererPlugins)
        apkRendererPluginList.removeAll(rendererPlugins.filterIsInstance<ApkRendererPlugin>())
    }

    /**
     * @return 是可用的
     */
    @Synchronized
    @Synchronized
    fun isAvailable(): Boolean {
        return rendererPluginList.isNotEmpty()
    }

    /**
     * 当前选择的渲染器插件所加载的渲染器
     * 根据总渲染器管理者选择的渲染器的渲染器唯一标识符进行判断
     */
    @Synchronized
    val selectedRendererPlugin: RendererPlugin?
        @Synchronized get() {
            val currentRenderer = runCatching {
                Renderers.getCurrentRenderer().getUniqueIdentifier()
            }.getOrNull()
            return rendererPluginList.find { it.uniqueIdentifier == currentRenderer }
        }

    /**
     * 清除渲染器插件
     */
    @Synchronized
    @Synchronized
    fun clearPlugin() {
        rendererPluginList.clear()
        apkRendererPluginList.clear()
    }

    /**
     * 当前渲染器插件是否带有配置项（软件式插件、白名单包名）
     */
    @Synchronized
    @JvmStatic
    @Synchronized
    fun isConfigurablePlugin(rendererUniqueIdentifier: String): Boolean {
        val renderer = apkRendererPluginList.find { it.uniqueIdentifier == rendererUniqueIdentifier }
        return renderer?.packageName in setOf(
            "com.bzlzhh.plugin.ngg",
            "com.bzlzhh.plugin.ngg.angleless",
            "com.fcl.plugin.mobileglues"
        )
    }

    /**
     * 解析 ZalithLauncher、FCL 渲染器插件
     */
    @Synchronized
    override fun parseApkPlugin(
        context: Context,
        info: ApplicationInfo,
        loaded: (ApkPlugin) -> Unit
    ) {
        if (info.flags and ApplicationInfo.FLAG_SYSTEM == 0) {
            val metaData = info.metaData ?: return
            if (
                metaData.getBoolean("fclPlugin", false) ||
                metaData.getBoolean("zalithRendererPlugin", false)
            ) {
                val rendererString = metaData.getString("renderer") ?: return
                val des = metaData.getString("des") ?: return
                val pojavEnvString = metaData.getString("pojavEnv") ?: return
                val nativeLibraryDir = info.nativeLibraryDir
                val renderer = rendererString.split(":")
                // The plugin contract is renderer-id:GL-library:EGL-library.
                // Reject malformed metadata rather than crashing the whole plugin scan.
                if (renderer.size < 3 || renderer.take(3).any { it.isBlank() }) return

                var rendererId: String = renderer[0]
                val envList = mutableMapOf<String, String>()
                val dlopenList = mutableListOf<String>()
                pojavEnvString.split(":").forEach { envString ->
                    val separator = envString.indexOf('=')
                    if (separator > 0) {
                        val key = envString.substring(0, separator).trim()
                        val value = envString.substring(separator + 1).trim()
                        when (key) {
                            "POJAV_RENDERER" -> if (value.isNotBlank()) rendererId = value
                            "DLOPEN" -> {
                                value.split(",")
                                    .map { it.trim() }
                                    .filter { it.isNotEmpty() }
                                    .forEach { dlopenList.add(it) }
                            }
                            "LIB_MESA_NAME", "MESA_LIBRARY" -> {
                                if (value.isNotBlank()) envList[key] = "$nativeLibraryDir/$value"
                            }
                            else -> if (value.isNotBlank()) envList[key] = value
                        }
                    }
                }

                val packageManager = context.packageManager
                val packageName = info.packageName
                val appName = info.loadLabel(packageManager).toString()

                val plugin = ApkRendererPlugin(
                    id = rendererId,
                    displayName = des,
                    summary = context.getString(R.string.settings_renderer_from_plugins, appName),
                    minMCVer = metaData.getVersionString("minMCVer"),
                    maxMCVer = metaData.getVersionString("maxMCVer"),
                    uniqueIdentifier = packageName,
                    glName = renderer[1],
                    eglName = renderer[2].progressEglName(nativeLibraryDir),
                    path = nativeLibraryDir,
                    env = envList,
                    dlopen = dlopenList,
                    packageName = packageName
                )

                rendererPluginList.add(plugin)
                apkRendererPluginList.add(plugin)

                runCatching {
                    cacheAppIcon(context, info)
                    object : ApkPlugin(
                        packageName = packageName,
                        appName = appName,
                        appVersion = packageManager.getPackageInfo(packageName, 0).versionName ?: ""
                    ) {}
                }.getOrNull()?.let { loaded(it) }
            }
        }
    }

    private fun String.progressEglName(libPath: String): String =
        if (startsWith("/")) "$libPath$this"
        else this
}