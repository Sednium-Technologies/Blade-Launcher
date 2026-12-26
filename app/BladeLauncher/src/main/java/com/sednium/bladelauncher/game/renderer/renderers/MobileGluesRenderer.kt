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

object MobileGluesRenderer : RendererInterface {
    override fun getRendererId(): String = "opengles3_mobileglues"

    override fun getUniqueIdentifier(): String = "b4f8c2a1-6d3e-4a91-9e05-7c1b2f3d4e50"

    override fun getRendererName(): String = "MobileGlues (v2.0.1.1)"

    override fun getRendererSummary(): String =
        "OpenGL 3.2+ to GLES 3 translation layer by MobileGL-Dev (LGPL-2.1, optional/experimental)"

    override fun getRendererEnv(): Lazy<Map<String, String>> = lazy {
        mapOf(
            "LIBGL_ES" to "3",
            "POJAV_RENDERER" to "opengles3_mobileglues",
            "POJAVEXEC_EGL" to "libmobileglues.so"
        )
    }

    override fun getDlopenLibrary(): Lazy<List<String>> = lazy { emptyList() }

    override fun getRendererLibrary(): String = "libmobileglues.so"

    override fun getRendererEGL(): String = "libmobileglues.so"
}
