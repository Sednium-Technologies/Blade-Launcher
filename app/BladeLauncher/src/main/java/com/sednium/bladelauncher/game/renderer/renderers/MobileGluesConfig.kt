/*
 * Blade Launcher
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.sednium.bladelauncher.game.renderer.renderers

import android.content.Context
import android.content.SharedPreferences
import com.sednium.bladelauncher.utils.logging.Logger
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Manages zero-friction MobileGlues (v2.0.1.1+) configuration.
 *
 * Writes `<filesDir>/MG/config.json` automatically before launch and passes
 * `MG_DIR_PATH=<filesDir>/MG` so no manual `/sdcard/MG` setup or storage permission is needed.
 */
object MobileGluesConfig {
    private const val TAG = "MobileGluesConfig"
    private const val PREFS_NAME = "mobileglues_config"

    const val KEY_ENABLE_ANGLE = "enableANGLE"
    const val KEY_MAX_GLSL_CACHE_SIZE = "maxGlslCacheSize"
    const val KEY_IGNORE_ERROR = "ignoreError"
    const val KEY_MULTIDRAW_ORDER = "multidrawOrder"
    const val KEY_ENABLE_COMPUTE_SHADER = "enableExtComputeShader"
    const val KEY_ENABLE_TIMER_QUERY = "enableExtTimerQuery"
    const val KEY_ENABLE_DSA = "enableExtDirectStateAccess"

    /** `ignoreError` values supported by MobileGlues v2.0.1.1. */
    const val IGNORE_ERROR_NONE = 0
    const val IGNORE_ERROR_PARTIAL = 1 // Ignore shader/program/framebuffer errors (safe default)
    const val IGNORE_ERROR_FULL = 2

    /** Presets for v2.0.1.1 `multidrawOrder` (replaces deprecated `multidrawMode`). */
    val MULTIDRAW_PRESETS = listOf(
        "auto" to "Auto (MobileGlues default)",
        "native" to "Native first",
        "indirect" to "Indirect first",
        "basevertex" to "BaseVertex first",
        "compute" to "Compute first"
    )

    data class Settings(
        val enableAngle: Boolean = false,
        val maxGlslCacheSize: Int = 32,
        val ignoreError: Int = IGNORE_ERROR_PARTIAL,
        val multidrawOrder: String = "auto",
        val enableExtComputeShader: Boolean = true,
        val enableExtTimerQuery: Boolean = true,
        val enableExtDirectStateAccess: Boolean = false
    )

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): Settings {
        val p = prefs(context)
        return Settings(
            enableAngle = p.getBoolean(KEY_ENABLE_ANGLE, false),
            maxGlslCacheSize = p.getInt(KEY_MAX_GLSL_CACHE_SIZE, 32).coerceIn(0, 512),
            ignoreError = p.getInt(KEY_IGNORE_ERROR, IGNORE_ERROR_PARTIAL).coerceIn(0, 2),
            multidrawOrder = p.getString(KEY_MULTIDRAW_ORDER, "auto") ?: "auto",
            enableExtComputeShader = p.getBoolean(KEY_ENABLE_COMPUTE_SHADER, true),
            enableExtTimerQuery = p.getBoolean(KEY_ENABLE_TIMER_QUERY, true),
            enableExtDirectStateAccess = p.getBoolean(KEY_ENABLE_DSA, false)
        )
    }

    fun save(context: Context, settings: Settings) {
        prefs(context).edit()
            .putBoolean(KEY_ENABLE_ANGLE, settings.enableAngle)
            .putInt(KEY_MAX_GLSL_CACHE_SIZE, settings.maxGlslCacheSize.coerceIn(0, 512))
            .putInt(KEY_IGNORE_ERROR, settings.ignoreError.coerceIn(0, 2))
            .putString(KEY_MULTIDRAW_ORDER, settings.multidrawOrder)
            .putBoolean(KEY_ENABLE_COMPUTE_SHADER, settings.enableExtComputeShader)
            .putBoolean(KEY_ENABLE_TIMER_QUERY, settings.enableExtTimerQuery)
            .putBoolean(KEY_ENABLE_DSA, settings.enableExtDirectStateAccess)
            .apply()
        writeConfig(context, settings)
    }

    fun getConfigDir(context: Context): File = File(context.filesDir, "MG")

    internal fun toConfigMap(settings: Settings): Map<String, Any> {
        return buildMap {
            put(KEY_ENABLE_ANGLE, if (settings.enableAngle) 1 else 0)
            put(KEY_MAX_GLSL_CACHE_SIZE, settings.maxGlslCacheSize.coerceIn(0, 512))
            put(KEY_IGNORE_ERROR, settings.ignoreError.coerceIn(0, 2))
            put(KEY_ENABLE_COMPUTE_SHADER, if (settings.enableExtComputeShader) 1 else 0)
            put(KEY_ENABLE_TIMER_QUERY, if (settings.enableExtTimerQuery) 1 else 0)
            put(KEY_ENABLE_DSA, if (settings.enableExtDirectStateAccess) 1 else 0)
            // v2.0.1.1 replaced multidrawMode with multidrawOrder (JSON array of backends).
            // Omit when "auto" so MobileGlues uses its built-in optimal order.
            if (settings.multidrawOrder != "auto") {
                put(KEY_MULTIDRAW_ORDER, listOf(settings.multidrawOrder))
            }
        }
    }

    fun toJson(settings: Settings): JSONObject {
        return JSONObject().apply {
            toConfigMap(settings).forEach { (key, value) ->
                if (value is List<*>) {
                    val order = JSONArray()
                    value.forEach { order.put(it) }
                    put(key, order)
                } else {
                    put(key, value)
                }
            }
        }
    }

    fun writeConfig(context: Context, settings: Settings = load(context)): File {
        val dir = getConfigDir(context)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        val configFile = File(dir, "config.json")
        runCatching {
            configFile.writeText(toJson(settings).toString(2))
            Logger.info(TAG, "Wrote MobileGlues config to ${configFile.absolutePath}")
        }.onFailure { err ->
            Logger.warning(TAG, "Failed to write MobileGlues config: ${err.message}")
        }
        return dir
    }
}
