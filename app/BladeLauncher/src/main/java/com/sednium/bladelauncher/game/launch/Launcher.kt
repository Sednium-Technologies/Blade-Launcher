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

import android.content.Context
import android.os.Build
import android.os.LocaleList
import android.system.Os
import android.util.ArrayMap
import androidx.annotation.CallSuper
import androidx.compose.ui.unit.IntSize
import com.sednium.bladelauncher.BuildKeys
import com.sednium.bladelauncher.bridge.LoggerBridge
import com.sednium.bladelauncher.bridge.ZLBridge
import com.sednium.bladelauncher.bridge.ZLNativeInvoker
import com.sednium.bladelauncher.game.multirt.Runtime
import com.sednium.bladelauncher.game.multirt.RuntimesManager
import com.sednium.bladelauncher.game.path.getGameHome
import com.sednium.bladelauncher.game.plugin.ffmpeg.FFmpegPluginManager
import com.sednium.bladelauncher.game.plugin.natives.NativePluginManager
import com.sednium.bladelauncher.game.plugin.renderer.RendererPluginManager
import com.sednium.bladelauncher.path.LibPath
import com.sednium.bladelauncher.path.PathManager
import com.sednium.bladelauncher.setting.AllSettings
import com.sednium.bladelauncher.setting.unit.getOrMin
import com.sednium.bladelauncher.utils.device.Architecture
import com.sednium.bladelauncher.utils.device.Architecture.ARCH_X86
import com.sednium.bladelauncher.utils.device.Architecture.is64BitsDevice
import com.sednium.bladelauncher.utils.logging.Logger
import com.oracle.dalvik.VMLauncher
import org.apache.commons.io.FileUtils
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.TimeZone

private const val TAG = "Launcher"

