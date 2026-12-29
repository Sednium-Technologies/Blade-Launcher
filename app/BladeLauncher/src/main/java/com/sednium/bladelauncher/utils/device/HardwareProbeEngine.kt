/*
 * Blade Launcher
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.sednium.bladelauncher.utils.device

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import com.sednium.bladelauncher.utils.logging.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class ProbeStatus {
    OK,
    DEGRADED,
    UNKNOWN
}

data class ParsedGpuInfo(
    val family: GpuFamily,
    val vendor: String,
    val renderer: String,
    val driverVersion: String
)

data class HardwareProbeResult(
    val gpuFamily: GpuFamily,
    val gpuVendor: String,
    val gpuRenderer: String,
    val gpuDriverVersion: String,
    val glesVersion: Double,
    val glesExtensions: Set<String> = emptySet(),
    val hasComputeShaderSupport: Boolean = false,
    val hasSsboSupport: Boolean = false,
    val hasBufferStorageSupport: Boolean = false,
    val vulkanSupported: Boolean = false,
    val vulkanVersion: Double = 0.0,
    val vulkanCapabilities: VulkanCapabilities? = null,
    val hasCustomVulkanDriver: Boolean = false,
    val cpuAbi: String = "unknown",
    val supportedAbis: List<String> = emptyList(),
    val is64Bit: Boolean = true,
    val cpuCores: Int = 1,
    val totalRamMb: Long = 0L,
    val availableRamMb: Long = 0L,
    val androidSdkInt: Int = 0,
    val probeStatus: ProbeStatus = ProbeStatus.OK,
    val diagnostics: List<String> = emptyList()
) {
    val isLowRam: Boolean get() = totalRamMb in 1..4096L
    val isVeryLowRam: Boolean get() = totalRamMb in 1..3072L

    val gpuDisplayLabel: String
        get() = gpuRenderer.takeIf { it.isNotBlank() } ?: when (gpuFamily) {
            GpuFamily.QUALCOMM_ADRENO -> "Adreno"
            GpuFamily.ARM_MALI -> "Mali"
            GpuFamily.POWERVR -> "PowerVR"
            GpuFamily.SAMSUNG_XCLIPSE -> "Samsung Xclipse"
            GpuFamily.INTEL_MESA -> "Intel / Mesa"
            GpuFamily.AMD_MESA -> "AMD / Mesa"
            GpuFamily.SWIFTSHADER -> "SwiftShader"
            GpuFamily.UNKNOWN -> "Unknown GPU"
        }

    fun toDeviceProfile(): DeviceProfile = DeviceProfile(
        gpuFamily = gpuFamily,
        gpuRendererName = gpuDisplayLabel,
        is64Bit = is64Bit,
        totalRamMb = totalRamMb,
        androidSdkInt = androidSdkInt,
        glesVersion = glesVersion,
        vulkanVersion = vulkanCapabilities?.apiVersionDouble?.takeIf { it > vulkanVersion } ?: vulkanVersion
    )
}

/**
 * Multi-signal background hardware prober.
 * All native/EGL/Vulkan queries run off the main thread with timeouts and defensive error handling
 * so quirky OEM drivers degrade cleanly instead of crashing launcher startup.
 */
object HardwareProbeEngine {
    private const val TAG = "HardwareProbeEngine"
    private const val DEFAULT_TIMEOUT_MS = 2_500L

    private val GENERIC_GPU_STRINGS = setOf(
        "null",
        "unknown",
        "n/a",
        "none",
        "generic",
        "undefined",
        "error",
        "unknown gpu"
    )

    private val probeMutex = Mutex()
    private val _probeState = MutableStateFlow<HardwareProbeResult?>(null)
    val probeState: StateFlow<HardwareProbeResult?> = _probeState.asStateFlow()

    private data class RawGlInfo(
        val vendor: String?,
        val renderer: String?,
        val version: String?,
        val extensions: String?
    )

    fun warmUpAsync(context: Context, scope: CoroutineScope) {
        val appContext = context.applicationContext ?: context
        scope.launch(Dispatchers.IO) {
            runCatching { probe(appContext) }
                .onFailure { Logger.warning(TAG, "Background hardware probe failed: ${it.message}") }
        }
    }

