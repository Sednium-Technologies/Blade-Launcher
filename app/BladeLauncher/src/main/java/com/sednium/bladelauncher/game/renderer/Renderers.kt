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

package com.sednium.bladelauncher.game.renderer

import android.content.Context
import com.sednium.bladelauncher.game.renderer.renderers.AutoRenderer
import com.sednium.bladelauncher.game.renderer.renderers.FreedrenoRenderer
import com.sednium.bladelauncher.game.renderer.renderers.GL4ESRenderer
import com.sednium.bladelauncher.game.renderer.renderers.NGGL4ESRenderer
import com.sednium.bladelauncher.game.renderer.renderers.PanfrostRenderer
import com.sednium.bladelauncher.game.renderer.renderers.VirGLRenderer
import com.sednium.bladelauncher.game.renderer.renderers.VulkanZinkRenderer
import com.sednium.bladelauncher.utils.device.Architecture
import com.sednium.bladelauncher.utils.device.DeviceHardwareProfiler
import com.sednium.bladelauncher.utils.device.checkVulkanSupport
import com.sednium.bladelauncher.utils.logging.Logger
import java.util.Collections

private const val TAG = "Renderers"

/**
 * 启动器所有渲染器总管理者，启动器内置的渲染器与渲染器插件加载的渲染器，都会加载到这里
 */
object Renderers {
    private val renderers: MutableList<RendererInterface> = mutableListOf()
    private var compatibleRenderers: Pair<RenderersList, List<RendererInterface>>? = null
    private var currentRenderer: RendererInterface? = null
    private var isInitialized: Boolean = false

    @Synchronized
    fun init(
        reset: Boolean = false
    ) {
        if (isInitialized && !reset) return

        if (reset) {
            // Do not expose a partially rebuilt registry as initialized.
            isInitialized = false
            renderers.clear()
            compatibleRenderers = null
            currentRenderer = null
        }

        addRenderers(
            AutoRenderer,
            NGGL4ESRenderer,
            GL4ESRenderer,
            VulkanZinkRenderer,
            VirGLRenderer,
            FreedrenoRenderer,
            PanfrostRenderer
        )
        isInitialized = true
    }

    /**
     * 获取兼容当前设备的所有渲染器
     */
    @Synchronized
    fun getCompatibleRenderers(context: Context): Pair<RenderersList, List<RendererInterface>> = compatibleRenderers ?: run {
        val deviceHasVulkan = checkVulkanSupport(context.packageManager)
        // Currently, only 32-bit x86 does not have the Zink binary
        val deviceHasZinkBinary = !(Architecture.is32BitsDevice && Architecture.isx86Device())

        val compatibleRenderers1: MutableList<RendererInterface> = mutableListOf()
        renderers.forEach { renderer ->
            if (renderer.getRendererId().contains("vulkan") && !deviceHasVulkan) return@forEach
            if (renderer.getRendererId().contains("zink") && !deviceHasZinkBinary) return@forEach
            compatibleRenderers1.add(renderer)
        }

        val rendererIdentifiers: MutableList<String> = mutableListOf()
        val rendererNames: MutableList<String> = mutableListOf()
        compatibleRenderers1.forEach { renderer ->
            rendererIdentifiers.add(renderer.getUniqueIdentifier())
            rendererNames.add(renderer.getRendererName())
        }

        // Keep the cached candidate list immutable to callers. A mutable list
        // escaping here could corrupt future renderer selection without invalidation.
        val rendererPair = Pair(
            RenderersList(
                Collections.unmodifiableList(ArrayList(rendererIdentifiers)),
                Collections.unmodifiableList(ArrayList(rendererNames))
            ),
            Collections.unmodifiableList(ArrayList(compatibleRenderers1))
        )
        compatibleRenderers = rendererPair
        rendererPair
    }

    /**
     * 加入一些渲染器
     */
    @Synchronized
    @JvmStatic
    fun addRenderers(vararg renderers: RendererInterface) {
        renderers.forEach { renderer ->
            addRenderer(renderer)
        }
    }

