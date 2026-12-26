/*
 * Blade Launcher
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.sednium.bladelauncher.game.renderer.renderers

import com.sednium.bladelauncher.game.renderer.RendererInterface

object LTWRenderer : RendererInterface {
    override fun getRendererId(): String = "opengles3_ltw"

    override fun getUniqueIdentifier(): String = "9c3f1e5a-7b4d-4f82-a61e-2d9b8c7e4f10"

    override fun getRendererName(): String = "OpenLTW (GLES3)"

    override fun getRendererSummary(): String =
        "Native OpenGL ES 3 translation layer (recommended for Mali GPUs and Minecraft 26.2+)"

    override fun getRendererEnv(): Lazy<Map<String, String>> = lazy {
        mapOf(
            "LIBGL_ES" to "3",
            "POJAV_RENDERER" to "opengles3_ltw",
            "POJAVEXEC_EGL" to "libltw.so"
        )
    }

    override fun getDlopenLibrary(): Lazy<List<String>> = lazy { emptyList() }

    override fun getRendererLibrary(): String = "libltw.so"

    override fun getRendererEGL(): String = "libltw.so"
}
