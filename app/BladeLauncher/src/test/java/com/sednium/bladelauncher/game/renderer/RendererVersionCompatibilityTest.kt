package com.sednium.bladelauncher.game.renderer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RendererVersionCompatibilityTest {
    @Test
    fun acceptsVersionInsideDeclaredRange() {
        assertTrue(RendererVersionCompatibility.supports("1.20.4", "1.17", "1.21.4"))
    }

    @Test
    fun rejectsVersionBelowMinimum() {
        assertFalse(RendererVersionCompatibility.supports("1.16.5", "1.17", null))
    }

    @Test
    fun rejectsVersionAboveMaximum() {
        assertFalse(RendererVersionCompatibility.supports("1.21.5", null, "1.21.4"))
    }

    @Test
    fun comparesDifferentVersionComponentCounts() {
        assertTrue(RendererVersionCompatibility.supports("1.21", "1.21.0", "1.21.9"))
    }

    @Test
    fun leavesUnknownSnapshotIdentifiersUnfiltered() {
        assertTrue(RendererVersionCompatibility.supports("26.3-snapshot-5", "1.17", "1.21.4"))
        assertTrue(RendererVersionCompatibility.supports("1.20.4", null, null))
    }
}
