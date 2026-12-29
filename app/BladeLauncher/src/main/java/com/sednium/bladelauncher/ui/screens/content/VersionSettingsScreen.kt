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

package com.sednium.bladelauncher.ui.screens.content

import android.content.Context
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.gson.JsonSyntaxException
import com.sednium.bladelauncher.R
import com.sednium.bladelauncher.game.download.assets.platform.PlatformClasses
import com.sednium.bladelauncher.game.download.game.GameDownloadInfo
import com.sednium.bladelauncher.game.download.game.GameInstaller
import com.sednium.bladelauncher.game.download.game.optifine.CantFetchingOptiFineUrlException
import com.sednium.bladelauncher.game.download.jvm_server.JvmCrashException
import com.sednium.bladelauncher.game.version.download.DownloadFailedException
import com.sednium.bladelauncher.game.version.installed.Version
import com.sednium.bladelauncher.game.version.installed.VersionsManager
import com.sednium.bladelauncher.notification.NotificationManager
import com.sednium.bladelauncher.ui.base.BaseScreen
import com.sednium.bladelauncher.ui.components.AppBottomNavigationBar
import com.sednium.bladelauncher.ui.components.MarqueeText
import com.sednium.bladelauncher.ui.components.NotificationCheck
import com.sednium.bladelauncher.ui.components.fadeEdge
import com.sednium.bladelauncher.ui.components.verticalScrollWithBar
import com.sednium.bladelauncher.ui.screens.NestedNavKey
import com.sednium.bladelauncher.ui.screens.NormalNavKey
import com.sednium.bladelauncher.ui.screens.TitledNavKey
import com.sednium.bladelauncher.ui.screens.content.elements.CategoryIcon
import com.sednium.bladelauncher.ui.screens.content.elements.CategoryItem
import com.sednium.bladelauncher.ui.screens.content.elements.TitleTaskFlowDialog
import com.sednium.bladelauncher.ui.screens.content.versions.AddonDiffs
import dev.chrisbanes.haze.HazePositionStrategy
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import com.sednium.bladelauncher.ui.screens.content.versions.ModsManagerScreen
import com.sednium.bladelauncher.ui.screens.content.versions.ResourcePackManageScreen
import com.sednium.bladelauncher.ui.screens.content.versions.SavesManagerScreen
import com.sednium.bladelauncher.ui.screens.content.versions.ScreenshotsManagerScreen
import com.sednium.bladelauncher.ui.screens.content.versions.ServerListScreen
import com.sednium.bladelauncher.ui.screens.content.versions.ShadersManagerScreen
import com.sednium.bladelauncher.ui.screens.content.versions.UpdateLoaderScreen
import com.sednium.bladelauncher.ui.screens.content.versions.VersionConfigScreen
import com.sednium.bladelauncher.ui.screens.content.versions.VersionOverViewScreen
import com.sednium.bladelauncher.ui.screens.navigateOnce
import com.sednium.bladelauncher.ui.screens.navigateTo
import com.sednium.bladelauncher.ui.screens.onBack
import com.sednium.bladelauncher.ui.screens.rememberTransitionSpec
import com.sednium.bladelauncher.ui.theme.showThemed
import com.sednium.bladelauncher.utils.animation.swapAnimateDpAsState
import com.sednium.bladelauncher.utils.logging.Logger
import com.sednium.bladelauncher.viewmodel.ErrorViewModel
import com.sednium.bladelauncher.viewmodel.EventViewModel
import com.sednium.bladelauncher.viewmodel.ScreenBackStackViewModel
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException
import java.util.concurrent.TimeoutException

private const val TAG = "VersionSettings"

/** 更新加载器状态操作 */
private sealed interface UpdateLoaderOperation {
    data object None: UpdateLoaderOperation
    /** 提醒加载器的变更情况 */
    data class Tip(val diffs: AddonDiffs, val info: GameDownloadInfo): UpdateLoaderOperation
    /** 警告通知权限，可以无视，并直接开始安装 */
    data class WarningForNotification(val diffs: AddonDiffs, val info: GameDownloadInfo): UpdateLoaderOperation
    /** 开始安装 */
    data object Install: UpdateLoaderOperation
    /** 安装过程中出现异常 */
    data class Error(val th: Throwable): UpdateLoaderOperation
}

