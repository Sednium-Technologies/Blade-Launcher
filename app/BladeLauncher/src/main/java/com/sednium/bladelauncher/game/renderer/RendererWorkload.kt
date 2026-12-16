package com.sednium.bladelauncher.game.renderer

import com.sednium.bladelauncher.game.version.mod.LocalMod
import com.sednium.bladelauncher.game.version.mod.isEnabled

/** Rendering features detected from enabled instance mods. */
data class RendererWorkload(
    val sodium: Boolean = false,
    val iris: Boolean = false,
    val renderPearl: Boolean = false
) {
    val modernRenderingPipeline: Boolean
        get() = sodium || iris || renderPearl

    companion object {
        fun fromMods(mods: List<LocalMod>): RendererWorkload {
            val ids = mods.asSequence()
                .filter { !it.notMod && it.file.isEnabled() }
                .map { it.id.lowercase() }
                .toSet()
            return RendererWorkload(
                sodium = "sodium" in ids,
                iris = "iris" in ids,
                renderPearl = ids.any {
                    it == "renderpearls" || it == "renderpearl" || it == "render_pearl"
                }
            )
        }
    }
}
