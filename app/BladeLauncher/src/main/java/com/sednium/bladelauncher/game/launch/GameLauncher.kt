/*
 * Zalith Launcher 2
 * Copyright (C) 2025 MovTery <movtery228@qq.com> and contributors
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
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.sednium.bladelauncher.game.launch

import android.app.Activity
import android.os.Build
import android.os.Parcelable
import android.widget.Toast
import androidx.compose.ui.unit.IntSize
import com.sednium.bladelauncher.BuildConfig
import com.sednium.bladelauncher.R
import com.sednium.bladelauncher.ZLApplication
import com.sednium.bladelauncher.bridge.LoggerBridge.append
import com.sednium.bladelauncher.bridge.LoggerBridge.appendTitle
import com.sednium.bladelauncher.bridge.ZLBridge
import com.sednium.bladelauncher.context.readAssetFile
import com.sednium.bladelauncher.game.account.Account
import com.sednium.bladelauncher.game.account.AccountType
import com.sednium.bladelauncher.game.account.offline.OfflineYggdrasilServer
import com.sednium.bladelauncher.game.addons.modloader.ModLoader
import com.sednium.bladelauncher.game.download.game.parseLibraryComponents
import com.sednium.bladelauncher.game.multirt.Runtime
import com.sednium.bladelauncher.game.multirt.RuntimesManager
import com.sednium.bladelauncher.game.path.GamePathManager
import com.sednium.bladelauncher.game.plugin.driver.DriverPluginManager
import com.sednium.bladelauncher.game.plugin.renderer.RendererPluginManager
import com.sednium.bladelauncher.game.renderer.Renderers
import com.sednium.bladelauncher.game.renderer.RendererFailureStore
import com.sednium.bladelauncher.game.renderer.RendererFailureAnalyzer
import com.sednium.bladelauncher.game.renderer.RendererWorkload
import com.sednium.bladelauncher.game.support.touch_controller.ControllerProxy
import com.sednium.bladelauncher.game.tune.GameGraphicsAutoTuner
import com.sednium.bladelauncher.game.version.installed.Version
import com.sednium.bladelauncher.game.version.installed.VersionInfoParser
import com.sednium.bladelauncher.game.version.installed.VersionFolders
import com.sednium.bladelauncher.game.version.mod.AllModReader
import com.sednium.bladelauncher.game.version.installed.VersionsManager
import com.sednium.bladelauncher.game.versioninfo.models.GameManifest
import com.sednium.bladelauncher.path.LibPath
import com.sednium.bladelauncher.path.PathManager
import com.sednium.bladelauncher.setting.AllSettings
import com.sednium.bladelauncher.utils.GSON
import com.sednium.bladelauncher.utils.device.Architecture
import com.sednium.bladelauncher.utils.device.DeviceHardwareProfiler
import com.sednium.bladelauncher.utils.file.child
import com.sednium.bladelauncher.utils.file.ensureDirectorySilently
import com.sednium.bladelauncher.utils.logging.Logger
import com.sednium.bladelauncher.utils.string.isBiggerTo
import com.sednium.bladelauncher.utils.string.isEqualTo
import kotlinx.parcelize.Parcelize
import org.lwjgl.glfw.CallbackBridge
import java.io.File
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext

private const val TAG = "GameLauncher"

@Parcelize
class LaunchConfig(
    val version: Version,
    val account: Account,
): Parcelable

class GameLauncher(
    private val activity: Activity,
    config: LaunchConfig,
    onExit: (code: Int, isSignal: Boolean) -> Unit,
    openPath: (folder: File) -> Unit
) : Launcher(onExit, openPath) {
    private lateinit var gameManifest: GameManifest
    private val offlineServer = OfflineYggdrasilServer(0)

    private val version = config.version
    private val usingAccount = if (version.offlineAccountLogin) {
        //使用临时离线账号启动游戏
        config.account.copy(
            accountType = AccountType.LOCAL.tag
        )
    } else {
        config.account
    }

    override fun exit() {
        offlineServer.stop()
    }

    override suspend fun launch(screenSize: IntSize): Int {
        val minecraftVersion = version.getVersionInfo()?.minecraftVersion
        val installedMods = AllModReader(
            VersionFolders.MOD.getDir(version.getGameDir())
        ).readAllLocals()
        val workload = RendererWorkload.fromMods(installedMods)
        val failureScopeVersion = minecraftVersion
            ?.takeIf { it.isNotBlank() }
            ?: "instance:${version.getVersionName()}"
        val failedRendererIds = RendererFailureStore.failedRendererIds(
            version.getGameDir(),
            failureScopeVersion
        )

        Renderers.setCurrentRenderer(
            context = activity,
            uniqueIdentifier = version.getRenderer(),
            minecraftVersion = minecraftVersion,
            workload = workload,
            failedRendererIds = failedRendererIds
        )
        Logger.info(
            TAG,
            "Rendering workload: Sodium=${workload.sodium}, Iris=${workload.iris}, " +
                "RenderPearl=${workload.renderPearl}; previously failed renderers=$failedRendererIds"
        )

        val manifest = GSON.fromJson(File(version.getVersionPath(), "${version.getVersionName()}.json").readText(), GameManifest::class.java)
        val clientJar = manifest.inheritsFrom?.let { inheritsFrom ->
            //FIXME: 依赖的是一个原版ID的版本，但这个版本可能是用户自行安装的，只是版本名称与ID一致，不保证客户端真的是对应版本
            VersionsManager.getVersion(inheritsFrom)?.getClientJar()
        } ?: version.getClientJar()

        gameManifest = VersionInfoParser(version)
            .setManifest(manifest)
            .setInheriting()
            .build()

        // 探测版本 JSON 要求的 LWJGL 版本，决定组件与 natives
        lwjglVersion = detectLwjglVersion(gameManifest)
        Logger.info(TAG, "Detected LWJGL requirement version=$lwjglVersion, using component=${getLwjglVersionDir()}")

        CallbackBridge.nativeSetUseInputStackQueue(gameManifest.arguments != null)

        val customArgs = version.getJvmArgs().takeIf { it.isNotBlank() } ?: AllSettings.jvmArgs.getValue()
        val javaRuntime = getRuntime()

        printLauncherInfo(
            javaArguments = customArgs.takeIf { it.isNotEmpty() } ?: "NONE",
            javaRuntime = javaRuntime,
        )

        GameGraphicsAutoTuner.tuneSettings(version.getGameDir())

        val logFile = getLogFile()
        val previousLogLength = logFile.takeIf { it.isFile }?.length() ?: 0L
        val exitCode = launchGame(
            screenSize = screenSize,
            clientJar = clientJar,
            javaRuntime = javaRuntime,
            customArgs = customArgs,
        )

        if (exitCode == 0) {
            // A clean game session proves this renderer is usable again,
            // including when the user explicitly overrode a previous failure.
            RendererFailureStore.clearRendererFailure(
                gameDir = version.getGameDir(),
                minecraftVersion = failureScopeVersion,
                rendererId = Renderers.getCurrentRenderer().getUniqueIdentifier()
            )
        } else {
            readNewLogContent(logFile, previousLogLength)?.let { newLog ->
                RendererFailureAnalyzer.findFailure(newLog)?.let { failureLine ->
                    val renderer = Renderers.getCurrentRenderer()
                    RendererFailureStore.recordFailure(
                        gameDir = version.getGameDir(),
                        minecraftVersion = failureScopeVersion,
                        rendererId = renderer.getUniqueIdentifier(),
                        reason = failureLine
                    )
                    Logger.warning(
                        TAG,
                        "Detected an explicit renderer initialization failure; " +
                            "${renderer.getRendererName()} will be skipped on the next automatic launch"
                    )
                }
            }
        }
        return exitCode
    }

    private fun readNewLogContent(logFile: File, previousLength: Long): String? = runCatching {
        if (!logFile.isFile) return@runCatching null
        java.io.RandomAccessFile(logFile, "r").use { input ->
            val currentLength = input.length()
            val start = if (currentLength < previousLength) 0L else previousLength
            val maxBytes = 2L * 1024L * 1024L
            input.seek(maxOf(start, currentLength - maxBytes))
            val remaining = (currentLength - input.filePointer).coerceAtMost(maxBytes).toInt()
            val bytes = ByteArray(remaining)
            input.readFully(bytes)
            String(bytes, Charsets.UTF_8)
        }
    }.getOrNull()

    override fun MutableMap<String, String>.putJavaArgs() {
        val versionInfo = version.getVersionInfo()
        //Fix Forge 1.7.2
        val is172 = (versionInfo?.minecraftVersion ?: "0.0").isEqualTo("1.7.2")
        if (is172 && (versionInfo?.loaderInfo?.loader == ModLoader.FORGE)) {
            Logger.debug(TAG, "Is Forge 1.7.2, use the patched sorting method.")
            put("sort.patch", "true")
        }

        //jna
        gameManifest.libraries?.find { library ->
            library.name.startsWith("net.java.dev.jna:jna:")
        }?.let { library ->
            parseLibraryComponents(library.name).version
        }?.let { jnaVersion ->
            val jnaDir = File(LibPath.JNA, jnaVersion)
            if (jnaDir.exists()) {
                val dirPath = jnaDir.absolutePath
                put("java.library.path", "$dirPath:${PathManager.DIR_NATIVE_LIB}")
                put("jna.boot.library.path", dirPath) //覆盖父类添加的jna路径
            }
        }
    }

    override fun chdir(): String {
        return version.getGameDir().absolutePath
    }

    override fun getLogFile(): File = VersionsManager.getLatestLog(version)

    override fun initEnv(screenSize: IntSize): MutableMap<String, String> {
        val envMap = super.initEnv(screenSize)

        DriverPluginManager.setDriverById(version.getDriver(), activity)
        envMap["DRIVER_PATH"] = DriverPluginManager.getDriver().path

        checkAndUsedJSPH(envMap, runtime)
        version.getVersionInfo()?.loaderInfo?.getLoaderEnvKey()?.let { loaderKey ->
            envMap[loaderKey] = "1"
        }
        if (Renderers.isCurrentRendererValid()) {
            setRendererEnv(envMap)
        }
        envMap["ZALITH_VERSION_CODE"] = BuildConfig.VERSION_CODE.toString()
        return envMap
    }

    override fun dlopenEngine() {
        super.dlopenEngine()
        appendTitle("DLOPEN Renderer")

        // Load plugin dependencies before the main renderer library. Try the
        // plugin's private directory first, then the normal native library path.
        val failedDependencies = mutableListOf<String>()
        RendererPluginManager.selectedRendererPlugin?.let { renderer ->
            renderer.dlopen.forEach { library ->
                if (!loadNativeLibrary(library, renderer.path)) {
                    failedDependencies.add(library)
                }
            }
        }

        val rendererLib = loadGraphicsLibrary() ?: return
        val rendererPluginPath = RendererPluginManager.selectedRendererPlugin?.path
        val loaded = loadNativeLibrary(rendererLib, rendererPluginPath)
        if (!loaded) {
            val dependencyContext = failedDependencies
                .takeIf { it.isNotEmpty() }
                ?.joinToString()
                ?.let { " (unresolved plugin dependencies: $it)" }
                .orEmpty()
            recordRendererLoadFailure("$rendererLib$dependencyContext")
        } else if (failedDependencies.isNotEmpty()) {
            // A dependency may be optional or already provided by another
            // loaded library. Do not blacklist a renderer when its main library
            // loaded successfully; retain the warning for diagnostics only.
            Logger.warning(
                TAG,
                "Renderer library loaded, but plugin dependencies were not found: ${failedDependencies.joinToString()}"
            )
        }
    }

    /**
     * Load a native library using deterministic search order:
     * an explicit absolute path is tried exactly as supplied; relative plugin
     * dependencies prefer their owning plugin directory, then configured
     * native search directories, and finally the platform linker lookup.
     */
    private fun loadNativeLibrary(
        library: String,
        preferredDirectory: String? = null
    ): Boolean {
        val requestedFile = File(library)
        val candidates = if (requestedFile.isAbsolute) {
            listOf(requestedFile.absolutePath)
        } else {
            buildList {
                preferredDirectory
                    ?.takeIf { it.isNotBlank() }
                    ?.let { add(File(it, library).absolutePath) }
                getLibraryPath()
                    .split(File.pathSeparatorChar)
                    .filter { it.isNotBlank() }
                    .forEach { directory -> add(File(directory, library).absolutePath) }
                add(library)
            }.distinct()
        }

        for (candidate in candidates) {
            if (ZLBridge.dlopen(candidate)) return true
        }

        Logger.warning(
            TAG,
            "Unable to load native library '$library'. Searched: ${candidates.joinToString()}"
        )
        return false
    }

    private fun recordRendererLoadFailure(library: String) {
        val renderer = runCatching { Renderers.getCurrentRenderer() }.getOrNull()
        val rendererId = renderer?.getUniqueIdentifier() ?: return
        val minecraftVersion = version.getVersionInfo()?.minecraftVersion
            ?.takeIf { it.isNotBlank() }
            ?: "instance:${version.getVersionName()}"
        RendererFailureStore.recordFailure(
            gameDir = version.getGameDir(),
            minecraftVersion = minecraftVersion,
            rendererId = rendererId,
            reason = "Native library load failed: $library"
        )
        Logger.error(
            TAG,
            "Renderer ${renderer.getRendererName()} failed to load native library $library; " +
                "it will be avoided for this instance on the next automatic launch"
        )
    }

    override fun progressFinalUserArgs(args: MutableList<String>, ramAllocation: Int) {
        super.progressFinalUserArgs(args, version.getRamAllocation(activity))
        if (Renderers.isCurrentRendererValid()) {
            args.add("-Dorg.lwjgl.opengl.libname=${loadGraphicsLibrary()}")
        }
    }

    private suspend fun launchGame(
        screenSize: IntSize,
        clientJar: File,
        javaRuntime: String,
        customArgs: String
    ): Int {
        if (!RuntimesManager.isRuntimeComplete(javaRuntime)) {
            Logger.warning(TAG, "Runtime $javaRuntime is incomplete, missing, or corrupted. Checking for internal fallback...")
            val jre = com.sednium.bladelauncher.components.jre.Jre.entries.firstOrNull { it.jreName == javaRuntime }
            if (jre != null) {
                Logger.info(TAG, "Auto-recovering internal runtime ${jre.jreName} before launch...")
                val task = com.sednium.bladelauncher.components.jre.UnpackJreTask(activity, jre)
                task.run()
            }
        }

        // 自动检查并自愈缺失的 LWJGL native 库
        val lwjglFile = File(lwjglNativesDir, "liblwjgl.so")
        if (!lwjglFile.exists() || lwjglFile.length() == 0L) {
            Logger.warning(TAG, "LWJGL native library missing at $lwjglNativesDir, auto-unpacking before launch...")
            val component = if (getLwjglVersionDir() == "3.4.1") {
                com.sednium.bladelauncher.components.Components.LWJGL341
            } else {
                com.sednium.bladelauncher.components.Components.LWJGL333
            }
            val task = com.sednium.bladelauncher.components.UnpackComponentsTask(activity, component)
            task.run()
        }

        val runtime = RuntimesManager.forceReload(javaRuntime)

        val gameDirPath = version.getGameDir()

        disableSplash(gameDirPath)

        //初始化运行环境
        this.runtime = runtime
        val runtimeLibraryPath = getRuntimeLibraryPath()

        val launchArgs = LaunchArgs(
            runtimeLibraryPath = runtimeLibraryPath,
            account = usingAccount,
            offlineServer = offlineServer,
            gameDirPath = gameDirPath,
            version = version,
            clientJar = clientJar,
            gameManifest = gameManifest,
            runtime = runtime,
            readAssetsFile = { path -> activity.readAssetFile(path) },
            getCacioJavaArgs = { isJava8 ->
                getCacioJavaArgs(screenSize, isJava8)
            }
        ).getAllArgs()

        tryStartTouchProxy()

        return launchJvm(
            context = activity,
            jvmArgs = launchArgs,
            userHome = GamePathManager.getCurrentPath(),
            userArgs = customArgs,
            screenSize = screenSize
        )
    }

    private fun tryStartTouchProxy() {
        if (version.enableTouchProxy) {
            ControllerProxy.startProxy(
                context = activity,
                vibrateDuration = version.getTouchVibrateDuration(),
                vibrateKind = version.getTouchVibrateKind(),
            )
        }
    }

    private fun printLauncherInfo(
        javaArguments: String,
        javaRuntime: String,
    ) {
        var mcInfo = version.getVersionName()
        version.getVersionInfo()?.let { info -> mcInfo = info.getInfoString() }
        val renderer = Renderers.getCurrentRenderer()

        appendTitle("Launch Minecraft")
        append("▷ Launcher version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        append("▷ Architecture: ${Architecture.archAsString(ZLApplication.DEVICE_ARCHITECTURE)}")
        append("▷ Device model: ${Build.MANUFACTURER}, ${Build.MODEL}")
        append("▷ API version: ${Build.VERSION.SDK_INT}")
        val gpuIdentity = DeviceHardwareProfiler.getGpuIdentity()
        append("▷ GPU family: ${gpuIdentity.family}")
        append("▷ GPU vendor: ${gpuIdentity.vendor.ifBlank { "Unknown" }}")
        append("▷ GPU renderer: ${gpuIdentity.renderer.ifBlank { "Unknown" }}")
        append("▷ Renderer: ${renderer.getRendererName()}")
        renderer.getRendererSummary()?.let { summary ->
            append("▷ Renderer Summary: $summary")
        }
        append("▷ Driver: ${DriverPluginManager.getDriver().name}")
        append("▷ Selected Minecraft version: ${version.getVersionName()}")
        append("▷ Minecraft Info: $mcInfo")
        append("▷ Game Path: ${version.getGameDir().absolutePath} (Isolation: ${version.isIsolation()})")
        append("▷ Custom Java arguments: $javaArguments")
        append("▷ Java Runtime: $javaRuntime")
        append("▷ Account: ${usingAccount.username} (${usingAccount.accountType})")
    }

    /**
     * 获取Java运行环境名称，
     * 如果版本独立设置了运行环境，则直接选定它；
     * 如果版本未设置，则根据全局设置或自动选择
     */
    private fun getRuntime(): String {
        val versionRuntime = version.getJavaRuntime().takeIf { it.isNotEmpty() } ?: ""
        if (versionRuntime.isNotEmpty()) return versionRuntime

        val runtime = AllSettings.javaRuntime.getValue()
        val pickedRuntime = RuntimesManager.loadRuntime(runtime)

        if (AllSettings.autoPickJavaRuntime.getValue()) {
            val loaderInfo = version.getVersionInfo()?.loaderInfo
            //开启了自动选择，根据游戏需求的版本做选择
            val targetJavaVersion = when (loaderInfo?.loader) {
                ModLoader.BABRIC -> 17 //Babric 推荐使用 17
                ModLoader.CLEANROOM -> {
                    if (loaderInfo.version.isBiggerTo("0.4.4-alpha")) {
                        25 //0.5.0-alpha 及以上要求使用 25
                    } else {
                        21 //0.4.4-alpha 及以下要求使用 21
                    }
                }
                else -> gameManifest.javaVersion?.majorVersion ?: 8
            }
            if (pickedRuntime.javaVersion == 0 || pickedRuntime.javaVersion < targetJavaVersion) {
                val runtime0 = RuntimesManager.getNearestJreName(targetJavaVersion)
                if (runtime0 != null) {
                    return runtime0
                } else {
                    activity.runOnUiThread {
                        Toast.makeText(activity, activity.getString(R.string.game_auto_pick_runtime_failed), Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        return runtime
    }

    /**
     * 禁用Forge的启动屏幕
     * [Modified from PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher/blob/a6f3fc0/app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/Tools.java#L372-L391)
     */
    private fun disableSplash(dir: File) {
        File(dir, "config").let { configDir ->
            if (configDir.ensureDirectorySilently()) {
                val forgeSplashFile = configDir.child("splash.properties")
                runCatching {
                    var forgeSplashContent = "enabled=true"
                    if (forgeSplashFile.exists()) {
                        forgeSplashContent = forgeSplashFile.readText()
                    }
                    if (forgeSplashContent.contains("enabled=true")) {
                        forgeSplashFile.writeText(
                            forgeSplashContent.replace("enabled=true", "enabled=false")
                        )
                    }
                }.onFailure {
                    Logger.warning(TAG, "Could not disable Forge 1.12.2 and below splash screen!", it)
                }
            } else {
                Logger.warning(TAG, "Failed to create the configuration directory")
            }
        }
    }
}

private fun checkAndUsedJSPH(envMap: MutableMap<String, String>, runtime: Runtime) {
    if (runtime.javaVersion < 11) return //onUseJSPH
    val dir = File(PathManager.DIR_NATIVE_LIB).takeIf { it.isDirectory } ?: return
    val jsphHome = if (runtime.javaVersion == 17) "libjsph17" else "libjsph21"
    dir.listFiles { _, name -> name.startsWith(jsphHome) }?.takeIf { it.isNotEmpty() }?.let {
        val libName = "${PathManager.DIR_NATIVE_LIB}/$jsphHome.so"
        envMap["JSP"] = libName
    }
}

private fun setRendererEnv(envMap: MutableMap<String, String>) {
    val renderer = Renderers.getCurrentRenderer()
    val rendererId = renderer.getRendererId()

    if (rendererId.startsWith("opengles2")) {
        envMap["LIBGL_ES"] = "2"
        envMap["LIBGL_MIPMAP"] = "3"
        envMap["LIBGL_NOERROR"] = "1"
        envMap["LIBGL_NOINTOVLHACK"] = "1"
        envMap["LIBGL_NORMALIZE"] = "1"
    }

    val rendererEnv = renderer.getRendererEnv().value
    envMap += rendererEnv
    Logger.info(TAG, "Configured renderer environment: $rendererEnv")

    renderer.getRendererEGL()?.let { eglName ->
        envMap["POJAVEXEC_EGL"] = eglName
    }

    envMap["POJAV_RENDERER"] = rendererId

    if (RendererPluginManager.selectedRendererPlugin != null) return

    if (!rendererId.startsWith("opengles")) {
        envMap["MESA_LOADER_DRIVER_OVERRIDE"] = "zink"
        envMap["MESA_GLSL_CACHE_DIR"] = PathManager.DIR_CACHE.absolutePath
        envMap["force_glsl_extensions_warn"] = "true"
        envMap["allow_higher_compat_version"] = "true"
        envMap["allow_glsl_extension_directive_midshader"] = "true"
        envMap["LIB_MESA_NAME"] = loadGraphicsLibrary() ?: "null"
    }

    if (!envMap.containsKey("LIBGL_ES")) {
        val glesMajor = getDetectedVersion()
        Logger.info(TAG, "GLES version detected: $glesMajor")

        envMap["LIBGL_ES"] = if (glesMajor < 3) {
            //fallback to 2 since it's the minimum for the entire app
            "2"
        } else if (rendererId.startsWith("opengles")) {
            rendererId.replace("opengles", "").replace("_5", "")
        } else {
            // TODO if can: other backends such as Vulkan.
            // Sure, they should provide GLES 3 support.
            "3"
        }
    }
}

/**
 * Resolve the configured GL library for the selected renderer.
 * Actual loading and search-path fallback are handled by loadNativeLibrary().
 * @return An absolute plugin-library path or the renderer's platform library name.
 */
private fun loadGraphicsLibrary(): String? {
    if (!Renderers.isCurrentRendererValid()) return null
    else {
        val rendererPlugin = RendererPluginManager.selectedRendererPlugin
        return if (rendererPlugin != null) {
            "${rendererPlugin.path}/${rendererPlugin.glName}"
        } else {
            Renderers.getCurrentRenderer().getRendererLibrary()
        }
    }
}

/**
 * [Modified from PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher/blob/98947f2/app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/utils/JREUtils.java#L505-L516)
 */
private fun hasExtension(extensions: String, name: String): Boolean {
    var start = extensions.indexOf(name)
    while (start >= 0) {
        // check that we didn't find a prefix of a longer extension name
        val end = start + name.length
        if (end == extensions.length || extensions[end] == ' ') {
            return true
        }
        start = extensions.indexOf(name, end)
    }
    return false
}

private const val EGL_OPENGL_ES_BIT: Int = 0x0001
private const val EGL_OPENGL_ES2_BIT: Int = 0x0004
private const val EGL_OPENGL_ES3_BIT_KHR: Int = 0x0040

private fun getDetectedVersion(): Int {
    val egl = EGLContext.getEGL() as EGL10
    val display = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
    val numConfigs = IntArray(1)
    if (egl.eglInitialize(display, null)) {
        try {
            val checkES3: Boolean = hasExtension(egl.eglQueryString(display, EGL10.EGL_EXTENSIONS), "EGL_KHR_create_context")
            if (egl.eglGetConfigs(display, null, 0, numConfigs)) {
                val configs = arrayOfNulls<EGLConfig>(
                    numConfigs[0]
                )
                if (egl.eglGetConfigs(display, configs, numConfigs[0], numConfigs)) {
                    var highestEsVersion = 0
                    val value = IntArray(1)
                    for (i in 0..<numConfigs[0]) {
                        if (egl.eglGetConfigAttrib(
                                display, configs[i],
                                EGL10.EGL_RENDERABLE_TYPE, value
                            )
                        ) {
                            if (checkES3 && ((value[0] and EGL_OPENGL_ES3_BIT_KHR) == EGL_OPENGL_ES3_BIT_KHR)) {
                                if (highestEsVersion < 3) highestEsVersion = 3
                            } else if ((value[0] and EGL_OPENGL_ES2_BIT) == EGL_OPENGL_ES2_BIT) {
                                if (highestEsVersion < 2) highestEsVersion = 2
                            } else if ((value[0] and EGL_OPENGL_ES_BIT) == EGL_OPENGL_ES_BIT) {
                                if (highestEsVersion < 1) highestEsVersion = 1
                            }
                        } else {
                            Logger.warning(TAG,
                                ("Getting config attribute with "
                                        + "EGL10#eglGetConfigAttrib failed "
                                        + "(" + i + "/" + numConfigs[0] + "): "
                                        + egl.eglGetError())
                            )
                        }
                    }
                    return highestEsVersion
                } else {
                    Logger.error(TAG,
                        "Getting configs with EGL10#eglGetConfigs failed: "
                                + egl.eglGetError()
                    )
                    return -1
                }
            } else {
                Logger.error(TAG,
                    "Getting number of configs with EGL10#eglGetConfigs failed: "
                            + egl.eglGetError()
                )
                return -2
            }
        } finally {
            egl.eglTerminate(display)
        }
    } else {
        Logger.error(TAG, "Couldn't initialize EGL.")
        return -3
    }
}