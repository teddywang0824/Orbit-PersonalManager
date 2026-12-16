package com.orbit.personalmanager

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.personalmanager.backup.BackupViewModel
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What the device holds now, so the restore dialog can say what would be replaced. */
internal data class DataCounts(val items: Int, val activities: Int, val timerRunning: Boolean)

private val FileStamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")
private val ShownTime = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")

/**
 * Settings → 資料 → 本地備份與恢復. 建立備份 asks where to save a JSON file; 從備份恢復 opens a file,
 * checks it, and shows what it holds before anything is replaced (DAT-02, T31).
 */
@Composable
internal fun BackupOptions(current: DataCounts, restored: () -> Unit) {
    val activity = checkNotNull(LocalActivity.current as? ComponentActivity) { "Settings runs in MainActivity" }
    val model = remember(activity) { ViewModelProvider(activity)[BackupViewModel::class.java] }
    val state by model.state.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(model::export)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(model::inspect)
    }
    LaunchedEffect(state.restored) { if (state.restored > 0) restored() }
    OrbitBlock(spacing = 0.dp) {
        BackupAction(stringResource(R.string.backup_create), stringResource(R.string.backup_create_note), !state.busy) {
            model.clearStatus()
            save.launch("orbit-backup-${LocalDateTime.now().format(FileStamp)}.json")
        }
        SettingsRule()
        BackupAction(stringResource(R.string.backup_restore), stringResource(R.string.backup_restore_note), !state.busy) {
            model.clearStatus()
            open.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
        }
    }
    if (state.busy) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.backup_working), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
    state.status?.let { status ->
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(status.message), style = MaterialTheme.typography.bodyMedium,
                color = if (status.success) colors.primary else colors.error)
            status.detail?.let {
                Text(stringResource(R.string.backup_problem, it), style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
        }
    }
    Text(stringResource(R.string.backup_scope), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    state.preview?.let { preview ->
        val time = Instant.ofEpochMilli(preview.document.exportedAtMillis).atZone(ZoneId.systemDefault()).format(ShownTime)
        AlertDialog(
            onDismissRequest = model::cancelRestore,
            title = { Text(stringResource(R.string.backup_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.backup_confirm_file, time, preview.items, preview.activities))
                    Text(stringResource(R.string.backup_confirm_replace, current.items, current.activities))
                    Text(stringResource(R.string.backup_confirm_safety), style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant)
                    if (current.timerRunning) {
                        Text(stringResource(R.string.backup_timer_running), color = colors.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = model::restore, enabled = !current.timerRunning && !state.busy) {
                    Text(stringResource(R.string.backup_confirm_restore), color = colors.error)
                }
            },
            dismissButton = { TextButton(onClick = model::cancelRestore) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun BackupAction(title: String, note: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().selectable(false, enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, color = if (enabled) colors.primary else colors.onSurfaceVariant)
        Text(note, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}
