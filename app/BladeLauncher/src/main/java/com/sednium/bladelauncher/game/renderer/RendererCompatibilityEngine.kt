/*
 * Blade Launcher
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.sednium.bladelauncher.game.renderer

import android.content.Context
import com.sednium.bladelauncher.game.renderer.renderers.AutoRenderer
import com.sednium.bladelauncher.game.renderer.renderers.FreedrenoRenderer
import com.sednium.bladelauncher.game.renderer.renderers.GL4ESRenderer
import com.sednium.bladelauncher.game.renderer.renderers.LTWRenderer
import com.sednium.bladelauncher.game.renderer.renderers.MobileGluesRenderer
import com.sednium.bladelauncher.game.renderer.renderers.NGGL4ESRenderer
import com.sednium.bladelauncher.game.renderer.renderers.PanfrostRenderer
import com.sednium.bladelauncher.game.renderer.renderers.VirGLRenderer
import com.sednium.bladelauncher.game.renderer.renderers.VulkanZinkRenderer
import com.sednium.bladelauncher.utils.device.DeviceHardwareProfiler
import com.sednium.bladelauncher.utils.device.GpuFamily
import com.sednium.bladelauncher.utils.device.HardwareProbeEngine
import com.sednium.bladelauncher.utils.device.HardwareProbeResult
import com.sednium.bladelauncher.utils.string.isBiggerTo
import com.sednium.bladelauncher.utils.string.isLowerTo
import java.io.File

enum class CompatibilityTier {
    RECOMMENDED,
    COMPATIBLE,
    EXPERIMENTAL,
    UNSUPPORTED
}

data class RendererCompatibility(
    val rendererId: String,
    val rendererName: String,
    val uniqueIdentifier: String,
    val tier: CompatibilityTier,
    val reason: String,
    val recommendedMemoryCapMb: Int? = null,
    val missingNativeLibs: List<String> = emptyList()
)

/**
 * Deterministic renderer compatibility matrix mapping `(HardwareProbeResult, MC version, Java version, ABI libs)`
 * to a [CompatibilityTier], concise explanation, and optional low-RAM heap cap advisory.
 */
object RendererCompatibilityEngine {
    /** Exact native libraries bundled under `app/BladeLauncher/src/main/jniLibs/<abi>/`. */
    val BUNDLED_NATIVE_LIBS_BY_ABI: Map<String, Set<String>> = mapOf(
        "arm64-v8a" to setOf(
            "libc++_shared.so",
            "libEGL_angle.so",
            "libgl4es_114.so",
            "libGLESv2_angle.so",
            "libjnidispatch.so",
            "libltw.so",
            "libmobileglues.so",
            "libng_gl4es.so",
            "libOSMesa_2121.so",
            "libOSMesa_2300d.so",
            "libOSMesa_8.so",
            "libSDL3.so",
            "libshaderconv.so",
            "libunpack200.so",
            "libvirgl_test_server.so",
            "libVkLayer_khronos_timeline_semaphore.so",
            "libvulkan_freedreno.so"
        ),
        "armeabi-v7a" to setOf(
            "libc++_shared.so",
            "libEGL_angle.so",
            "libepoxy_0.so",
            "libgl4es_114.so",
            "libGLESv2_angle.so",
            "libjnidispatch.so",
            "libltw.so",
            "libmobileglues.so",
            "libng_gl4es.so",
            "libOSMesa_2121.so",
            "libOSMesa_2300d.so",
            "libOSMesa_8.so",
            "libSDL3.so",
            "libshaderconv.so",
            "libtwitchsdk.so",
            "libunpack200.so",
            "libvirglrenderer_1.so",
            "libvirgl_test_server.so"
        ),
        "x86_64" to setOf(
            "libc++_shared.so",
            "libEGL_angle.so",
            "libepoxy_0.so",
            "libgl4es_114.so",
            "libGLESv2_angle.so",
            "libjnidispatch.so",
            "libmobileglues.so",
            "libng_gl4es.so",
            "libOSMesa_2121.so",
            "libOSMesa_2300d.so",
            "libOSMesa_8.so",
            "libSDL3.so",
            "libshaderconv.so",
            "libunpack200.so",
            "libvirglrenderer_1.so",
            "libvirgl_test_server.so"
        ),
        "x86" to setOf(
            "libc++_shared.so",
            "libEGL_angle.so",
            "libgl4es_114.so",
            "libGLESv2_angle.so",
            "libjnidispatch.so",
            "libng_gl4es.so",
            "libSDL3.so",
            "libshaderconv.so",
            "libunpack200.so"
        )
    )

