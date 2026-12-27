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

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class ClipboardMode {
    COPY,
    CUT
}

data class FileClipboard(
    val mode: ClipboardMode,
    val paths: List<String>
)

data class DragState(
    val draggingPaths: List<String>,
    val hoveredTargetPath: String? = null
)

data class SnackbarEvent(
    val message: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
)

sealed interface FileManagerDialog {
    data object CreateFolder : FileManagerDialog
    data object CreateFile : FileManagerDialog
    data class Rename(val entry: FileEntry) : FileManagerDialog
    data class DeleteConfirm(val entries: List<FileEntry>) : FileManagerDialog
    data class CompressZip(val entries: List<FileEntry>, val suggestedName: String) : FileManagerDialog
    data class Properties(val properties: FileProperties) : FileManagerDialog
    data class TextEditor(
        val file: File,
        val content: String,
        val truncated: Boolean,
        val totalBytes: Long
    ) : FileManagerDialog
    data class Conflict(
        val conflictingNames: List<String>,
        val onResolve: (ConflictResolution) -> Unit
    ) : FileManagerDialog
}

data class FileManagerUiState(
    val rootPath: String = "",
    val currentPath: String = "",
    val backStack: List<String> = emptyList(),
    val entries: List<FileEntry> = emptyList(),
    val breadcrumbs: List<BreadcrumbSegment> = emptyList(),
    val quickShortcuts: List<QuickShortcut> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val showHidden: Boolean = false,
    val sortBy: SortBy = SortBy.NAME,
    val sortAscending: Boolean = true,
    val searchQuery: String = "",
    val isSearchVisible: Boolean = false,
    val selectedPaths: Set<String> = emptySet(),
    val clipboard: FileClipboard? = null,
    val dragState: DragState? = null,
    val progressTitle: String? = null,
    val progress: FileOpProgress? = null,
    val activeDialog: FileManagerDialog? = null,
    val isExternalDragOver: Boolean = false
) {
    val isSelectionMode: Boolean get() = selectedPaths.isNotEmpty()
    val currentDir: File get() = File(currentPath)
    val rootDir: File get() = File(rootPath)
}

class FileManagerViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(FileManagerUiState())
    val uiState: StateFlow<FileManagerUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<SnackbarEvent>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<SnackbarEvent> = _snackbarEvents.asSharedFlow()

    private var initialized = false

    fun initialize(initialPath: String, rootPath: String) {
        if (initialized && _uiState.value.rootPath == rootPath) return
        initialized = true
        val root = File(rootPath).apply { if (!exists()) mkdirs() }.canonicalFile
        val start = File(initialPath).let {
            if (!it.exists()) it.mkdirs()
            it.canonicalFile
        }
        _uiState.update {
            it.copy(
                rootPath = root.path,
                currentPath = start.path,
                backStack = emptyList(),
                breadcrumbs = FileManagerEngine.buildBreadcrumbs(root, start),
                quickShortcuts = FileManagerEngine.buildQuickShortcuts(root)
            )
        }
        refresh()
    }

    fun refresh() {
        val state = _uiState.value
        if (state.currentPath.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val current = File(state.currentPath)
            val root = File(state.rootPath)
            val result = FileManagerEngine.listDirectory(
                dir = current,
                showHidden = state.showHidden,
                sortBy = state.sortBy,
                ascending = state.sortAscending,
                query = state.searchQuery
            )
            result.onSuccess { list ->
                val validPaths = list.map { it.path }.toSet()
                _uiState.update {
                    it.copy(
                        entries = list,
                        isLoading = false,
                        selectedPaths = it.selectedPaths.intersect(validPaths),
                        breadcrumbs = FileManagerEngine.buildBreadcrumbs(root, current),
                        quickShortcuts = FileManagerEngine.buildQuickShortcuts(root)
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Unable to read directory"
                    )
                }
            }
        }
    }

    fun openDirectory(target: File, pushToBackStack: Boolean = true) {
        val state = _uiState.value
        val canonical = target.canonicalFile
        if (canonical.path == state.currentPath) return
        _uiState.update {
            it.copy(
                backStack = if (pushToBackStack) it.backStack + it.currentPath else it.backStack,
                currentPath = canonical.path,
                selectedPaths = emptySet(),
                searchQuery = "",
                isSearchVisible = false
            )
        }
        refresh()
    }

    fun navigateToBreadcrumb(path: String) {
        val target = File(path)
        if (target.exists() && target.isDirectory) {
            openDirectory(target, pushToBackStack = true)
        }
    }

    fun navigateToShortcut(shortcut: QuickShortcut) {
        val target = File(shortcut.path)
        viewModelScope.launch {
            val created = withContext(Dispatchers.IO) {
                if (!target.exists()) target.mkdirs() else true
            }
            if (created && target.isDirectory) {
                openDirectory(target, pushToBackStack = true)
            } else {
                emitSnackbar("Could not open ${shortcut.label}")
            }
        }
    }

    fun navigateBack(): Boolean {
        val state = _uiState.value
        if (state.isSelectionMode) {
            clearSelection()
            return true
        }
        if (state.isSearchVisible) {
            setSearchVisible(false)
            return true
        }
        if (state.backStack.isNotEmpty()) {
            val previous = state.backStack.last()
            _uiState.update {
                it.copy(
                    backStack = it.backStack.dropLast(1),
                    currentPath = previous,
                    selectedPaths = emptySet()
                )
            }
            refresh()
            return true
        }
        return false
    }

    fun toggleShowHidden() {
        _uiState.update { it.copy(showHidden = !it.showHidden) }
        refresh()
    }

    fun setSort(sortBy: SortBy) {
        _uiState.update { state ->
            if (state.sortBy == sortBy) {
                state.copy(sortAscending = !state.sortAscending)
            } else {
                state.copy(sortBy = sortBy, sortAscending = true)
            }
        }
        refresh()
    }

    fun setSearchVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                isSearchVisible = visible,
                searchQuery = if (visible) it.searchQuery else ""
            )
        }
        if (!visible) refresh()
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        refresh()
    }

    fun toggleSelection(path: String) {
        _uiState.update { state ->
            val next = if (path in state.selectedPaths) {
                state.selectedPaths - path
            } else {
                state.selectedPaths + path
            }
            state.copy(selectedPaths = next)
        }
    }

    fun selectAll() {
        _uiState.update { state ->
            state.copy(selectedPaths = state.entries.map { it.path }.toSet())
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedPaths = emptySet()) }
    }

    fun selectedEntries(): List<FileEntry> {
        val selected = _uiState.value.selectedPaths
        return _uiState.value.entries.filter { it.path in selected }
    }

    fun copyToClipboard(entries: List<FileEntry>) {
        if (entries.isEmpty()) return
        _uiState.update {
            it.copy(
                clipboard = FileClipboard(ClipboardMode.COPY, entries.map { e -> e.path }),
                selectedPaths = emptySet()
            )
        }
        emitSnackbar("Copied ${entries.size} item${if (entries.size == 1) "" else "s"}")
    }

    fun cutToClipboard(entries: List<FileEntry>) {
        if (entries.isEmpty()) return
        _uiState.update {
            it.copy(
                clipboard = FileClipboard(ClipboardMode.CUT, entries.map { e -> e.path }),
                selectedPaths = emptySet()
            )
        }
        emitSnackbar("Ready to move ${entries.size} item${if (entries.size == 1) "" else "s"}")
    }

    fun clearClipboard() {
        _uiState.update { it.copy(clipboard = null) }
    }

    fun pasteClipboardHere() {
        val state = _uiState.value
        val clipboard = state.clipboard ?: return
        val destDir = File(state.currentPath)
        val sources = clipboard.paths.map { File(it) }
        val conflicts = FileManagerEngine.hasConflicts(sources, destDir)

        if (conflicts.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    activeDialog = FileManagerDialog.Conflict(
                        conflictingNames = conflicts,
                        onResolve = { resolution ->
                            dismissDialog()
                            executeClipboardPaste(clipboard, destDir, resolution)
                        }
                    )
                )
            }
        } else {
            executeClipboardPaste(clipboard, destDir, ConflictResolution.KEEP_BOTH)
        }
    }

    private fun executeClipboardPaste(
        clipboard: FileClipboard,
        destDir: File,
        resolution: ConflictResolution
    ) {
        val sources = clipboard.paths.map { File(it) }
        viewModelScope.launch {
            val title = if (clipboard.mode == ClipboardMode.COPY) "Copying…" else "Moving…"
            _uiState.update { it.copy(progressTitle = title, progress = FileOpProgress(0, sources.size, "")) }
            val result = when (clipboard.mode) {
                ClipboardMode.COPY -> FileManagerEngine.copy(sources, destDir, resolution) { p ->
                    _uiState.update { it.copy(progress = p) }
                }
                ClipboardMode.CUT -> FileManagerEngine.move(sources, destDir, resolution) { p ->
                    _uiState.update { it.copy(progress = p) }
                }
            }
            _uiState.update {
                it.copy(
                    progressTitle = null,
                    progress = null,
                    clipboard = if (clipboard.mode == ClipboardMode.CUT) null else it.clipboard
                )
            }
            refresh()
            val verb = if (clipboard.mode == ClipboardMode.COPY) "Copied" else "Moved"
            val summary = buildString {
                append("$verb ${result.affectedCount} item${if (result.affectedCount == 1) "" else "s"}")
                if (result.skippedCount > 0) append(" · ${result.skippedCount} skipped")
                if (result.errors.isNotEmpty()) append(" · ${result.errors.size} failed")
            }
            if (result.moveRecords.isNotEmpty()) {
                emitSnackbar(
                    message = summary,
                    actionLabel = "Undo",
                    onAction = { undoMove(result.moveRecords) }
                )
            } else {
                emitSnackbar(summary)
            }
        }
    }

    // --- Drag and Drop ---

    fun startDrag(anchorPath: String) {
        val state = _uiState.value
        val paths = if (anchorPath in state.selectedPaths && state.selectedPaths.size > 1) {
            state.selectedPaths.toList()
        } else {
            listOf(anchorPath)
        }
        _uiState.update { it.copy(dragState = DragState(draggingPaths = paths, hoveredTargetPath = null)) }
    }

    fun updateHoveredTarget(targetPath: String?) {
        val current = _uiState.value.dragState ?: return
        val filtered = if (targetPath != null && targetPath in current.draggingPaths) null else targetPath
        if (current.hoveredTargetPath != filtered) {
            _uiState.update { it.copy(dragState = current.copy(hoveredTargetPath = filtered)) }
        }
    }

    fun finishDrag() {
        val drag = _uiState.value.dragState ?: return
        val targetPath = drag.hoveredTargetPath
        _uiState.update { it.copy(dragState = null) }
        if (targetPath == null) return

        val destDir = File(targetPath)
        if (!destDir.exists() || !destDir.isDirectory) return
        val sources = drag.draggingPaths.map { File(it) }

        val conflicts = FileManagerEngine.hasConflicts(sources, destDir)
        if (conflicts.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    activeDialog = FileManagerDialog.Conflict(
                        conflictingNames = conflicts,
                        onResolve = { resolution ->
                            dismissDialog()
                            executeDropMove(sources, destDir, resolution)
                        }
                    )
                )
            }
        } else {
            executeDropMove(sources, destDir, ConflictResolution.KEEP_BOTH)
        }
    }

    fun cancelDrag() {
        _uiState.update { it.copy(dragState = null) }
    }

    private fun executeDropMove(
        sources: List<File>,
        destDir: File,
        resolution: ConflictResolution
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(progressTitle = "Moving…", progress = FileOpProgress(0, sources.size, "")) }
            val result = FileManagerEngine.move(sources, destDir, resolution) { p ->
                _uiState.update { it.copy(progress = p) }
            }
            _uiState.update { it.copy(progressTitle = null, progress = null, selectedPaths = emptySet()) }
            refresh()
            if (result.moveRecords.isNotEmpty()) {
                emitSnackbar(
                    message = "Moved ${result.affectedCount} item${if (result.affectedCount == 1) "" else "s"} to ${destDir.name}",
                    actionLabel = "Undo",
                    onAction = { undoMove(result.moveRecords) }
                )
            } else if (result.errors.isNotEmpty()) {
                emitSnackbar(result.errors.first())
            }
        }
    }

    private fun undoMove(records: List<MoveRecord>) {
        viewModelScope.launch {
            var restored = 0
            withContext(Dispatchers.IO) {
                records.forEach { rec ->
                    val moved = File(rec.movedPath)
                    val original = File(rec.originalPath)
                    if (moved.exists()) {
                        original.parentFile?.mkdirs()
                        if (moved.renameTo(original)) {
                            restored++
                        }
                    }
                }
            }
            refresh()
            emitSnackbar("Restored $restored item${if (restored == 1) "" else "s"}")
        }
    }

    fun setExternalDragOver(active: Boolean) {
        if (_uiState.value.isExternalDragOver != active) {
            _uiState.update { it.copy(isExternalDragOver = active) }
        }
    }

    // --- Dialogs & CRUD ---

    fun showDialog(dialog: FileManagerDialog) {
        _uiState.update { it.copy(activeDialog = dialog) }
    }

    fun dismissDialog() {
        _uiState.update { it.copy(activeDialog = null) }
    }

    fun createFolder(name: String) {
        val parent = File(_uiState.value.currentPath)
        viewModelScope.launch {
            FileManagerEngine.createFolder(parent, name)
                .onSuccess {
                    dismissDialog()
                    refresh()
                    emitSnackbar("Created folder '${it.name}'")
                }
                .onFailure { emitSnackbar(it.message ?: "Failed to create folder") }
        }
    }

    fun createFile(name: String) {
        val parent = File(_uiState.value.currentPath)
        viewModelScope.launch {
            FileManagerEngine.createFile(parent, name)
                .onSuccess {
                    dismissDialog()
                    refresh()
                    emitSnackbar("Created file '${it.name}'")
                }
                .onFailure { emitSnackbar(it.message ?: "Failed to create file") }
        }
    }

    fun renameEntry(entry: FileEntry, newName: String) {
        viewModelScope.launch {
            FileManagerEngine.rename(entry.file, newName)
                .onSuccess {
                    dismissDialog()
                    refresh()
                    emitSnackbar("Renamed to '${it.name}'")
                }
                .onFailure { emitSnackbar(it.message ?: "Failed to rename") }
        }
    }

    fun deleteEntries(entries: List<FileEntry>) {
        dismissDialog()
        viewModelScope.launch {
            _uiState.update { it.copy(progressTitle = "Deleting…", progress = FileOpProgress(0, entries.size, "")) }
            val result = FileManagerEngine.deleteRecursive(entries.map { it.file }) { p ->
                _uiState.update { it.copy(progress = p) }
            }
            _uiState.update { it.copy(progressTitle = null, progress = null, selectedPaths = emptySet()) }
            refresh()
            val msg = if (result.errors.isEmpty()) {
                "Deleted ${result.affectedCount} item${if (result.affectedCount == 1) "" else "s"}"
            } else {
                "Deleted ${result.affectedCount}, failed ${result.errors.size}: ${result.errors.first()}"
            }
            emitSnackbar(msg)
        }
    }

    fun showCompressDialog(entries: List<FileEntry>) {
        if (entries.isEmpty()) return
        val suggested = if (entries.size == 1) {
            "${entries.first().name.substringBeforeLast('.')}.zip"
        } else {
            "archive.zip"
        }
        showDialog(FileManagerDialog.CompressZip(entries, suggested))
    }

    fun compressEntries(entries: List<FileEntry>, zipNameRaw: String) {
        val destDir = File(_uiState.value.currentPath)
        val normalizedName = zipNameRaw.trim().let {
            if (it.endsWith(".zip", ignoreCase = true)) it else "$it.zip"
        }
        val destZip = runCatching { FileManagerEngine.safeChild(destDir, normalizedName) }.getOrElse {
            emitSnackbar(it.message ?: "Invalid archive name")
            return
        }
        dismissDialog()
        viewModelScope.launch {
            _uiState.update { it.copy(progressTitle = "Compressing…", progress = FileOpProgress(0, entries.size, "")) }
            FileManagerEngine.compressToZip(entries.map { it.file }, destZip) { p ->
                _uiState.update { it.copy(progress = p) }
            }.onSuccess {
                _uiState.update { it.copy(progressTitle = null, progress = null, selectedPaths = emptySet()) }
                refresh()
                emitSnackbar("Created '${it.name}'")
            }.onFailure { err ->
                _uiState.update { it.copy(progressTitle = null, progress = null) }
                emitSnackbar(err.message ?: "Compression failed")
            }
        }
    }

    fun extractArchive(entry: FileEntry) {
        val destDir = File(_uiState.value.currentPath, entry.name.substringBeforeLast('.'))
        viewModelScope.launch {
            _uiState.update { it.copy(progressTitle = "Extracting…", progress = FileOpProgress(0, 0, entry.name)) }
            FileManagerEngine.extractZip(entry.file, destDir, ConflictResolution.REPLACE) { p ->
                _uiState.update { it.copy(progress = p) }
            }.onSuccess { res ->
                _uiState.update { it.copy(progressTitle = null, progress = null) }
                refresh()
                emitSnackbar("Extracted ${res.affectedCount} files to '${destDir.name}'")
            }.onFailure { err ->
                _uiState.update { it.copy(progressTitle = null, progress = null) }
                emitSnackbar(err.message ?: "Extraction failed")
            }
        }
    }

    fun openProperties(entry: FileEntry) {
        viewModelScope.launch {
            FileManagerEngine.getProperties(entry.file)
                .onSuccess { props -> showDialog(FileManagerDialog.Properties(props)) }
                .onFailure { emitSnackbar(it.message ?: "Unable to read properties") }
        }
    }

    fun openTextEditor(entry: FileEntry) {
        viewModelScope.launch {
            FileManagerEngine.readTextSafe(entry.file)
                .onSuccess { content ->
                    showDialog(
                        FileManagerDialog.TextEditor(
                            file = entry.file,
                            content = content.text,
                            truncated = content.truncated,
                            totalBytes = content.totalBytes
                        )
                    )
                }
                .onFailure { emitSnackbar(it.message ?: "Cannot open file") }
        }
    }

    fun saveTextFile(file: File, newText: String) {
        viewModelScope.launch {
            FileManagerEngine.writeText(file, newText)
                .onSuccess {
                    dismissDialog()
                    refresh()
                    emitSnackbar("Saved '${file.name}'")
                }
                .onFailure { emitSnackbar(it.message ?: "Failed to save file") }
        }
    }

    fun importUris(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val destDir = File(_uiState.value.currentPath)
        val resolver = context.contentResolver
        viewModelScope.launch {
            _uiState.update { it.copy(progressTitle = "Importing…", progress = FileOpProgress(0, uris.size, "")) }
            var imported = 0
            var failed = 0
            uris.forEachIndexed { index, uri ->
                val displayName = resolveDisplayName(resolver, uri) ?: "imported_${System.currentTimeMillis()}_$index"
                _uiState.update { it.copy(progress = FileOpProgress(index + 1, uris.size, displayName)) }
                runCatching {
                    resolver.openInputStream(uri)?.use { stream ->
                        FileManagerEngine.copyStreamToDir(stream, destDir, displayName, ConflictResolution.KEEP_BOTH)
                            .getOrThrow()
                    } ?: error("Cannot open stream")
                    imported++
                }.onFailure { failed++ }
            }
            _uiState.update { it.copy(progressTitle = null, progress = null) }
            refresh()
            val msg = if (failed == 0) {
                "Imported $imported file${if (imported == 1) "" else "s"}"
            } else {
                "Imported $imported, failed $failed"
            }
            emitSnackbar(msg)
        }
    }

    private fun resolveDisplayName(resolver: android.content.ContentResolver, uri: Uri): String? {
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun emitSnackbar(
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        _snackbarEvents.tryEmit(SnackbarEvent(message, actionLabel, onAction))
    }
}
