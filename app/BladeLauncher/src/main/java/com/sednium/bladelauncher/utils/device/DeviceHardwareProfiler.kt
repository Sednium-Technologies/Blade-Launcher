package com.sednium.bladelauncher.utils.device

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import com.sednium.bladelauncher.game.plugin.driver.Driver
import com.sednium.bladelauncher.game.plugin.driver.DriverPluginManager
import com.sednium.bladelauncher.game.renderer.RendererInterface
import com.sednium.bladelauncher.game.renderer.Renderers
import com.sednium.bladelauncher.game.renderer.renderers.LTWRenderer
import com.sednium.bladelauncher.game.renderer.renderers.MobileGluesRenderer
import com.sednium.bladelauncher.game.renderer.renderers.NGGL4ESRenderer
import com.sednium.bladelauncher.game.renderer.renderers.VulkanZinkRenderer
import com.sednium.bladelauncher.utils.logging.Logger
import java.io.File

enum class GpuFamily {
    QUALCOMM_ADRENO,
    ARM_MALI,
    POWERVR,
    SAMSUNG_XCLIPSE,
    INTEL_MESA,
    AMD_MESA,
    SWIFTSHADER,
    UNKNOWN
}

data class DeviceProfile(
    val gpuFamily: GpuFamily,
    val gpuRendererName: String,
    val is64Bit: Boolean,
    val totalRamMb: Long,
    val androidSdkInt: Int,
    val glesVersion: Double,
    val vulkanVersion: Double
)

object DeviceHardwareProfiler {
    private const val TAG = "HardwareProfiler"
    private const val OVERRIDE_FILE_PATH = "/sdcard/debug_gpu_override.txt"
    private var cachedGpuFamily: GpuFamily? = null
    private var cachedRendererString: String? = null
    private var cachedVendorString: String? = null
    private var isTestingOverride = false
    private var isFileOverrideActive = false

    private fun checkDebugOverride(): Boolean {
        if (isTestingOverride) return true

        val prop = System.getProperty("blade.gpu_override")?.trim()
        if (!prop.isNullOrEmpty()) {
            val parts = prop.split(";", limit = 2)
            val vendor = if (parts.size > 1) parts[0].trim() else ""
            val renderer = if (parts.size > 1) parts[1].trim() else parts[0].trim()
            cachedVendorString = vendor
            cachedRendererString = renderer
            cachedGpuFamily = parseGpuFamily(vendor, renderer)
            return true
        }

        val file = File(OVERRIDE_FILE_PATH)
        if (file.exists()) {
            try {
                val text = file.readText().trim()
                if (text.isNotEmpty()) {
                    val parts = text.split(";", limit = 2)
                    val vendor = if (parts.size > 1) parts[0].trim() else ""
                    val renderer = if (parts.size > 1) parts[1].trim() else parts[0].trim()
                    cachedVendorString = vendor
                    cachedRendererString = renderer
                    cachedGpuFamily = parseGpuFamily(vendor, renderer)
                    isFileOverrideActive = true
                    Logger.info(TAG, "Debug GPU Override active ($OVERRIDE_FILE_PATH)! Detected GPU Family: $cachedGpuFamily (Vendor: $vendor, Renderer: $renderer)")
                    return true
                }
            } catch (e: Throwable) {
                Logger.warning(TAG, "Failed to read debug GPU override file: ${e.message}")
            }
        } else if (isFileOverrideActive) {
            cachedGpuFamily = null
            cachedVendorString = null
            cachedRendererString = null
            isFileOverrideActive = false
            Logger.info(TAG, "Debug GPU Override removed; resetting to hardware probing")
        }
        return false
    }