    fun getCached(): HardwareProbeResult? = _probeState.value

    fun clearCache() {
        _probeState.value = null
    }

    /**
     * Returns the cached full probe if available; otherwise constructs a fast, non-blocking
     * fallback snapshot without creating an EGL context on the caller's thread.
     */
    fun getCachedOrQuickFallback(context: Context): HardwareProbeResult {
        _probeState.value?.let { return it }

        val diagnostics = mutableListOf<String>()
        val abiList = safeRun("supportedAbis", diagnostics) {
            Build.SUPPORTED_ABIS?.map(::normalizeAbi)?.filter { it != "unknown" }?.distinct().orEmpty()
        }.orEmpty()
        val primaryAbi = normalizeAbi(abiList.firstOrNull() ?: safeRun("primaryAbi", diagnostics) {
            Architecture.getDevicePrimaryAbi()
        })
        val is32Bit = safeRun("is32Bit", diagnostics) {
            val runningArch = Architecture.getRunningAppArch()
            Architecture.is32BitsDevice || runningArch == Architecture.ARCH_ARM || runningArch == Architecture.ARCH_X86
        } ?: false
        val cpuCores = safeRun("cpuCores", diagnostics) { Runtime.getRuntime().availableProcessors() } ?: 1
        val memSnapshot = probeMemoryInfo(context, diagnostics)
        val glesVersion = safeRun("reqGlesVersion", diagnostics) {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            DeviceHardwareProfiler.parseGlesVersion(am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0)
        } ?: 0.0
        val (vkSupported, vkVersion) = probeVulkanFeature(context.packageManager, diagnostics)
        val hasCustomVkDriver = safeRun("hasCustomVulkanDriver", diagnostics) {
            DeviceHardwareProfiler.is64BitAdreno()
        } ?: false
        val fallbackVendor = safeRun("hardwareProp", diagnostics) { Build.HARDWARE.orEmpty() }.orEmpty()
        val fallbackRenderer = safeRun("boardProp", diagnostics) { Build.BOARD.orEmpty() }.orEmpty()
        val gpuFamily = safeRun("cachedGpuFamily", diagnostics) {
            DeviceHardwareProfiler.getGpuFamily()
        } ?: GpuFamily.UNKNOWN
        val parsed = parseGpuInfo(
            vendor = fallbackVendor,
            renderer = if (gpuFamily != GpuFamily.UNKNOWN) DeviceHardwareProfiler.getGpuDisplayLabel() else fallbackRenderer,
            version = ""
        ).let { info ->
            if (gpuFamily != GpuFamily.UNKNOWN) info.copy(family = gpuFamily) else info
        }
        diagnostics += "Using quick fallback snapshot (async EGL probe pending)"
        return HardwareProbeResult(
            gpuFamily = parsed.family,
            gpuVendor = parsed.vendor,
            gpuRenderer = parsed.renderer,
            gpuDriverVersion = parsed.driverVersion,
            glesVersion = glesVersion,
            vulkanSupported = vkSupported,
            vulkanVersion = vkVersion,
            hasCustomVulkanDriver = hasCustomVkDriver,
            cpuAbi = primaryAbi,
            supportedAbis = abiList.ifEmpty { listOf(primaryAbi) },
            is64Bit = !is32Bit,
            cpuCores = cpuCores.coerceAtLeast(1),
            totalRamMb = memSnapshot.first,
            availableRamMb = memSnapshot.second,
            androidSdkInt = Build.VERSION.SDK_INT,
            probeStatus = classifyProbeStatus(parsed.family, parsed.renderer, glesVersion, diagnostics),
            diagnostics = diagnostics
        )
    }