private class UpdateLoaderViewModel: ViewModel() {
    var installOperation by mutableStateOf<UpdateLoaderOperation>(UpdateLoaderOperation.None)

    /**
     * 游戏安装器
     */
    var installer by mutableStateOf<GameInstaller?>(null)

    fun install(
        context: Context,
        info: GameDownloadInfo
    ) {
        installOperation = UpdateLoaderOperation.Install
        installer = GameInstaller(context, info, viewModelScope).also {
            it.updateLoader(
                onInstalled = {
                    installer = null
                    installOperation = UpdateLoaderOperation.None

                    viewModelScope.launch(Dispatchers.Main) {
                        VersionsManager.refresh("[UpdateLoader] GameInstaller.onInstalled")

                        MaterialAlertDialogBuilder(context)
                            .setTitle(R.string.download_install_success_title)
                            .setMessage(R.string.versions_update_loader_success_message)
                            .setPositiveButton(R.string.generic_confirm) { dialog, _ ->
                                dialog.dismiss()
                            }
                            .showThemed()
                    }
                },
                onError = { th ->
                    installer = null
                    installOperation = UpdateLoaderOperation.Error(th)
                }
            )
        }
    }

    fun cancel() {
        installer?.cancelInstall(
            clearTarget = false
        )
        installer = null
        installOperation = UpdateLoaderOperation.None
    }

    override fun onCleared() {
        cancel()
    }
}

@Composable
private fun rememberUpdateLoaderViewModel(
    key: NestedNavKey.VersionSettings
): UpdateLoaderViewModel {
    return viewModel(
        key = key.toString() + "_UpdateLoader"
    ) {
        UpdateLoaderViewModel()
    }
}

