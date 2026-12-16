package com.sednium.bladelauncher.game.renderer

/**
 * Conservative log classifier. It only reports explicit GL context or
 * renderer initialization failures, never generic non-zero game exits.
 */
internal object RendererFailureAnalyzer {
    private val failureMarkers = listOf(
        "failed to create opengl context",
        "could not create opengl context",
        "unable to create opengl context",
        "failed to initialize renderer",
        "renderer initialization failed",
        "failed to load renderer"
    )

    fun findFailure(logText: String): String? = logText.lineSequence()
        .map(String::trim)
        .firstOrNull { line ->
            line.isNotEmpty() && failureMarkers.any { marker ->
                line.contains(marker, ignoreCase = true)
            }
        }
}
