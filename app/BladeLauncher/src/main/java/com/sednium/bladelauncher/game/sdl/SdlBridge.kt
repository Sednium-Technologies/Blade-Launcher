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

package com.sednium.bladelauncher.game.sdl

import android.app.Activity
import android.content.Context
import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import androidx.annotation.Keep
import androidx.annotation.MainThread
import com.sednium.bladelauncher.setting.AllSettings
import com.sednium.bladelauncher.ui.control.gamepad.isGamepadDevice
import com.sednium.bladelauncher.utils.logging.Logger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.libsdl.app.HIDDeviceManager
import org.libsdl.app.SDL
import org.libsdl.app.SDLActivity
import org.libsdl.app.SDLControllerManager
import org.libsdl.app.SDLSurface
import org.lwjgl.glfw.CallbackBridge
import java.lang.ref.WeakReference

/**
 * Owns the SDL integration state shared by the launcher and game JVM.
 */
@Keep
object SdlBridge {
    private const val TAG = "SdlBridge"

    private val _enabled = MutableStateFlow(false)
    val enabled = _enabled.asStateFlow()
    private var activityRef: WeakReference<Activity>? = null
    private var layoutRef: WeakReference<ViewGroup>? = null
    private var currentSurface: Surface? = null

    /** 实际渲染游戏画面的view */
    private var gameViewRef: WeakReference<View>? = null

    /** 当前注册 Surface 的来源 */
    private var currentSource: Any? = null

    /** 每次注册新 Surface 递增，供生命周期观测 */
    private var surfaceGeneration = 0L
    private var jniReady = false
    private var sdlInitialized = false

    /** HID 管理器进程级只创建一次，其广播接收器在退出游戏后仍需存活以持续感知插拔 */
    @Volatile
    private var hidAcquired = false

    @Volatile
    private var inputListenerRegistered = false

    @JvmStatic
    @Synchronized
    fun setupJNI(): Boolean {
        if (jniReady) {
            return true
        }
        SDL.setupJNI()
        jniReady = true

        acquireHIDDeviceManager()

        // JNI 就绪后立即同步一次设备列表：
        // SDL 的 Android 后端初始化扫描受 3 秒节流且跨 SDL_Quit 不重置，
        // 可能错过已连接的手柄或残留上一局的失效设备；
        // 此处的差异会直接转为热插拔事件，保证 Controlify 初始发现可用
        if (SDLControllerManager.pollInputDevicesSafely("jni-setup")) {
            Logger.info(TAG, "Input devices synced after SDL JNI setup")
        }
        return true
    }

    /**
     * 创建 SDL 的 HID 设备管理器（USB/蓝牙插拔广播、hidapi 通道）。
     * 标准流程由 SDLActivity.onCreate 创建，本项目不走该流程，须在 JNI 就绪后手动创建；
     * Controlify 会强制启用 HIDAPI，缺少它时 hid_init 将静默失效
     */
    private fun acquireHIDDeviceManager() {
        if (hidAcquired) return
        val context = SDL.getContext() ?: return
        hidAcquired = true // 只尝试一次，失败也不重试，避免反复注册广播
        try {
            HIDDeviceManager.acquire(context)
            Logger.info(TAG, "HIDDeviceManager acquired, USB/BT hotplug monitoring enabled")
        } catch (t: Throwable) {
            // 创建失败不影响 SDL 其余功能，仅失去 hidapi 与 USB/蓝牙插拔通知
            Logger.warning(TAG, "HIDDeviceManager acquire failed", t)
        }
    }

    /** 注册系统输入设备监听，手柄插拔时主动同步 SDL 设备列表 */
    private fun registerInputDeviceListener(context: Context) {
        if (inputListenerRegistered) return
        val inputManager = context.getSystemService(InputManager::class.java) ?: return
        inputListenerRegistered = true

        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) {
                syncInputDevices("added", deviceId)
            }

            override fun onInputDeviceRemoved(deviceId: Int) {
                syncInputDevices("removed", deviceId)
            }

