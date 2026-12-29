package com.sednium.bladelauncher.game.renderer

import com.sednium.bladelauncher.game.renderer.renderers.AutoRenderer
import com.sednium.bladelauncher.game.renderer.renderers.FreedrenoRenderer
import com.sednium.bladelauncher.game.renderer.renderers.GL4ESRenderer
import com.sednium.bladelauncher.game.renderer.renderers.LTWRenderer
import com.sednium.bladelauncher.game.renderer.renderers.MobileGluesConfig
import com.sednium.bladelauncher.game.renderer.renderers.MobileGluesRenderer
import com.sednium.bladelauncher.game.renderer.renderers.NGGL4ESRenderer
import com.sednium.bladelauncher.game.renderer.renderers.PanfrostRenderer
import com.sednium.bladelauncher.game.renderer.renderers.VirGLRenderer
import com.sednium.bladelauncher.game.renderer.renderers.VulkanZinkRenderer
import com.sednium.bladelauncher.utils.device.GpuFamily
import com.sednium.bladelauncher.utils.device.HardwareProbeResult
import com.sednium.bladelauncher.utils.device.VulkanCapabilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RendererCompatibilityEngineTest {

    private fun probe(
        family: GpuFamily = GpuFamily.QUALCOMM_ADRENO,
        renderer: String = "Adreno (TM) 740",
        abi: String = "arm64-v8a",
        is64Bit: Boolean = true,
        gles: Double = 3.2,
        vkSupported: Boolean = true,
        vkVersion: Double = 1.3,
        vkCaps: VulkanCapabilities? = null,
        totalRamMb: Long = 8192L,
        sdk: Int = 34
    ) = HardwareProbeResult(
        gpuFamily = family,
        gpuVendor = "Test",
        gpuRenderer = renderer,
        gpuDriverVersion = "TestDriver",
        glesVersion = gles,
        vulkanSupported = vkSupported,
        vulkanVersion = vkVersion,
        vulkanCapabilities = vkCaps,
        cpuAbi = abi,
        supportedAbis = listOf(abi),
        is64Bit = is64Bit,
        cpuCores = 8,
        totalRamMb = totalRamMb,
        availableRamMb = totalRamMb / 2,
        androidSdkInt = sdk
    )

    private val allRenderers = listOf(
        AutoRenderer,
        LTWRenderer,
        MobileGluesRenderer,
        NGGL4ESRenderer,
        GL4ESRenderer,
        VulkanZinkRenderer,
        VirGLRenderer,
        FreedrenoRenderer,
        PanfrostRenderer
    )

    @Test
    fun `adreno 64bit with vulkan 1_3 recommends zink on modern mc and nggl4es on legacy mc`() {
        val p = probe()
        assertEquals(
            CompatibilityTier.RECOMMENDED,
            RendererCompatibilityEngine.assess(VulkanZinkRenderer, p, "1.21.4", 21).tier
        )
        assertEquals(
            CompatibilityTier.RECOMMENDED,
            RendererCompatibilityEngine.assess(VulkanZinkRenderer, p, "26.4", 21).tier
        )
        assertEquals(
            CompatibilityTier.COMPATIBLE,
            RendererCompatibilityEngine.assess(LTWRenderer, p, "26.4", 21).tier
        )
        assertEquals(
            CompatibilityTier.RECOMMENDED,
            RendererCompatibilityEngine.assess(NGGL4ESRenderer, p, "1.12.2", 8).tier
        )
        assertEquals(VulkanZinkRenderer, RendererCompatibilityEngine.selectBestRenderer(allRenderers, p, "26.4", 21))
        assertEquals(NGGL4ESRenderer, RendererCompatibilityEngine.selectBestRenderer(allRenderers, p, "1.12.2", 8))
    }

    @Test
    fun `mali powervr and xclipse matrix`() {
        val mali = probe(family = GpuFamily.ARM_MALI, renderer = "Mali-G68 MC4", vkVersion = 1.1)
        assertEquals(CompatibilityTier.RECOMMENDED, RendererCompatibilityEngine.assess(LTWRenderer, mali, "26.3", 21).tier)
        assertEquals(CompatibilityTier.EXPERIMENTAL, RendererCompatibilityEngine.assess(VulkanZinkRenderer, mali, "26.3", 21).tier)
        assertEquals(CompatibilityTier.COMPATIBLE, RendererCompatibilityEngine.assess(MobileGluesRenderer, mali, "26.3", 21).tier)
        assertEquals(CompatibilityTier.COMPATIBLE, RendererCompatibilityEngine.assess(PanfrostRenderer, mali, "1.21.4", 21).tier)
        assertEquals(CompatibilityTier.UNSUPPORTED, RendererCompatibilityEngine.assess(PanfrostRenderer, mali, "26.3", 21).tier)
        assertEquals(CompatibilityTier.UNSUPPORTED, RendererCompatibilityEngine.assess(FreedrenoRenderer, mali, "26.3", 21).tier)
        assertEquals(LTWRenderer, RendererCompatibilityEngine.selectBestRenderer(allRenderers, mali, "26.3", 21))

        val powerVr = probe(family = GpuFamily.POWERVR, renderer = "PowerVR Rogue GE8320", vkVersion = 1.1, totalRamMb = 4096L)
        val pvrLtw = RendererCompatibilityEngine.assess(LTWRenderer, powerVr, "26.4", 21)
        assertEquals(CompatibilityTier.RECOMMENDED, pvrLtw.tier)
        assertTrue(pvrLtw.reason.contains("prefer_opengl"))
        assertTrue(pvrLtw.reason.contains("1792MB"))
        assertEquals(CompatibilityTier.EXPERIMENTAL, RendererCompatibilityEngine.assess(VulkanZinkRenderer, powerVr, "26.4", 21).tier)
        assertEquals(LTWRenderer, RendererCompatibilityEngine.selectBestRenderer(allRenderers, powerVr, "26.4", 21))

        val xclipse = probe(family = GpuFamily.SAMSUNG_XCLIPSE, renderer = "Samsung Xclipse 940", vkVersion = 1.3)
        assertEquals(CompatibilityTier.RECOMMENDED, RendererCompatibilityEngine.assess(LTWRenderer, xclipse, "26.3", 21).tier)
        assertEquals(CompatibilityTier.COMPATIBLE, RendererCompatibilityEngine.assess(VulkanZinkRenderer, xclipse, "26.3", 21).tier)
        assertEquals(CompatibilityTier.UNSUPPORTED, RendererCompatibilityEngine.assess(FreedrenoRenderer, xclipse, "26.3", 21).tier)
    }

    @Test
    fun `missing vulkan and 32bit adreno block zink and turnip`() {
        val noVk = probe(vkSupported = false, vkVersion = 0.0)
        val zinkNoVk = RendererCompatibilityEngine.assess(VulkanZinkRenderer, noVk, "26.3", 21)
        assertEquals(CompatibilityTier.UNSUPPORTED, zinkNoVk.tier)
        assertTrue(zinkNoVk.reason.contains("Vulkan 1.1+"))
        assertEquals(LTWRenderer, RendererCompatibilityEngine.selectBestRenderer(allRenderers, noVk, "26.3", 21))

        val vk11Caps = VulkanCapabilities(1, 1, 0, emptyList(), emptyMap())
        val lowVkCaps = probe(vkSupported = true, vkVersion = 1.1, vkCaps = vk11Caps)
        assertEquals(CompatibilityTier.UNSUPPORTED, RendererCompatibilityEngine.assess(VulkanZinkRenderer, lowVkCaps, "26.3", 21).tier)

        val adreno32 = probe(abi = "armeabi-v7a", is64Bit = false, vkVersion = 1.1)
        assertEquals(CompatibilityTier.UNSUPPORTED, RendererCompatibilityEngine.assess(VulkanZinkRenderer, adreno32, "26.3", 21).tier)
        assertEquals(CompatibilityTier.UNSUPPORTED, RendererCompatibilityEngine.assess(FreedrenoRenderer, adreno32, "26.3", 21).tier)
        assertEquals(LTWRenderer, RendererCompatibilityEngine.selectBestRenderer(allRenderers, adreno32, "26.3", 21))
    }

    @Test
    fun `abi native library availability catches missing libltw on x86_64 and missing libs on x86`() {
        val x8664 = probe(family = GpuFamily.INTEL_MESA, renderer = "Mesa Intel", abi = "x86_64", is64Bit = true)
        val ltwX64 = RendererCompatibilityEngine.assess(LTWRenderer, x8664, "1.21.4", 21)
        assertEquals(CompatibilityTier.UNSUPPORTED, ltwX64.tier)
        assertEquals(listOf("libltw.so"), ltwX64.missingNativeLibs)
        assertTrue(ltwX64.reason.contains("libltw.so"))

        val x86 = probe(family = GpuFamily.INTEL_MESA, renderer = "Mesa Intel", abi = "x86", is64Bit = false)
        assertEquals(CompatibilityTier.UNSUPPORTED, RendererCompatibilityEngine.assess(MobileGluesRenderer, x86, "1.21.4", 21).tier)
        assertEquals(CompatibilityTier.UNSUPPORTED, RendererCompatibilityEngine.assess(VulkanZinkRenderer, x86, "1.21.4", 21).tier)
        assertEquals(CompatibilityTier.UNSUPPORTED, RendererCompatibilityEngine.assess(VirGLRenderer, x86, "1.21.4", 21).tier)
        assertEquals(CompatibilityTier.RECOMMENDED, RendererCompatibilityEngine.assess(NGGL4ESRenderer, x86, "1.21.4", 21).tier)
        assertEquals(NGGL4ESRenderer, RendererCompatibilityEngine.selectBestRenderer(allRenderers, x86, "1.21.4", 21))

        // Injected predicate overrides default table
        val ltwCustom = RendererCompatibilityEngine.assess(
            renderer = LTWRenderer,
            probe = x8664,
            targetMinecraftVersion = "1.21.4",
            availableNativeLibs = { true }
        )
        assertEquals(CompatibilityTier.COMPATIBLE, ltwCustom.tier)
    }

    @Test
    fun `java advisory and experimental warnings plus virgl and low ram heap caps`() {
        val pLow = probe(family = GpuFamily.ARM_MALI, renderer = "Mali-G57", totalRamMb = 2048L)
        assertEquals(768, RendererCompatibilityEngine.recommendMemoryCapMb(pLow))
        assertEquals(1280, RendererCompatibilityEngine.recommendMemoryCapMb(pLow.copy(totalRamMb = 3072L)))
        assertEquals(1792, RendererCompatibilityEngine.recommendMemoryCapMb(pLow.copy(totalRamMb = 4096L)))
        assertEquals(2560, RendererCompatibilityEngine.recommendMemoryCapMb(pLow.copy(totalRamMb = 6144L)))
        assertNull(RendererCompatibilityEngine.recommendMemoryCapMb(pLow.copy(totalRamMb = 8192L)))

        val java8On264 = RendererCompatibilityEngine.assess(LTWRenderer, pLow, "26.4", selectedJavaVersion = 8)
        assertTrue(java8On264.reason.contains("Java 21+"))
        assertTrue(java8On264.reason.contains("768MB"))

        val virgl = RendererCompatibilityEngine.assess(VirGLRenderer, pLow, "1.21.4", 21)
        assertEquals(CompatibilityTier.EXPERIMENTAL, virgl.tier)

        val autoResult = RendererCompatibilityEngine.assess(AutoRenderer, pLow, "26.4", 21)
        assertEquals(CompatibilityTier.RECOMMENDED, autoResult.tier)
        assertTrue(autoResult.reason.contains(LTWRenderer.getRendererName()))
    }

    @Test
    fun `autoRenderer formatResolvedSummary and mobileGluesConfig toConfigMap`() {
        val p = probe()
        val withVk = AutoRenderer.formatResolvedSummary("Vulkan Zink", p.toDeviceProfile(), 10)
        assertTrue(withVk.contains("Auto \u2192 Vulkan Zink"))
        assertTrue(withVk.contains("Adreno (TM) 740"))
        assertTrue(withVk.contains("GLES 3.2"))
        assertTrue(withVk.contains("VK 1.3"))
        assertTrue(withVk.contains("10 chunks"))

        val noVk = AutoRenderer.formatResolvedSummary("OpenLTW", p.copy(vulkanVersion = 0.0).toDeviceProfile(), 6)
        assertTrue(noVk.contains("No VK"))

        val defaultMap = MobileGluesConfig.toConfigMap(MobileGluesConfig.Settings())
        assertEquals(0, defaultMap[MobileGluesConfig.KEY_ENABLE_ANGLE])
        assertEquals(32, defaultMap[MobileGluesConfig.KEY_MAX_GLSL_CACHE_SIZE])
        assertEquals(MobileGluesConfig.IGNORE_ERROR_PARTIAL, defaultMap[MobileGluesConfig.KEY_IGNORE_ERROR])
        assertEquals(1, defaultMap[MobileGluesConfig.KEY_ENABLE_COMPUTE_SHADER])
        assertEquals(1, defaultMap[MobileGluesConfig.KEY_ENABLE_TIMER_QUERY])
        assertEquals(0, defaultMap[MobileGluesConfig.KEY_ENABLE_DSA])
        assertFalse(defaultMap.containsKey(MobileGluesConfig.KEY_MULTIDRAW_ORDER))

        val clampedMap = MobileGluesConfig.toConfigMap(
            MobileGluesConfig.Settings(
                enableAngle = true,
                maxGlslCacheSize = 999,
                ignoreError = -5,
                multidrawOrder = "indirect"
            )
        )
        assertEquals(1, clampedMap[MobileGluesConfig.KEY_ENABLE_ANGLE])
        assertEquals(512, clampedMap[MobileGluesConfig.KEY_MAX_GLSL_CACHE_SIZE])
        assertEquals(0, clampedMap[MobileGluesConfig.KEY_IGNORE_ERROR])
        assertNotNull(clampedMap[MobileGluesConfig.KEY_MULTIDRAW_ORDER])
        assertEquals(listOf("indirect"), clampedMap[MobileGluesConfig.KEY_MULTIDRAW_ORDER])
    }
}
