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

package com.sednium.bladelauncher.ui.activities

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.SurfaceTexture
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import android.view.TextureView.SurfaceTextureListener
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.annotation.Keep
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.jakewharton.processphoenix.ProcessPhoenix
import com.sednium.bladelauncher.R
import com.sednium.bladelauncher.bridge.CURSOR_DISABLED
import com.sednium.bladelauncher.bridge.LoggerBridge
import com.sednium.bladelauncher.bridge.ZLBridge
import com.sednium.bladelauncher.bridge.ZLBridgeStates
import com.sednium.bladelauncher.game.account.Account
import com.sednium.bladelauncher.game.input.AWTCharSender
import com.sednium.bladelauncher.game.input.CharacterSenderStrategy
import com.sednium.bladelauncher.game.input.LWJGLCharSender
import com.sednium.bladelauncher.game.keycodes.LwjglGlfwKeycode
import com.sednium.bladelauncher.game.launch.GameLauncher
import com.sednium.bladelauncher.game.launch.GameService
import com.sednium.bladelauncher.game.launch.JvmLaunchInfo
import com.sednium.bladelauncher.game.launch.JvmLauncher
import com.sednium.bladelauncher.game.launch.LaunchConfig
import com.sednium.bladelauncher.game.launch.Launcher
import com.sednium.bladelauncher.game.launch.handler.AbstractHandler
import com.sednium.bladelauncher.game.launch.handler.GameHandler
import com.sednium.bladelauncher.game.launch.handler.HandlerType
import com.sednium.bladelauncher.game.launch.handler.JVMHandler
import com.sednium.bladelauncher.game.multirt.RuntimesManager
import com.sednium.bladelauncher.game.sdl.SdlBridge
import com.sednium.bladelauncher.game.version.installed.Version
import com.sednium.bladelauncher.setting.AllSettings
import com.sednium.bladelauncher.terracotta.TerracottaVPNService
import com.sednium.bladelauncher.ui.base.BaseAppCompatActivity
import com.sednium.bladelauncher.ui.base.applyFullscreen
import com.sednium.bladelauncher.ui.components.rememberBoxSize
import com.sednium.bladelauncher.ui.control.input.InGameChatBar
import com.sednium.bladelauncher.ui.control.input.TextInputMode
import com.sednium.bladelauncher.ui.screens.game.elements.OpenFolderLayer
import com.sednium.bladelauncher.ui.screens.game.elements.OpenFolderOperation
import com.sednium.bladelauncher.ui.theme.ZalithLauncherTheme
import com.sednium.bladelauncher.utils.device.PhysicalMouseChecker
import com.sednium.bladelauncher.utils.getDisplayFriendlyRes
import com.sednium.bladelauncher.utils.getParcelableSafely
import com.sednium.bladelauncher.viewmodel.ErrorViewModel
import com.sednium.bladelauncher.viewmodel.EventViewModel
import com.sednium.bladelauncher.viewmodel.GamepadViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.libsdl.app.SDLActivity
import org.libsdl.app.SDLSurface
import org.lwjgl.glfw.CallbackBridge
import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import android.graphics.Color as NativeColor


private const val INTENT_RUN_GAME = "BUNDLE_RUN_GAME"
private const val INTENT_RUN_JAR = "INTENT_RUN_JAR"
private const val INTENT_GAME_CONFIG = "INTENT_GAME_CONFIG"
private const val INTENT_JAR_INFO = "INTENT_JAR_INFO"

data class LaunchSession(
    val launcher: Launcher,
    val handler: AbstractHandler,
    val inputSender: CharacterSenderStrategy
)

/** 初始化状态操作流程 */
sealed interface VMOperation {
    /** 初始化数据中 */
    data object Loading : VMOperation
    /** 初始化完成，进入布局阶段 */
    data class Layout(val session: LaunchSession) : VMOperation
}

/** 串行化进程内的重型初始化，覆盖 Activity 重建和多实例并发。 */
private val vmInitializationMutex = Mutex()

/**
 * 一些关键状态须在此存放
 */
class VMViewModel : ViewModel() {
    var isRunning = false

    /**
     * 是否允许VMActivity处理按键
     */
    var keyHandle = true