    private val BUILTIN_CANDIDATES: List<RendererInterface> = listOf(
        LTWRenderer,
        MobileGluesRenderer,
        NGGL4ESRenderer,
        GL4ESRenderer,
        VulkanZinkRenderer,
        VirGLRenderer,
        FreedrenoRenderer,
        PanfrostRenderer
    )

    fun requiredNativeLibsForRenderer(renderer: RendererInterface): List<String> {
        return when (renderer.getRendererId()) {
            AutoRenderer.getRendererId() -> emptyList()
            VirGLRenderer.getRendererId() -> listOf("libOSMesa_2121.so", "libvirgl_test_server.so")
            VulkanZinkRenderer.getRendererId() -> listOf("libOSMesa_8.so")
            FreedrenoRenderer.getRendererId() -> listOf("libOSMesa_8.so")
            PanfrostRenderer.getRendererId() -> listOf("libOSMesa_2300d.so")
            else -> listOf(renderer.getRendererLibrary()).filter { it.isNotBlank() }
        }
    }

    fun nativeLibsPredicateForAbi(abi: String, nativeLibraryDir: String? = null): (String) -> Boolean {
        val normalized = HardwareProbeEngine.normalizeAbi(abi)
        val bundled = BUNDLED_NATIVE_LIBS_BY_ABI[normalized]
        return { libName ->
            val existsOnDisk = !nativeLibraryDir.isNullOrBlank() &&
                runCatching { File(nativeLibraryDir, libName).exists() }.getOrDefault(false)
            existsOnDisk || (bundled?.contains(libName) ?: false)
        }
    }

    fun nativeLibsPredicateForContext(context: Context, abi: String): (String) -> Boolean {
        val nativeDir = runCatching { context.applicationInfo.nativeLibraryDir }.getOrNull()
        return nativeLibsPredicateForAbi(abi, nativeDir)
    }

    fun missingNativeLibs(
        renderer: RendererInterface,
        abi: String,
        availableNativeLibs: (String) -> Boolean = nativeLibsPredicateForAbi(abi)
    ): List<String> {
        return requiredNativeLibsForRenderer(renderer).filterNot(availableNativeLibs)
    }

    fun recommendMemoryCapMb(probe: HardwareProbeResult): Int? {
        val ram = probe.totalRamMb
        return when {
            ram <= 0L -> null
            ram <= 2048L -> 768
            ram <= 3072L -> 1280
            ram <= 4096L -> 1792
            ram <= 6144L -> 2560
            else -> null
        }
    }

    fun assess(
        renderer: RendererInterface,
        probe: HardwareProbeResult,
        targetMinecraftVersion: String? = null,
        selectedJavaVersion: Int? = null,
        availableNativeLibs: ((String) -> Boolean)? = null
    ): RendererCompatibility {
        val memoryCapMb = recommendMemoryCapMb(probe)
        val libCheck = availableNativeLibs ?: nativeLibsPredicateForAbi(probe.cpuAbi)

        if (renderer.getUniqueIdentifier() == AutoRenderer.getUniqueIdentifier() ||
            renderer.getRendererId() == AutoRenderer.getRendererId()
        ) {
            val best = selectBestRenderer(
                candidates = BUILTIN_CANDIDATES,
                probe = probe,
                targetMinecraftVersion = targetMinecraftVersion,
                selectedJavaVersion = selectedJavaVersion,
                availableNativeLibs = libCheck
            )
            val baseReason = "Auto selects ${best.getRendererName()} for ${probe.gpuDisplayLabel}"
            return RendererCompatibility(
                rendererId = renderer.getRendererId(),
                rendererName = renderer.getRendererName(),
                uniqueIdentifier = renderer.getUniqueIdentifier(),
                tier = CompatibilityTier.RECOMMENDED,
                reason = appendMemoryAdvisory(baseReason, memoryCapMb),
                recommendedMemoryCapMb = memoryCapMb
            )
        }

        val missing = missingNativeLibs(renderer, probe.cpuAbi, libCheck)
        if (missing.isNotEmpty()) {
            return RendererCompatibility(
                rendererId = renderer.getRendererId(),
                rendererName = renderer.getRendererName(),
                uniqueIdentifier = renderer.getUniqueIdentifier(),
                tier = CompatibilityTier.UNSUPPORTED,
                reason = "Missing ${missing.joinToString(", ")} for ${probe.cpuAbi}",
                recommendedMemoryCapMb = memoryCapMb,
                missingNativeLibs = missing
            )
        }

        val cleanMc = targetMinecraftVersion?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanMc != null) {
            val minVer = renderer.getMinMCVersion()
            val maxVer = renderer.getMaxMCVersion()
            if (minVer != null && runCatching { cleanMc.isLowerTo(minVer) }.getOrDefault(false)) {
                return RendererCompatibility(
                    rendererId = renderer.getRendererId(),
                    rendererName = renderer.getRendererName(),
                    uniqueIdentifier = renderer.getUniqueIdentifier(),
                    tier = CompatibilityTier.UNSUPPORTED,
                    reason = "Requires Minecraft $minVer or newer",
                    recommendedMemoryCapMb = memoryCapMb
                )
            }
            if (maxVer != null && runCatching { cleanMc.isBiggerTo(maxVer) }.getOrDefault(false)) {
                return RendererCompatibility(
                    rendererId = renderer.getRendererId(),
                    rendererName = renderer.getRendererName(),
                    uniqueIdentifier = renderer.getUniqueIdentifier(),
                    tier = CompatibilityTier.UNSUPPORTED,
                    reason = "Supports up to Minecraft $maxVer",
                    recommendedMemoryCapMb = memoryCapMb
                )
            }
        }

