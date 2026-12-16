package com.orbit.personalmanager.backup

import android.app.Application
import android.database.SQLException
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.personalmanager.R
import com.orbit.personalmanager.refreshOrbitSurfaces
import com.orbit.personalmanager.reminder.ReminderPlatform
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A checked backup waiting for the user's confirmation. Nothing has been written yet. */
internal data class RestorePreview(
    val document: BackupDocument,
    val items: Int,
    val activities: Int,
)

/** The result line shown in the backup sheet; [detail] is the file's problem when one was found. */
internal data class BackupStatus(val message: Int, val detail: String? = null, val success: Boolean = false)

internal data class BackupUiState(
    val busy: Boolean = false,
    val preview: RestorePreview? = null,
    val status: BackupStatus? = null,
    /** Counts up after each successful restore, so the screen can re-read settings kept outside the database. */
    val restored: Int = 0,
)

internal class BackupViewModel(application: Application) : AndroidViewModel(application) {
    private val store = BackupStore(application)
    private val mutableState = MutableStateFlow(BackupUiState())
    val state = mutableState.asStateFlow()

    fun export(uri: Uri) = run {
        store.write(store.export(), uri)
        BackupStatus(R.string.backup_saved, success = true)
    }

    fun inspect(uri: Uri) = run {
        val document = store.read(uri)
        mutableState.update {
            it.copy(preview = RestorePreview(document, document.rowCount("intentions"), document.rowCount("activity_sessions")))
        }
        null
    }

    fun cancelRestore() = mutableState.update { it.copy(preview = null) }

    fun restore() {
        val preview = mutableState.value.preview ?: return
        run {
            val previous = store.currentIntentionIds()
            when (store.restore(preview.document)) {
                RestoreResult.TIMER_RUNNING -> BackupStatus(R.string.backup_timer_running)
                RestoreResult.RESTORED -> {
                    val app = getApplication<Application>()
                    previous.forEach { ReminderPlatform(app).cancel(it) }
                    refreshOrbitSurfaces(app)
                    mutableState.update { it.copy(preview = null, restored = it.restored + 1) }
                    BackupStatus(R.string.backup_restored, success = true)
                }
            }
        }
    }

    fun clearStatus() = mutableState.update { it.copy(status = null) }

    /** Runs [work] off the main thread; a returned status replaces the current one, null keeps it. */
    private fun run(work: () -> BackupStatus?) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, status = null) }
        viewModelScope.launch {
            val status = try {
                withContext(Dispatchers.IO) { work() }
            } catch (error: BackupFormatException) {
                BackupStatus(if (error.newer) R.string.backup_newer else R.string.backup_invalid, error.message)
            } catch (_: IOException) {
                BackupStatus(R.string.backup_file_failed)
            } catch (_: SecurityException) {
                BackupStatus(R.string.backup_file_failed)
            } catch (_: SQLException) {
                BackupStatus(R.string.backup_restore_failed)
            } catch (_: IllegalStateException) {
                BackupStatus(R.string.backup_restore_failed)
            }
            mutableState.update { it.copy(busy = false, status = status ?: it.status) }
        }
    }
}