            override fun onInputDeviceChanged(deviceId: Int) {
                syncInputDevices("changed", deviceId)
            }
        }
        inputManager.registerInputDeviceListener(listener, null)
    }

    /** 设备变化同步：移除事件查不到设备信息，须无条件同步；新增设备先过滤掉非手柄类 */
    private fun syncInputDevices(action: String, deviceId: Int) {
        // SDL 原生未加载时无法同步，仅靠游戏启动时 setupJNI 的枚举兜底
        if (!sdlEnabled) return
        val device = InputDevice.getDevice(deviceId)
        if (device != null && !device.isGamepadDevice()) return

        Logger.info(TAG, "Input device $action: ${device?.descriptor ?: deviceId}")
        SDLControllerManager.pollInputDevicesSafely(action)
    }

    @JvmStatic
    @Synchronized
    fun markSdlInitialized(): Boolean {
        if (sdlInitialized) return false
        sdlInitialized = true
        return true
    }

    @JvmStatic
    @Synchronized
    fun clearSdlInitialized() {
        sdlInitialized = false
    }

    @JvmStatic
    @Volatile
    var sdlEnabled: Boolean = false
        set(value) {
            field = value
            _enabled.value = value
        }

    /**
     * SDL 请求唤起输入法时，启动器侧是否响应
     */
    @JvmStatic
    fun getSdlImeAutoShowEnabled(): Boolean = AllSettings.sdlAutoShowIme.state

    @JvmStatic
    @MainThread
    fun prepareSurface(activity: Activity, surface: Surface, layout: ViewGroup?, source: Any? = null) {
        activityRef = WeakReference(activity)
        layoutRef = WeakReference(layout)
        currentSurface = surface
        currentSource = source
        surfaceGeneration++

        registerInputDeviceListener(activity)

        if (SDLActivity.getSDLSurface() == null) {
            SDL.initialize()
            SDL.setContext(activity)
            SDLActivity.externalInitialize(SDLSurface(activity), layout, surface)
        } else {
            SDLSurface.setNativeSurface(surface)
        }
    }

    @JvmStatic
    @MainThread
    fun registerSurface(activity: Activity, surface: Surface, layout: ViewGroup?) {
        activityRef = WeakReference(activity)
        layoutRef = WeakReference(layout)
        currentSurface = surface
    }

    /**
     * 注册实际渲染游戏画面的view
     */
    @JvmStatic
    @MainThread
    fun registerGameSurfaceView(view: View?) {
        gameViewRef = view?.let { v ->
            WeakReference(v)
        }
    }

    /**
     * 将焦点交还给游戏画面的view
     */
    @JvmStatic
    fun requestGameSurfaceFocus() {
        gameViewRef?.get()?.let { view ->
            view.post {
                if (view.isAttachedToWindow) {
                    view.requestFocus()
                }
            }
        }
    }

    /** 游戏画面的view当前是否持有窗口焦点 */
    @JvmStatic
    fun isGameSurfaceFocused(): Boolean {
        return gameViewRef?.get()?.isFocused == true
    }

    @JvmStatic
    @MainThread
    fun beginSurfaceDestroy(source: Any?, surface: Surface?): Boolean {
        return source != null && currentSource === source && surface != null && currentSurface === surface
    }

    @JvmStatic
    @MainThread
    fun unregisterSurface(surface: Surface?) {
        if (surface != null && currentSurface === surface) {
            currentSurface = null
            currentSource = null
        }
    }

    @JvmStatic
    @MainThread
    @Synchronized
    fun reset() {
        currentSurface = null
        currentSource = null
        surfaceGeneration = 0L
        activityRef = null
        layoutRef = null
        gameViewRef = null
        jniReady = false
        sdlInitialized = false
        sdlEnabled = false
        CallbackBridge.clearSdlBridgeState()
        SDLSurface.clearNativeSurface()
        SDL.initialize()
    }

    @JvmStatic
    external fun initializeControllerSubsystems()
}