        val isLegacyMc = DeviceHardwareProfiler.isLegacyMinecraftVersion(cleanMc)
        val isMc264OrNewer = isMinecraft26_4OrNewer(cleanMc)
        val isMc1215OrNewer = isMinecraft1_21_5OrNewer(cleanMc)
        val javaWarning = evaluateJavaAdvisory(cleanMc, selectedJavaVersion)

        val (tier, baseReason) = when (renderer.getRendererId()) {
            VulkanZinkRenderer.getRendererId() -> when {
                !probe.vulkanSupported || probe.vulkanVersion < 1.1 ->
                    CompatibilityTier.UNSUPPORTED to "Requires Vulkan 1.1+ — unavailable on this GPU"
                probe.vulkanCapabilities != null && !probe.vulkanCapabilities.isVersionSupported ->
                    CompatibilityTier.UNSUPPORTED to "Vulkan ${probe.vulkanCapabilities.versionString} < 1.2 required by Zink"
                !probe.is64Bit ->
                    CompatibilityTier.UNSUPPORTED to "Requires 64-bit ABI for Turnip / Zink"
                probe.androidSdkInt in 1..28 ->
                    CompatibilityTier.EXPERIMENTAL to "Vulkan Zink works best on Android 10+"
                probe.gpuFamily == GpuFamily.QUALCOMM_ADRENO && !isLegacyMc ->
                    CompatibilityTier.RECOMMENDED to "Best fit for Adreno + modern Minecraft"
                probe.gpuFamily == GpuFamily.QUALCOMM_ADRENO ->
                    CompatibilityTier.COMPATIBLE to "Works on Adreno; NG-GL4ES is recommended for legacy Minecraft"
                probe.gpuFamily == GpuFamily.SAMSUNG_XCLIPSE || probe.gpuFamily == GpuFamily.AMD_MESA ->
                    CompatibilityTier.COMPATIBLE to "Vulkan-capable GPU — test shader stability"
                probe.gpuFamily == GpuFamily.SWIFTSHADER ->
                    CompatibilityTier.EXPERIMENTAL to "Software Vulkan renderer detected — slow performance"
                probe.gpuFamily == GpuFamily.ARM_MALI || probe.gpuFamily == GpuFamily.POWERVR ->
                    CompatibilityTier.EXPERIMENTAL to "System Vulkan driver may glitch vs OpenLTW"
                else ->
                    CompatibilityTier.COMPATIBLE to "Requires working system Vulkan 1.1+ driver"
            }

            FreedrenoRenderer.getRendererId() -> when {
                !probe.is64Bit ->
                    CompatibilityTier.UNSUPPORTED to "Freedreno / Turnip requires 64-bit Adreno"
                probe.gpuFamily != GpuFamily.QUALCOMM_ADRENO ->
                    CompatibilityTier.UNSUPPORTED to "Freedreno is designed for Qualcomm Adreno GPUs"
                !probe.vulkanSupported || probe.vulkanVersion < 1.1 ->
                    CompatibilityTier.EXPERIMENTAL to "Vulkan 1.1+ recommended for Freedreno / Turnip"
                else ->
                    CompatibilityTier.COMPATIBLE to "Compatible with 64-bit Qualcomm Adreno"
            }

            PanfrostRenderer.getRendererId() -> when {
                probe.gpuFamily != GpuFamily.ARM_MALI ->
                    CompatibilityTier.UNSUPPORTED to "Panfrost is designed for ARM Mali GPUs"
                else ->
                    CompatibilityTier.COMPATIBLE to "Compatible with ARM Mali (up to MC 1.21.4)"
            }

            VirGLRenderer.getRendererId() ->
                CompatibilityTier.EXPERIMENTAL to "VirGL server mode has high overhead; prefer OpenLTW or Zink"

            LTWRenderer.getRendererId() -> when {
                probe.glesVersion > 0.0 && probe.glesVersion < 3.0 ->
                    CompatibilityTier.UNSUPPORTED to "Requires OpenGL ES 3.0+"
                probe.gpuFamily == GpuFamily.SWIFTSHADER ->
                    CompatibilityTier.EXPERIMENTAL to "Software renderer detected — limited OpenLTW performance"
                isLegacyMc ->
                    CompatibilityTier.COMPATIBLE to "Works, though NG-GL4ES is recommended for legacy Minecraft"
                probe.gpuFamily == GpuFamily.QUALCOMM_ADRENO &&
                    probe.is64Bit &&
                    probe.vulkanSupported &&
                    probe.vulkanVersion >= 1.1 &&
                    (probe.androidSdkInt == 0 || probe.androidSdkInt >= 29) ->
                    CompatibilityTier.COMPATIBLE to "Reliable fallback; Vulkan Zink is recommended on 64-bit Adreno"
                probe.gpuFamily == GpuFamily.INTEL_MESA ->
                    CompatibilityTier.COMPATIBLE to "Compatible fallback; NG-GL4ES is recommended for Intel / Mesa"
                else ->
                    CompatibilityTier.RECOMMENDED to if (isMc264OrNewer) {
                        "Best OpenGL fit for ${probe.gpuDisplayLabel} (uses prefer_opengl on MC 26.4+)"
                    } else {
                        "Best fit for ${probe.gpuDisplayLabel} + modern Minecraft"
                    }
            }

            MobileGluesRenderer.getRendererId() -> when {
                probe.glesVersion > 0.0 && probe.glesVersion < 3.0 ->
                    CompatibilityTier.UNSUPPORTED to "Requires OpenGL ES 3.0+"
                isLegacyMc ->
                    CompatibilityTier.EXPERIMENTAL to "NG-GL4ES is recommended for legacy Minecraft"
                probe.glesVersion >= 3.2 ->
                    CompatibilityTier.COMPATIBLE to "GLES 3.2+ translator with Mali OIT safeguard"
                else ->
                    CompatibilityTier.EXPERIMENTAL to "Works best with OpenGL ES 3.2+"
            }

            NGGL4ESRenderer.getRendererId() -> when {
                isLegacyMc ->
                    CompatibilityTier.RECOMMENDED to "Best fit for legacy Minecraft (<= 1.16.5)"
                probe.gpuFamily == GpuFamily.INTEL_MESA ->
                    CompatibilityTier.RECOMMENDED to "Best fit for Intel / Mesa and emulator GPUs"
                probe.gpuFamily == GpuFamily.SWIFTSHADER ->
                    CompatibilityTier.COMPATIBLE to "Safe software-rendering fallback"
                isMc1215OrNewer ->
                    CompatibilityTier.EXPERIMENTAL to "Limited modern shader support; prefer OpenLTW or Zink"
                else ->
                    CompatibilityTier.COMPATIBLE to "Compatible OpenGL ES 3 wrapper"
            }

            GL4ESRenderer.getRendererId() -> when {
                isLegacyMc ->
                    CompatibilityTier.COMPATIBLE to "Legacy OpenGL ES 2 fallback"
                else ->
                    CompatibilityTier.EXPERIMENTAL to "OpenGL ES 2 fallback — limited modern shader support"
            }

            else ->
                CompatibilityTier.COMPATIBLE to "External / plugin renderer"
        }

