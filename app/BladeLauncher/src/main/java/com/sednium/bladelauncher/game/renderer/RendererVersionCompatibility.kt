package com.sednium.bladelauncher.game.renderer

/**
 * Checks renderer-declared Minecraft version bounds.
 *
 * Unknown or snapshot-style identifiers are deliberately treated as unknown,
 * not incompatible. This avoids hiding a renderer because the launcher cannot
 * parse a version string it does not understand.
 */
internal object RendererVersionCompatibility {
    fun supports(
        gameVersion: String?,
        minVersion: String?,
        maxVersion: String?
    ): Boolean {
        val current = parse(gameVersion) ?: return true
        val minimum = parse(minVersion)
        val maximum = parse(maxVersion)

        if (minimum != null && compare(current, minimum) < 0) return false
        if (maximum != null && compare(current, maximum) > 0) return false
        return true
    }

    private fun parse(value: String?): List<Int>? {
        val normalized = value?.trim().orEmpty()
        if (normalized.isEmpty() || !normalized.matches(Regex("^\\d+(?:\\.\\d+)*$"))) {
            return null
        }
        return normalized.split('.').map { it.toIntOrNull() ?: return null }
    }

    private fun compare(left: List<Int>, right: List<Int>): Int {
        for (index in 0 until maxOf(left.size, right.size)) {
            val result = left.getOrElse(index) { 0 }.compareTo(right.getOrElse(index) { 0 })
            if (result != 0) return result
        }
        return 0
    }
}