abstract class Launcher(
    val onExit: (code: Int, isSignal: Boolean) -> Unit,
    val openPath: (folder: File) -> Unit
) {
    lateinit var runtime: Runtime
        protected set

    /** 当前启动版本要求的 LWJGL 版本（见 [detectLwjglVersion]），0 = 未探测/默认 */
    protected var lwjglVersion: Int = 0

    /** LWJGL 组件目录名（3.3.3 / 3.4.1） */
    protected fun getLwjglVersionDir(): String = lwjglVersionDir(lwjglVersion)

    /** 当前启动版本的 LWJGL natives 目录 */
    protected val lwjglNativesDir: String
        get() = File(
            PathManager.DIR_COMPONENTS,
            "lwjgl/${getLwjglVersionDir()}/natives/${Architecture.archAsStringAndroid(Architecture.getDeviceArchitecture())}"
        ).absolutePath

    private val runtimeHome: String by lazy {
        RuntimesManager.getRuntimeHome(runtime.name).absolutePath
    }

    private fun getJavaHome() = if (runtime.isJDK8) "$runtimeHome/jre" else runtimeHome

    abstract suspend fun launch(screenSize: IntSize): Int
    abstract fun chdir(): String
    abstract fun getLogFile(): File
    abstract fun exit()

    protected suspend fun launchJvm(
        context: Context,
        jvmArgs: List<String>,
        userHome: String,
        userArgs: String,
        screenSize: IntSize,
        useLocalLanguage: Boolean = true
    ): Int {
        ZLNativeInvoker.staticLauncher = this

        val runtimeLibraryPath = getRuntimeLibraryPath()
        if (!ZLBridge.setLdLibraryPath(runtimeLibraryPath)) {
            Logger.warning(
                TAG,
                "Android linker namespace path update was unavailable; continuing with LD_LIBRARY_PATH environment configuration"
            )
        }

        LoggerBridge.appendTitle("Env Map")
        setEnv(screenSize)

        LoggerBridge.appendTitle("DLOPEN Java Runtime")
        dlopenJavaRuntime()

        dlopenEngine()

        return launchJavaVM(
            context = context,
            jvmArgs = jvmArgs,
            userHome = userHome,
            userArgs = userArgs,
            screenSize = screenSize,
            useLocalLanguage = useLocalLanguage
        )
    }

    //伪 suspend 函数，等待 JVM 的退出代码
    private suspend fun launchJavaVM(
        context: Context,
        jvmArgs: List<String>,
        userHome: String,
        userArgs: String,
        screenSize: IntSize,
        useLocalLanguage: Boolean
    ): Int {
        val args = getJavaArgs(
            userHome = userHome,
            userArgumentsString = userArgs,
            screenSize = screenSize,
            useLocalLanguage = useLocalLanguage
        ).toMutableList()
        progressFinalUserArgs(args)

        args.addAll(jvmArgs)
        args.add(0, "$runtimeHome/bin/java")

        LoggerBridge.appendTitle("JVM Args")
        val iterator = args.iterator()
        while (iterator.hasNext()) {
            val arg = iterator.next()
            if (arg.startsWith("--accessToken") && iterator.hasNext()) {
                iterator.next()
                LoggerBridge.append("▷ $arg")
                LoggerBridge.append("▷ ********************")
                continue
            }
            LoggerBridge.append("▷ $arg")
        }

        ZLBridge.setupExitMethod(context.applicationContext)
        ZLBridge.initializeGameExitHook()
        ZLBridge.chdir(chdir())

        val exitCode = VMLauncher.launchJVM(args.toTypedArray())
        LoggerBridge.append("Java Exit code: $exitCode")
        return exitCode
    }

    /**
     * 添加 JVM 参数
     */
    protected open fun MutableMap<String, String>.putJavaArgs() {}

    private fun getJavaArgs(
        userHome: String,
        userArgumentsString: String,
        screenSize: IntSize,
        useLocalLanguage: Boolean
    ): List<String> {
        val userArguments = parseJavaArguments(userArgumentsString).toMutableList()
        val resolvFile = ensureDNSConfig()

        val overridableArguments = mutableMapOf<String, String>().apply {
            put("java.home", getJavaHome())
            put("java.io.tmpdir", PathManager.DIR_CACHE.absolutePath)
            put("jna.boot.library.path", PathManager.DIR_NATIVE_LIB)
            put("user.home", userHome)
            if (useLocalLanguage) {
                put("user.language", System.getProperty("user.language") ?: "en")
                put("user.country", Locale.getDefault().country)
            }
            put("user.timezone", TimeZone.getDefault().id)
            put("os.name", "Linux")
            put("os.version", "Android-${Build.VERSION.RELEASE}")
            put("pojav.path.minecraft", getGameHome())
            put("pojav.path.private.account", PathManager.DIR_DATA_BASES.absolutePath)
            put("org.lwjgl.vulkan.libname", "libvulkan.so")
            put("glfwstub.windowWidth", screenSize.width.toString())
            put("glfwstub.windowHeight", screenSize.height.toString())
            put("glfwstub.initEgl", "false")
            put("ext.net.resolvPath", resolvFile.absolutePath)

            put("log4j2.formatMsgNoLookups", "true")
            // Fix RCE vulnerability of log4j2
            put("java.rmi.server.useCodebaseOnly", "true")
            put("com.sun.jndi.rmi.object.trustURLCodebase", "false")
            put("com.sun.jndi.cosnaming.object.trustURLCodebase", "false")

            put("net.minecraft.clientmodname", BuildKeys.LAUNCHER_NAME)

            // fml
            put("fml.earlyprogresswindow", "false")
            put("fml.ignoreInvalidMinecraftCertificates", "true")
            put("fml.ignorePatchDiscrepancies", "true")

            put("loader.disable_forked_guis", "true")
            put("jdk.lang.Process.launchMechanism", "FORK")

            put("sodium.checks.issue2561", "false")

            putJavaArgs()
        }.map { entry ->
            "-D${entry.key}=${entry.value}"
        }

        val additionalArguments = overridableArguments.filter { arg ->
            val stripped = arg.substringBefore('=')
            val overridden = userArguments.any { it.startsWith(stripped) }
            if (overridden) {
                Logger.info(TAG, "Arg skipped: $arg")
            }
            !overridden
        }

        userArguments += additionalArguments
        return userArguments
    }

    /**
     * 确保 DNS 配置文件存在
     */
    private fun ensureDNSConfig(): File {
        val resolvFile = File(PathManager.DIR_GAME, "resolv.conf")
        if (!resolvFile.exists()) {
            val configText = if (LocaleList.getDefault().get(0).displayName != Locale.CHINA.displayName) {
                """
                    nameserver 1.1.1.1
                    nameserver 1.0.0.1
                """.trimIndent()
            } else {
                """
                    nameserver 8.8.8.8
                    nameserver 8.8.4.4
                """.trimIndent()
            }
            runCatching {
                resolvFile.writeText(configText)
            }.onFailure {
                Logger.warning(TAG, "Failed to create resolv.conf", it)
                FileUtils.deleteQuietly(resolvFile)
            }
        }
        return resolvFile
    }

    /**
     * @param args 需要进行处理的参数
     * @param ramAllocation 指定内存空间大小
     */
    protected open fun progressFinalUserArgs(
        args: MutableList<String>,
        ramAllocation: Int = AllSettings.ramAllocation.getOrMin()
    ) {
        args.purgeArg("-Xms")
        args.purgeArg("-Xmx")
        args.purgeArg("-d32")
        args.purgeArg("-d64")
        args.purgeArg("-Xint")
        args.purgeArg("-XX:+UseTransparentHugePages")
        args.purgeArg("-XX:+UseLargePagesInMetaspace")
        args.purgeArg("-XX:+UseLargePages")
        args.purgeArg("-Dorg.lwjgl.opengl.libname")
        // Don't let the user specify a custom Freetype library (as the user is unlikely to specify a version compiled for Android)
        args.purgeArg("-Dorg.lwjgl.freetype.libname")
        // Overridden by us to specify the exact number of cores that the android system has
        args.purgeArg("-XX:ActiveProcessorCount")

        args.add("-javaagent:${LibPath.MIO_LIB_PATCHER.absolutePath}")

        //Add automatically generated args
        val ramAllocationString = ramAllocation.toString()
        args.add("-Xms${ramAllocationString}M")
        args.add("-Xmx${ramAllocationString}M")

        // that we ship with Java (since it may be older than what's needed).
        // Prefer the per-version LWJGL natives component so 3.4.x games get the matching freetype.
        val freetypeLib = File(lwjglNativesDir, "libfreetype.so")
        args.add("-Dorg.lwjgl.freetype.libname=" + if (freetypeLib.exists()) freetypeLib.absolutePath else "${PathManager.DIR_NATIVE_LIB}/libfreetype.so")

        // Our spirv-cross is compiled shared, so it gets named shared.
        args.add("-Dorg.lwjgl.spvc.libname=spirv-cross-c-shared")

        args.purgeArg("-Dorg.lwjgl.librarypath")
        args.add("-Dorg.lwjgl.librarypath=$lwjglNativesDir")

        args.purgeArg("-Djava.library.path")
        args.add("-Djava.library.path=$lwjglNativesDir:${PathManager.DIR_NATIVE_LIB}:${getRuntimeLibraryPath()}")

        args.purgeArg("-Djna.boot.library.path")
        args.add("-Djna.boot.library.path=${PathManager.DIR_NATIVE_LIB}")

        args.purgeArg("-Djna.nounpack")
        args.add("-Djna.nounpack=true")

        args.purgeArg("-Djna.nosys")
        args.add("-Djna.nosys=false")

        // We don't have jemalloc for our LWJGL so set the allocator to system to avoid error logs
        args.add("-Dorg.lwjgl.system.allocator=system")
        args.purgeArg("-Dorg.lwjgl.system.checkVersion")
        args.add("-Dorg.lwjgl.system.checkVersion=false")

        // Some phones are not using the right number of cores, fix that
        args.add("-XX:ActiveProcessorCount=${java.lang.Runtime.getRuntime().availableProcessors()}")
    }

    protected fun MutableList<String>.purgeArg(argStart: String) {
        removeIf { arg: String -> arg.startsWith(argStart) }
    }

    protected fun getJavaLibDir(): String {
        val rawArch = runtime.arch?.takeIf { it.isNotBlank() } ?: run {
            val fallback = Architecture.resolveFallbackJavaArch()
            Logger.warning(TAG, "Runtime arch for ${runtime.name} is null or blank, falling back to $fallback from Build.SUPPORTED_ABIS (${Build.SUPPORTED_ABIS.joinToString()})")
            fallback
        }

        val architecture = if (Architecture.archAsInt(rawArch) == ARCH_X86) "i386/i486/i586"
        else rawArch

        var libDir = "/lib"
        architecture.split("/").forEach { arch ->
            val file = File(runtimeHome, "lib/$arch")
            if (file.exists() && file.isDirectory()) {
                libDir = "/lib/$arch"
            }
        }
        return libDir
    }

    private fun getJvmLibDir(): String {
        val jvmLibDir: String
        val path = (if (RuntimesManager.isJDK8(runtimeHome)) "/jre" else "") + getJavaLibDir()
        val jvmFile = File("$runtimeHome$path/server/libjvm.so")
        jvmLibDir = if (jvmFile.exists()) "/server" else "/client"
        return jvmLibDir
    }

    protected fun getRuntimeLibraryPath(): String {
        val javaLibDir = getJavaLibDir()
        val jvmLibDir = getJvmLibDir()

        val libName = if (is64BitsDevice) "lib64" else "lib"
        val paths = buildList {
            FFmpegPluginManager.takeIf { it.isAvailable }?.libraryPath?.let { add(it) }
            RendererPluginManager.selectedRendererPlugin?.path?.let { add(it) }
            addAll(NativePluginManager.getPaths())
            add("$runtimeHome$javaLibDir/jli")
            if (runtime.isJDK8) {
                add("$runtimeHome/jre$javaLibDir$jvmLibDir:$runtimeHome/jre$javaLibDir")
            } else {
                add("$runtimeHome$javaLibDir$jvmLibDir")
            }
            add("/system/$libName")
            add("/vendor/$libName")
            add("/vendor/$libName/hw")
            add("/system_ext/$libName")
            add(LibPath.JNA.absolutePath)
            PathManager.DIR_RUNTIME_MOD?.absolutePath?.let { add(it) }
            add(lwjglNativesDir)
            add(PathManager.DIR_NATIVE_LIB)
        }
        return paths.joinToString(":")
    }

    protected fun getLibraryPath(): String {
        val libDirName = if (is64BitsDevice) "lib64" else "lib"
        val path = listOfNotNull(
            // per-version LWJGL natives 优先，避免 APK 内旧版 native 抢占
            lwjglNativesDir,
            "/system/$libDirName",
            "/vendor/$libDirName",
            "/vendor/$libDirName/hw",
            "/system_ext/$libDirName",
            RendererPluginManager.selectedRendererPlugin?.path,
            *NativePluginManager.getPaths().toTypedArray(),
            PathManager.DIR_RUNTIME_MOD?.absolutePath,
            PathManager.DIR_NATIVE_LIB
        )
        return path.joinToString(":")
    }

    protected fun findInLdLibPath(libName: String): String {
        val path = getLibraryPath()
        return path.split(":").find { libPath ->
            val file = File(libPath, libName)
            file.exists() && file.isFile
        }?.let {
            File(it, libName).absolutePath
        } ?: libName
    }

    private fun locateLibs(path: File): List<File> {
        val children = path.listFiles() ?: return emptyList()
        return children.flatMap { file ->
            when {
                file.isFile && file.name.endsWith(".so") -> listOf(file)
                file.isDirectory -> locateLibs(file)
                else -> emptyList()
            }
        }
    }

    private fun setEnv(screenSize: IntSize) {
        val envMap = initEnv(screenSize)
        envMap.forEach { (key, value) ->
            LoggerBridge.append("▷ $key = $value")
            runCatching {
                Os.setenv(key, value, true)
            }.onFailure {
                Logger.error(TAG, "Unable to set environment variable.", it)
            }
        }
    }

    @CallSuper
    protected open fun initEnv(screenSize: IntSize): MutableMap<String, String> {
        val envMap: MutableMap<String, String> = ArrayMap()
        setJavaEnv(
            screenSize = screenSize,
            envMap = { envMap }
        )
        return envMap
    }

    private fun setJavaEnv(
        screenSize: IntSize,
        envMap: () -> MutableMap<String, String>
    ) {
        val path = listOfNotNull("$runtimeHome/bin", Os.getenv("PATH"))

        envMap().let { map ->
            map["POJAV_NATIVEDIR"] = PathManager.DIR_NATIVE_LIB
            map["JAVA_HOME"] = getJavaHome()
            map["HOME"] = PathManager.DIR_FILES_EXTERNAL.absolutePath
            map["TMPDIR"] = PathManager.DIR_CACHE.absolutePath
            // Keep the environment fallback aligned with the linker namespace path, including Java runtime libraries.
            map["LD_LIBRARY_PATH"] = getRuntimeLibraryPath()
            map["PATH"] = path.joinToString(":")
            map["AWTSTUB_WIDTH"] = screenSize.width.toString()
            map["AWTSTUB_HEIGHT"] = screenSize.height.toString()
            map["MOD_ANDROID_RUNTIME"] = PathManager.DIR_RUNTIME_MOD?.absolutePath ?: ""

            if (AllSettings.dumpShaders.getValue()) map["LIBGL_VGPU_DUMP"] = "1"
            if (AllSettings.zinkPreferSystemDriver.getValue()) map["POJAV_ZINK_PREFER_SYSTEM_DRIVER"] = "1"
            if (AllSettings.vsyncInZink.getValue()) map["POJAV_VSYNC_IN_ZINK"] = "1"
            if (AllSettings.bigCoreAffinity.getValue()) map["POJAV_BIG_CORE_AFFINITY"] = "1"

            if (FFmpegPluginManager.isAvailable) map["POJAV_FFMPEG_PATH"] = FFmpegPluginManager.executablePath!!
        }
    }

    /**
     * Preloads the selected runtime's JVM before invoking VMLauncher.
     *
     * libjvm is mandatory: without it the launcher cannot create a VM. The
     * remaining libraries vary between JRE/JDK distributions and Java
     * versions, so they are attempted only when present and remain
     * best-effort. Their individual linker errors are still emitted by JNI.
     */
    @Throws(IOException::class)
    private fun dlopenJavaRuntime() {
        val javaLibDir = "$runtimeHome${if (runtime.isJDK8) "/jre" else ""}${getJavaLibDir()}"
        val jliCandidate = File(javaLibDir, "jli/libjli.so")
            .takeIf { it.isFile }
            ?: File(javaLibDir, "libjli.so")
        val jvmLibrary = File(javaLibDir + getJvmLibDir(), "libjvm.so")

        // jre_launcher.c opens libjli.so by its soname and resolves JLI_Launch.
        // Preload it explicitly and fail here rather than returning a vague JVM exit code.
        if (!jliCandidate.isFile) {
            throw IOException(
                "Selected Java runtime ${runtime.name} is missing its required JLI library: ${jliCandidate.absolutePath}"
            )
        }
        if (!ZLBridge.dlopen(jliCandidate.absolutePath)) {
            throw IOException(
                "Failed to load the required JLI library for runtime ${runtime.name}: ${jliCandidate.absolutePath}. Check the native linker error above."
            )
        }

        if (!jvmLibrary.isFile) {
            throw IOException(
                "Selected Java runtime ${runtime.name} is missing its required JVM library: ${jvmLibrary.absolutePath}"
            )
        }
        if (!ZLBridge.dlopen(jvmLibrary.absolutePath)) {
            throw IOException(
                "Failed to load the required JVM library for runtime ${runtime.name}: ${jvmLibrary.absolutePath}. Check the native linker error above."
            )
        }

        val explicitlyLoaded = linkedSetOf<String>()
        explicitlyLoaded.add(runCatching { jliCandidate.canonicalPath }.getOrDefault(jliCandidate.absolutePath))
        explicitlyLoaded.add(runCatching { jvmLibrary.canonicalPath }.getOrDefault(jvmLibrary.absolutePath))

        fun loadOptional(file: File) {
            if (!file.isFile) return
            val canonicalPath = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            if (!explicitlyLoaded.add(canonicalPath)) return
            if (!ZLBridge.dlopen(file.absolutePath)) {
                Logger.warning(TAG, "Optional Java runtime library could not be loaded: ${file.absolutePath}")
            }
        }

        listOf(
            "libfreetype.so",
            "libverify.so",
            "libjava.so",
            "libnet.so",
            "libnio.so",
            "libawt.so",
            "libawt_headless.so",
            "libfontmanager.so"
        ).forEach { name -> loadOptional(File(javaLibDir, name)) }

        // Some runtime builds keep additional JNI libraries in nested folders.
        // Avoid opening the JVM and explicitly attempted libraries a second time.
        locateLibs(File(runtimeHome)).forEach { file ->
            val canonicalPath = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            if (explicitlyLoaded.add(canonicalPath)) {
                ZLBridge.dlopen(file.absolutePath)
            }
        }
    }

    @CallSuper
    protected open fun dlopenEngine() {
        ZLBridge.dlopen("${PathManager.DIR_NATIVE_LIB}/libopenal.so")
    }
}