        val combinedReason = buildString {
            append(baseReason)
            if (javaWarning != null && tier != CompatibilityTier.UNSUPPORTED) {
                append("; ").append(javaWarning)
            }
        }
        val finalReason = if (tier == CompatibilityTier.RECOMMENDED || tier == CompatibilityTier.COMPATIBLE) {
            appendMemoryAdvisory(combinedReason, memoryCapMb)
        } else {
            combinedReason
        }

        return RendererCompatibility(
            rendererId = renderer.getRendererId(),
            rendererName = renderer.getRendererName(),
            uniqueIdentifier = renderer.getUniqueIdentifier(),
            tier = tier,
            reason = finalReason,
            recommendedMemoryCapMb = memoryCapMb
        )
    }

    fun assessAll(
        renderers: List<RendererInterface>,
        probe: HardwareProbeResult,
        targetMinecraftVersion: String? = null,
        selectedJavaVersion: Int? = null,
        availableNativeLibs: ((String) -> Boolean)? = null
    ): List<RendererCompatibility> {
        val libCheck = availableNativeLibs ?: nativeLibsPredicateForAbi(probe.cpuAbi)
        return renderers.map {
            assess(it, probe, targetMinecraftVersion, selectedJavaVersion, libCheck)
        }
    }

    /**
     * Picks the best concrete renderer for first-run Auto selection, respecting Blade's verified
     * routing rules and skipping renderers whose native library is missing on the current ABI.
     */
    fun selectBestRenderer(
        candidates: List<RendererInterface>,
        probe: HardwareProbeResult,
        targetMinecraftVersion: String? = null,
        selectedJavaVersion: Int? = null,
        availableNativeLibs: ((String) -> Boolean)? = null
    ): RendererInterface {
        val concrete = candidates.filter {
            it.getUniqueIdentifier() != AutoRenderer.getUniqueIdentifier() &&
                it.getRendererId() != AutoRenderer.getRendererId()
        }.ifEmpty { BUILTIN_CANDIDATES }
        val libCheck = availableNativeLibs ?: nativeLibsPredicateForAbi(probe.cpuAbi)

        val preferred = DeviceHardwareProfiler.resolveRenderer(
            profile = probe.toDeviceProfile(),
            minecraftVersion = targetMinecraftVersion,
            candidates = concrete
        )
        val preferredAssessment = assess(preferred, probe, targetMinecraftVersion, selectedJavaVersion, libCheck)
        if (preferredAssessment.tier == CompatibilityTier.RECOMMENDED ||
            preferredAssessment.tier == CompatibilityTier.COMPATIBLE
        ) {
            return preferred
        }

        return concrete
            .map { renderer -> renderer to assess(renderer, probe, targetMinecraftVersion, selectedJavaVersion, libCheck) }
            .filter { (_, result) -> result.tier != CompatibilityTier.UNSUPPORTED }
            .minByOrNull { (_, result) -> tierRank(result.tier) }
            ?.first
            ?: preferred
    }

    private fun tierRank(tier: CompatibilityTier): Int = when (tier) {
        CompatibilityTier.RECOMMENDED -> 0
        CompatibilityTier.COMPATIBLE -> 1
        CompatibilityTier.EXPERIMENTAL -> 2
        CompatibilityTier.UNSUPPORTED -> 3
    }

    private fun appendMemoryAdvisory(reason: String, memoryCapMb: Int?): String {
        return if (memoryCapMb != null) {
            "$reason · Low RAM detected: capping heap safely (${memoryCapMb}MB)"
        } else {
            reason
        }
    }

    private fun evaluateJavaAdvisory(minecraftVersion: String?, selectedJavaVersion: Int?): String? {
        if (minecraftVersion.isNullOrBlank() || selectedJavaVersion == null || selectedJavaVersion <= 0) return null
        return when {
            isMinecraft26_4OrNewer(minecraftVersion) && selectedJavaVersion < 21 ->
                "Java 21+ recommended for Minecraft $minecraftVersion"
            isMinecraft1_21_5OrNewer(minecraftVersion) && selectedJavaVersion < 21 ->
                "Java 21+ recommended for Minecraft $minecraftVersion"
            isMinecraft1_18OrNewer(minecraftVersion) && selectedJavaVersion < 17 ->
                "Java 17+ recommended for Minecraft $minecraftVersion"
            else -> null
        }
    }

    private fun parseMajorMinor(version: String?): Pair<Int, Int>? {
        val raw = version?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val match = Regex("""^(\d+)\.(\d+)""").find(raw) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].toIntOrNull() ?: return null
        return major to minor
    }

    private fun isMinecraft26_4OrNewer(version: String?): Boolean {
        val (major, minor) = parseMajorMinor(version) ?: return false
        return major > 26 || (major == 26 && minor >= 4)
    }

    private fun isMinecraft1_21_5OrNewer(version: String?): Boolean {
        val raw = version?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val match = Regex("""^(\d+)\.(\d+)(?:\.(\d+))?""").find(raw) ?: return false
        val major = match.groupValues[1].toIntOrNull() ?: return false
        val minor = match.groupValues[2].toIntOrNull() ?: return false
        val patch = match.groupValues.getOrNull(3)?.toIntOrNull() ?: 0
        return major > 1 || (major == 1 && (minor > 21 || (minor == 21 && patch >= 5)))
    }

    private fun isMinecraft1_18OrNewer(version: String?): Boolean {
        val (major, minor) = parseMajorMinor(version) ?: return false
        return major > 1 || (major == 1 && minor >= 18)
    }
}