    private val _screenSize = MutableStateFlow(IntSize.Zero)
    /** 屏幕大小 */
    val screenSize = _screenSize.asStateFlow()

    fun updateScreenSize(value: IntSize) {
        _screenSize.value = value
    }

    suspend fun awaitValidScreenSize(): IntSize {
        return screenSize.first { it.width > 0 && it.height > 0 }
    }

    private val _onConfigurationChanged = MutableStateFlow(false)
    val onConfigurationChanged = _onConfigurationChanged.asStateFlow()

    fun onConfigurationChanged(value: Boolean = true) {
        _onConfigurationChanged.update { value }
    }

    var sender: CharacterSenderStrategy = LWJGLCharSender
        private set

    private val _openFolderOperation = MutableStateFlow<OpenFolderOperation>(OpenFolderOperation.None)
    /** 启动器内浏览目录（将文件导入该目录） */
    val openFolderOperation = _openFolderOperation.asStateFlow()

    /** 关闭浏览目录 */
    fun clearFolder() {
        _openFolderOperation.update {
            OpenFolderOperation.None
        }
    }

    private val _operation = MutableStateFlow<VMOperation>(VMOperation.Loading)
    val operation = _operation.asStateFlow()

    val currentLayout: VMOperation.Layout?
        get() = operation.value as? VMOperation.Layout

    /**
     * 在后台构建 Session，完成后再通过 [publishSession] 在主线程发布
     */
    suspend fun createSession(
        activity: VMActivity,
        bundle: Bundle,
        errorViewModel: ErrorViewModel,
        eventViewModel: EventViewModel,
        gamepadViewModel: GamepadViewModel,
        exitListener: (Int, Boolean) -> Unit,
    ): LaunchSession {
        return when {
            bundle.getBoolean(INTENT_RUN_GAME) -> {
                val config: LaunchConfig = bundle.getParcelableSafely(INTENT_GAME_CONFIG, LaunchConfig::class.java)
                    ?: throw IllegalStateException("No launch config has been set.")

                val launcher = GameLauncher(
                    activity = activity,
                    config = config,
                    onExit = { code, isSignal ->
                        if (code == 0) {
                            val finishedCount = AllSettings.finishedGame.getValue()
                            if (finishedCount < Int.MAX_VALUE)  {
                                AllSettings.finishedGame.save(finishedCount + 1)
                            }
                        }
                        exitListener(code, isSignal)
                    },
                    openPath = { folder ->
                        _openFolderOperation.update {
                            OpenFolderOperation.OpenFolder(folder)
                        }
                    }
                )

                sender = LWJGLCharSender

                LaunchSession(
                    launcher = launcher,
                    handler = GameHandler(
                        activity = activity,
                        config = config,
                        errorViewModel = errorViewModel,
                        eventViewModel = eventViewModel,
                        gamepadViewModel = gamepadViewModel,
                        gameLauncher = launcher
                    ) { code ->
                        exitListener(code, false)
                    },
                    inputSender = LWJGLCharSender
                )
            }
            bundle.getBoolean(INTENT_RUN_JAR) -> {
                val jvmLaunchInfo: JvmLaunchInfo = bundle.getParcelableSafely(INTENT_JAR_INFO, JvmLaunchInfo::class.java)
                    ?: throw IllegalStateException("No launch jar info has been set.")

                val launcher = JvmLauncher(
                    context = activity,
                    jvmLaunchInfo = jvmLaunchInfo,
                    onExit = exitListener,
                    openPath = { folder ->
                        _openFolderOperation.update {
                            OpenFolderOperation.OpenFolder(folder)
                        }
                    }
                )

                sender = AWTCharSender

                LaunchSession(
                    launcher = launcher,
                    handler = JVMHandler(
                        jvmLauncher = launcher,
                        errorViewModel = errorViewModel,
                        eventViewModel = eventViewModel,
                    ) { code ->
                        exitListener(code, false)
                    },
                    inputSender = AWTCharSender
                )
            }
            else -> error("Unknown VM launch mode")
        }
    }

