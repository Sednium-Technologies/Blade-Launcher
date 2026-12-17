package com.sednium.bladelauncher.utils.device

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import com.sednium.bladelauncher.game.plugin.driver.Driver
import com.sednium.bladelauncher.game.plugin.driver.DriverPluginManager
import com.sednium.bladelauncher.game.renderer.RendererInterface
import com.sednium.bladelauncher.game.renderer.Renderers
import com.sednium.bladelauncher.game.renderer.RendererVersionCompatibility
import com.sednium.bladelauncher.game.renderer.RendererSelectionPolicy
import com.sednium.bladelauncher.game.renderer.RendererWorkload
import com.sednium.bladelauncher.game.renderer.renderers.NGGL4ESRenderer
import com.sednium.bladelauncher.game.renderer.renderers.VulkanZinkRenderer
import com.sednium.bladelauncher.utils.logging.Logger
import java.io.File

enum class GpuFamily {
    QUALCOMM_ADRENO,
    ARM_MALI,
    POWERVR,
    INTEL_MESA,
    UNKNOWN
}

data class GpuIdentity(
    val family: GpuFamily,
    val vendor: String,
    val renderer: String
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

        var display = EGL14.EGL_NO_DISPLAY
        var surface = EGL14.EGL_NO_SURFACE
        var context = EGL14.EGL_NO_CONTEXT
        var initialized = false

        // GPU probing can be triggered while another EGL client is active on this
        // thread. Save its state so the probe does not steal or destroy that context.
        val previousDisplay = EGL14.eglGetCurrentDisplay()
        val previousContext = EGL14.eglGetCurrentContext()
        val previousDrawSurface = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW)
        val previousReadSurface = EGL14.eglGetCurrentSurface(EGL14.EGL_READ)
        val previousApi = EGL14.eglQueryAPI()

        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) {
                Logger.warning(TAG, "GPU probe: eglGetDisplay returned EGL_NO_DISPLAY")
                cachedGpuFamily = GpuFamily.UNKNOWN
                return
            }

            val versions = IntArray(2)
            if (!EGL14.eglInitialize(display, versions, 0, versions, 1)) {
                Logger.warning(TAG, "GPU probe: eglInitialize failed (EGL 0x${Integer.toHexString(EGL14.eglGetError())})")
                cachedGpuFamily = GpuFamily.UNKNOWN
                return
            }
            initialized = true

            if (!EGL14.eglBindAPI(EGL14.EGL_OPENGL_ES_API)) {
                Logger.warning(TAG, "GPU probe: eglBindAPI failed (EGL 0x${Integer.toHexString(EGL14.eglGetError())})")
                cachedGpuFamily = GpuFamily.UNKNOWN
                return
            }

            // A real 1x1 pbuffer is more portable than relying on the optional
            // EGL_KHR_surfaceless_context extension.
            val configAttributes = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val configCount = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttributes, 0, configs, 0, 1, configCount, 0) ||
                configCount[0] == 0
            ) {
                Logger.warning(TAG, "GPU probe: no EGL ES2 pbuffer config (EGL 0x${Integer.toHexString(EGL14.eglGetError())})")
                cachedGpuFamily = GpuFamily.UNKNOWN
                return
            }

            val config = configs[0]
            if (config == null) {
                cachedGpuFamily = GpuFamily.UNKNOWN
                return
            }

            surface = EGL14.eglCreatePbufferSurface(
                display,
                config,
                intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE),
                0
            )
            if (surface == EGL14.EGL_NO_SURFACE) {
                Logger.warning(TAG, "GPU probe: pbuffer creation failed (EGL 0x${Integer.toHexString(EGL14.eglGetError())})")
                cachedGpuFamily = GpuFamily.UNKNOWN
                return
            }

            context = EGL14.eglCreateContext(
                display,
                config,
                EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE),
                0
            )
            if (context == EGL14.EGL_NO_CONTEXT) {
                Logger.warning(TAG, "GPU probe: context creation failed (EGL 0x${Integer.toHexString(EGL14.eglGetError())})")
                cachedGpuFamily = GpuFamily.UNKNOWN
                return
            }

            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
                Logger.warning(TAG, "GPU probe: eglMakeCurrent failed (EGL 0x${Integer.toHexString(EGL14.eglGetError())})")
                cachedGpuFamily = GpuFamily.UNKNOWN
                return
            }

            val vendor = GLES20.glGetString(GLES20.GL_VENDOR).orEmpty()
            val renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
            cachedVendorString = vendor
            cachedRendererString = renderer
            cachedGpuFamily = parseGpuFamily(vendor, renderer)

            Logger.info(TAG, "Detected GPU Family: $cachedGpuFamily (Vendor: $vendor, Renderer: $renderer)")
        } catch (e: Throwable) {
            Logger.warning(TAG, "Failed to probe GPU: ${e.message}")
            cachedGpuFamily = GpuFamily.UNKNOWN
        } finally {
            // eglMakeCurrent validates the currently bound client API against
            // the target context. Restore the caller's API before its context.
            if (previousApi != EGL14.EGL_NONE && !EGL14.eglBindAPI(previousApi)) {
                Logger.warning(TAG, "GPU probe: failed to restore previous EGL client API (EGL 0x${Integer.toHexString(EGL14.eglGetError())})")
            }

            if (previousContext != EGL14.EGL_NO_CONTEXT && previousDisplay != EGL14.EGL_NO_DISPLAY) {
                if (!EGL14.eglMakeCurrent(previousDisplay, previousDrawSurface, previousReadSurface, previousContext)) {
                    Logger.warning(TAG, "GPU probe: failed to restore previous EGL context (EGL 0x${Integer.toHexString(EGL14.eglGetError())})")
                    if (display != EGL14.EGL_NO_DISPLAY) {
                        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    }
                }
            } else if (display != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            }

            if (display != EGL14.EGL_NO_DISPLAY) {
                if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                if (initialized) EGL14.eglTerminate(display)
            }
        }
    }

    fun parseGpuFamily(vendor: String, renderer: String): GpuFamily {
        val vLower = vendor.lowercase()
        val rLower = renderer.lowercase()

        return when {
            rLower.contains("adreno") -> GpuFamily.QUALCOMM_ADRENO
            rLower.contains("mali") || rLower.contains("immortalis") -> GpuFamily.ARM_MALI
            rLower.contains("powervr") || rLower.contains("rogue") ||
                rLower.contains("bxm") || rLower.contains("bxs") ||
                rLower.contains("img") || vLower.contains("imagination") || vLower == "img" ->
                GpuFamily.POWERVR
            rLower.contains("intel") || rLower.contains("mesa") ||
                rLower.contains("llvmpipe") || rLower.contains("ranchu") ||
                vLower.contains("intel") ->
                GpuFamily.INTEL_MESA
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

    /** Returns the exact GL vendor/renderer strings alongside the broad family. */
    fun getGpuIdentity(): GpuIdentity {
        val family = getGpuFamily()
        return GpuIdentity(
            family = family,
            vendor = cachedVendorString.orEmpty(),
            renderer = cachedRendererString.orEmpty()
        )
    }

    fun resolveRenderer(
        context: Context,
        requested: String,
        minecraftVersion: String? = null,
        workload: RendererWorkload = RendererWorkload(),
        failedRendererIds: Set<String> = emptySet()
    ): RendererInterface {
        val available = Renderers.getCompatibleRenderers(context).second
        val versionCompatible = available.filter { renderer ->
            RendererVersionCompatibility.supports(
                gameVersion = minecraftVersion,
                minVersion = renderer.getMinMCVersion(),
                maxVersion = renderer.getMaxMCVersion()
            )
        }

        // Do not reintroduce renderers that explicitly reject this game version.
        val compatible = versionCompatible.ifEmpty {
            val unbounded = available.filter {
                it.getMinMCVersion() == null && it.getMaxMCVersion() == null
            }
            Logger.warning(
                TAG,
                "No renderer explicitly supports Minecraft $minecraftVersion; " +
                    "using only renderers without declared version bounds"
            )
            unbounded
        }

        if (requested.isNotEmpty() && requested != "auto") {
            // Preserve an explicit user choice so the pre-launch compatibility
            // warning can offer an informed "launch anyway" path.
            val userRenderer = available.find {
                it.getUniqueIdentifier() == requested || it.getRendererId() == requested
            }
            if (userRenderer != null) return userRenderer
            Logger.warning(
                TAG,
                "Requested renderer '$requested' is unavailable for this device; resolving automatically"
            )
        }

        val hasVulkan = checkVulkanSupport(context.packageManager)
        val gpu = getGpuFamily()
        val selected = RendererSelectionPolicy.select(
            candidates = compatible,
            gpuFamily = gpu,
            hasVulkan = hasVulkan,
            workload = workload,
            failedRendererIds = failedRendererIds
        )

        if (selected != null) return selected

        val message = "No renderer is available for GPU $gpu and Minecraft $minecraftVersion"
        Logger.error(TAG, message)
        throw IllegalStateException(message)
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

        if (candidates.isEmpty()) {
            val isAdreno = (getGpuFamily() == GpuFamily.QUALCOMM_ADRENO)
            return Driver(
                id = if (isAdreno) "default turnip" else "default",
                appName = "",
                appVersion = "",
                name = if (isAdreno) "Turnip" else "Default",
                path = "",
                isLauncher = true
            )
        }

        val gpu = getGpuFamily()
        return when (gpu) {
            GpuFamily.QUALCOMM_ADRENO -> {
                candidates.find { it.name.contains("Turnip", ignoreCase = true) } ?: candidates.first()
            }
            GpuFamily.ARM_MALI, GpuFamily.POWERVR, GpuFamily.INTEL_MESA -> {
                candidates.find { !it.name.contains("Turnip", ignoreCase = true) } ?: candidates.first()
            }
            else -> candidates.first()
        }
    }

    fun getOptimalChunkDistance(): Int {
        return when (getGpuFamily()) {
            GpuFamily.POWERVR -> 4
            GpuFamily.ARM_MALI -> 6
            GpuFamily.QUALCOMM_ADRENO -> 10
            GpuFamily.INTEL_MESA -> 8
            GpuFamily.UNKNOWN -> 6
        }
    }
}