/**
 * [Modified from PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher/blob/98947f2/app_pojavlauncher/src/main/java/net/kdt/pojavlaunch/utils/JREUtils.java#L411-L456)
 */
fun parseJavaArguments(args: String): List<String> {
    val parsedArguments = mutableListOf<String>()
    var cleanedArgs = args.trim().replace(" ", "")
    val separators = listOf("-XX:-", "-XX:+", "-XX:", "--", "-D", "-X", "-javaagent:", "-verbose")

    for (prefix in separators) {
        while (true) {
            val start = cleanedArgs.indexOf(prefix)
            if (start == -1) break

            val end = separators
                .mapNotNull { sep ->
                    val i = cleanedArgs.indexOf(sep, start + prefix.length)
                    if (i != -1) i else null
                }
                .minOrNull() ?: cleanedArgs.length

            val parsedSubstring = cleanedArgs.substring(start, end)
            cleanedArgs = cleanedArgs.replace(parsedSubstring, "")

            if (parsedSubstring.indexOf('=') == parsedSubstring.lastIndexOf('=')) {
                val last = parsedArguments.lastOrNull()
                if (last != null && (last.endsWith(',') || parsedSubstring.contains(','))) {
                    parsedArguments[parsedArguments.lastIndex] = last + parsedSubstring
                } else {
                    parsedArguments.add(parsedSubstring)
                }
            } else {
                Logger.warning(TAG, "Removed improper arguments: $parsedSubstring")
            }
        }
    }

    return parsedArguments
}

