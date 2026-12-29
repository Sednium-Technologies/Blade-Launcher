package com.sednium.bladelauncher.utils.device

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareProbeEngineTest {

    @Test
    fun `parseGpuInfo classifies all supported GPU families`() {
        assertEquals(GpuFamily.QUALCOMM_ADRENO, HardwareProbeEngine.parseGpuInfo("Qualcomm", "Adreno (TM) 740", "OpenGL ES 3.2").family)
        assertEquals(GpuFamily.ARM_MALI, HardwareProbeEngine.parseGpuInfo("ARM", "Mali-G710 MC10", "OpenGL ES 3.2").family)
        assertEquals(GpuFamily.ARM_MALI, HardwareProbeEngine.parseGpuInfo("ARM", "Immortalis-G720 MC12", "OpenGL ES 3.2").family)
        assertEquals(GpuFamily.POWERVR, HardwareProbeEngine.parseGpuInfo("Imagination Technologies", "PowerVR Rogue GE8320", "OpenGL ES 3.2").family)
        assertEquals(GpuFamily.SAMSUNG_XCLIPSE, HardwareProbeEngine.parseGpuInfo("Samsung", "Samsung Xclipse 940", "OpenGL ES 3.2").family)
        assertEquals(GpuFamily.SAMSUNG_XCLIPSE, HardwareProbeEngine.parseGpuInfo("Samsung Electronics", "ANGLE (AMD RDNA2)", "OpenGL ES 3.2").family)
        assertEquals(GpuFamily.INTEL_MESA, HardwareProbeEngine.parseGpuInfo("Intel Open Source Technology Center", "Mesa Intel(R) UHD 620", "OpenGL ES 3.2").family)
        assertEquals(GpuFamily.AMD_MESA, HardwareProbeEngine.parseGpuInfo("AMD", "Mesa Radeon RX 6600", "OpenGL ES 3.2").family)
        assertEquals(GpuFamily.SWIFTSHADER, HardwareProbeEngine.parseGpuInfo("Google Inc.", "SwiftShader Device (Subzero)", "OpenGL ES 3.0").family)
    }

    @Test
    fun `parseGpuInfo sanitizes malformed blank and generic strings`() {
        val blank = HardwareProbeEngine.parseGpuInfo("", "   ", null)
        assertEquals(GpuFamily.UNKNOWN, blank.family)
        assertEquals("", blank.vendor)
        assertEquals("", blank.renderer)
        assertEquals("", blank.driverVersion)

        val generic = HardwareProbeEngine.parseGpuInfo("null", "Unknown GPU", "N/A")
        assertEquals(GpuFamily.UNKNOWN, generic.family)
        assertEquals("", generic.vendor)
        assertEquals("", generic.renderer)
        assertEquals("", generic.driverVersion)

        val noisy = HardwareProbeEngine.parseGpuInfo("Qualcomm\u0000Inc", "Adreno\n\t(TM)\r730", "v1\u0007.2")
        assertEquals(GpuFamily.QUALCOMM_ADRENO, noisy.family)
        assertEquals("Qualcomm Inc", noisy.vendor)
        assertEquals("Adreno (TM) 730", noisy.renderer)
        assertEquals("v1 .2", noisy.driverVersion)
    }

    @Test
    fun `parseGlesVersionString handles standard strings and packed fallback`() {
        assertEquals(3.2, HardwareProbeEngine.parseGlesVersionString("OpenGL ES 3.2 v1.r32p1-01eac0"), 0.001)
        assertEquals(3.0, HardwareProbeEngine.parseGlesVersionString("OpenGL ES 3.0 (ANGLE 2.1)"), 0.001)
        assertEquals(1.1, HardwareProbeEngine.parseGlesVersionString("OpenGL ES-CM 1.1"), 0.001)
        assertEquals(3.1, HardwareProbeEngine.parseGlesVersionString("garbage-driver-string", fallbackPackedInt = 0x00030001), 0.001)
        assertEquals(0.0, HardwareProbeEngine.parseGlesVersionString(null, fallbackPackedInt = 0), 0.001)
    }

    @Test
    fun `parseGlesExtensions filters junk and deduplicates`() {
        val parsed = HardwareProbeEngine.parseGlesExtensions(
            "  GL_OES_EGL_image   GL_ARB_compute_shader\nnot_an_ext GL_  GL_OES_EGL_image  GL_EXT_buffer_storage "
        )
        assertEquals(
            setOf("GL_OES_EGL_image", "GL_ARB_compute_shader", "GL_EXT_buffer_storage"),
            parsed
        )
        assertEquals(emptySet<String>(), HardwareProbeEngine.parseGlesExtensions("   "))
        assertEquals(emptySet<String>(), HardwareProbeEngine.parseGlesExtensions(null))
    }

    @Test
    fun `normalizeAbi maps aliases cleanly`() {
        assertEquals("arm64-v8a", HardwareProbeEngine.normalizeAbi("aarch64"))
        assertEquals("arm64-v8a", HardwareProbeEngine.normalizeAbi("arm64-v8a"))
        assertEquals("armeabi-v7a", HardwareProbeEngine.normalizeAbi("arm"))
        assertEquals("armeabi-v7a", HardwareProbeEngine.normalizeAbi("armeabi-v7a"))
        assertEquals("x86_64", HardwareProbeEngine.normalizeAbi("amd64"))
        assertEquals("x86_64", HardwareProbeEngine.normalizeAbi("x86_64"))
        assertEquals("x86", HardwareProbeEngine.normalizeAbi("i686"))
        assertEquals("unknown", HardwareProbeEngine.normalizeAbi("riscv64"))
        assertEquals("unknown", HardwareProbeEngine.normalizeAbi(null))
    }

    @Test
    fun `ram flags missing vulkan and toDeviceProfile conversion`() {
        val lowRam = HardwareProbeResult(
            gpuFamily = GpuFamily.ARM_MALI,
            gpuVendor = "ARM",
            gpuRenderer = "",
            gpuDriverVersion = "",
            glesVersion = 3.2,
            vulkanSupported = false,
            vulkanVersion = 0.0,
            totalRamMb = 3072L,
            availableRamMb = 1200L,
            androidSdkInt = 31
        )
        assertTrue(lowRam.isLowRam)
        assertTrue(lowRam.isVeryLowRam)
        assertEquals("Mali", lowRam.gpuDisplayLabel)
        assertFalse(lowRam.vulkanSupported)
        assertEquals(0.0, lowRam.toDeviceProfile().vulkanVersion, 0.001)

        val caps = VulkanCapabilities(
            apiVersionMajor = 1,
            apiVersionMinor = 3,
            apiVersionPatch = 250,
            extensions = emptyList(),
            features = emptyMap()
        )
        val highRam = lowRam.copy(
            gpuFamily = GpuFamily.QUALCOMM_ADRENO,
            gpuRenderer = "Adreno (TM) 740",
            vulkanSupported = true,
            vulkanVersion = 1.1,
            vulkanCapabilities = caps,
            totalRamMb = 8192L
        )
        assertFalse(highRam.isLowRam)
        assertFalse(highRam.isVeryLowRam)
        assertEquals(1.3, highRam.toDeviceProfile().vulkanVersion, 0.001)
    }

    @Test
    fun `classifyProbeStatus distinguishes ok degraded and unknown`() {
        assertEquals(
            ProbeStatus.OK,
            HardwareProbeEngine.classifyProbeStatus(GpuFamily.QUALCOMM_ADRENO, "Adreno 730", 3.2, emptyList())
        )
        assertEquals(
            ProbeStatus.DEGRADED,
            HardwareProbeEngine.classifyProbeStatus(
                GpuFamily.ARM_MALI,
                "Mali-G78",
                3.2,
                listOf("eglProbe timed out or returned null")
            )
        )
        assertEquals(
            ProbeStatus.DEGRADED,
            HardwareProbeEngine.classifyProbeStatus(GpuFamily.UNKNOWN, "Mystery GPU", 3.2, emptyList())
        )
        assertEquals(
            ProbeStatus.UNKNOWN,
            HardwareProbeEngine.classifyProbeStatus(GpuFamily.UNKNOWN, "", 0.0, listOf("eglProbe failed"))
        )
    }

    @Test
    fun `probeWithFallback catches exceptions and timeouts gracefully`() = runBlocking {
        val diagnostics = mutableListOf<String>()
        val crashed = HardwareProbeEngine.probeWithFallback(
            name = "faultyOemDriver",
            timeoutMs = 500L,
            diagnostics = diagnostics
        ) {
            throw RuntimeException("OEM driver segfault mock")
        }
        assertNull(crashed)
        assertTrue(diagnostics.any { it.contains("faultyOemDriver failed") && it.contains("OEM driver segfault mock") })

        val timedOut = HardwareProbeEngine.probeWithFallback(
            name = "slowEglProbe",
            timeoutMs = 30L,
            diagnostics = diagnostics
        ) {
            delay(500L)
            "never"
        }
        assertNull(timedOut)
        assertTrue(diagnostics.any { it.contains("slowEglProbe timed out") })
    }
}