    /** 在主线程原子发布已完全初始化的 [LaunchSession] */
    fun publishSession(session: LaunchSession): VMOperation.Layout {
        currentLayout?.let { return it }
        return VMOperation.Layout(session).also { layout ->
            _operation.value = layout
        }
    }

    /**
     * 当前输入法开启状态
     */
    var textInputMode by mutableStateOf(TextInputMode.DISABLE)

    fun disableInputMode() {
        if (textInputMode == TextInputMode.ENABLE) textInputMode = TextInputMode.DISABLE
    }


    /**
     * 直接发送文本到游戏
     */
    private fun String.sendText() {
        forEach { char ->
            sender.sendChar(char)
        }
    }

    fun sendInputText(text: String) {
        text.sendText()
    }

    fun sendBackspace() {
        sender.sendBackspace()
    }

    fun sendEnder() {
        sender.sendEnter()
    }

    fun sendTab() {
        sender.sendTab()
    }

    /**
     * 仅处理特殊按键
     */
    fun handleSpecialKey(keyEvent: KeyEvent) {
        when (keyEvent.keyCode) {
            KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_ENTER -> {
                //忽略掉删除事件，避免状态不同步
            }

            KeyEvent.KEYCODE_DPAD_LEFT -> sender.sendLeft()
            KeyEvent.KEYCODE_DPAD_RIGHT -> sender.sendRight()
            KeyEvent.KEYCODE_DPAD_UP -> sender.sendUp()
            KeyEvent.KEYCODE_DPAD_DOWN -> sender.sendDown()

            KeyEvent.KEYCODE_TAB -> sender.sendTab()

            else -> sender.sendOther(keyEvent)
        }
    }

    /**
     * 返回这个按键事件是否允许被处理
     */
    fun keyCanHandle(keyEvent: KeyEvent): Boolean {
        val keyCode = keyEvent.keyCode
        //因为输入法选区时会发出Shift键的事件，但同步为游戏内的文本进行选区会比较复杂
        //比如选区时没法拿到当前输入框选择了哪些文本，极容易导致输入框与游戏内的文本出现状态差异
        //这类比较打破预期的情况应该尽量避免，所以应该忽略Shift
        val isShift = keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT
        //避免处理Ctrl，大部分输入法不支持处理这个，而在游戏内可能会影响到指针位置
        val isCtrl = keyCode == KeyEvent.KEYCODE_CTRL_LEFT || keyCode == KeyEvent.KEYCODE_CTRL_RIGHT
        return !isShift && !isCtrl
    }
}

class VMActivity : BaseAppCompatActivity(), SurfaceTextureListener, SurfaceHolder.Callback {
    override val useFullImmersive: Boolean
        get() = true

    private val errorViewModel: ErrorViewModel by viewModels()

    private val eventViewModel: EventViewModel by viewModels()
    /**
     * 手柄状态存储 ViewModel
     */
    private val gamepadViewModel: GamepadViewModel by viewModels()

    private val vmViewModel: VMViewModel by viewModels()

    private var applySizeToSurface: ((width: Int, height: Int) -> Unit)? = null
    private var gameSurfaceView: View? = null

    private var availableSurface: Surface? = null
    private var availableSurfaceSource: Any? = null
    private var surfaceGeneration = 0L
    private var surfaceLaunchJob: Job? = null
    private var sessionLaunchTimeMs = 0L

    // Loading 期间仅记录窗口状态，CallbackBridge 就绪后再统一同步
    private var nativeWindowFocused = 0
    private var nativeWindowHovered = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        //初始化物理鼠标连接检查器
        PhysicalMouseChecker.initChecker(this)

        val bundle = intent.extras ?: throw IllegalStateException("Unknown VM launch state!")
        val config = runCatching { bundle.getParcelableSafely(INTENT_GAME_CONFIG, LaunchConfig::class.java) }.getOrNull()
        val versionName = config?.version?.getVersionName() ?: "Minecraft"
        val profileName = config?.account?.username ?: "Steve"

        //启动前台服务，防止后台网络中断并提供终止操作
        val gameServiceIntent = Intent(this, GameService::class.java).apply {
            putExtra(GameService.EXTRA_VERSION_NAME, versionName)
            putExtra(GameService.EXTRA_PROFILE_NAME, profileName)
        }
        startForegroundService(gameServiceIntent)

