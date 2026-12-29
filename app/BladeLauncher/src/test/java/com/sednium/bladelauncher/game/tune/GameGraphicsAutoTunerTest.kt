package com.sednium.bladelauncher.game.tune

import com.sednium.bladelauncher.utils.device.DeviceHardwareProfiler
import com.sednium.bladelauncher.utils.device.GpuFamily
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GameGraphicsAutoTunerTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private lateinit var gameDir: File

    @Before
    fun setUp() {
        gameDir = tempFolder.newFolder("minecraft")
    }

    @After
    fun tearDown() {
        DeviceHardwareProfiler.setGpuForTesting(null)
    }

    @Test
    fun testAutoTuneDegradedOptionsTxt() {
        val optionsFile = File(gameDir, "options.txt")
        optionsFile.writeText(
            """
            ao:false
            cutoutLeaves:false
            mipmapLevels:4
            fullscreen:true
            graphicsPreset:"custom"
            renderClouds:"false"
            """.trimIndent()
        )

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.QUALCOMM_ADRENO)
        GameGraphicsAutoTuner.tuneSettings(gameDir)

        val content = optionsFile.readText()
        assertTrue("ao should be true", content.contains("ao:true"))
        assertFalse("ao:false should be replaced", content.contains("ao:false"))

        assertTrue("cutoutLeaves should be true", content.contains("cutoutLeaves:true"))
        assertFalse("cutoutLeaves:false should be replaced", content.contains("cutoutLeaves:false"))

        assertTrue("mipmapLevels should be 0 to avoid black screen", content.contains("mipmapLevels:0"))
        assertFalse("mipmapLevels:4 should be replaced", content.contains("mipmapLevels:4"))

        assertTrue("fullscreen should be false", content.contains("fullscreen:false"))
        assertFalse("fullscreen:true should be replaced", content.contains("fullscreen:true"))

        assertTrue("graphicsPreset should be fancy", content.contains("graphicsPreset:\"fancy\""))
        assertFalse("graphicsPreset:\"custom\" should be replaced", content.contains("graphicsPreset:\"custom\""))

        assertTrue("renderClouds should be true", content.contains("renderClouds:\"true\""))
        assertFalse("renderClouds:\"false\" should be replaced", content.contains("renderClouds:\"false\""))

        assertTrue("renderDistance should be auto-set when missing", content.contains("renderDistance:10"))
    }

    @Test
    fun testGraphicsPresetFastReplacedWithFancy() {
        val optionsFile = File(gameDir, "options.txt")
        optionsFile.writeText("graphicsPreset:\"fast\"\n")

        GameGraphicsAutoTuner.tuneSettings(gameDir)

        val content = optionsFile.readText()
        assertTrue(content.contains("graphicsPreset:\"fancy\""))
        assertFalse(content.contains("graphicsPreset:\"fast\""))
    }

    @Test
    fun testUserRenderDistancePreserved() {
        val optionsFile = File(gameDir, "options.txt")
        optionsFile.writeText(
            """
            renderDistance:16
            ao:false
            """.trimIndent()
        )

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.POWERVR) // optimal would be 4
        GameGraphicsAutoTuner.tuneSettings(gameDir)

        val content = optionsFile.readText()
        assertTrue("User renderDistance of 16 must be preserved", content.contains("renderDistance:16"))
        assertFalse("Optimal chunk distance should not override user choice", content.contains("renderDistance:4"))
        assertTrue("ao should still be tuned", content.contains("ao:true"))
    }

    @Test
    fun testFreshInstallCreatesOptionsTxtWithOptimalChunkDistance() {
        val optionsFile = File(gameDir, "options.txt")
        assertFalse(optionsFile.exists())

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.ARM_MALI) // optimal is 6
        GameGraphicsAutoTuner.tuneSettings(gameDir)

        assertTrue("options.txt should be created on fresh install", optionsFile.exists())
        val content = optionsFile.readText()
        assertTrue("options.txt should contain optimal renderDistance:6", content.contains("renderDistance:6"))
    }

    @Test
    fun testSkyboxifyJsonRenderStarsUpdated() {
        val configDir = File(gameDir, "config").apply { mkdirs() }
        val skyboxifyFile = File(configDir, "skyboxify.json")
        skyboxifyFile.writeText(
            """
            {
              "renderStars": false,
              "renderSun": true,
              "renderMoon": true
            }
            """.trimIndent()
        )

        GameGraphicsAutoTuner.tuneSettings(gameDir)

        val content = skyboxifyFile.readText()
        assertTrue("renderStars should be true", content.contains("\"renderStars\": true"))
        assertFalse("renderStars: false should be gone", content.contains("\"renderStars\": false"))
        assertTrue("renderSun should remain preserved", content.contains("\"renderSun\": true"))
    }

    @Test
    fun testSkyboxifyJsonAlreadyTrueNotModified() {
        val configDir = File(gameDir, "config").apply { mkdirs() }
        val skyboxifyFile = File(configDir, "skyboxify.json")
        skyboxifyFile.writeText(
            """
            {
              "renderStars": true
            }
            """.trimIndent()
        )

        GameGraphicsAutoTuner.tuneSettings(gameDir)

        val content = skyboxifyFile.readText()
        assertTrue(content.contains("\"renderStars\": true"))
    }

    @Test
    fun testPowerVrRulesEnforcedWhilePreservingRenderDistance() {
        val optionsFile = File(gameDir, "options.txt")
        optionsFile.writeText(
            """
            renderDistance:8
            improvedTransparency:true
            graphicsMode:2
            mipmapLevels:4
            fullscreen:true
            """.trimIndent()
        )

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.POWERVR)
        GameGraphicsAutoTuner.tuneSettings(gameDir)

        val content = optionsFile.readText()
        assertTrue("Manual renderDistance:8 must be preserved", content.contains("renderDistance:8"))
        assertTrue("improvedTransparency should be false on PowerVR", content.contains("improvedTransparency:false"))
        assertFalse("improvedTransparency:true should be replaced on PowerVR", content.contains("improvedTransparency:true"))
        assertTrue("graphicsMode should be 0 (Fast) on PowerVR", content.contains("graphicsMode:0"))
        assertFalse("graphicsMode:2 should be replaced on PowerVR", content.contains("graphicsMode:2"))
        assertTrue("mipmapLevels should be 0 on PowerVR", content.contains("mipmapLevels:0"))
        assertTrue("fullscreen should be false on PowerVR", content.contains("fullscreen:false"))
    }

    @Test
    fun testPowerVrFreshInstallWritesSafeDefaults() {
        val optionsFile = File(gameDir, "options.txt")
        assertFalse(optionsFile.exists())

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.POWERVR)
        GameGraphicsAutoTuner.tuneSettings(gameDir)

        assertTrue(optionsFile.exists())
        val content = optionsFile.readText()
        assertTrue(content.contains("renderDistance:4"))
        assertTrue(content.contains("mipmapLevels:0"))
        assertTrue(content.contains("fullscreen:false"))
        assertTrue(content.contains("improvedTransparency:false"))
        assertTrue(content.contains("graphicsMode:0"))
    }

    @Test
    fun testPowerVrDisplayLabelHasNoExperimentalTag() {
        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.POWERVR, renderer = "PowerVR Rogue GE8320")
        assertEquals("PowerVR Rogue GE8320", DeviceHardwareProfiler.getGpuDisplayLabel())

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.POWERVR, renderer = "")
        assertEquals("PowerVR", DeviceHardwareProfiler.getGpuDisplayLabel())
    }

    @Test
    fun testMaliDisablesImprovedTransparencyToAvoidOitShaderError() {
        val optionsFile = File(gameDir, "options.txt")
        optionsFile.writeText(
            """
            renderDistance:8
            improvedTransparency:true
            mipmapLevels:4
            """.trimIndent()
        )

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.ARM_MALI)
        GameGraphicsAutoTuner.tuneSettings(gameDir)

        val content = optionsFile.readText()
        assertTrue("Manual renderDistance:8 must be preserved", content.contains("renderDistance:8"))
        assertTrue("improvedTransparency should be false on Mali", content.contains("improvedTransparency:false"))
        assertFalse("improvedTransparency:true should be replaced on Mali", content.contains("improvedTransparency:true"))
        assertTrue("mipmapLevels should be 0 on Mali", content.contains("mipmapLevels:0"))
    }

    @Test
    fun testMaliFreshInstallWritesImprovedTransparencyFalse() {
        val optionsFile = File(gameDir, "options.txt")
        assertFalse(optionsFile.exists())

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.ARM_MALI)
        GameGraphicsAutoTuner.tuneSettings(gameDir)

        val content = optionsFile.readText()
        assertTrue(content.contains("renderDistance:6"))
        assertTrue(content.contains("improvedTransparency:false"))
    }

    @Test
    fun test264FreshInstallSetsPreferOpenGlForOpenGlRenderers() {
        val ltwDir = tempFolder.newFolder("mc_264_ltw")
        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.ARM_MALI)
        GameGraphicsAutoTuner.tuneSettings(ltwDir, minecraftVersion = "26.4", rendererId = "opengles3_ltw")
        assertTrue(File(ltwDir, "options.txt").readText().contains("graphicsApiPreference:prefer_opengl"))

        val mgDir = tempFolder.newFolder("mc_264_mg")
        GameGraphicsAutoTuner.tuneSettings(mgDir, minecraftVersion = "26.4-snapshot-1", rendererId = "opengles3_mobileglues")
        assertTrue(File(mgDir, "options.txt").readText().contains("graphicsApiPreference:prefer_opengl"))
    }

    @Test
    fun test264RewritesGraphicsApiPreferenceAndPreservesOtherSettings() {
        val optionsFile = File(gameDir, "options.txt")
        optionsFile.writeText(
            """
            fov:0.5
            renderDistance:12
            graphicsApiPreference:prefer_vulkan
            key_key.jump:key.keyboard.space
            """.trimIndent()
        )

        GameGraphicsAutoTuner.tuneSettings(gameDir, minecraftVersion = "26.4-rc1", rendererId = "opengles3_ltw")
        val content = optionsFile.readText()
        assertTrue(content.contains("graphicsApiPreference:prefer_opengl"))
        assertFalse(content.contains("graphicsApiPreference:prefer_vulkan"))
        assertTrue(content.contains("fov:0.5"))
        assertTrue(content.contains("renderDistance:12"))
        assertTrue(content.contains("key_key.jump:key.keyboard.space"))

        optionsFile.writeText("fov:0.25\ngraphicsApiPreference:default\n")
        GameGraphicsAutoTuner.tuneSettings(gameDir, minecraftVersion = "27.0", rendererId = "opengles3_mobileglues")
        val content2 = optionsFile.readText()
        assertTrue(content2.contains("graphicsApiPreference:prefer_opengl"))
        assertFalse(content2.contains("graphicsApiPreference:default"))
        assertTrue(content2.contains("fov:0.25"))
    }

    @Test
    fun test264RewritesLegacyGraphicsApiKey() {
        val optionsFile = File(gameDir, "options.txt")
        optionsFile.writeText(
            """
            renderDistance:8
            graphicsApi:default
            """.trimIndent()
        )

        GameGraphicsAutoTuner.tuneSettings(gameDir, minecraftVersion = "26.4", rendererId = "opengles2")
        val content = optionsFile.readText()
        assertTrue(content.contains("graphicsApi:prefer_opengl"))
        assertFalse(content.contains("graphicsApi:default"))
        assertTrue(content.contains("renderDistance:8"))
    }

    @Test
    fun test263AndOlderDoNotInjectGraphicsApiPreference() {
        val dir263 = tempFolder.newFolder("mc_263")
        GameGraphicsAutoTuner.tuneSettings(dir263, minecraftVersion = "26.3", rendererId = "opengles3_ltw")
        assertFalse(File(dir263, "options.txt").readText().contains("graphicsApiPreference"))

        val dir121 = tempFolder.newFolder("mc_1214")
        GameGraphicsAutoTuner.tuneSettings(dir121, minecraftVersion = "1.21.4", rendererId = "opengles3_mobileglues")
        assertFalse(File(dir121, "options.txt").readText().contains("graphicsApiPreference"))
    }

    @Test
    fun testNonExistentConfigDirDoesNotCrash() {
        val nonExistentDir = File(gameDir, "does_not_exist")
        // Should not throw any exception
        GameGraphicsAutoTuner.tuneSettings(nonExistentDir)
    }

    @Test
    fun testLineAnchoredMatchingDoesNotMutatePrefixedKeys() {
        val optionsFile = File(gameDir, "options.txt")
        optionsFile.writeText(
            """
            key_ao:false
            custom_mipmapLevels:4
            user_renderDistance:12
            ao:false
            mipmapLevels:4
            """.trimIndent()
        )

        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.QUALCOMM_ADRENO)
        GameGraphicsAutoTuner.tuneSettings(gameDir)

        val lines = optionsFile.readLines()
        assertTrue(lines.contains("key_ao:false"))
        assertTrue(lines.contains("custom_mipmapLevels:4"))
        assertTrue(lines.contains("user_renderDistance:12"))
        assertTrue(lines.contains("ao:true"))
        assertTrue(lines.contains("mipmapLevels:0"))
        assertTrue(lines.contains("renderDistance:10"))
    }
}
