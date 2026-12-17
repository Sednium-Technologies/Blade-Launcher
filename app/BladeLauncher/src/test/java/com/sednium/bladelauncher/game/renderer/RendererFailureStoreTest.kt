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
    @Test
    fun recoversBackupSnapshotAndClearRemovesRecoveryFiles() {
        val gameDir = File(
            System.getProperty("java.io.tmpdir"),
            "blade-renderer-recovery-${System.nanoTime()}"
        )
        try {
            RendererFailureStore.recordFailure(
                gameDir,
                "1.21.4",
                "renderer-a",
                "native library load failed"
            )

            val history = File(File(gameDir, ".blade"), "renderer-failures.properties")
            val backup = File(history.parentFile, "${history.name}.bak")
            assertTrue(history.renameTo(backup))

            assertEquals(
                setOf("renderer-a"),
                RendererFailureStore.failedRendererIds(gameDir, "1.21.4")
            )
            assertTrue(history.isFile)

            // Simulate a stale backup left after a successful promotion.
            backup.writeText("stale backup")
            RendererFailureStore.clear(gameDir)

            assertTrue(!history.exists())
            assertTrue(!backup.exists())
            assertTrue(!File(history.parentFile, "${history.name}.tmp").exists())
            assertTrue(RendererFailureStore.failedRendererIds(gameDir, "1.21.4").isEmpty())
        } finally {
            gameDir.deleteRecursively()
        }
    }

}
