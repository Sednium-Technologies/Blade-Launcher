/*
 * Blade Launcher
 * Copyright (C) 2025-2026 Sednium Technologies and Zalith Launcher 2 contributors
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

package com.sednium.bladelauncher.ui.filemanager

import android.app.Activity
import android.content.ClipDescription
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sednium.bladelauncher.R
import com.sednium.bladelauncher.ui.base.BaseScreen
import com.sednium.bladelauncher.ui.screens.NormalNavKey
import com.sednium.bladelauncher.utils.file.shareFile
import com.sednium.bladelauncher.viewmodel.ScreenBackStackViewModel
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

@Composable
fun FileManagerScreen(
    key: NormalNavKey.FileManager,
    backStackViewModel: ScreenBackStackViewModel,
    onBack: () -> Unit,
    fileManagerViewModel: FileManagerViewModel = viewModel(key = "fm_${key.rootPath}")
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val uiState by fileManagerViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(key.initialPath, key.rootPath) {
        fileManagerViewModel.initialize(key.initialPath, key.rootPath)
    }

    LaunchedEffect(Unit) {
        fileManagerViewModel.snackbarEvents.collect { event ->
            val result = snackbarHostState.showSnackbar(
                message = event.message,
                actionLabel = event.actionLabel,
                duration = if (event.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                event.onAction?.invoke()
            }
        }
    }

    BackHandler(enabled = true) {
        if (!fileManagerViewModel.navigateBack()) {
            onBack()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            fileManagerViewModel.importUris(context, uris)
        }
    }

    // Track drop target screen rects (root-space) for in-app drag & drop
    val dropTargets = remember { mutableStateMapOf<String, Rect>() }
    var dragFingerInRoot by remember { mutableStateOf(Offset.Zero) }
    var containerOffsetInRoot by remember { mutableStateOf(Offset.Zero) }

    fun findHoveredDropTarget(rootPos: Offset): String? {
        return dropTargets.entries.firstOrNull { (_, rect) -> rect.contains(rootPos) }?.key
    }

    // External multi-window drag & drop callback
    val externalDropTarget = remember(context) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                fileManagerViewModel.setExternalDragOver(true)
            }

            override fun onExited(event: DragAndDropEvent) {
                fileManagerViewModel.setExternalDragOver(false)
            }

            override fun onEnded(event: DragAndDropEvent) {
                fileManagerViewModel.setExternalDragOver(false)
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                fileManagerViewModel.setExternalDragOver(false)
                val androidEvent = event.toAndroidDragEvent()
                val clipData = androidEvent.clipData ?: return false
                val activity = context.findActivity()
                val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    activity?.requestDragAndDropPermissions(androidEvent)
                } else null

                val uris = mutableListOf<Uri>()
                for (i in 0 until clipData.itemCount) {
                    clipData.getItemAt(i).uri?.let { uris.add(it) }
                }
                if (uris.isNotEmpty()) {
                    fileManagerViewModel.importUris(context, uris)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    permissions?.release()
                }
                return uris.isNotEmpty()
            }
        }
    }

    BaseScreen(
        screenKey = key,
        currentKey = backStackViewModel.mainScreen.currentKey,
        useClassEquality = true
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { containerOffsetInRoot = it.positionInRoot() }
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                    ) {
                        if (uiState.isSelectionMode) {
                            SelectionActionBar(
                                selectedCount = uiState.selectedPaths.size,
                                onClear = { fileManagerViewModel.clearSelection() },
                                onSelectAll = { fileManagerViewModel.selectAll() },
                                onCopy = { fileManagerViewModel.copyToClipboard(fileManagerViewModel.selectedEntries()) },
                                onCut = { fileManagerViewModel.cutToClipboard(fileManagerViewModel.selectedEntries()) },
                                onCompress = { fileManagerViewModel.showCompressDialog(fileManagerViewModel.selectedEntries()) },
                                onDelete = {
                                    fileManagerViewModel.showDialog(
                                        FileManagerDialog.DeleteConfirm(fileManagerViewModel.selectedEntries())
                                    )
                                }
                            )
                        } else {
                            FileManagerTopBar(
                                title = uiState.currentDir.name.ifBlank { "Files" },
                                itemCount = uiState.entries.size,
                                showHidden = uiState.showHidden,
                                sortBy = uiState.sortBy,
                                sortAscending = uiState.sortAscending,
                                isSearchVisible = uiState.isSearchVisible,
                                onToggleSearch = { fileManagerViewModel.setSearchVisible(!uiState.isSearchVisible) },
                                onSelectSort = { fileManagerViewModel.setSort(it) },
                                onToggleHidden = { fileManagerViewModel.toggleShowHidden() },
                                onImport = { importLauncher.launch(arrayOf("*/*")) },
                                onNewFolder = { fileManagerViewModel.showDialog(FileManagerDialog.CreateFolder) },
                                onNewFile = { fileManagerViewModel.showDialog(FileManagerDialog.CreateFile) },
                                onSelectAll = { fileManagerViewModel.selectAll() },
                                onRefresh = { fileManagerViewModel.refresh() },
                                onOpenInSystemFiles = {
                                    shareFile(context, uiState.currentDir) {
                                        Toast.makeText(
                                            context,
                                            "No system file manager available for this folder",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            )
                        }

                        // Optional search bar
                        AnimatedVisibility(visible = uiState.isSearchVisible) {
                            OutlinedTextField(
                                value = uiState.searchQuery,
                                onValueChange = { fileManagerViewModel.setSearchQuery(it) },
                                placeholder = { Text("Filter current folder…") },
                                singleLine = true,
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_search),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                trailingIcon = {
                                    if (uiState.searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { fileManagerViewModel.setSearchQuery("") }) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_close),
                                                contentDescription = "Clear search",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }

                        // Interactive Breadcrumb Bar (also valid drop targets!)
                        BreadcrumbBar(
                            segments = uiState.breadcrumbs,
                            hoveredTargetPath = uiState.dragState?.hoveredTargetPath,
                            onSegmentClick = { seg -> fileManagerViewModel.navigateToBreadcrumb(seg.path) },
                            onBoundsChanged = { path, rect -> dropTargets[path] = rect }
                        )

                        // Quick-jump Chip Bar
                        QuickShortcutsRow(
                            shortcuts = uiState.quickShortcuts,
                            currentPath = uiState.currentPath,
                            onShortcutClick = { fileManagerViewModel.navigateToShortcut(it) }
                        )

                        HorizontalDivider()
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .dragAndDropTarget(
                            shouldStartDragAndDrop = { event ->
                                val mimes = event.mimeTypes()
                                mimes.isNotEmpty() || mimes.contains(ClipDescription.MIMETYPE_TEXT_URILIST)
                            },
                            target = externalDropTarget
                        )
                        .then(
                            if (uiState.isExternalDragOver) {
                                Modifier
                                    .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.18f))
                            } else Modifier
                        )
                ) {
                    when {
                        uiState.isLoading && uiState.entries.isEmpty() -> {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }

                        uiState.errorMessage != null -> {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_warning_outlined),
                                    contentDescription = null,
                                    modifier = Modifier.size(36.dp),
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = uiState.errorMessage ?: "Error loading folder",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(onClick = { fileManagerViewModel.refresh() }) {
                                    Text("Retry", maxLines = 1, softWrap = false)
                                }
                            }
                        }

                        uiState.entries.isEmpty() -> {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_folder_outlined),
                                    contentDescription = null,
                                    modifier = Modifier.size(44.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                )
                                Text(
                                    text = if (uiState.searchQuery.isNotBlank()) "No matching files" else "This folder is empty",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (uiState.searchQuery.isBlank()) {
                                    Text(
                                        text = "Tap Import or + in the menu to add files",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                                    )
                                }
                            }
                        }

                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 8.dp,
                                    end = 8.dp,
                                    top = 6.dp,
                                    bottom = if (uiState.clipboard != null) 88.dp else 16.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                items(uiState.entries, key = { it.path }) { entry ->
                                    val isSelected = entry.path in uiState.selectedPaths
                                    val isDraggingThis = uiState.dragState?.draggingPaths?.contains(entry.path) == true
                                    val isDropHovered = entry.isDirectory && uiState.dragState?.hoveredTargetPath == entry.path
                                    var itemOriginInRoot by remember(entry.path) { mutableStateOf(Offset.Zero) }

                                    FileEntryRow(
                                        entry = entry,
                                        isSelected = isSelected,
                                        isSelectionMode = uiState.isSelectionMode,
                                        isDragging = isDraggingThis,
                                        isDropTargetHovered = isDropHovered,
                                        modifier = Modifier
                                            .onGloballyPositioned { coords ->
                                                itemOriginInRoot = coords.positionInRoot()
                                                if (entry.isDirectory) {
                                                    dropTargets[entry.path] = coords.boundsInRoot()
                                                } else {
                                                    dropTargets.remove(entry.path)
                                                }
                                            }
                                            .pointerInput(entry.path, uiState.selectedPaths) {
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = { startOffset ->
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        dragFingerInRoot = itemOriginInRoot + startOffset
                                                        fileManagerViewModel.startDrag(entry.path)
                                                    },
                                                    onDrag = { change, _ ->
                                                        change.consume()
                                                        dragFingerInRoot = itemOriginInRoot + change.position
                                                        val hovered = findHoveredDropTarget(dragFingerInRoot)
                                                        fileManagerViewModel.updateHoveredTarget(hovered)
                                                    },
                                                    onDragEnd = {
                                                        fileManagerViewModel.finishDrag()
                                                    },
                                                    onDragCancel = {
                                                        fileManagerViewModel.cancelDrag()
                                                    }
                                                )
                                            },
                                        onClick = {
                                            if (uiState.isSelectionMode) {
                                                fileManagerViewModel.toggleSelection(entry.path)
                                            } else if (entry.isDirectory) {
                                                fileManagerViewModel.openDirectory(entry.file)
                                            } else if (entry.isTextEditable) {
                                                fileManagerViewModel.openTextEditor(entry)
                                            } else {
                                                fileManagerViewModel.openProperties(entry)
                                            }
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            fileManagerViewModel.toggleSelection(entry.path)
                                        },
                                        onAction = { action ->
                                            when (action) {
                                                ItemAction.COPY -> fileManagerViewModel.copyToClipboard(listOf(entry))
                                                ItemAction.CUT -> fileManagerViewModel.cutToClipboard(listOf(entry))
                                                ItemAction.RENAME -> fileManagerViewModel.showDialog(FileManagerDialog.Rename(entry))
                                                ItemAction.DELETE -> fileManagerViewModel.showDialog(FileManagerDialog.DeleteConfirm(listOf(entry)))
                                                ItemAction.COMPRESS -> fileManagerViewModel.showCompressDialog(listOf(entry))
                                                ItemAction.EXTRACT -> fileManagerViewModel.extractArchive(entry)
                                                ItemAction.EDIT_VIEW -> fileManagerViewModel.openTextEditor(entry)
                                                ItemAction.SHARE -> {
                                                    shareFile(context, entry.file) {
                                                        Toast.makeText(context, "Unable to share this item", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                                ItemAction.PROPERTIES -> fileManagerViewModel.openProperties(entry)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // External drop hint overlay
                    if (uiState.isExternalDragOver) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            tonalElevation = 6.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_upload),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "Drop files to copy into ${uiState.currentDir.name}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    // Persistent Floating Paste Bar
                    val clipboard = uiState.clipboard
                    AnimatedVisibility(
                        visible = clipboard != null,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        if (clipboard != null) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shadowElevation = 6.dp,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "${if (clipboard.mode == ClipboardMode.COPY) "Copy" else "Move"} ${clipboard.paths.size} item${if (clipboard.paths.size == 1) "" else "s"}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Button(onClick = { fileManagerViewModel.pasteClipboardHere() }) {
                                        Text("Paste Here", maxLines = 1, softWrap = false)
                                    }
                                    TextButton(onClick = { fileManagerViewModel.clearClipboard() }) {
                                        Text("Cancel", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Floating drag pill following finger during in-app drag
            val dragState = uiState.dragState
            if (dragState != null) {
                val localOffset = dragFingerInRoot - containerOffsetInRoot
                val hoveredName = dragState.hoveredTargetPath?.let { File(it).name }
                Surface(
                    modifier = Modifier
                        .zIndex(50f)
                        .offset {
                            IntOffset(
                                x = (localOffset.x - 60f).roundToInt(),
                                y = (localOffset.y - 120f).roundToInt()
                            )
                        },
                    shape = RoundedCornerShape(999.dp),
                    color = if (hoveredName != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.inverseSurface,
                    contentColor = if (hoveredName != null) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.inverseOnSurface,
                    shadowElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_drag_handle),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (hoveredName != null) {
                                "Drop into $hoveredName"
                            } else {
                                "Moving ${dragState.draggingPaths.size} item${if (dragState.draggingPaths.size == 1) "" else "s"}"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }

    // Active dialogs
    when (val dialog = uiState.activeDialog) {
        is FileManagerDialog.CreateFolder -> {
            NameInputDialog(
                title = "New Folder",
                label = "Folder name",
                confirmText = "Create",
                onDismiss = { fileManagerViewModel.dismissDialog() },
                onConfirm = { fileManagerViewModel.createFolder(it) }
            )
        }
        is FileManagerDialog.CreateFile -> {
            NameInputDialog(
                title = "New File",
                label = "File name (e.g. notes.txt)",
                confirmText = "Create",
                onDismiss = { fileManagerViewModel.dismissDialog() },
                onConfirm = { fileManagerViewModel.createFile(it) }
            )
        }
        is FileManagerDialog.Rename -> {
            NameInputDialog(
                title = "Rename",
                label = "New name",
                initialValue = dialog.entry.name,
                confirmText = "Rename",
                onDismiss = { fileManagerViewModel.dismissDialog() },
                onConfirm = { fileManagerViewModel.renameEntry(dialog.entry, it) }
            )
        }
        is FileManagerDialog.DeleteConfirm -> {
            DeleteConfirmDialog(
                entries = dialog.entries,
                onDismiss = { fileManagerViewModel.dismissDialog() },
                onConfirm = { fileManagerViewModel.deleteEntries(dialog.entries) }
            )
        }
        is FileManagerDialog.CompressZip -> {
            NameInputDialog(
                title = "Compress to ZIP",
                label = "Archive name",
                initialValue = dialog.suggestedName,
                confirmText = "Compress",
                onDismiss = { fileManagerViewModel.dismissDialog() },
                onConfirm = { fileManagerViewModel.compressEntries(dialog.entries, it) }
            )
        }
        is FileManagerDialog.Conflict -> {
            ConflictResolutionDialog(
                conflictingNames = dialog.conflictingNames,
                onDismiss = { fileManagerViewModel.dismissDialog() },
                onResolve = dialog.onResolve
            )
        }
        is FileManagerDialog.Properties -> {
            FilePropertiesDialog(
                properties = dialog.properties,
                onDismiss = { fileManagerViewModel.dismissDialog() }
            )
        }
        is FileManagerDialog.TextEditor -> {
            FileTextEditorDialog(
                file = dialog.file,
                initialContent = dialog.content,
                truncated = dialog.truncated,
                totalBytes = dialog.totalBytes,
                onDismiss = { fileManagerViewModel.dismissDialog() },
                onSave = { newText -> fileManagerViewModel.saveTextFile(dialog.file, newText) }
            )
        }
        null -> Unit
    }

    val progTitle = uiState.progressTitle
    val prog = uiState.progress
    if (progTitle != null && prog != null) {
        OperationProgressDialog(title = progTitle, progress = prog)
    }
}

private enum class ItemAction {
    COPY,
    CUT,
    RENAME,
    DELETE,
    COMPRESS,
    EXTRACT,
    EDIT_VIEW,
    SHARE,
    PROPERTIES
}

@Composable
private fun FileManagerTopBar(
    title: String,
    itemCount: Int,
    showHidden: Boolean,
    sortBy: SortBy,
    sortAscending: Boolean,
    isSearchVisible: Boolean,
    onToggleSearch: () -> Unit,
    onSelectSort: (SortBy) -> Unit,
    onToggleHidden: () -> Unit,
    onImport: () -> Unit,
    onNewFolder: () -> Unit,
    onNewFile: () -> Unit,
    onSelectAll: () -> Unit,
    onRefresh: () -> Unit,
    onOpenInSystemFiles: () -> Unit
) {
    var sortExpanded by remember { mutableStateOf(false) }
    var overflowExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$itemCount item${if (itemCount == 1) "" else "s"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        IconButton(onClick = onToggleSearch) {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = "Search",
                modifier = Modifier.size(20.dp),
                tint = if (isSearchVisible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Box {
            IconButton(onClick = { sortExpanded = true }) {
                Icon(
                    painter = painterResource(R.drawable.ic_sort),
                    contentDescription = "Sort",
                    modifier = Modifier.size(20.dp)
                )
            }
            DropdownMenu(
                expanded = sortExpanded,
                onDismissRequest = { sortExpanded = false }
            ) {
                SortBy.entries.forEach { option ->
                    val label = when (option) {
                        SortBy.NAME -> "Name"
                        SortBy.SIZE -> "Size"
                        SortBy.DATE -> "Date Modified"
                        SortBy.TYPE -> "Type"
                    }
                    val suffix = if (sortBy == option) {
                        if (sortAscending) " ↑" else " ↓"
                    } else ""
                    DropdownMenuItem(
                        text = { Text("$label$suffix") },
                        onClick = {
                            sortExpanded = false
                            onSelectSort(option)
                        }
                    )
                }
            }
        }

        IconButton(onClick = onToggleHidden) {
            Icon(
                painter = painterResource(
                    if (showHidden) R.drawable.ic_visibility_outlined else R.drawable.ic_visibility_off_outlined
                ),
                contentDescription = if (showHidden) "Hide dotfiles" else "Show hidden files",
                modifier = Modifier.size(20.dp),
                tint = if (showHidden) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        IconButton(onClick = onImport) {
            Icon(
                painter = painterResource(R.drawable.ic_upload),
                contentDescription = "Import files",
                modifier = Modifier.size(20.dp)
            )
        }

        Box {
            IconButton(onClick = { overflowExpanded = true }) {
                Icon(
                    painter = painterResource(R.drawable.ic_more_vert),
                    contentDescription = "More options",
                    modifier = Modifier.size(20.dp)
                )
            }
            DropdownMenu(
                expanded = overflowExpanded,
                onDismissRequest = { overflowExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("New Folder") },
                    onClick = { overflowExpanded = false; onNewFolder() }
                )
                DropdownMenuItem(
                    text = { Text("New File") },
                    onClick = { overflowExpanded = false; onNewFile() }
                )
                DropdownMenuItem(
                    text = { Text("Select All") },
                    onClick = { overflowExpanded = false; onSelectAll() }
                )
                DropdownMenuItem(
                    text = { Text("Refresh") },
                    onClick = { overflowExpanded = false; onRefresh() }
                )
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Open in System Files") },
                    onClick = { overflowExpanded = false; onOpenInSystemFiles() }
                )
            }
        }
    }
}

@Composable
private fun SelectionActionBar(
    selectedCount: Int,
    onClear: () -> Unit,
    onSelectAll: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onCompress: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClear) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = "Clear selection",
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = "$selectedCount selected",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.weight(1f),
            maxLines = 1
        )
        IconButton(onClick = onSelectAll) {
            Icon(
                painter = painterResource(R.drawable.ic_select_all),
                contentDescription = "Select all",
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(onClick = onCopy) {
            Icon(
                painter = painterResource(R.drawable.ic_file_copy_filled),
                contentDescription = "Copy",
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(onClick = onCut) {
            Icon(
                painter = painterResource(R.drawable.ic_edit_outlined),
                contentDescription = "Move / Cut",
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(onClick = onCompress) {
            Icon(
                painter = painterResource(R.drawable.ic_folder_zip_outlined),
                contentDescription = "Compress",
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                painter = painterResource(R.drawable.ic_delete_outlined),
                contentDescription = "Delete",
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun BreadcrumbBar(
    segments: List<BreadcrumbSegment>,
    hoveredTargetPath: String?,
    onSegmentClick: (BreadcrumbSegment) -> Unit,
    onBoundsChanged: (String, Rect) -> Unit
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(segments.size) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        segments.forEachIndexed { index, segment ->
            val isLast = index == segments.lastIndex
            val isDropHovered = hoveredTargetPath == segment.path
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = when {
                    isDropHovered -> MaterialTheme.colorScheme.primaryContainer
                    isLast -> MaterialTheme.colorScheme.surfaceContainerHigh
                    else -> Color.Transparent
                },
                border = if (isDropHovered) {
                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                } else null,
                modifier = Modifier
                    .onGloballyPositioned { coords ->
                        onBoundsChanged(segment.path, coords.boundsInRoot())
                    }
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSegmentClick(segment) }
            ) {
                Text(
                    text = segment.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isLast || isDropHovered) FontWeight.SemiBold else FontWeight.Normal,
                    color = when {
                        isDropHovered -> MaterialTheme.colorScheme.onPrimaryContainer
                        isLast -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            if (!isLast) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_right_rounded),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
        }
    }
}

@Composable
private fun QuickShortcutsRow(
    shortcuts: List<QuickShortcut>,
    currentPath: String,
    onShortcutClick: (QuickShortcut) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        shortcuts.forEach { shortcut ->
            val selected = shortcut.path == currentPath
            FilterChip(
                selected = selected,
                onClick = { onShortcutClick(shortcut) },
                label = {
                    Text(
                        text = shortcut.label,
                        maxLines = 1,
                        softWrap = false,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            )
        }
    }
}

@Composable
private fun FileEntryRow(
    entry: FileEntry,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isDragging: Boolean,
    isDropTargetHovered: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onAction: (ItemAction) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val dateText = remember(entry.lastModified) {
        if (entry.lastModified > 0L) {
            DateFormat.getDateInstance(DateFormat.SHORT).format(Date(entry.lastModified))
        } else ""
    }

    val subtitle = remember(entry) {
        buildString {
            if (entry.isDirectory) {
                val count = entry.itemCount
                if (count != null) append("$count item${if (count == 1) "" else "s"}") else append("Folder")
            } else {
                append(FileManagerEngine.formatFileSize(entry.sizeBytes))
            }
            if (dateText.isNotEmpty()) append(" · $dateText")
        }
    }

    val containerColor = when {
        isDropTargetHovered -> MaterialTheme.colorScheme.primaryContainer
        isSelected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    val borderStroke = when {
        isDropTargetHovered -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        isSelected -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
        else -> null
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (isDragging) 0.45f else 1f)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = borderStroke
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() },
                    modifier = Modifier.size(32.dp)
                )
                Spacer(Modifier.width(4.dp))
            }

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(
                        color = if (entry.isDirectory) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(iconForEntry(entry)),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = if (entry.isDirectory) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (entry.isDirectory) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (entry.isHidden) {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert),
                        contentDescription = "Item actions",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (entry.isTextEditable) {
                        DropdownMenuItem(
                            text = { Text("Edit / View") },
                            onClick = { menuExpanded = false; onAction(ItemAction.EDIT_VIEW) }
                        )
                    }
                    if (entry.isArchive) {
                        DropdownMenuItem(
                            text = { Text("Extract Here") },
                            onClick = { menuExpanded = false; onAction(ItemAction.EXTRACT) }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Copy") },
                        onClick = { menuExpanded = false; onAction(ItemAction.COPY) }
                    )
                    DropdownMenuItem(
                        text = { Text("Move / Cut") },
                        onClick = { menuExpanded = false; onAction(ItemAction.CUT) }
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        onClick = { menuExpanded = false; onAction(ItemAction.RENAME) }
                    )
                    DropdownMenuItem(
                        text = { Text("Compress (.zip)") },
                        onClick = { menuExpanded = false; onAction(ItemAction.COMPRESS) }
                    )
                    if (!entry.isDirectory) {
                        DropdownMenuItem(
                            text = { Text("Share") },
                            onClick = { menuExpanded = false; onAction(ItemAction.SHARE) }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Properties") },
                        onClick = { menuExpanded = false; onAction(ItemAction.PROPERTIES) }
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        onClick = { menuExpanded = false; onAction(ItemAction.DELETE) }
                    )
                }
            }
        }
    }
}

private fun iconForEntry(entry: FileEntry): Int {
    if (entry.isDirectory) return R.drawable.ic_folder_outlined
    return when (entry.extension) {
        "zip", "mrpack", "tar", "gz", "7z" -> R.drawable.ic_folder_zip_outlined
        "jar" -> R.drawable.ic_extension_outlined
        "png", "jpg", "jpeg", "webp", "gif", "bmp" -> R.drawable.ic_image_outlined
        "json", "json5", "toml", "cfg", "conf", "ini", "yml", "yaml", "xml", "properties", "fsh", "vsh", "glsl", "mcmeta" -> R.drawable.ic_code
        else -> R.drawable.ic_description_outlined
    }
}
