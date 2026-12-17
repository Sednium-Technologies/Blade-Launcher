package com.sednium.bladelauncher.game.renderer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RendererFailureStoreTest {
    @Test
    fun failuresAreScopedByGameVersionAndCanBeCleared() {
        val gameDir = File(
            System.getProperty("java.io.tmpdir"),
            "blade-renderer-store-${System.nanoTime()}"
        )
        try {
            RendererFailureStore.recordFailure(
                gameDir,
                "1.21.4",
                "renderer-a",
                "native library load failed"
            )
            RendererFailureStore.recordFailure(
                gameDir,
                "1.21.4",
                "renderer-b",
                "OpenGL context init failed"
            )
            RendererFailureStore.recordFailure(
                gameDir,
                "1.20.1",
                "renderer-c",
                "different game version"
            )

            assertEquals(
                setOf("renderer-a", "renderer-b"),
                RendererFailureStore.failedRendererIds(gameDir, "1.21.4")
            )
            assertEquals(
                setOf("renderer-c"),
                RendererFailureStore.failedRendererIds(gameDir, "1.20.1")
            )

            RendererFailureStore.clearRendererFailure(gameDir, "1.21.4", "renderer-a")
            assertEquals(
                setOf("renderer-b"),
                RendererFailureStore.failedRendererIds(gameDir, "1.21.4")
            )

            RendererFailureStore.clear(gameDir, "1.21.4")
            assertTrue(RendererFailureStore.failedRendererIds(gameDir, "1.21.4").isEmpty())
            assertEquals(
                setOf("renderer-c"),
                RendererFailureStore.failedRendererIds(gameDir, "1.20.1")
            )
        } finally {
            gameDir.deleteRecursively()
        }
    }
}
