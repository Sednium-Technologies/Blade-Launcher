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
    fun existingGraphicsOptionsAreNeverChanged() {
        val original = listOf(
            "ao:false",
            "cutoutLeaves:false",
            "mipmapLevels:0",
            "graphicsPreset:\"fast\"",
            "renderClouds:\"false\"",
            "gamma:0.5"
        ).joinToString("\n", postfix = "\n")
        val optionsFile = File(gameDir, "options.txt")
        optionsFile.writeText(original)

        GameGraphicsAutoTuner.tuneSettings(gameDir)

        assertEquals("Existing player options must remain byte-for-byte unchanged", original, optionsFile.readText())
    }

    @Test
    fun missingRenderDistanceIsAddedWithoutChangingOtherOptions() {
        val original = "ao:false\ngamma:0.5\n"
        val optionsFile = File(gameDir, "options.txt")
        optionsFile.writeText(original)
        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.ARM_MALI)

        GameGraphicsAutoTuner.tuneSettings(gameDir)

        assertEquals(original + "renderDistance:6\n", optionsFile.readText())
    }

    @Test
    fun existingRenderDistanceIsPreserved() {
        val original = "renderDistance:16\nao:false\n"
        val optionsFile = File(gameDir, "options.txt")
        optionsFile.writeText(original)
        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.POWERVR)

        GameGraphicsAutoTuner.tuneSettings(gameDir)

        assertEquals(original, optionsFile.readText())
    }

    @Test
    fun freshInstallCreatesOnlyConservativeRenderDistanceDefault() {
        val optionsFile = File(gameDir, "options.txt")
        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.ARM_MALI)

        GameGraphicsAutoTuner.tuneSettings(gameDir)

        assertTrue(optionsFile.exists())
        assertEquals("renderDistance:6\n", optionsFile.readText())
        assertFalse(optionsFile.readText().contains("ao:true"))
        assertFalse(optionsFile.readText().contains("graphicsPreset"))
    }

    @Test
    fun unrelatedModConfigurationIsNotModified() {
        val configDir = File(gameDir, "config").apply { mkdirs() }
        val skyboxifyFile = File(configDir, "skyboxify.json")
        val original = "{\n  \"renderStars\": false\n}\n"
        skyboxifyFile.writeText(original)

        GameGraphicsAutoTuner.tuneSettings(gameDir)

        assertEquals(original, skyboxifyFile.readText())
    }

    @Test
    fun missingGameDirectoryIsCreatedSafely() {
        val missingGameDir = File(gameDir, "new-world")
        // The local JVM test has no Android Build/GPU runtime. Pin the profiler
        // to a deterministic device family before asking the tuner for defaults.
        DeviceHardwareProfiler.setGpuForTesting(GpuFamily.ARM_MALI)
        GameGraphicsAutoTuner.tuneSettings(missingGameDir)

        assertTrue(File(missingGameDir, "options.txt").exists())
    }
}
