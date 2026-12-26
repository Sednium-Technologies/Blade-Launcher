package com.sednium.bladelauncher.utils.device

import com.sednium.bladelauncher.game.renderer.renderers.LTWRenderer
import com.sednium.bladelauncher.game.renderer.renderers.NGGL4ESRenderer
import com.sednium.bladelauncher.game.renderer.renderers.VulkanZinkRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class DeviceHardwareProfilerTest {

    @Test
    fun testParseGpuFamilyAdreno() {
        assertEquals(
            GpuFamily.QUALCOMM_ADRENO,
            DeviceHardwareProfiler.parseGpuFamily("Qualcomm", "Adreno (TM) 730")
        )
        assertEquals(
            GpuFamily.QUALCOMM_ADRENO,
            DeviceHardwareProfiler.parseGpuFamily("qualcomm", "adreno (tm) 660")
        )
        assertEquals(
            GpuFamily.QUALCOMM_ADRENO,
            DeviceHardwareProfiler.parseGpuFamily("Qualcomm Technologies, Inc", "Adreno 640")
        )
    }

    @Test
    fun testParseGpuFamilyMali() {
        assertEquals(
            GpuFamily.ARM_MALI,
            DeviceHardwareProfiler.parseGpuFamily("ARM", "Mali-G78")
        )
        assertEquals(
            GpuFamily.ARM_MALI,
            DeviceHardwareProfiler.parseGpuFamily("ARM", "Mali-G710 MC10")
        )
        assertEquals(
            GpuFamily.ARM_MALI,
            DeviceHardwareProfiler.parseGpuFamily("ARM", "Immortalis-G720 MC12")
        )
    }

    @Test
    fun testParseGpuFamilyPowerVR() {
        assertEquals(
            GpuFamily.POWERVR,
            DeviceHardwareProfiler.parseGpuFamily("Imagination Technologies", "PowerVR Rogue GE8320")
        )
        assertEquals(
            GpuFamily.POWERVR,
            DeviceHardwareProfiler.parseGpuFamily("IMG", "B-Series BXM-4-64")
        )
        assertEquals(
            GpuFamily.POWERVR,
            DeviceHardwareProfiler.parseGpuFamily("Imagination", "Rogue G6430")
        )
    }

    @Test
    fun testParseGpuFamilyIntelMesa() {
        assertEquals(
            GpuFamily.INTEL_MESA,
            DeviceHardwareProfiler.parseGpuFamily("Intel Open Source Technology Center", "Mesa Intel(R) UHD Graphics 620")
        )
        assertEquals(
            GpuFamily.INTEL_MESA,
            DeviceHardwareProfiler.parseGpuFamily("Mesa/X.org", "llvmpipe (LLVM 15.0.7, 256 bits)")
        )
        assertEquals(
            GpuFamily.INTEL_MESA,
            DeviceHardwareProfiler.parseGpuFamily("Google (NVIDIA Corporation)", "Android Emulator OpenGL ES Translator (ranchu)")
        )
    }

    @Test
    fun testParseGpuFamilyUnknown() {
        assertEquals(
            GpuFamily.UNKNOWN,
            DeviceHardwareProfiler.parseGpuFamily("Custom Vendor", "Custom GPU 1000")
        )
        assertEquals(
            GpuFamily.UNKNOWN,
            DeviceHardwareProfiler.parseGpuFamily("", "")
        )
    }

    @Test
    fun testOptimalChunkDistance() {
        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.POWERVR)
        assertEquals(4, DeviceHardwareProfiler.getOptimalChunkDistance())

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.ARM_MALI)
        assertEquals(6, DeviceHardwareProfiler.getOptimalChunkDistance())

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.QUALCOMM_ADRENO)
        assertEquals(10, DeviceHardwareProfiler.getOptimalChunkDistance())

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.INTEL_MESA)
        assertEquals(8, DeviceHardwareProfiler.getOptimalChunkDistance())

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.UNKNOWN)
        assertEquals(6, DeviceHardwareProfiler.getOptimalChunkDistance())

        // Reset
        DeviceHardwareProfiler.setGpuForTesting(null)
    }

    @Test
    fun testNggl4esRendererEnvFlatClouds() {
        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.QUALCOMM_ADRENO)
        val envAdreno = com.sednium.bladelauncher.game.renderer.renderers.NGGL4ESRenderer.getRendererEnv().value
        assertEquals("1", envAdreno["BLADE_USE_FLAT_CLOUDS"])
        assertEquals(null, envAdreno["LIBGL_SHRINK"])

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.POWERVR)
        val envPowerVR = com.sednium.bladelauncher.game.renderer.renderers.NGGL4ESRenderer.getRendererEnv().value
        assertEquals("1", envPowerVR["BLADE_USE_FLAT_CLOUDS"])
        assertEquals("1", envPowerVR["LIBGL_NOERROR"])

        DeviceHardwareProfiler.setGpuForTesting(null)
    }

    @Test
    fun testResolveDriverAutoAdrenoVsMali() {
        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.QUALCOMM_ADRENO)
        val adrenoDriver = DeviceHardwareProfiler.resolveDriver(null, "auto")
        assertEquals("Turnip", adrenoDriver.name)

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.ARM_MALI)
        val maliDriver = DeviceHardwareProfiler.resolveDriver(null, "auto")
        // If no non-Turnip driver installed, falls back safely to first candidate without crashing
        assertNotNull(maliDriver)

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.POWERVR)
        val powervrDriver = DeviceHardwareProfiler.resolveDriver(null, "auto")
        assertNotNull(powervrDriver)

        // Manual driver override
        val manualDriver = DeviceHardwareProfiler.resolveDriver(null, "Turnip")
        assertEquals("Turnip", manualDriver.name)

        DeviceHardwareProfiler.setGpuForTesting(null)
    }

    @Test
    fun testPowerVRRogueGE8320Profile() {
        val family = DeviceHardwareProfiler.parseGpuFamily("Imagination Technologies", "PowerVR Rogue GE8320")
        assertEquals(GpuFamily.POWERVR, family)

        DeviceHardwareProfiler.setGpuForTesting(family)
        assertEquals(4, DeviceHardwareProfiler.getOptimalChunkDistance())

        val env = com.sednium.bladelauncher.game.renderer.renderers.NGGL4ESRenderer.getRendererEnv().value
        assertEquals("1", env["LIBGL_NOERROR"])
        assertEquals("1", env["BLADE_USE_FLAT_CLOUDS"])

        val driver = DeviceHardwareProfiler.resolveDriver(null, "auto")
        assertNotNull(driver)
        assertEquals(false, driver.name.contains("Turnip", ignoreCase = true))

        DeviceHardwareProfiler.setGpuForTesting(null)
    }

    @Test
    fun testMaliG68MC4Profile() {
        val family = DeviceHardwareProfiler.parseGpuFamily("ARM", "Mali-G68 MC4")
        assertEquals(GpuFamily.ARM_MALI, family)

        DeviceHardwareProfiler.setGpuForTesting(family)
        assertEquals(6, DeviceHardwareProfiler.getOptimalChunkDistance())

        val env = com.sednium.bladelauncher.game.renderer.renderers.NGGL4ESRenderer.getRendererEnv().value
        assertEquals("1", env["LIBGL_NOERROR"])
        assertEquals("1", env["BLADE_USE_FLAT_CLOUDS"])
        assertEquals(null, env["LIBGL_SHRINK"])

        val driver = DeviceHardwareProfiler.resolveDriver(null, "auto")
        assertNotNull(driver)
        assertEquals(false, driver.name.contains("Turnip", ignoreCase = true))

        DeviceHardwareProfiler.setGpuForTesting(null)
    }

    @Test
    fun testAdreno740Profile() {
        val family = DeviceHardwareProfiler.parseGpuFamily("Qualcomm", "Adreno (TM) 740")
        assertEquals(GpuFamily.QUALCOMM_ADRENO, family)

        DeviceHardwareProfiler.setGpuForTesting(family)
        assertEquals(10, DeviceHardwareProfiler.getOptimalChunkDistance())

        val zinkEnv = com.sednium.bladelauncher.game.renderer.renderers.VulkanZinkRenderer.getRendererEnv().value
        assertEquals(null, zinkEnv["BLADE_USE_FLAT_CLOUDS"])

        val driver = DeviceHardwareProfiler.resolveDriver(null, "auto")
        assertEquals("Turnip", driver.name)

        DeviceHardwareProfiler.setGpuForTesting(null)
    }

    @Test
    fun testDebugGpuOverrideSystemProperty() {
        System.setProperty("blade.gpu_override", "Imagination Technologies;PowerVR Rogue GE8320")
        DeviceHardwareProfiler.clearCache()
        assertEquals(GpuFamily.POWERVR, DeviceHardwareProfiler.getGpuFamily())
        assertEquals(4, DeviceHardwareProfiler.getOptimalChunkDistance())

        System.setProperty("blade.gpu_override", "ARM;Mali-G68 MC4")
        DeviceHardwareProfiler.clearCache()
        assertEquals(GpuFamily.ARM_MALI, DeviceHardwareProfiler.getGpuFamily())
        assertEquals(6, DeviceHardwareProfiler.getOptimalChunkDistance())

        System.setProperty("blade.gpu_override", "Qualcomm;Adreno (TM) 740")
        DeviceHardwareProfiler.clearCache()
        assertEquals(GpuFamily.QUALCOMM_ADRENO, DeviceHardwareProfiler.getGpuFamily())
        assertEquals(10, DeviceHardwareProfiler.getOptimalChunkDistance())

        System.clearProperty("blade.gpu_override")
        DeviceHardwareProfiler.clearCache()
    }

    @Test
    fun testParseGlesAndVulkanVersions() {
        assertEquals(3.2, DeviceHardwareProfiler.parseGlesVersion(0x00030002), 0.001)
        assertEquals(3.0, DeviceHardwareProfiler.parseGlesVersion(0x00030000), 0.001)
        assertEquals(0.0, DeviceHardwareProfiler.parseGlesVersion(0), 0.001)

        // VK_MAKE_VERSION(major, minor, patch) = (major << 22) | (minor << 12) | patch
        assertEquals(1.3, DeviceHardwareProfiler.parseVulkanVersion((1 shl 22) or (3 shl 12)), 0.001)
        assertEquals(1.1, DeviceHardwareProfiler.parseVulkanVersion((1 shl 22) or (1 shl 12)), 0.001)
        assertEquals(1.0, DeviceHardwareProfiler.parseVulkanVersion(1 shl 22), 0.001)
        assertEquals(0.0, DeviceHardwareProfiler.parseVulkanVersion(0), 0.001)
    }

    @Test
    fun testDecisionEngineAdreno64Vulkan13Android14() {
        val profile = DeviceProfile(
            gpuFamily = GpuFamily.QUALCOMM_ADRENO,
            gpuRendererName = "Adreno (TM) 740",
            is64Bit = true,
            totalRamMb = 8192L,
            androidSdkInt = 34,
            glesVersion = 3.2,
            vulkanVersion = 1.3
        )
        assertEquals(VulkanZinkRenderer, DeviceHardwareProfiler.resolveRenderer(profile, "26.3"))
        assertEquals(VulkanZinkRenderer, DeviceHardwareProfiler.resolveRenderer(profile, "1.21.4"))
        assertEquals(VulkanZinkRenderer, DeviceHardwareProfiler.resolveRenderer(profile, null))
    }

    @Test
    fun testDecisionEngineAdreno64Vulkan10OrNoVulkan() {
        val vk10 = DeviceProfile(
            gpuFamily = GpuFamily.QUALCOMM_ADRENO,
            gpuRendererName = "Adreno (TM) 510",
            is64Bit = true,
            totalRamMb = 4096L,
            androidSdkInt = 30,
            glesVersion = 3.2,
            vulkanVersion = 1.0
        )
        val noVk = vk10.copy(vulkanVersion = 0.0)

        assertEquals(LTWRenderer, DeviceHardwareProfiler.resolveRenderer(vk10, "26.3"))
        assertEquals(LTWRenderer, DeviceHardwareProfiler.resolveRenderer(noVk, "26.3"))
    }

    @Test
    fun testDecisionEngineAdreno32BitBlocksTurnip() {
        val profile = DeviceProfile(
            gpuFamily = GpuFamily.QUALCOMM_ADRENO,
            gpuRendererName = "Adreno (TM) 610",
            is64Bit = false,
            totalRamMb = 4096L,
            androidSdkInt = 33,
            glesVersion = 3.2,
            vulkanVersion = 1.1
        )
        assertEquals(LTWRenderer, DeviceHardwareProfiler.resolveRenderer(profile, "26.3"))
    }

    @Test
    fun testDecisionEngineMaliG57AndPowerVR263() {
        val maliG57 = DeviceProfile(
            gpuFamily = GpuFamily.ARM_MALI,
            gpuRendererName = "Mali-G57",
            is64Bit = true,
            totalRamMb = 8192L,
            androidSdkInt = 33,
            glesVersion = 3.2,
            vulkanVersion = 1.1
        )
        val powerVr = DeviceProfile(
            gpuFamily = GpuFamily.POWERVR,
            gpuRendererName = "PowerVR Rogue GE8320",
            is64Bit = true,
            totalRamMb = 4096L,
            androidSdkInt = 31,
            glesVersion = 3.2,
            vulkanVersion = 1.1
        )
        assertEquals(LTWRenderer, DeviceHardwareProfiler.resolveRenderer(maliG57, "26.3"))
        assertEquals(LTWRenderer, DeviceHardwareProfiler.resolveRenderer(powerVr, "26.3"))
    }

    @Test
    fun testDecisionEngineLegacyMinecraftUsesNGGL4ES() {
        val adreno = DeviceProfile(
            gpuFamily = GpuFamily.QUALCOMM_ADRENO,
            gpuRendererName = "Adreno (TM) 740",
            is64Bit = true,
            totalRamMb = 8192L,
            androidSdkInt = 34,
            glesVersion = 3.2,
            vulkanVersion = 1.3
        )
        val mali = adreno.copy(gpuFamily = GpuFamily.ARM_MALI, gpuRendererName = "Mali-G57", vulkanVersion = 1.1)
        val powerVr = adreno.copy(gpuFamily = GpuFamily.POWERVR, gpuRendererName = "PowerVR Rogue GE8320")

        for (profile in listOf(adreno, mali, powerVr)) {
            assertEquals(NGGL4ESRenderer, DeviceHardwareProfiler.resolveRenderer(profile, "1.8.9"))
            assertEquals(NGGL4ESRenderer, DeviceHardwareProfiler.resolveRenderer(profile, "1.12.2"))
            assertEquals(NGGL4ESRenderer, DeviceHardwareProfiler.resolveRenderer(profile, "1.16.5"))
        }
    }
}
