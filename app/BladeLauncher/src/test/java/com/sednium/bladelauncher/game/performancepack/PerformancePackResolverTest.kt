/*
 * Blade Launcher
 * Copyright (C) 2026 Sednium Technologies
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
 */

package com.sednium.bladelauncher.game.performancepack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformancePackResolverTest {
    private val device = PerformanceDeviceProfile(PackGpuFamily.ARM_MALI, 2048)

    private fun mod(
        id: String = "sodium",
        versionId: String = "pinned-version-$id",
        required: Boolean = true,
        gameVersions: Set<String> = setOf("1.21.1"),
        loaders: Set<PackLoader> = setOf(PackLoader.FABRIC),
        gpuFamilies: Set<PackGpuFamily> = emptySet(),
        minimumRam: Int = 512,
        conflicts: Set<String> = emptySet()
    ) = PerformanceModSpec(
        projectId = id,
        versionId = versionId,
        fileName = "$id.jar",
        downloadUrl = "https://cdn.example.invalid/$id.jar",
        sha512 = "a".repeat(128),
        gameVersions = gameVersions,
        loaders = loaders,
        gpuFamilies = gpuFamilies,
        minimumAvailableRamMb = minimumRam,
        required = required,
        conflictsWith = conflicts
    )

    private fun pack(vararg mods: PerformanceModSpec) = PerformancePackSpec(
        id = "blade-mali-balanced",
        displayName = "Blade Mali Balanced",
        revision = 1,
        gameVersion = "1.21.1",
        loader = PackLoader.FABRIC,
        mods = mods.toList()
    )

    @Test
    fun acceptsPinnedCompatibleArtifact() {
        val result = PerformancePackResolver.resolve(pack(mod()), device)
        assertTrue(result.canInstall)
        assertEquals(1, result.installableMods.size)
    }

    @Test
    fun blocksUnknownMinecraftCompatibility() {
        val result = PerformancePackResolver.resolve(
            pack(mod(gameVersions = setOf("1.20.1"))), device
        )
        assertFalse(result.canInstall)
        assertEquals("minecraft_version_mismatch", result.issues.first().code)
    }

    @Test
    fun blocksLoaderMismatch() {
        val result = PerformancePackResolver.resolve(
            pack(mod(loaders = setOf(PackLoader.QUILT))), device
        )
        assertFalse(result.canInstall)
    }

    @Test
    fun blocksGpuMismatch() {
        val result = PerformancePackResolver.resolve(
            pack(mod(gpuFamilies = setOf(PackGpuFamily.ADRENO))), device
        )
        assertFalse(result.canInstall)
    }

    @Test
    fun skipsIncompatibleOptionalModWithWarning() {
        val result = PerformancePackResolver.resolve(
            pack(mod(required = false, gameVersions = setOf("1.20.1"))), device
        )
        assertTrue(result.canInstall)
        assertTrue(result.installableMods.isEmpty())
        assertEquals(1, result.skippedOptionalMods.size)
        assertEquals(PackIssueSeverity.WARNING, result.issues.single().severity)
    }

    @Test
    fun blocksArtifactPathTraversal() {
        val invalid = mod().copy(fileName = "../outside.jar")
        val result = PerformancePackResolver.resolve(pack(invalid), device)
        assertFalse(result.canInstall)
        assertEquals("unsafe_file_name", result.issues.first().code)
    }

    @Test
    fun blocksNonHttpsDownloadUrls() {
        val invalid = mod().copy(downloadUrl = "http://cdn.example.invalid/mod.jar")
        val result = PerformancePackResolver.resolve(pack(invalid), device)
        assertFalse(result.canInstall)
        assertEquals("insecure_download_url", result.issues.first().code)
    }

    @Test
    fun blocksArtifactsWithoutSha512() {
        val invalid = mod().copy(sha512 = "not-a-hash")
        val result = PerformancePackResolver.resolve(pack(invalid), device)
        assertFalse(result.canInstall)
        assertEquals("invalid_sha512", result.issues.first().code)
    }

    @Test
    fun blocksConflictingMods() {
        val result = PerformancePackResolver.resolve(
            pack(mod(id = "renderer-a", conflicts = setOf("renderer-b")), mod(id = "renderer-b")),
            device
        )
        assertFalse(result.canInstall)
        assertTrue(result.issues.any { it.code == "mod_conflict" })
    }

    @Test
    fun blocksDuplicateProjectEntries() {
        val result = PerformancePackResolver.resolve(
            pack(mod(id = "same"), mod(id = "same", versionId = "another")),
            device
        )
        assertFalse(result.canInstall)
        assertTrue(result.issues.any { it.code == "duplicate_project" })
    }

    @Test
    fun blocksInsufficientAvailableMemory() {
        val result = PerformancePackResolver.resolve(
            pack(mod(minimumRam = 4096)), device
        )
        assertFalse(result.canInstall)
        assertTrue(result.issues.any { it.code == "insufficient_memory" })
    }
}