    /**
     * 加入单个渲染器
     */
    @JvmStatic
    @Synchronized
    fun addRenderer(renderer: RendererInterface): Boolean {
        return if (renderers.any { it.getUniqueIdentifier() == renderer.getUniqueIdentifier() }) {
            Logger.warning(TAG, "The unique identifier of this renderer (${renderer.getRendererName()} - ${renderer.getUniqueIdentifier()}) conflicts with an already loaded renderer. " +
                    "Normally, this shouldn't happen. You deliberately caused this conflict, didn't you, user?")
            false
        } else {
            renderers.add(renderer)
            // Renderer plugins may be registered after the first compatibility
            // query. Invalidate the snapshot so newly-added renderers are visible.
            compatibleRenderers = null
            Logger.info(TAG, "Renderer loaded: ${renderer.getRendererName()} (${renderer.getRendererId()} - ${renderer.getUniqueIdentifier()})")
            true
        }
    }

    /**
     * Remove previously registered renderer plugins before a plugin refresh.
     * Built-in renderers are left untouched.
     */
    @JvmStatic
    @Synchronized
    fun removeRenderers(uniqueIdentifiers: Collection<String>) {
        if (uniqueIdentifiers.isEmpty()) return
        val identifiers = uniqueIdentifiers.toSet()
        val removedCurrent = currentRenderer?.getUniqueIdentifier()?.let { it in identifiers } == true
        val removedCount = renderers.count { it.getUniqueIdentifier() in identifiers }
        renderers.removeAll { it.getUniqueIdentifier() in identifiers }
        if (removedCurrent) currentRenderer = null
        compatibleRenderers = null
        Logger.info(TAG, "Removed $removedCount renderer plugin registration(s)")
    }

    /**
     * 设置当前的渲染器
     * @param context 用于初始化适配当前设备的渲染器
     * @param uniqueIdentifier 渲染器的唯一标识符，用于找到当前想要设置的渲染器
     * @param retryToFirstOnFailure If an explicit renderer is unavailable, allow automatic fallback.
     */
    @Synchronized
    fun setCurrentRenderer(
        context: Context,
        uniqueIdentifier: String,
        retryToFirstOnFailure: Boolean = true,
        minecraftVersion: String? = null,
        workload: RendererWorkload = RendererWorkload(),
        failedRendererIds: Set<String> = emptySet()
    ) {
        if (!isInitialized) throw IllegalStateException("Uninitialized renderer!")
        val requestedExplicitly = uniqueIdentifier.isNotBlank() &&
            !uniqueIdentifier.equals("auto", ignoreCase = true)
        val requestedIsAvailable = !requestedExplicitly ||
            getCompatibleRenderers(context).second.any {
                it.getUniqueIdentifier() == uniqueIdentifier ||
                    it.getRendererId() == uniqueIdentifier
            }

        if (!requestedIsAvailable && !retryToFirstOnFailure) {
            throw IllegalArgumentException(
                "Requested renderer '$uniqueIdentifier' is not available on this device"
            )
        }

        val resolved = DeviceHardwareProfiler.resolveRenderer(
            context = context,
            requested = uniqueIdentifier,
            minecraftVersion = minecraftVersion,
            workload = workload,
            failedRendererIds = failedRendererIds
        )
        currentRenderer = resolved
        Logger.info(TAG, "Current renderer set to: ${resolved.getRendererName()} (${resolved.getUniqueIdentifier()}) for requested: $uniqueIdentifier")
    }

    /**
     * 获取当前的渲染器
     */
    @Synchronized
    fun getCurrentRenderer(): RendererInterface {
        if (!isInitialized) throw IllegalStateException("Uninitialized renderer!")
        return currentRenderer ?: throw IllegalStateException("Current renderer not set")
    }

    /**
     * 当前是否设置了渲染器
     */
    @Synchronized
    fun isCurrentRendererValid(): Boolean = isInitialized && currentRenderer != null
}