    @Synchronized
    fun probeGpu() {
        if (checkDebugOverride()) return
        if (cachedGpuFamily != null) return

        try {
            val eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) {
                cachedGpuFamily = GpuFamily.UNKNOWN
                return
            }

            if (!EGL14.eglInitialize(eglDisplay, null, 0, null, 0)) {
                cachedGpuFamily = GpuFamily.UNKNOWN
                return
            }

            val eglAttributes = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(eglDisplay, eglAttributes, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
                EGL14.eglTerminate(eglDisplay)
                cachedGpuFamily = GpuFamily.UNKNOWN
                return
            }

            val config = configs[0] ?: run {
                EGL14.eglTerminate(eglDisplay)
                cachedGpuFamily = GpuFamily.UNKNOWN
                return
            }

            val contextAttributes = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL14.EGL_NONE
            )
            val context = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, contextAttributes, 0)
            if (context == EGL14.EGL_NO_CONTEXT) {
                EGL14.eglTerminate(eglDisplay)
                cachedGpuFamily = GpuFamily.UNKNOWN
                return
            }

            if (!EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, context)) {
                EGL14.eglDestroyContext(eglDisplay, context)
                EGL14.eglTerminate(eglDisplay)
                cachedGpuFamily = GpuFamily.UNKNOWN
                return
            }

            val vendor = GLES20.glGetString(GLES20.GL_VENDOR).orEmpty()
            val renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
            cachedVendorString = vendor
            cachedRendererString = renderer

            cachedGpuFamily = parseGpuFamily(vendor, renderer)

            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroyContext(eglDisplay, context)
            EGL14.eglTerminate(eglDisplay)

            Logger.info(TAG, "Detected GPU Family: $cachedGpuFamily (Vendor: $vendor, Renderer: $renderer)")
        } catch (e: Throwable) {
            Logger.warning(TAG, "Failed to probe GPU: ${e.message}")
            cachedGpuFamily = GpuFamily.UNKNOWN
        }
    }

    fun parseGpuFamily(vendor: String, renderer: String): GpuFamily {
        val vLower = vendor.lowercase()
        val rLower = renderer.lowercase()

        return when {
            rLower.contains("adreno") || vLower.contains("qualcomm") -> GpuFamily.QUALCOMM_ADRENO
            rLower.contains("mali") || rLower.contains("immortalis") || vLower.contains("arm") -> GpuFamily.ARM_MALI
            rLower.contains("powervr") || rLower.contains("rogue") || rLower.contains("img") || vLower.contains("imagination") || vLower.contains("img") -> GpuFamily.POWERVR
            rLower.contains("xclipse") || (vLower.contains("samsung") && (rLower.contains("amd") || rLower.contains("rdna"))) -> GpuFamily.SAMSUNG_XCLIPSE
            rLower.contains("swiftshader") -> GpuFamily.SWIFTSHADER
            rLower.contains("radeon") || rLower.contains("amd") || vLower.contains("amd") -> GpuFamily.AMD_MESA
            rLower.contains("intel") || rLower.contains("mesa") || rLower.contains("llvmpipe") || rLower.contains("ranchu") -> GpuFamily.INTEL_MESA
            else -> GpuFamily.UNKNOWN
        }
    }

    fun setGpuForTesting(family: GpuFamily?, vendor: String? = null, renderer: String? = null) {
        cachedGpuFamily = family
        cachedVendorString = vendor
        cachedRendererString = renderer
        isTestingOverride = (family != null)
    }

    fun clearCache() {
        cachedGpuFamily = null
        cachedVendorString = null
        cachedRendererString = null
        isTestingOverride = false
        isFileOverrideActive = false
    }

    fun getGpuFamily(): GpuFamily {
        if (checkDebugOverride()) {
            return cachedGpuFamily ?: GpuFamily.UNKNOWN
        }
        if (cachedGpuFamily == null) {
            probeGpu()
        }
        return cachedGpuFamily ?: GpuFamily.UNKNOWN
    }

    fun getGpuDisplayLabel(): String {
        val gpu = getGpuFamily()
        val raw = cachedRendererString?.trim().orEmpty()
        return when (gpu) {
            GpuFamily.QUALCOMM_ADRENO -> if (raw.isNotEmpty()) raw else "Adreno"
            GpuFamily.ARM_MALI -> if (raw.isNotEmpty()) raw else "Mali"
            GpuFamily.POWERVR -> if (raw.isNotEmpty()) raw else "PowerVR"
            GpuFamily.SAMSUNG_XCLIPSE -> if (raw.isNotEmpty()) raw else "Samsung Xclipse"
            GpuFamily.INTEL_MESA -> if (raw.isNotEmpty()) raw else "Intel / Mesa"
            GpuFamily.AMD_MESA -> if (raw.isNotEmpty()) raw else "AMD / Mesa"
            GpuFamily.SWIFTSHADER -> if (raw.isNotEmpty()) raw else "SwiftShader"
            GpuFamily.UNKNOWN -> if (raw.isNotEmpty()) raw else "Unknown GPU"
        }
    }

    fun is64BitAdreno(): Boolean {
        val is32Bit = Architecture.is32BitsDevice || Architecture.getRunningAppArch() == Architecture.ARCH_ARM
        return getGpuFamily() == GpuFamily.QUALCOMM_ADRENO && !is32Bit
    }

    fun parseGlesVersion(reqGlEsVersion: Int): Double {
        if (reqGlEsVersion <= 0) return 0.0
        val major = (reqGlEsVersion ushr 16) and 0xFFFF
        val minor = reqGlEsVersion and 0xFFFF
        return major + (minor / 10.0)
    }

    fun parseVulkanVersion(rawVersion: Int): Double {
        if (rawVersion <= 0) return 0.0
        val major = (rawVersion ushr 22) and 0x3FF
        val minor = (rawVersion ushr 12) and 0x3FF
        return major + (minor / 10.0)
    }

    private fun probeGlesVersion(context: Context): Double {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val req = am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
            parseGlesVersion(req)
        } catch (e: Throwable) {
            Logger.warning(TAG, "Failed to probe GLES version: ${e.message}")
            0.0
        }
    }

    private fun probeVulkanVersion(packageManager: PackageManager): Double {
        return try {
            val features = packageManager.systemAvailableFeatures
            val vkFeature = features.firstOrNull {
                it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION
            } ?: return 0.0
            parseVulkanVersion(vkFeature.version)
        } catch (e: Throwable) {
            Logger.warning(TAG, "Failed to probe Vulkan version: ${e.message}")
            0.0
        }
    }

    private fun probeTotalRamMb(context: Context): Long {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            memInfo.totalMem / (1024L * 1024L)
        } catch (e: Throwable) {
            Logger.warning(TAG, "Failed to probe total RAM: ${e.message}")
            0L
        }
    }

    fun captureDeviceProfile(context: Context): DeviceProfile {
        val is32Bit = Architecture.is32BitsDevice || Architecture.getRunningAppArch() == Architecture.ARCH_ARM
        return DeviceProfile(
            gpuFamily = getGpuFamily(),
            gpuRendererName = getGpuDisplayLabel(),
            is64Bit = !is32Bit,
            totalRamMb = probeTotalRamMb(context),
            androidSdkInt = Build.VERSION.SDK_INT,
            glesVersion = probeGlesVersion(context),
            vulkanVersion = probeVulkanVersion(context.packageManager)
        )
    }

    internal fun isLegacyMinecraftVersion(minecraftVersion: String?): Boolean {
        val raw = minecraftVersion?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val match = Regex("""^(\d+)\.(\d+)(?:\.(\d+))?""").find(raw) ?: return false
        val major = match.groupValues[1].toIntOrNull() ?: return false
        val minor = match.groupValues[2].toIntOrNull() ?: return false
        val patch = match.groupValues.getOrNull(3)?.toIntOrNull() ?: 0
        if (major < 1) return true
        if (major > 1) return false
        return minor < 16 || (minor == 16 && patch <= 5)
    }

    internal fun isModernMinecraftVersion(minecraftVersion: String?): Boolean {
        return !isLegacyMinecraftVersion(minecraftVersion)
    }

    /**
     * Opt-in toggle for MobileGL / MobileGlues (`libmobileglues.so`) auto-routing.
     * Kept `false` by default so ARM Mali & PowerVR remain on `LTWRenderer` until benchmarked.
     */
    var enableMobileGluesAuto: Boolean = false

    /**
     * Hook for future MobileGL / MobileGlues (`libmobileglues.so`) auto-routing.
     * Return a renderer instance here once MobileGlues is verified for auto-selection.
     */
    private fun resolveMobileGluesIfEnabled(
        profile: DeviceProfile,
        minecraftVersion: String?,
        candidates: List<RendererInterface>
    ): RendererInterface? {
        if (enableMobileGluesAuto &&
            profile.glesVersion >= 3.2 &&
            isModernMinecraftVersion(minecraftVersion)
        ) {
            return candidates.find { it is MobileGluesRenderer } ?: MobileGluesRenderer
        }
        return null
    }

    fun resolveRenderer(
        profile: DeviceProfile,
        minecraftVersion: String? = null,
        candidates: List<RendererInterface> = emptyList()
    ): RendererInterface {
        // 1. Legacy Minecraft (<= 1.16.5): prefer NG-GL4ES across all GPUs.
        if (isLegacyMinecraftVersion(minecraftVersion)) {
            return candidates.find { it is NGGL4ESRenderer } ?: NGGL4ESRenderer
        }

        // 2. 64-bit Adreno + Vulkan >= 1.1 + Android 10+ (API 29): prefer Vulkan Zink (+ Turnip).
        if (profile.gpuFamily == GpuFamily.QUALCOMM_ADRENO &&
            profile.is64Bit &&
            profile.vulkanVersion >= 1.1 &&
            profile.androidSdkInt >= Build.VERSION_CODES.Q
        ) {
            return candidates.find { it is VulkanZinkRenderer } ?: VulkanZinkRenderer
        }

        // 3. Future MobileGL / MobileGlues hook for GLES 3.2+ modern versions.
        resolveMobileGluesIfEnabled(profile, minecraftVersion, candidates)?.let { return it }

        // 4. ARM Mali / PowerVR / 32-bit / Vulkan < 1.1 (modern & 26.3+): prefer OpenLTW.
        return when {
            profile.gpuFamily == GpuFamily.INTEL_MESA -> candidates.find { it is NGGL4ESRenderer } ?: NGGL4ESRenderer
            else -> candidates.find { it is LTWRenderer } ?: LTWRenderer
        }
    }

    @JvmOverloads
    fun resolveRenderer(
        context: Context,
        requested: String,
        minecraftVersion: String? = null
    ): RendererInterface {
        val compatible = Renderers.getCompatibleRenderers(context).second
        if (requested.isNotEmpty() && requested != "auto") {
            val userRenderer = compatible.find { it.getUniqueIdentifier() == requested || it.getRendererId() == requested }
            if (userRenderer != null) return userRenderer
        }

        val candidates = compatible.filter { it.getUniqueIdentifier() != "auto" }.ifEmpty { compatible }
        val profile = captureDeviceProfile(context)
        return resolveRenderer(profile, minecraftVersion, candidates)
    }

    @JvmOverloads
    fun resolveDriver(context: Context? = null, requested: String): Driver {
        val driverList = DriverPluginManager.getDriverList()
        val candidates = driverList.filter { it.id != "auto" }.ifEmpty { driverList }
        if (requested.isNotEmpty() && requested != "auto") {
            val userDriver = candidates.find { it.id == requested || it.name == requested }
                ?: driverList.find { it.id == requested || it.name == requested }
            if (userDriver != null) return userDriver
            if (candidates.isEmpty()) {
                return Driver(
                    id = requested,
                    appName = "",
                    appVersion = "",
                    name = requested,
                    path = "",
                    isLauncher = true
                )
            }
        }

        val isAdreno = (getGpuFamily() == GpuFamily.QUALCOMM_ADRENO)
        val is32Bit = Architecture.is32BitsDevice || Architecture.getRunningAppArch() == Architecture.ARCH_ARM

        if (candidates.isEmpty()) {
            return Driver(
                id = if (isAdreno && !is32Bit) "default turnip" else "default",
                appName = "",
                appVersion = "",
                name = if (isAdreno && !is32Bit) "Turnip" else "Default",
                path = "",
                isLauncher = true
            )
        }

        val gpu = getGpuFamily()
        return when (gpu) {
            GpuFamily.QUALCOMM_ADRENO -> {
                if (!is32Bit) {
                    candidates.find { it.name.contains("Turnip", ignoreCase = true) } ?: candidates.first()
                } else {
                    candidates.find { !it.name.contains("Turnip", ignoreCase = true) } ?: candidates.first()
                }
            }
            GpuFamily.ARM_MALI, GpuFamily.POWERVR, GpuFamily.SAMSUNG_XCLIPSE, GpuFamily.INTEL_MESA, GpuFamily.AMD_MESA, GpuFamily.SWIFTSHADER -> {
                candidates.find { !it.name.contains("Turnip", ignoreCase = true) } ?: candidates.first()
            }
            else -> candidates.first()
        }
    }

    fun probeVulkanCapabilitiesSafe(
        driverPath: String?,
        nativeDir: String?,
        cacheDir: String?
    ): VulkanCapabilities? {
        return try {
            VulkanChecker.checkCapabilities(
                driverPath = driverPath,
                nativeDir = nativeDir,
                cacheDir = cacheDir
            )
        } catch (t: Throwable) {
            Logger.warning(TAG, "Safe Vulkan capability probe failed: ${t.message}")
            null
        }
    }

    fun getOptimalChunkDistance(): Int {
        return when (getGpuFamily()) {
            GpuFamily.POWERVR -> 4
            GpuFamily.ARM_MALI -> 6
            GpuFamily.SAMSUNG_XCLIPSE -> 8
            GpuFamily.QUALCOMM_ADRENO -> 10
            GpuFamily.INTEL_MESA -> 8
            GpuFamily.AMD_MESA -> 8
            GpuFamily.SWIFTSHADER -> 4
            GpuFamily.UNKNOWN -> 6
        }
    }
}
