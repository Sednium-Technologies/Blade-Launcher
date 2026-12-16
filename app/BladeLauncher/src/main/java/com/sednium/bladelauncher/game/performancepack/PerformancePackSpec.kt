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

/**
 * Immutable, pinned input for a curated client-side performance pack.
 *
 * A catalog entry is installable only when its exact file and checksum are
 * known. Project IDs alone are deliberately insufficient for reproducible installs.
 */
data class PerformancePackSpec(
    val id: String,
    val displayName: String,
    val revision: Int,
    val gameVersion: String,
    val loader: PackLoader,
    val mods: List<PerformanceModSpec>
)

data class PerformanceModSpec(
    val projectId: String,
    val versionId: String,
    val fileName: String,
    val downloadUrl: String,
    val sha512: String,
    val gameVersions: Set<String>,
    val loaders: Set<PackLoader>,
    val gpuFamilies: Set<PackGpuFamily> = emptySet(),
    val minimumAvailableRamMb: Int = 0,
    val required: Boolean = true,
    val conflictsWith: Set<String> = emptySet()
)

enum class PackLoader { FABRIC, FORGE, NEOFORGE, QUILT }
enum class PackGpuFamily { ADRENO, ARM_MALI, POWERVR, INTEL, OTHER }

data class PerformanceDeviceProfile(
    val gpuFamily: PackGpuFamily,
    val availableRamMb: Int
)

enum class PackIssueSeverity { WARNING, BLOCKING }

data class PerformancePackIssue(
    val code: String,
    val message: String,
    val severity: PackIssueSeverity,
    val projectId: String? = null
)

data class ResolvedPerformancePack(
    val packId: String,
    val revision: Int,
    val installableMods: List<PerformanceModSpec>,
    val skippedOptionalMods: List<PerformanceModSpec>,
    val issues: List<PerformancePackIssue>
) {
    val canInstall: Boolean
        get() = issues.none { it.severity == PackIssueSeverity.BLOCKING }
}

/**
 * Performs deterministic, offline validation before any files are downloaded.
 * This resolver does not silently substitute versions or ignore hard conflicts.
 */
object PerformancePackResolver {
    private val sha512Pattern = Regex("^[a-fA-F0-9]{128}$")

    fun resolve(
        pack: PerformancePackSpec,
        device: PerformanceDeviceProfile
    ): ResolvedPerformancePack {
        val issues = mutableListOf<PerformancePackIssue>()
        val accepted = mutableListOf<PerformanceModSpec>()
        val skipped = mutableListOf<PerformanceModSpec>()

        if (pack.id.isBlank() || pack.revision < 1 || pack.gameVersion.isBlank()) {
            issues += blocking("invalid_pack_metadata", "Pack identity, revision and Minecraft version must be valid.")
        }

        val duplicateIds = pack.mods.groupingBy { it.projectId }.eachCount()
            .filterValues { it > 1 }.keys
        duplicateIds.forEach { id ->
            issues += blocking("duplicate_project", "The pack contains project '$id' more than once.", id)
        }

        pack.mods.distinctBy { it.projectId }.forEach { mod ->
            val validation = validateArtifact(pack, device, mod)
            if (validation == null) {
                accepted += mod
            } else if (mod.required) {
                issues += validation.copy(severity = PackIssueSeverity.BLOCKING)
            } else {
                skipped += mod
                issues += validation.copy(severity = PackIssueSeverity.WARNING)
            }
        }

        val acceptedIds = accepted.mapTo(mutableSetOf()) { it.projectId }
        accepted.forEach { mod ->
            val conflict = mod.conflictsWith.firstOrNull { it in acceptedIds }
            if (conflict != null) {
                issues += blocking(
                    "mod_conflict",
                    "${mod.projectId} conflicts with ${conflict}; remove one entry from the pack definition.",
                    mod.projectId
                )
            }
        }

        return ResolvedPerformancePack(
            packId = pack.id,
            revision = pack.revision,
            installableMods = accepted,
            skippedOptionalMods = skipped,
            issues = issues
        )
    }

    private fun validateArtifact(
        pack: PerformancePackSpec,
        device: PerformanceDeviceProfile,
        mod: PerformanceModSpec
    ): PerformancePackIssue? {
        if (mod.projectId.isBlank() || mod.versionId.isBlank() || mod.fileName.isBlank()) {
            return warningOrError("incomplete_artifact", "A pinned project, version and file name are required.", mod.projectId)
        }
        val parsedUrl = runCatching { java.net.URI(mod.downloadUrl) }.getOrNull()
        if (parsedUrl?.scheme?.equals("https", ignoreCase = true) != true ||
            parsedUrl.host.isNullOrBlank() || parsedUrl.userInfo != null
        ) {
            return warningOrError("insecure_download_url", "Mod downloads must use an absolute HTTPS URL without embedded credentials.", mod.projectId)
        }
        if (!mod.fileName.matches(Regex("^[A-Za-z0-9][A-Za-z0-9._+-]{0,180}\\.jar$")) ||
            mod.fileName == "." || mod.fileName == ".."
        ) {
            return warningOrError("unsafe_file_name", "Mod artifact names must be plain JAR file names without directory paths.", mod.projectId)
        }
        if (!sha512Pattern.matches(mod.sha512)) {
            return warningOrError("invalid_sha512", "A valid SHA-512 checksum is required for every artifact.", mod.projectId)
        }
        if (pack.gameVersion !in mod.gameVersions) {
            return warningOrError("minecraft_version_mismatch", "The artifact is not explicitly verified for Minecraft ${pack.gameVersion}.", mod.projectId)
        }
        if (pack.loader !in mod.loaders) {
            return warningOrError("loader_mismatch", "The artifact is not verified for ${pack.loader}.", mod.projectId)
        }
        if (mod.gpuFamilies.isNotEmpty() && device.gpuFamily !in mod.gpuFamilies) {
            return warningOrError("gpu_not_supported", "The artifact is not verified for GPU family ${device.gpuFamily}.", mod.projectId)
        }
        if (device.availableRamMb < mod.minimumAvailableRamMb) {
            return warningOrError(
                "insufficient_memory",
                "The artifact requires at least ${mod.minimumAvailableRamMb} MB available RAM; detected ${device.availableRamMb} MB.",
                mod.projectId
            )
        }
        return null
    }

    private fun warningOrError(code: String, message: String, projectId: String?) =
        PerformancePackIssue(code, message, PackIssueSeverity.BLOCKING, projectId)

    private fun blocking(code: String, message: String, projectId: String? = null) =
        PerformancePackIssue(code, message, PackIssueSeverity.BLOCKING, projectId)
}