        sessionLaunchTimeMs = System.currentTimeMillis()

        window?.apply {
            setBackgroundDrawable(NativeColor.BLACK.toDrawable())
            if (AllSettings.sustainedPerformance.getValue()) {
                setSustainedPerformanceMode(true)
            }
            addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) // 防止系统息屏
        }

        //错误信息展示
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                errorViewModel.errorEvents.collect { tm ->
                    errorViewModel.showErrorDialog(
                        context = this@VMActivity,
                        tm = tm
                    )
                }
            }
        }

        lifecycleScope.launch {
            //开始接收事件
            eventViewModel.events.collect { event ->
                when (event) {
                    is EventViewModel.Event.Game.RefreshSize -> {
                        vmViewModel.onConfigurationChanged()
                    }
                    is EventViewModel.Event.Game.SwitchIme -> {
                        vmViewModel.textInputMode = event.mode ?: vmViewModel.textInputMode.switch()
                    }
                    is EventViewModel.Event.Game.KeyHandle -> {
                        vmViewModel.keyHandle = event.handle
                    }
                    else -> { /* Ignore */ }
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (vmViewModel.textInputMode == TextInputMode.ENABLE) {
                    //那应该是想退出输入框了
                    vmViewModel.disableInputMode()
                    return
                }
                // 真实游戏布局尚未挂载，不能发送或缓存无人接收的返回事件
                if (vmViewModel.currentLayout == null) return
                if (!vmViewModel.keyHandle) return

                eventViewModel.sendEvent(EventViewModel.Event.Game.OnBack)
            }
        })

        //关闭菜单之后，每次启动游戏都提醒，防止部分人误触了不知道怎么解决 >:(
        if (!AllSettings.showMenuBall.getValue()) {
            Toast.makeText(
                this@VMActivity,
                getString(R.string.game_menu_option_show_menu_hided),
                Toast.LENGTH_LONG
            ).show()
        }

        setContent {
            ZalithLauncherTheme {
                val operation by vmViewModel.operation.collectAsStateWithLifecycle()
                Screen(operation = operation) { layout ->
                    layout.session.handler.ComposableLayout(vmViewModel.textInputMode)

                    if (vmViewModel.textInputMode == TextInputMode.ENABLE) {
                        InGameChatBar(
                            onSendText = { text ->
                                vmViewModel.sendInputText(text)
                            },
                            onSendEnter = {
                                vmViewModel.sendEnder()
                            },
                            onSendTab = {
                                vmViewModel.sendTab()
                            },
                            onClose = {
                                vmViewModel.textInputMode = TextInputMode.DISABLE
                            }
                        )
                    }

                    //鼠标变更为抓获模式时，应该关闭输入框
                    val cursorMode by ZLBridgeStates.cursorMode.collectAsStateWithLifecycle()
                    LaunchedEffect(cursorMode) {
                        if (cursorMode == CURSOR_DISABLED) vmViewModel.disableInputMode()
                    }

                    val folderOperation by vmViewModel.openFolderOperation.collectAsStateWithLifecycle()
                    OpenFolderLayer(
                        modifier = Modifier.fillMaxSize(),
                        operation = folderOperation,
                        requestClose = {
                            vmViewModel.clearFolder()
                        },
                        lifecycleScope = lifecycleScope
                    )
                }
            }
        }

        startInitialization(bundle)
    }

    private fun startInitialization(bundle: Bundle) {
        vmViewModel.currentLayout?.let { layout ->
            // Activity 重建时仅恢复回调与 UI，避免重复初始化
            configureSessionCallbacks(layout.session)
            onSessionReady(layout)
            return
        }

        lifecycleScope.launch {
            val (session, logFile) = withContext(Dispatchers.IO) {
                vmInitializationMutex.withLock {
                    val session = vmViewModel.createSession(
                        activity = this@VMActivity,
                        bundle = bundle,
                        errorViewModel = errorViewModel,
                        eventViewModel = eventViewModel,
                        gamepadViewModel = gamepadViewModel,
                        exitListener = ::onLauncherExit
                    )

                    val logFile = session.launcher.getLogFile()
                    logFile.parentFile?.mkdirs()
                    if (!logFile.exists() && !logFile.createNewFile()) {
                        throw IOException("Failed to create a new log file")
                    }

                    // 首次触碰 CallbackBridge 会加载 native 库并创建手柄缓冲区，须在后台完成
                    configureSessionCallbacks(session)
                    session to logFile
                }
            }

            ensureActive()

            // LoggerBridge 的初始化必须保持在主线程
            withContext(Dispatchers.Main) {
                LoggerBridge.start(logFile.absolutePath)
            }

            val layout = vmViewModel.publishSession(session)
            onSessionReady(layout)
        }
    }

    private fun configureSessionCallbacks(session: LaunchSession) {
        CallbackBridge.setGraphicOutputListener {
            session.handler.onGraphicOutput()
        }
        CallbackBridge.setDirectGamepadEnableHandler {
            lifecycleScope.launch(Dispatchers.Main) {
                LoggerBridge.append("BladeLauncher: Direct gamepad handler enabled")
            }
        }
    }

    private fun onSessionReady(layout: VMOperation.Layout) {
        applyNativeWindowState()
        // 首次 onResume 可能发生在 Loading 期间，此时补齐 Handler 的恢复回调
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            layout.session.handler.onResume()
        }
        tryStartGame()
    }

    private fun applyNativeWindowState() {
        if (vmViewModel.currentLayout == null) return
        CallbackBridge.nativeSetWindowAttrib(LwjglGlfwKeycode.GLFW_FOCUSED, nativeWindowFocused)
        CallbackBridge.nativeSetWindowAttrib(LwjglGlfwKeycode.GLFW_HOVERED, nativeWindowHovered)
    }

    private fun onLauncherExit(exitCode: Int, isSignal: Boolean) {
        stopAllService()
        if (exitCode != 0) {
            val elapsedMs = System.currentTimeMillis() - sessionLaunchTimeMs
            val exitedQuickly = elapsedMs in 0..30_000L
            val session = vmViewModel.currentLayout?.session
                ?: error("LaunchSession not initialized")
            showExitMessage(
                context = this@VMActivity,
                code = exitCode,
                isSignal = isSignal,
                logPath = session.launcher.getLogFile().absolutePath,
                showGraphicsRecoveryHint = exitedQuickly
            )
        } else {
            //重启启动器
            ProcessPhoenix.triggerRebirth(this@VMActivity)
        }
    }

    override fun onResume() {
        super.onResume()
        nativeWindowFocused = 1
        nativeWindowHovered = 1
        vmViewModel.currentLayout?.session?.handler?.onResume()
        applyNativeWindowState()
        tryStartGame()
    }

    override fun onPause() {
        super.onPause()
        cancelPendingSurfaceLaunch()
        nativeWindowFocused = 0
        nativeWindowHovered = 0
        vmViewModel.currentLayout?.session?.handler?.onPause()
        applyNativeWindowState()
    }

    override fun onStart() {
        super.onStart()
        nativeWindowHovered = 1
        applyNativeWindowState()
    }

    override fun onStop() {
        super.onStop()
        nativeWindowHovered = 0
        applyNativeWindowState()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (vmViewModel.currentLayout != null) {
            CallbackBridge.nativeSetWindowAttrib(LwjglGlfwKeycode.GLFW_FOCUSED, if (hasFocus) 0 else 0)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        vmViewModel.onConfigurationChanged()
    }

    override fun setRequestedOrientation(requestedOrientation: Int) {
        if (requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT ||
            requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT ||
            requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT ||
            requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT) {
            super.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
            return
        }
        super.setRequestedOrientation(requestedOrientation)
    }

    override fun onPostResume() {
        super.onPostResume()
        lifecycleScope.launch {
            if (vmViewModel.isRunning) {
                delay(50L.milliseconds)
                val layout = vmViewModel.currentLayout ?: return@launch
                withContext(Dispatchers.Main) {
                    refreshWindowSize(
                        screenSize = vmViewModel.screenSize.value,
                        handler = layout.session.handler
                    )
                }
            }
        }
    }

    private fun cancelPendingSurfaceLaunch() {
        if (vmViewModel.isRunning) return
        surfaceLaunchJob?.cancel()
        surfaceLaunchJob = null
    }

    /**
     * 汇合 Session、Surface、首次有效尺寸和前台状态，确保首次启动只执行一次
     */
    private fun tryStartGame() {
        if (vmViewModel.isRunning || surfaceLaunchJob?.isActive == true) return
        val layout = vmViewModel.currentLayout ?: return
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        val surface = availableSurface ?: return
        val source = availableSurfaceSource ?: return
        val generation = surfaceGeneration

        surfaceLaunchJob = lifecycleScope.launch {
            val screenSize = vmViewModel.awaitValidScreenSize()
            if (!canStartGame(layout, source, generation)) return@launch

            val currentSize = refreshWindowSize(
                screenSize = screenSize,
                handler = layout.session.handler
            )
            if (!canStartGame(layout, source, generation)) return@launch

            vmViewModel.isRunning = true
            lifecycleScope.launch(Dispatchers.Default) {
                layout.session.handler.execute(
                    surface = surface,
                    screenSize = currentSize,
                    scope = lifecycleScope
                )
            }
        }
    }

    private fun canStartGame(
        layout: VMOperation.Layout,
        source: Any,
        generation: Long
    ): Boolean {
        return !vmViewModel.isRunning &&
                vmViewModel.currentLayout === layout &&
                availableSurfaceSource === source &&
                surfaceGeneration == generation &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    }

    private fun refreshWindowSize(
        screenSize: IntSize,
        handler: AbstractHandler
    ): IntSize {
        fun getDisplayPixels(pixels: Int): Int {
            return when (handler.type) {
                HandlerType.GAME -> getDisplayFriendlyRes(pixels, AllSettings.resolutionRatio.getValue().toFloat() / 100f)
                HandlerType.JVM -> getDisplayFriendlyRes(pixels, 0.8f)
            }
        }

        val windowWidth = getDisplayPixels(screenSize.width)
        val windowHeight = getDisplayPixels(screenSize.height)
        applySizeToSurface?.invoke(windowWidth, windowHeight)
        ZLBridgeStates.onWindowChange()
        CallbackBridge.sendUpdateWindowSize(windowWidth, windowHeight)
        if (SdlBridge.sdlEnabled) {
            SDLActivity.getSDLSurface()?.let { surface ->
                surface.surfaceChanged()
                surface.nativeResize(windowWidth, windowHeight)
            }
        }

        return IntSize(windowWidth, windowHeight)
    }

    override fun onDestroy() {
        cancelPendingSurfaceLaunch()
        availableSurface = null
        availableSurfaceSource = null
        surfaceGeneration++
        stopAllService()
        vmViewModel.currentLayout?.session?.handler?.onDestroy()
        SdlBridge.reset()
        super.onDestroy()
    }

    private fun stopAllService() {
        stopService(Intent(this, GameService::class.java))
        if (TerracottaVPNService.isRunning()) {
            val vpnIntent = Intent(this, TerracottaVPNService::class.java).apply {
                action = TerracottaVPNService.ACTION_STOP
            }
            startForegroundService(vpnIntent)
        }
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val layout = vmViewModel.currentLayout ?: return super.dispatchKeyEvent(event)
        if (!vmViewModel.keyHandle) return super.dispatchKeyEvent(event)

        val isPressed = event.action == KeyEvent.ACTION_DOWN

        val code = AllSettings.physicalKeyImeCode.state
        if (isPressed && code != null && event.keyCode == code) {
            //用户按下了绑定呼出输入法的按键
            //开启或关闭输入法
            vmViewModel.textInputMode = vmViewModel.textInputMode.switch()
            return true
        }
        if (vmViewModel.textInputMode == TextInputMode.ENABLE) {
            if (isPressed && !vmViewModel.keyCanHandle(event)) {
                return super.dispatchKeyEvent(event)
            }

            if (isPressed) {
                vmViewModel.handleSpecialKey(event)
            }

            if (event.keyCode == KeyEvent.KEYCODE_TAB) {
                //对于Tab键，为了避免选中其他的组件，这里应该直接拦截
                return true
            }
            //在输入文本的时候，应该避免继续处理按键事件
            //否则输入法的一些功能键会失效
            return super.dispatchKeyEvent(event)
        }
        event.device?.let {
            val source = event.source
            if (source and InputDevice.SOURCE_MOUSE_RELATIVE == InputDevice.SOURCE_MOUSE_RELATIVE ||
                source and InputDevice.SOURCE_MOUSE == InputDevice.SOURCE_MOUSE) {

                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    //一些系统会将鼠标右键当成KEYCODE_BACK来处理，需要在这里进行拦截
                    //然后发送真实的鼠标右键
                    layout.session.handler.sendMouseRight(isPressed)
                    return false
                }
            }
        }
        if (layout.session.handler.shouldIgnoreKeyEvent(event)) {
            return super.dispatchKeyEvent(event)
        }
        return true
    }

    @Keep
    fun messageboxShowMessageBox(
        flags: Int,
        title: String?,
        message: String?,
        buttonFlags: IntArray,
        buttonIds: IntArray,
        buttonTexts: Array<String?>,
        colors: IntArray?
    ): Int = SDLActivity.messageboxShowMessageBox(
        this, flags, title, message, buttonFlags, buttonIds, buttonTexts, colors
    )

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        surfaceGeneration++
        val nativeSurface = Surface(surface)
        availableSurface = nativeSurface
        availableSurfaceSource = surface

        SdlBridge.prepareSurface(this, nativeSurface, gameSurfaceView?.parent as? ViewGroup, surface)
        val layout = vmViewModel.currentLayout
        if (vmViewModel.isRunning) {
            ZLBridge.setupBridgeWindow(nativeSurface)
            layout?.session?.handler?.mIsSurfaceDestroyed = false
            return
        }

        layout?.session?.handler?.mIsSurfaceDestroyed = false
        tryStartGame()
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        val handler = vmViewModel.currentLayout?.session?.handler ?: return
        if (handler.mIsSurfaceDestroyed || !vmViewModel.isRunning) return
        refreshWindowSize(screenSize = IntSize(width, height), handler = handler)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        surfaceGeneration++
        if (availableSurfaceSource === surface) {
            availableSurface = null
            availableSurfaceSource = null
        }
        cancelPendingSurfaceLaunch()

        val nativeSurface = SDLSurface.getNativeSurface()
        if (SdlBridge.beginSurfaceDestroy(surface, nativeSurface)) {
            if (SdlBridge.sdlEnabled) {
                SDLActivity.getSDLSurface()?.surfaceDestroyed()
            }
            SdlBridge.unregisterSurface(nativeSurface)
        }
        vmViewModel.currentLayout?.session?.handler?.mIsSurfaceDestroyed = true
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        val handler = vmViewModel.currentLayout?.session?.handler ?: return
        if (handler.mIsSurfaceDestroyed || !vmViewModel.isRunning) return
        refreshWindowSize(screenSize = IntSize(width, height), handler = handler)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceGeneration++
        val surface = holder.surface
        availableSurface = surface
        availableSurfaceSource = holder

        SdlBridge.prepareSurface(this, surface, gameSurfaceView?.parent as? ViewGroup, holder)
        val layout = vmViewModel.currentLayout
        if (vmViewModel.isRunning) {
            ZLBridge.setupBridgeWindow(surface)
            layout?.session?.handler?.mIsSurfaceDestroyed = false
            return
        }

        layout?.session?.handler?.mIsSurfaceDestroyed = false
        tryStartGame()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceGeneration++
        if (availableSurfaceSource === holder) {
            availableSurface = null
            availableSurfaceSource = null
        }
        cancelPendingSurfaceLaunch()

        val nativeSurface = holder.surface
        if (SdlBridge.beginSurfaceDestroy(holder, nativeSurface)) {
            if (SdlBridge.sdlEnabled) {
                SDLActivity.getSDLSurface()?.surfaceDestroyed(holder)
            }
            SdlBridge.unregisterSurface(nativeSurface)
        }
        vmViewModel.currentLayout?.session?.handler?.mIsSurfaceDestroyed = true
    }

    @Composable
    private fun Screen(
        operation: VMOperation,
        content: @Composable (VMOperation.Layout) -> Unit
    ) {
        val imeInsets = WindowInsets.ime
        val layout = operation as? VMOperation.Layout
        val inputArea = layout?.session?.handler?.inputArea?.collectAsStateWithLifecycle()?.value

        BoxWithConstraints(
            modifier = Modifier
                .applyFullscreen(AllSettings.gameFullScreen.state)
                .background(Color.Black)
        ) {
            val screenSize = rememberBoxSize()

            val changed by vmViewModel.onConfigurationChanged.collectAsStateWithLifecycle()
            LaunchedEffect(screenSize, changed) {
                vmViewModel.updateScreenSize(screenSize)
                if (changed) {
                    layout?.session?.handler?.let { handler ->
                        refreshWindowSize(screenSize = screenSize, handler = handler)
                    }
                    vmViewModel.onConfigurationChanged(false)
                }
            }

            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .absoluteOffset {
                        val area = inputArea ?: return@absoluteOffset IntOffset.Zero
                        val imeHeight = imeInsets.getBottom(this@absoluteOffset)
                        val bottomDistance = screenSize.height - area.bottom
                        val bottomPadding = (imeHeight - bottomDistance).coerceAtLeast(0)
                        IntOffset(0, -bottomPadding)
                    },
                factory = { context ->
                    val view = if (AllSettings.useSurfaceView.getValue()) {
                        //使用 SurfaceView 渲染
                        SurfaceView(context).apply {
                            holder.addCallback(this@VMActivity)
                        }.also { view ->
                            gameSurfaceView = view
                            applySizeToSurface = { width, height ->
                                view.holder.setFixedSize(width, height)
                            }
                        }
                    } else {
                        TextureView(context).apply {
                            isOpaque = true
                            alpha = 1.0f
                            isFocusable = true
                            isFocusableInTouchMode = true

                            surfaceTextureListener = this@VMActivity
                        }.also { texture ->
                            gameSurfaceView = texture
                            applySizeToSurface = { width, height ->
                                texture.surfaceTexture?.setDefaultBufferSize(width, height)
                            }
                        }
                    }
                    SdlBridge.registerGameSurfaceView(view)
                    view.setOnApplyWindowInsetsListener { v, insets ->
                        if (SdlBridge.sdlEnabled && android.os.Build.VERSION.SDK_INT >= 30) {
                            SDLActivity.notifyImeVisibilityChanged(
                                insets.isVisible(android.view.WindowInsets.Type.ime())
                            )
                        }
                        v.onApplyWindowInsets(insets)
                    }
                    view
                }
            )

            when (operation) {
                VMOperation.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                is VMOperation.Layout -> {
                    content(operation)
                }
            }
        }
    }
}