    suspend fun probe(
        context: Context,
        forceRefresh: Boolean = false,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        includeNativeVulkanProbe: Boolean = false
    ): HardwareProbeResult = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            _probeState.value?.let { return@withContext it }
        }
        probeMutex.withLock {
            if (!forceRefresh) {
                _probeState.value?.let { return@withLock it }
            }
            val appContext = context.applicationContext ?: context
            val result = probeInternal(appContext, timeoutMs, includeNativeVulkanProbe)
            _probeState.value = result
            result
        }
    }

    private suspend fun probeInternal(
        context: Context,
        timeoutMs: Long,
        includeNativeVulkanProbe: Boolean
    ): HardwareProbeResult {
        val diagnostics = mutableListOf<String>()

        val rawGl = probeWithFallback(
            name = "eglProbe",
            timeoutMs = timeoutMs,
            diagnostics = diagnostics,
            block = { queryEglGlStrings() }
        )

        val fallbackFamily = safeRun("profilerGpuFamily", diagnostics) {
            DeviceHardwareProfiler.getGpuFamily()
        } ?: GpuFamily.UNKNOWN

        val parsedGpu = parseGpuInfo(
            vendor = rawGl?.vendor,
            renderer = rawGl?.renderer,
            version = rawGl?.version
        ).let { info ->
            if (info.family == GpuFamily.UNKNOWN && fallbackFamily != GpuFamily.UNKNOWN) {
                diagnostics += "EGL GPU classification fell back to DeviceHardwareProfiler ($fallbackFamily)"
                info.copy(family = fallbackFamily)
            } else if (info.family == GpuFamily.UNKNOWN) {
                val socManufacturer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Build.SOC_MANUFACTURER.orEmpty()
                } else {
                    ""
                }
                val propFamily = DeviceHardwareProfiler.parseGpuFamily(
                    Build.HARDWARE.orEmpty(),
                    "$socManufacturer ${Build.BOARD.orEmpty()}".trim()
                )
                if (propFamily != GpuFamily.UNKNOWN) {
                    diagnostics += "GPU classified via Build properties fallback ($propFamily)"
                    info.copy(family = propFamily)
                } else {
                    info
                }
            } else {
                info
            }
        }

        val reqGlesPacked = safeRun("reqGlesVersion", diagnostics) {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
        } ?: 0
        val glesVersion = parseGlesVersionString(rawGl?.version, reqGlesPacked)
        val extensions = parseGlesExtensions(rawGl?.extensions)
        val hasCompute = extensions.contains("GL_ARB_compute_shader") || glesVersion >= 3.1
        val hasSsbo = extensions.contains("GL_ARB_shader_storage_buffer_object") || glesVersion >= 3.1
        val hasBufferStorage = extensions.contains("GL_EXT_buffer_storage") || extensions.contains("GL_ARB_buffer_storage")

        val (vkSupported, vkFeatureVersion) = probeVulkanFeature(context.packageManager, diagnostics)
        val vkCaps = if (includeNativeVulkanProbe && vkSupported) {
            probeWithFallback(
                name = "vulkanCapabilitiesProbe",
                timeoutMs = timeoutMs,
                diagnostics = diagnostics,
                block = {
                    DeviceHardwareProfiler.probeVulkanCapabilitiesSafe(
                        driverPath = null,
                        nativeDir = context.applicationInfo.nativeLibraryDir,
                        cacheDir = "${context.cacheDir.absolutePath}/hw_probe_vk"
                    )
                }
            )
        } else {
            null
        }
        val effectiveVkVersion = maxOf(vkFeatureVersion, vkCaps?.apiVersionDouble ?: 0.0)

        val abiList = safeRun("supportedAbis", diagnostics) {
            Build.SUPPORTED_ABIS?.map(::normalizeAbi)?.filter { it != "unknown" }?.distinct().orEmpty()
        }.orEmpty()
        val primaryAbi = normalizeAbi(abiList.firstOrNull() ?: safeRun("primaryAbi", diagnostics) {
            Architecture.getDevicePrimaryAbi()
        })
        val is32Bit = safeRun("is32Bit", diagnostics) {
            val runningArch = Architecture.getRunningAppArch()
            Architecture.is32BitsDevice || runningArch == Architecture.ARCH_ARM || runningArch == Architecture.ARCH_X86
        } ?: false
        val cpuCores = (safeRun("cpuCores", diagnostics) {
            Runtime.getRuntime().availableProcessors()
        } ?: 1).coerceAtLeast(1)
        val memSnapshot = probeMemoryInfo(context, diagnostics)
        val hasCustomVkDriver = parsedGpu.family == GpuFamily.QUALCOMM_ADRENO && !is32Bit && vkSupported

        val status = classifyProbeStatus(parsedGpu.family, parsedGpu.renderer, glesVersion, diagnostics)
        return HardwareProbeResult(
            gpuFamily = parsedGpu.family,
            gpuVendor = parsedGpu.vendor,
            gpuRenderer = parsedGpu.renderer,
            gpuDriverVersion = parsedGpu.driverVersion,
            glesVersion = glesVersion,
            glesExtensions = extensions,
            hasComputeShaderSupport = hasCompute,
            hasSsboSupport = hasSsbo,
            hasBufferStorageSupport = hasBufferStorage,
            vulkanSupported = vkSupported || vkCaps != null,
            vulkanVersion = effectiveVkVersion,
            vulkanCapabilities = vkCaps,
            hasCustomVulkanDriver = hasCustomVkDriver,
            cpuAbi = primaryAbi,
            supportedAbis = abiList.ifEmpty { listOf(primaryAbi) },
            is64Bit = !is32Bit,
            cpuCores = cpuCores,
            totalRamMb = memSnapshot.first,
            availableRamMb = memSnapshot.second,
            androidSdkInt = Build.VERSION.SDK_INT,
            probeStatus = status,
            diagnostics = diagnostics
        )
    }

    internal suspend fun <T> probeWithFallback(
        name: String,
        timeoutMs: Long,
        diagnostics: MutableList<String>,
        block: suspend () -> T
    ): T? {
        return try {
            val result = withTimeoutOrNull(timeoutMs) {
                block()
            }
            if (result == null) {
                diagnostics += "$name timed out or returned null"
            }
            result
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            diagnostics += "$name failed: ${t.javaClass.simpleName}: ${t.message ?: "no message"}"
            null
        }
    }

    private fun <T> safeRun(name: String, diagnostics: MutableList<String>, block: () -> T): T? {
        return try {
            block()
        } catch (t: Throwable) {
            diagnostics += "$name failed: ${t.javaClass.simpleName}: ${t.message ?: "no message"}"
            null
        }
    }

    private fun probeMemoryInfo(context: Context, diagnostics: MutableList<String>): Pair<Long, Long> {
        return safeRun("memoryInfo", diagnostics) {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return@safeRun 0L to 0L
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            val totalMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(0L)
            val availMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(0L)
            totalMb to availMb
        } ?: (0L to 0L)
    }

    private fun probeVulkanFeature(packageManager: PackageManager, diagnostics: MutableList<String>): Pair<Boolean, Double> {
        return safeRun("vulkanFeature", diagnostics) {
            val supported = checkVulkanSupport(packageManager)
            val vkFeature = packageManager.systemAvailableFeatures.firstOrNull {
                it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION
            }
            val version = DeviceHardwareProfiler.parseVulkanVersion(vkFeature?.version ?: 0)
            (supported || version > 0.0) to version
        } ?: (false to 0.0)
    }

    private fun queryEglGlStrings(): RawGlInfo? {
        val eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) return null
        if (!EGL14.eglInitialize(eglDisplay, null, 0, null, 0)) return null

        var context = EGL14.EGL_NO_CONTEXT
        var surface = EGL14.EGL_NO_SURFACE
        return try {
            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
                return null
            }
            val config = configs[0] ?: return null
            val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            context = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
            if (context == EGL14.EGL_NO_CONTEXT) return null

            val pbufferAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            surface = EGL14.eglCreatePbufferSurface(eglDisplay, config, pbufferAttribs, 0)
            val targetSurface = if (surface != EGL14.EGL_NO_SURFACE) surface else EGL14.EGL_NO_SURFACE
            if (!EGL14.eglMakeCurrent(eglDisplay, targetSurface, targetSurface, context)) {
                return null
            }
            RawGlInfo(
                vendor = GLES20.glGetString(GLES20.GL_VENDOR),
                renderer = GLES20.glGetString(GLES20.GL_RENDERER),
                version = GLES20.glGetString(GLES20.GL_VERSION),
                extensions = GLES20.glGetString(GLES20.GL_EXTENSIONS)
            )
        } finally {
            runCatching {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            }
            if (surface != EGL14.EGL_NO_SURFACE) {
                runCatching { EGL14.eglDestroySurface(eglDisplay, surface) }
            }
            if (context != EGL14.EGL_NO_CONTEXT) {
                runCatching { EGL14.eglDestroyContext(eglDisplay, context) }
            }
            runCatching { EGL14.eglTerminate(eglDisplay) }
        }
    }

    /** Sanitizes OEM-supplied GPU strings and classifies the GPU family. Pure JVM-testable. */
    fun parseGpuInfo(vendor: String?, renderer: String?, version: String?): ParsedGpuInfo {
        val cleanVendor = sanitizeGpuString(vendor)
        val cleanRenderer = sanitizeGpuString(renderer)
        val cleanVersion = sanitizeGpuString(version)
        val family = if (cleanVendor.isEmpty() && cleanRenderer.isEmpty()) {
            GpuFamily.UNKNOWN
        } else {
            DeviceHardwareProfiler.parseGpuFamily(cleanVendor, cleanRenderer)
        }
        return ParsedGpuInfo(
            family = family,
            vendor = cleanVendor,
            renderer = cleanRenderer,
            driverVersion = cleanVersion
        )
    }

    /** Strips control characters, excessive whitespace, and blank/generic placeholders. */
    fun sanitizeGpuString(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val cleaned = raw
            .replace(Regex("""[\u0000-\u001F\u007F]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.isEmpty()) return ""
        return if (cleaned.lowercase() in GENERIC_GPU_STRINGS) "" else cleaned
    }

    /** Parses whitespace-separated GLES extension names into a normalized set. Pure JVM-testable. */
    fun parseGlesExtensions(rawExtensions: String?): Set<String> {
        if (rawExtensions.isNullOrBlank()) return emptySet()
        return rawExtensions
            .split(Regex("""\s+"""))
            .map { it.trim() }
            .filter { it.startsWith("GL_") && it.length > 3 }
            .toSet()
    }

    /** Extracts `major.minor` from GL_VERSION strings like `"OpenGL ES 3.2 v1.r32p1"`, falling back to packed EGL int. */
    fun parseGlesVersionString(versionString: String?, fallbackPackedInt: Int = 0): Double {
        if (!versionString.isNullOrBlank()) {
            val match = Regex("""OpenGL\s+ES(?:-CM)?\s+(\d+)\.(\d+)""", RegexOption.IGNORE_CASE).find(versionString)
            if (match != null) {
                val major = match.groupValues[1].toIntOrNull()
                val minor = match.groupValues[2].toIntOrNull()
                if (major != null && minor != null && major in 1..9 && minor in 0..9) {
                    return major + (minor / 10.0)
                }
            }
        }
        return DeviceHardwareProfiler.parseGlesVersion(fallbackPackedInt)
    }

    fun normalizeAbi(rawAbi: String?): String {
        val value = rawAbi?.trim()?.lowercase().orEmpty()
        return when {
            value == "arm64-v8a" || value == "aarch64" || value == "arm64" -> "arm64-v8a"
            value == "armeabi-v7a" || value == "armeabi" || value == "arm" || value == "armv7l" -> "armeabi-v7a"
            value == "x86_64" || value == "amd64" -> "x86_64"
            value == "x86" || value == "i386" || value == "i486" || value == "i586" || value == "i686" -> "x86"
            else -> "unknown"
        }
    }

    fun classifyProbeStatus(
        gpuFamily: GpuFamily,
        gpuRenderer: String,
        glesVersion: Double,
        diagnostics: List<String>
    ): ProbeStatus {
        val hasFailure = diagnostics.any {
            it.contains("failed", ignoreCase = true) ||
                it.contains("timed out", ignoreCase = true) ||
                it.contains("fallback", ignoreCase = true)
        }
        return when {
            gpuFamily == GpuFamily.UNKNOWN && gpuRenderer.isBlank() && glesVersion <= 0.0 -> ProbeStatus.UNKNOWN
            hasFailure || gpuFamily == GpuFamily.UNKNOWN || glesVersion <= 0.0 -> ProbeStatus.DEGRADED
            else -> ProbeStatus.OK
        }
    }
}
