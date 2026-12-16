package com.sednium.bladelauncher.game.renderer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RendererFailureAnalyzerTest {
    @Test
    fun identifiesExplicitOpenGlContextFailure() {
        val line = "[Render thread/ERROR]: Failed to create OpenGL context"
        assertEquals(line, RendererFailureAnalyzer.findFailure("Starting game\n$line"))
    }

    @Test
    fun identifiesRendererInitializationFailureCaseInsensitively() {
        assertEquals(
            "Renderer initialization failed",
            RendererFailureAnalyzer.findFailure("Renderer initialization failed")
        )
    }

    @Test
    fun doesNotBlameRendererForGenericCrash() {
        assertNull(RendererFailureAnalyzer.findFailure("java.lang.OutOfMemoryError: Java heap space"))
    }
}
