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

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sednium.bladelauncher.R
import java.text.DateFormat
import java.util.Date

@Composable
fun NameInputDialog(
    title: String,
    label: String,
    initialValue: String = "",
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initialValue) }
    val isValid = value.trim().isNotEmpty() && !value.contains('/') && !value.contains('\\')

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                isError = value.contains('/') || value.contains('\\')
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(value.trim()) },
                enabled = isValid
            ) {
                Text(confirmText, maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
fun DeleteConfirmDialog(
    entries: List<FileEntry>,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val label = if (entries.size == 1) {
        "'${entries.first().name}'"
    } else {
        "${entries.size} selected items"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete $label?", fontWeight = FontWeight.SemiBold) },
        text = {
            Text(
                text = "This action permanently removes the selected item(s)" +
                    if (entries.any { it.isDirectory }) " and all files inside folders." else ".",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("Delete", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
fun ConflictResolutionDialog(
    conflictingNames: List<String>,
    onDismiss: () -> Unit,
    onResolve: (ConflictResolution) -> Unit
) {
    val preview = conflictingNames.take(3).joinToString(", ") +
        if (conflictingNames.size > 3) " and ${conflictingNames.size - 3} more" else ""

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Item Already Exists", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "The destination already contains: $preview",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Choose how to handle conflicts:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { onResolve(ConflictResolution.SKIP) }) {
                    Text("Skip", maxLines = 1, softWrap = false)
                }
                OutlinedButton(onClick = { onResolve(ConflictResolution.KEEP_BOTH) }) {
                    Text("Keep Both", maxLines = 1, softWrap = false)
                }
                Button(onClick = { onResolve(ConflictResolution.REPLACE) }) {
                    Text("Replace", maxLines = 1, softWrap = false)
                }
            }
        },
        dismissButton = {}
    )
}

@Composable
fun FilePropertiesDialog(
    properties: FileProperties,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val dateFormatted = remember(properties.lastModified) {
        if (properties.lastModified > 0L) {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(Date(properties.lastModified))
        } else "Unknown"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = properties.name,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PropertyRow("Type", if (properties.isDirectory) "Folder" else properties.mimeType)
                PropertyRow(
                    "Size",
                    "${FileManagerEngine.formatFileSize(properties.sizeBytes)} (${properties.sizeBytes} bytes)"
                )
                if (properties.isDirectory) {
                    PropertyRow("Items", "${properties.itemCount}")
                }
                PropertyRow("Modified", dateFormatted)
                PropertyRow(
                    "Access",
                    buildString {
                        append(if (properties.isReadable) "Read" else "No Read")
                        append(" / ")
                        append(if (properties.isWritable) "Write" else "Read-only")
                    }
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Full Path",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = properties.path,
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("File Path", properties.path))
                        Toast.makeText(context, "Path copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_copy_all_outlined),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Copy Path", maxLines = 1, softWrap = false)
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Done", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(80.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun OperationProgressDialog(
    title: String,
    progress: FileOpProgress
) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (progress.total > 0) {
                    LinearProgressIndicator(
                        progress = { (progress.current.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "${progress.current} / ${progress.total} · ${progress.currentName}",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = progress.currentName.ifBlank { "Working…" },
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        confirmButton = {}
    )
}