fun getCacioJavaArgs(
    screenSize: IntSize,
    isJava8: Boolean
): List<String> {
    val argsList: MutableList<String> = ArrayList()

    // Caciocavallo config AWT-enabled version
    argsList.add("-Djava.awt.headless=false")
    argsList.add("-Dcacio.managed.screensize=${screenSize.width}x${screenSize.height}")
    argsList.add("-Dcacio.font.fontmanager=sun.awt.X11FontManager")
    argsList.add("-Dcacio.font.fontscaler=sun.font.FreetypeFontScaler")
    argsList.add("-Dswing.defaultlaf=javax.swing.plaf.nimbus.NimbusLookAndFeel")
    if (isJava8) {
        argsList.add("-Dawt.toolkit=net.java.openjdk.cacio.ctc.CTCToolkit")
        argsList.add("-Djava.awt.graphicsenv=net.java.openjdk.cacio.ctc.CTCGraphicsEnvironment")
    } else {
        argsList.add("-Dawt.toolkit=com.github.caciocavallosilano.cacio.ctc.CTCToolkit")
        argsList.add("-Djava.awt.graphicsenv=com.github.caciocavallosilano.cacio.ctc.CTCGraphicsEnvironment")
        argsList.add("-javaagent:${LibPath.CACIO_17_AGENT.absolutePath}")

        argsList.add("--add-exports=java.desktop/java.awt=ALL-UNNAMED")
        argsList.add("--add-exports=java.desktop/java.awt.peer=ALL-UNNAMED")
        argsList.add("--add-exports=java.desktop/sun.awt.image=ALL-UNNAMED")
        argsList.add("--add-exports=java.desktop/sun.java2d=ALL-UNNAMED")
        argsList.add("--add-exports=java.desktop/java.awt.dnd.peer=ALL-UNNAMED")
        argsList.add("--add-exports=java.desktop/sun.awt=ALL-UNNAMED")
        argsList.add("--add-exports=java.desktop/sun.awt.event=ALL-UNNAMED")
        argsList.add("--add-exports=java.desktop/sun.awt.datatransfer=ALL-UNNAMED")
        argsList.add("--add-exports=java.desktop/sun.font=ALL-UNNAMED")
        argsList.add("--add-exports=java.base/sun.security.action=ALL-UNNAMED")
        argsList.add("--add-opens=java.base/java.util=ALL-UNNAMED")
        argsList.add("--add-opens=java.desktop/java.awt=ALL-UNNAMED")
        argsList.add("--add-opens=java.desktop/sun.font=ALL-UNNAMED")
        argsList.add("--add-opens=java.desktop/sun.java2d=ALL-UNNAMED")
        argsList.add("--add-opens=java.base/java.lang.reflect=ALL-UNNAMED")

        // Opens the java.net package to Arc DNS injector on Java 9+
        argsList.add("--add-opens=java.base/java.net=ALL-UNNAMED")
    }

    val cacioClassPath = StringBuilder()
    cacioClassPath.append("-Xbootclasspath/").append(if (isJava8) "p" else "a")
    val cacioFiles = if (isJava8) LibPath.CACIO_8 else LibPath.CACIO_17
    cacioFiles.listFiles()?.onEach {
        if (it.name.endsWith(".jar")) cacioClassPath.append(":").append(it.absolutePath)
    }

    argsList.add(cacioClassPath.toString())

    return argsList
}