@Composable
fun VersionSettingsScreen(
    key: NestedNavKey.VersionSettings,
    backScreenViewModel: ScreenBackStackViewModel,
    backToMainScreen: () -> Unit,
    onExportModpack: () -> Unit,
    eventViewModel: EventViewModel,
    submitError: (ErrorViewModel.ThrowableMessage) -> Unit
) {
    val context = LocalContext.current
    val viewModel = rememberUpdateLoaderViewModel(key = key)

    val cBackToMainScreen by rememberUpdatedState(backToMainScreen)
    DisposableEffect(key) {
        val listener = object : suspend (List<Version>) -> Unit {
            override suspend fun invoke(versions: List<Version>) {
                cBackToMainScreen()
            }
        }
        VersionsManager.registerListener(listener)
        onDispose {
            VersionsManager.unregisterListener(listener)
        }
    }

    UpdateLoaderOperation(
        operation = viewModel.installOperation,
        changeOperation = { viewModel.installOperation = it },
        installer = viewModel.installer,
        onInstall = { info ->
            viewModel.install(context, info)
        },
        onCancel = {
            viewModel.cancel()
        }
    )

    BaseScreen(
        screenKey = key,
        currentKey = backScreenViewModel.mainScreen.currentKey,
        useClassEquality = true
    ) { isVisible ->
        val loaderInfo = remember(key) {
            key.version.getVersionInfo()?.loaderInfo
        }
        val canUpdateLoader = loaderInfo == null || loaderInfo.loader.autoDownloadable
        val isUpdateLoader = loaderInfo != null && loaderInfo.loader.autoDownloadable

        val items = remember(canUpdateLoader, isUpdateLoader) {
            val list = mutableListOf(
                CategoryItem(NormalNavKey.Versions.OverView, { CategoryIcon(R.drawable.ic_dashboard_outlined, R.string.versions_settings_overview) }, R.string.versions_settings_overview),
                CategoryItem(NormalNavKey.Versions.ModsManager, { CategoryIcon(R.drawable.ic_extension_outlined, R.string.mods_manage) }, R.string.mods_manage),
                CategoryItem(NormalNavKey.Versions.Config, { CategoryIcon(R.drawable.ic_build_outlined, R.string.versions_settings_config) }, R.string.versions_settings_config),
                CategoryItem(NormalNavKey.Versions.SavesManager, { CategoryIcon(R.drawable.ic_public, R.string.saves_manage) }, R.string.saves_manage),
            )
            if (canUpdateLoader) {
                val textRes = if (isUpdateLoader) R.string.versions_update_loader else R.string.versions_install_loader
                list.add(
                    CategoryItem(NormalNavKey.Versions.UpdateLoader, { CategoryIcon(R.drawable.ic_update, textRes) }, textRes)
                )
            }
            list.add(CategoryItem(NormalNavKey.Versions.ResourcePackManager, { CategoryIcon(R.drawable.ic_format_paint_outlined, R.string.resource_pack_manage) }, R.string.resource_pack_manage))
            list.add(CategoryItem(NormalNavKey.Versions.ShadersManager, { CategoryIcon(R.drawable.ic_lightbulb, R.string.shader_pack_manage) }, R.string.shader_pack_manage))
            list.add(CategoryItem(NormalNavKey.Versions.ScreenshotsManager, { CategoryIcon(R.drawable.ic_photo_library_outlined, R.string.screenshots_manage) }, R.string.screenshots_manage))
            list.add(CategoryItem(NormalNavKey.Versions.ServerList, { CategoryIcon(R.drawable.ic_dns_outlined, R.string.servers_list) }, R.string.servers_list))
            list
        }

        val tabContentHazeState = remember {
            HazeState().apply { positionStrategy = HazePositionStrategy.Auto }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            NavigationUI(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(tabContentHazeState),
                key = key,
                viewModel = viewModel,
                backScreenViewModel = backScreenViewModel,
                versionsScreenKey = key.currentKey,
                onCurrentKeyChange = { newKey ->
                    key.currentKey = newKey
                },
                backToMainScreen = backToMainScreen,
                onExport = onExportModpack,
                version = key.version,
                eventViewModel = eventViewModel,
                submitError = submitError
            )

            AppBottomNavigationBar(
                items = items,
                currentKey = key.currentKey,
                hazeState = tabContentHazeState,
                onNavigate = { itemKey ->
                    if (itemKey == NormalNavKey.Versions.UpdateLoader) {
                        if (isUpdateLoader) {
                            NormalNavKey.Versions.UpdateLoader.title = R.string.versions_update_loader
                        } else {
                            NormalNavKey.Versions.UpdateLoader.title = R.string.versions_install_loader
                        }
                    }
                    key.backStack.navigateOnce(itemKey)
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

@Composable
private fun NavigationUI(
    modifier: Modifier = Modifier,
    key: NestedNavKey.VersionSettings,
    viewModel: UpdateLoaderViewModel,
    backScreenViewModel: ScreenBackStackViewModel,
    versionsScreenKey: TitledNavKey?,
    onCurrentKeyChange: (TitledNavKey?) -> Unit,
    backToMainScreen: () -> Unit,
    onExport: () -> Unit,
    version: Version,
    eventViewModel: EventViewModel,
    submitError: (ErrorViewModel.ThrowableMessage) -> Unit
) {
    val context = LocalContext.current
    val mainScreenKey = backScreenViewModel.mainScreen.currentKey

    val backStack = key.backStack
    val stackTopKey = backStack.lastOrNull()
    LaunchedEffect(stackTopKey) {
        onCurrentKeyChange(stackTopKey)
    }

    if (backStack.isNotEmpty()) {
        NavDisplay(
            backStack = backStack,
            modifier = modifier,
            onBack = {
                onBack(backStack)
            },
            transitionSpec = rememberTransitionSpec(isPop = false),
            popTransitionSpec = rememberTransitionSpec(isPop = true),
            entryProvider = entryProvider {
                entry<NormalNavKey.Versions.OverView> {
                    VersionOverViewScreen(
                        mainScreenKey = mainScreenKey,
                        versionsScreenKey = versionsScreenKey,
                        backToMainScreen = backToMainScreen,
                        onExport = onExport,
                        onOpenFolder = { folder, rootDir ->
                            backScreenViewModel.mainScreen.backStack.navigateTo(
                                screenKey = NormalNavKey.FileManager(
                                    initialPath = folder.absolutePath,
                                    rootPath = rootDir.absolutePath
                                ),
                                useClassEquality = true
                            )
                        },
                        version = version,
                        eventViewModel = eventViewModel,
                        submitError = submitError
                    )
                }
                entry<NormalNavKey.Versions.Config> {
                    VersionConfigScreen(
                        mainScreenKey = mainScreenKey,
                        versionsScreenKey = versionsScreenKey,
                        version = version,
                        backToMainScreen = backToMainScreen,
                        onCheckVulkan = {
                            eventViewModel.sendEvent(
                                EventViewModel.Event.VulkanCheck
                            )
                        },
                        submitError = submitError
                    )
                }
                entry<NormalNavKey.Versions.UpdateLoader> {
                    UpdateLoaderScreen(
                        mainScreenKey = mainScreenKey,
                        versionsScreenKey = versionsScreenKey,
                        backToMainScreen = backToMainScreen,
                        version = version
                    ) { diffs, info ->
                        if (viewModel.installOperation !is UpdateLoaderOperation.None) {
                            //不是待安装状态，拒绝此次安装
                            return@UpdateLoaderScreen
                        }
                        if (!NotificationManager.checkNotificationEnabled(context)) {
                            //警告通知权限
                            viewModel.installOperation = UpdateLoaderOperation.WarningForNotification(diffs, info)
                        } else {
                            viewModel.installOperation = UpdateLoaderOperation.Tip(diffs, info)
                        }
                    }
                }
                entry(NormalNavKey.Versions.ModsManager) {
                    ModsManagerScreen(
                        mainScreenKey = mainScreenKey,
                        versionsScreenKey = versionsScreenKey,
                        version = version,
                        backToMainScreen = backToMainScreen,
                        swapToDownload = {
                            backScreenViewModel.navigateToDownload(
                                targetScreen = backScreenViewModel.downloadModScreen
                            )
                        },
                        onSwapMoreInfo = { projectId, platform ->
                            backScreenViewModel.navigateToDownload(
                                targetScreen = backScreenViewModel.downloadModScreen.apply {
                                    navigateTo(
                                        NormalNavKey.DownloadAssets(platform, projectId, PlatformClasses.MOD)
                                    )
                                }
                            )
                        },
                        eventViewModel = eventViewModel,
                        submitError = submitError
                    )
                }
                entry<NormalNavKey.Versions.SavesManager> {
                    SavesManagerScreen(
                        mainScreenKey = mainScreenKey,
                        versionsScreenKey = versionsScreenKey,
                        version = version,
                        backToMainScreen = backToMainScreen,
                        swapToDownload = {
                            backScreenViewModel.navigateToDownload(
                                targetScreen = backScreenViewModel.downloadSavesScreen
                            )
                        },
                        onQuickPlay = { version, saveName ->
                            eventViewModel.sendEvent(
                                EventViewModel.Event.Launch.PlaySave(
                                    version = version,
                                    saveName = saveName
                                )
                            )
                        },
                        submitError = submitError
                    )
                }
                entry<NormalNavKey.Versions.ResourcePackManager> {
                    ResourcePackManageScreen(
                        mainScreenKey = mainScreenKey,
                        versionsScreenKey = versionsScreenKey,
                        version = version,
                        backToMainScreen = backToMainScreen,
                        swapToDownload =  {
                            backScreenViewModel.navigateToDownload(
                                targetScreen = backScreenViewModel.downloadResourcePackScreen
                            )
                        },
                        submitError = submitError
                    )
                }
                entry<NormalNavKey.Versions.ShadersManager> {
                    ShadersManagerScreen(
                        mainScreenKey = mainScreenKey,
                        versionsScreenKey = versionsScreenKey,
                        version = version,
                        backToMainScreen = backToMainScreen,
                        swapToDownload = {
                            backScreenViewModel.navigateToDownload(
                                targetScreen = backScreenViewModel.downloadShadersScreen
                            )
                        },
                        submitError = submitError
                    )
                }
                entry<NormalNavKey.Versions.ScreenshotsManager> {
                    ScreenshotsManagerScreen(
                        mainScreenKey = mainScreenKey,
                        versionsScreenKey = versionsScreenKey,
                        version = version,
                        backToMainScreen = backToMainScreen,
                        submitError = submitError
                    )
                }
                entry<NormalNavKey.Versions.ServerList> {
                    ServerListScreen(
                        mainScreenKey = mainScreenKey,
                        versionsScreenKey = versionsScreenKey,
                        version = version,
                        onQuickPlay = { version, address ->
                            eventViewModel.sendEvent(
                                EventViewModel.Event.Launch.PlayServer(
                                    version = version,
                                    address = address
                                )
                            )
                        },
                        backToMainScreen = backToMainScreen,
                    )
                }
            }
        )
    } else {
        Box(modifier)
    }
}

@Composable
private fun UpdateLoaderOperation(
    operation: UpdateLoaderOperation,
    changeOperation: (UpdateLoaderOperation) -> Unit,
    installer: GameInstaller?,
    onInstall: (GameDownloadInfo) -> Unit,
    onCancel: () -> Unit
) {
    when (operation) {
        is UpdateLoaderOperation.None -> {}
        is UpdateLoaderOperation.WarningForNotification -> {
            NotificationCheck(
                text = stringResource(R.string.notification_data_jvm_service_message),
                onGranted = {
                    changeOperation(UpdateLoaderOperation.Tip(operation.diffs, operation.info))
                },
                onIgnore = {
                    changeOperation(UpdateLoaderOperation.Tip(operation.diffs, operation.info))
                },
                onDismiss = {
                    changeOperation(UpdateLoaderOperation.None)
                }
            )
        }
        is UpdateLoaderOperation.Tip -> {
            val dismiss = {
                changeOperation(UpdateLoaderOperation.None)
            }
            AlertDialog(
                onDismissRequest = dismiss,
                title = {
                    Text(text = stringResource(R.string.generic_tip))
                },
                text = {
                    val scrollState = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fadeEdge(state = scrollState)
                            .verticalScrollWithBar(state = scrollState),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(text = stringResource(R.string.versions_update_loader_diff_message))

                        //格式化差异文本
                        operation.diffs.list.forEach { diff ->
                            val modloader = diff.getLoader().displayName
                            val string = when (diff) {
                                is AddonDiffs.VersionChangeDiff -> {
                                    stringResource(R.string.versions_update_loader_diff_change, modloader, diff.original, diff.updateTo)
                                }
                                is AddonDiffs.RemoveDiff -> {
                                    stringResource(R.string.versions_update_loader_diff_remove, modloader)
                                }
                                is AddonDiffs.NewLoadDiff -> {
                                    stringResource(R.string.versions_update_loader_diff_load, modloader, diff.version)
                                }
                            }
                            Text(text = string)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { onInstall(operation.info) }
                    ) {
                        MarqueeText(text = stringResource(R.string.generic_confirm))
                    }
                },
                dismissButton = {
                    Button(onClick = dismiss) {
                        MarqueeText(text = stringResource(R.string.generic_cancel))
                    }
                }
            )
        }
        is UpdateLoaderOperation.Install -> {
            if (installer != null) {
                val updateLoader by installer.tasksFlow.collectAsStateWithLifecycle()
                if (updateLoader.isNotEmpty()) {
                    //安装/变更加载器流程对话框
                    TitleTaskFlowDialog(
                        title = stringResource(R.string.versions_update_loader),
                        tasks = updateLoader,
                        onCancel = {
                            onCancel()
                            changeOperation(UpdateLoaderOperation.None)
                        }
                    )
                }
            }
        }
        is UpdateLoaderOperation.Error -> {
            val th = operation.th
            Logger.error(TAG, "Failed to download the game!", th)
            val message = when (th) {
                is HttpRequestTimeoutException, is SocketTimeoutException, is TimeoutException -> stringResource(R.string.error_timeout)
                is UnknownHostException, is UnresolvedAddressException -> stringResource(R.string.error_network_unreachable)
                is ConnectException -> stringResource(R.string.error_connection_failed)
                is SerializationException, is JsonSyntaxException -> stringResource(R.string.error_parse_failed)
                is CantFetchingOptiFineUrlException -> stringResource(R.string.download_install_error_cant_fetch_optifine_download_url)
                is JvmCrashException -> stringResource(R.string.download_install_error_jvm_crash, th.code)
                is DownloadFailedException -> stringResource(R.string.download_install_error_download_failed)
                else -> {
                    val errorMessage = th.localizedMessage ?: th.message ?: th::class.qualifiedName ?: "Unknown error"
                    stringResource(R.string.empty_holder, errorMessage)
                }
            }
            val dismiss = {
                changeOperation(UpdateLoaderOperation.None)
            }
            AlertDialog(
                onDismissRequest = dismiss,
                title = {
                    Text(text = stringResource(R.string.download_install_error_title))
                },
                text = {
                    val scrollState = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fadeEdge(state = scrollState)
                            .verticalScrollWithBar(state = scrollState),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(text = stringResource(R.string.versions_update_loader_error_message))
                        Text(text = message)
                    }
                },
                confirmButton = {
                    Button(onClick = dismiss) {
                        MarqueeText(text = stringResource(R.string.generic_confirm))
                    }
                }
            )
        }
    }
}