/**
 * 让VMActivity进入运行游戏模式
 * @param version 指定版本
 */
fun runGame(
    context: Context,
    version: Version,
    account: Account,
) {
    val intent = Intent(context, VMActivity::class.java).apply {
        putExtra(INTENT_RUN_GAME, true)
        putExtra(INTENT_GAME_CONFIG, LaunchConfig(version, account))
    }
    context.startActivity(intent)
}

/**
 * 让VMActivity进入运行Jar模式
 * @param jarFile 指定 jar 文件
 * @param jreName 指定使用的 Java 环境，null 则为自动选择
 * @param customArgs 指定 jvm 参数
 */
fun runJar(
    context: Context,
    jarFile: File,
    jreName: String? = null,
    customArgs: String? = null
) {
    RuntimesManager.getExactJreName(8) ?: run {
        Toast.makeText(context, R.string.multirt_no_java_8, Toast.LENGTH_SHORT).show()
        return
    }

    val jvmArgsPrefix = customArgs?.let { "$it " } ?: ""
    val jvmArgs = "$jvmArgsPrefix-jar ${jarFile.absolutePath}"

    val jvmLaunchInfo = JvmLaunchInfo(
        jvmArgs = jvmArgs,
        jreName = jreName
    )

    val intent = Intent(context, VMActivity::class.java).apply {
        putExtra(INTENT_RUN_JAR, true)
        putExtra(INTENT_JAR_INFO, jvmLaunchInfo)
    }
    context.startActivity(intent)
}