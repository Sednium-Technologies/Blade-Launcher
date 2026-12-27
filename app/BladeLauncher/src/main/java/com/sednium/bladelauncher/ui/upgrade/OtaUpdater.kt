/*
 * Blade Launcher
 * Copyright (C) 2026 Sednium Technologies and contributors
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

package com.sednium.bladelauncher.ui.upgrade

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.Keep
import androidx.core.content.FileProvider
import com.sednium.bladelauncher.BuildConfig
import com.sednium.bladelauncher.path.DOWNLOAD_OKHTTP_CLIENT
import com.sednium.bladelauncher.upgrade.RemoteData
import com.sednium.bladelauncher.utils.device.Architecture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

@Keep
sealed interface OtaDownloadState {
    data object Idle : OtaDownloadState
    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Long
    ) : OtaDownloadState {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes).coerceIn(0f, 1f) else -1f
    }
    data class ReadyToInstall(val apkFile: File) : OtaDownloadState
    data class Error(val message: String) : OtaDownloadState
}

object OtaUpdater {
    private const val PREFS_NAME = "ota_updater"
    private const val KEY_TARGET_VERSION_CODE = "last_ota_target_version_code"

    fun getOtaApkFile(context: Context): File {
        val otaDir = File(context.cacheDir, "ota")
        if (!otaDir.exists()) otaDir.mkdirs()
        return File(otaDir, "BladeLauncher-update.apk")
    }

    fun recordTargetVersionCode(context: Context, versionCode: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_TARGET_VERSION_CODE, versionCode)
            .apply()
    }

    /**
     * Deletes the cached OTA APK only after the update has been installed
     * (`BuildConfig.VERSION_CODE >= last_ota_target_version_code`) or when no
     * pending target version is recorded, so an un-installed download isn't wiped
     * if the user backgrounds the app before tapping Install.
     */
    fun cleanupDownloadedApk(context: Context) {
        val apkFile = File(File(context.cacheDir, "ota"), "BladeLauncher-update.apk")
        if (!apkFile.exists()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val targetCode = prefs.getInt(KEY_TARGET_VERSION_CODE, 0)
        if (targetCode == 0 || BuildConfig.VERSION_CODE >= targetCode) {
            runCatching { apkFile.delete() }
            if (targetCode != 0) {
                prefs.edit().remove(KEY_TARGET_VERSION_CODE).apply()
            }
        }
    }

    fun getArchLabel(arch: RemoteData.RemoteFile.Arch): String = when (arch) {
        RemoteData.RemoteFile.Arch.ARM64 -> "arm64-v8a"
        RemoteData.RemoteFile.Arch.ARM -> "armeabi-v7a"
        RemoteData.RemoteFile.Arch.X86_64 -> "x86_64"
        RemoteData.RemoteFile.Arch.X86 -> "x86"
        RemoteData.RemoteFile.Arch.ALL -> "Universal"
    }

    fun isArchRecommended(arch: RemoteData.RemoteFile.Arch): Boolean {
        val rec = runCatching { Architecture.getRecommendedArch() }.getOrElse {
            Architecture.getDeviceArchitecture()
        }
        return when (arch) {
            RemoteData.RemoteFile.Arch.ARM64 -> rec == Architecture.ARCH_ARM64
            RemoteData.RemoteFile.Arch.ARM -> rec == Architecture.ARCH_ARM
            RemoteData.RemoteFile.Arch.X86_64 -> rec == Architecture.ARCH_X86_64
            RemoteData.RemoteFile.Arch.X86 -> rec == Architecture.ARCH_X86
            RemoteData.RemoteFile.Arch.ALL -> false
        }
    }

    private fun abiStringToArch(abi: String): RemoteData.RemoteFile.Arch? {
        val normalized = abi.trim().lowercase()
        return when {
            normalized.startsWith("arm64") || normalized.contains("aarch64") -> RemoteData.RemoteFile.Arch.ARM64
            normalized.startsWith("armeabi") || normalized == "arm" -> RemoteData.RemoteFile.Arch.ARM
            normalized == "x86_64" -> RemoteData.RemoteFile.Arch.X86_64
            normalized == "x86" -> RemoteData.RemoteFile.Arch.X86
            else -> null
        }
    }

    fun resolveTargetApk(data: RemoteData): RemoteData.RemoteFile? {
        val apkFiles = data.files.filter { it.fileName.endsWith(".apk", ignoreCase = true) }
        if (apkFiles.isEmpty()) return null

        val recommendedArch = runCatching { Architecture.getRecommendedArch() }.getOrElse {
            Architecture.getDeviceArchitecture()
        }
        val primaryArch = when (recommendedArch) {
            Architecture.ARCH_ARM64 -> RemoteData.RemoteFile.Arch.ARM64
            Architecture.ARCH_ARM -> RemoteData.RemoteFile.Arch.ARM
            Architecture.ARCH_X86_64 -> RemoteData.RemoteFile.Arch.X86_64
            Architecture.ARCH_X86 -> RemoteData.RemoteFile.Arch.X86
            else -> null
        }
        if (primaryArch != null) {
            apkFiles.find { it.arch == primaryArch }?.let { return it }
        }

        // Walk full ordered Build.SUPPORTED_ABIS list (e.g. arm64-v8a -> armeabi-v7a fallback).
        val supportedAbis = runCatching { Build.SUPPORTED_ABIS }.getOrNull().orEmpty()
        for (abi in supportedAbis) {
            val mapped = abiStringToArch(abi) ?: continue
            apkFiles.find { it.arch == mapped }?.let { return it }
        }

        return apkFiles.find { it.arch == RemoteData.RemoteFile.Arch.ALL }
    }

    suspend fun downloadApk(
        context: Context,
        file: RemoteData.RemoteFile,
        onStateChange: (OtaDownloadState) -> Unit
    ) = withContext(Dispatchers.IO) {
        val targetFile = getOtaApkFile(context)
        if (targetFile.exists()) targetFile.delete()

        try {
            onStateChange(OtaDownloadState.Downloading(0L, file.size.takeIf { it > 0 } ?: -1L, 0L))

            val request = Request.Builder()
                .url(file.uri)
                .build()

            DOWNLOAD_OKHTTP_CLIENT.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Download failed with HTTP ${response.code}")
                }
                val body = response.body
                val totalLength = if (file.size > 0L) file.size else body.contentLength()

                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(16384)
                        var bytesRead = 0
                        var downloaded: Long = 0
                        var lastSpeedTime = System.currentTimeMillis()
                        var lastDownloaded = 0L
                        var currentSpeed = 0L

                        while (coroutineContext.isActive && input.read(buffer).also { bytesRead = it } != -1) {
                            output.write(buffer, 0, bytesRead)
                            downloaded += bytesRead

                            val now = System.currentTimeMillis()
                            val delta = now - lastSpeedTime
                            if (delta >= 500) {
                                currentSpeed = (downloaded - lastDownloaded) * 1000 / delta
                                lastSpeedTime = now
                                lastDownloaded = downloaded
                                onStateChange(
                                    OtaDownloadState.Downloading(
                                        bytesDownloaded = downloaded,
                                        totalBytes = totalLength,
                                        speedBytesPerSec = currentSpeed
                                    )
                                )
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (!coroutineContext.isActive) {
                targetFile.delete()
                onStateChange(OtaDownloadState.Idle)
                return@withContext
            }

            onStateChange(OtaDownloadState.ReadyToInstall(targetFile))
        } catch (c: CancellationException) {
            targetFile.delete()
            onStateChange(OtaDownloadState.Idle)
            throw c
        } catch (e: Throwable) {
            targetFile.delete()
            onStateChange(OtaDownloadState.Error(e.localizedMessage ?: e.toString()))
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openUnknownAppSourcesSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun installApk(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists()) return false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            openUnknownAppSourcesSettings(context)
            return false
        }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.provider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }
}
