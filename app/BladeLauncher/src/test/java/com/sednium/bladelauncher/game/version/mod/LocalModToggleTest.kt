/*
 * Zalith Launcher 2
 * Copyright (C) 2025-2026 MovTery <movtery228@qq.com> and contributors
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

package com.sednium.bladelauncher.game.version.mod

import com.sednium.bladelauncher.game.addons.modloader.ModLoader
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LocalModToggleTest {
    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("blade-local-mod-test").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun newMod(fileName: String, content: String = fileName): LocalMod {
        val file = File(dir, fileName).apply { writeText(content) }
        return LocalMod(
            modFile = file,
            fileSize = file.length(),
            id = fileName,
            loader = ModLoader.FABRIC,
            name = fileName,
            authors = emptyList()
        )
    }

    @Test
    fun disableAndEnableUseDisabledModSuffix() = runBlocking {
        val mod = newMod("a.jar")
        assertNull(mod.disable())
        assertEquals("a.jar$DISABLED_MOD_SUFFIX", mod.file.name)
        assertTrue(mod.file.isDisabled())

        assertNull(mod.enable())
        assertEquals("a.jar", mod.file.name)
        assertTrue(mod.file.isEnabled())
    }

    @Test
    fun enableMergesIntoIdenticalExistingFile() = runBlocking {
        val mod = newMod("sodium.jar", "same-bytes")
        mod.disable()
        File(dir, "sodium.jar").writeText("same-bytes")

        val removed = mod.enable()

        assertEquals(File(dir, "sodium.jar$DISABLED_MOD_SUFFIX"), removed)
        assertTrue(File(dir, "sodium.jar").exists())
        assertFalse(File(dir, "sodium.jar$DISABLED_MOD_SUFFIX").exists())
    }

    @Test
    fun enableKeepsBothWhenExistingFileDiffers() = runBlocking {
        val mod = newMod("sodium.jar", "old-bytes")
        mod.disable()
        File(dir, "sodium.jar").writeText("new-bytes")

        val removed = mod.enable()

        assertNull(removed)
        assertEquals(File(dir, "sodium (1).jar"), mod.file)
        assertTrue(File(dir, "sodium.jar").exists())
        assertTrue(File(dir, "sodium (1).jar").exists())
    }

    @Test
    fun disableMergesIntoIdenticalExistingDisabledFile() = runBlocking {
        val first = newMod("sodium.jar", "same-bytes")
        first.disable()
        val second = newMod("sodium.jar", "same-bytes")

        val removed = second.disable()

        assertEquals(File(dir, "sodium.jar"), removed)
        assertTrue(File(dir, "sodium.jar$DISABLED_MOD_SUFFIX").exists())
        assertFalse(File(dir, "sodium.jar").exists())
    }

    @Test
    fun disableKeepsBothWhenExistingDisabledFileDiffers() = runBlocking {
        val first = newMod("sodium.jar", "old-bytes")
        first.disable()
        val second = newMod("sodium.jar", "new-bytes")

        val removed = second.disable()

        assertNull(removed)
        assertEquals(File(dir, "sodium.jar (1)$DISABLED_MOD_SUFFIX"), second.file)
        assertTrue(File(dir, "sodium.jar$DISABLED_MOD_SUFFIX").exists())
        assertTrue(File(dir, "sodium.jar (1)$DISABLED_MOD_SUFFIX").exists())
    }
}
