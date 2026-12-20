package com.github.bmx666.appcachecleaner.ui.compose

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.navigation.NavHostController
import com.github.bmx666.appcachecleaner.R
import com.github.bmx666.appcachecleaner.ui.compose.view.CenterAlignedTopAppBar
import com.github.bmx666.appcachecleaner.ui.compose.view.GoBackIconButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private data class CleanupCandidate(
    val id: String,
    val name: String,
    val file: DocumentFile,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val isLog: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JunkCleanerScreen(navController: NavHostController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var root by remember { mutableStateOf<DocumentFile?>(null) }
    var folderName by remember { mutableStateOf<String?>(null) }
    var candidates by remember { mutableStateOf<List<CleanupCandidate>>(emptyList()) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isWorking by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var resultMessage by remember { mutableStateOf<String?>(null) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (_: SecurityException) {
                // Some document providers grant access only for the current activity session.
            }
            root = DocumentFile.fromTreeUri(context, uri)
            folderName = root?.name ?: uri.lastPathSegment
            candidates = emptyList()
            selectedIds = emptySet()
            resultMessage = null
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.junk_confirm_delete_title)) },
            text = { Text(stringResource(R.string.junk_confirm_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        val selected = candidates.filter { it.id in selectedIds }
                        scope.launch {
                            isWorking = true
                            val deleted = withContext(Dispatchers.IO) {
                                selected.filter { it.file.delete() }.map { it.id }.toSet()
                            }
                            candidates = candidates.filterNot { it.id in deleted }
                            selectedIds = selectedIds - deleted
                            resultMessage = if (deleted.size == selected.size) {
                                context.getString(R.string.junk_deleted_count, deleted.size)
                            } else {
                                context.getString(R.string.junk_delete_failed)
                            }
                            isWorking = false
                        }
                    },
                ) { Text(stringResource(R.string.dlg_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.junk_title)) },
                navigationIcon = { GoBackIconButton(navController) },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text(
                text = stringResource(R.string.junk_intro),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { folderPicker.launch(null) },
                enabled = !isWorking,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.junk_pick_folder))
            }
            Text(
                text = folderName ?: stringResource(R.string.junk_folder_none),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    val selectedRoot = root ?: return@Button
                    scope.launch {
                        isWorking = true
                        resultMessage = null
                        try {
                            val result = scanCleanupCandidates(selectedRoot)
                            candidates = result
                            selectedIds = result.filterNot { it.isLog }.map { it.id }.toSet()
                        } catch (_: Exception) {
                            candidates = emptyList()
                            selectedIds = emptySet()
                            resultMessage = context.getString(R.string.junk_scan_failed)
                        } finally {
                            isWorking = false
                        }
                    }
                },
                enabled = root != null && !isWorking,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.junk_scan))
            }

            if (isWorking) {
                Spacer(Modifier.height(12.dp))
                CircularProgressIndicator()
            }

            resultMessage?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = MaterialTheme.colorScheme.primary)
            }

            if (candidates.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.junk_safe_section),
                    style = MaterialTheme.typography.titleMedium,
                )
                candidates.filterNot { it.isLog }.forEach { candidate ->
                    CandidateRow(
                        candidate = candidate,
                        checked = candidate.id in selectedIds,
                        onCheckedChange = { checked ->
                            selectedIds = if (checked) selectedIds + candidate.id
                            else selectedIds - candidate.id
                        },
                    )
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.junk_log_section),
                    style = MaterialTheme.typography.titleMedium,
                )
                candidates.filter { it.isLog }.forEach { candidate ->
                    CandidateRow(
                        candidate = candidate,
                        checked = candidate.id in selectedIds,
                        onCheckedChange = { checked ->
                            selectedIds = if (checked) selectedIds + candidate.id
                            else selectedIds - candidate.id
                        },
                    )
                }

                Button(
                    onClick = { showDeleteDialog = true },
                    enabled = selectedIds.isNotEmpty() && !isWorking,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                ) {
                    Text(stringResource(R.string.junk_delete_selected) + " (" + selectedIds.size + ")")
                }
            } else if (root != null && !isWorking && resultMessage == null) {
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.junk_no_results))
            }

            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(R.string.junk_scan_limit),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.junk_access_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CandidateRow(
    candidate: CleanupCandidate,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Column(modifier = Modifier.weight(1f)) {
            Text(candidate.name, style = MaterialTheme.typography.bodyMedium)
            val date = if (candidate.modifiedAt > 0L) {
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(candidate.modifiedAt))
            } else {
                "—"
            }
            Text(
                text = formatFileSize(candidate.sizeBytes) + " · " + date,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private suspend fun scanCleanupCandidates(root: DocumentFile): List<CleanupCandidate> =
    withContext(Dispatchers.IO) {
        val results = mutableListOf<CleanupCandidate>()
        var visitedEntries = 0
        val now = System.currentTimeMillis()
        val sevenDaysMs = 7L * 24L * 60L * 60L * 1000L
        val maxDepth = 4
        val maxEntries = 2_000
        val maxResults = 200

        fun visit(directory: DocumentFile, depth: Int) {
            if (depth > maxDepth || visitedEntries >= maxEntries || results.size >= maxResults) return
            val children = try {
                directory.listFiles()
            } catch (_: Exception) {
                emptyArray<DocumentFile>()
            }
            for (child in children) {
                if (visitedEntries++ >= maxEntries || results.size >= maxResults) break
                if (child.isDirectory) {
                    val name = child.name.orEmpty()
                    if (!name.equals("Android", ignoreCase = true) &&
                        !name.equals("DCIM", ignoreCase = true) &&
                        !name.equals("Pictures", ignoreCase = true) &&
                        !name.equals("Movies", ignoreCase = true)
                    ) {
                        visit(child, depth + 1)
                    }
                } else if (child.isFile) {
                    val name = child.name ?: continue
                    if (name.startsWith(".")) continue
                    val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    val modified = child.lastModified()
                    val isOldTemp = (extension == "tmp" || extension == "temp") &&
                        modified > 0L && now - modified >= sevenDaysMs
                    val isLog = extension == "log"
                    if (isOldTemp || isLog) {
                        results += CleanupCandidate(
                            id = child.uri.toString(),
                            name = name,
                            file = child,
                            sizeBytes = child.length().coerceAtLeast(0L),
                            modifiedAt = modified,
                            isLog = isLog,
                        )
                    }
                }
            }
        }

        visit(root, 0)
        results.sortedWith(compareBy<CleanupCandidate> { it.isLog }.thenByDescending { it.sizeBytes })
    }

private fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return bytes.toString() + " B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = -1
    while (value >= 1024.0 && unit < units.lastIndex) {
        value /= 1024.0
        unit++
    }
    return String.format(Locale.getDefault(), "%.1f %s", value, units[unit])
}
