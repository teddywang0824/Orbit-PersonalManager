package com.orbit.personalmanager

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.orbit.personalmanager.data.RecommendationAction
import com.orbit.personalmanager.data.RecommendationFeedbackRepository
import com.orbit.personalmanager.data.ActivityDraft
import com.orbit.personalmanager.data.ActivityInputIssue
import com.orbit.personalmanager.data.ActivityMetric
import com.orbit.personalmanager.data.ActivitySession
import com.orbit.personalmanager.data.Intention
import com.orbit.personalmanager.data.IntentionDatabase
import com.orbit.personalmanager.data.TodayRepository
import com.orbit.personalmanager.data.activityDate
import com.orbit.personalmanager.data.activityMetric
import com.orbit.personalmanager.data.prepareActivity
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class ActivityEditorState(
    val id: String,
    val original: ActivitySession?,
    val recommendationReasons: List<String>? = null,
    val zone: ZoneId,
    val draft: ActivityDraft,
    val saving: Boolean = false,
    val issue: ActivityInputIssue? = null,
    val writeFailed: Boolean = false,
    /** Edited in place on the item's time tree instead of the bottom sheet (ADR 0012 §10). */
    val inline: Boolean = false,
)

class ActivityLogViewModel(application: Application) : AndroidViewModel(application) {
    private val db by lazy { IntentionDatabase.get(application) }
    private val clock = Clock.systemUTC()
    private val mutableEditor = MutableStateFlow<ActivityEditorState?>(null)
    internal val editor = mutableEditor.asStateFlow()

    fun log(item: Intention?, date: LocalDate, recommendationReasons: List<String>? = null) {
        if (mutableEditor.value?.saving == true) return
        mutableEditor.value = ActivityEditorState(
            id = UUID.randomUUID().toString(),
            original = null,
            recommendationReasons = recommendationReasons,
            zone = ZoneId.systemDefault(),
            draft = ActivityDraft(intentionId = item?.id, title = item?.title.orEmpty(), date = date.toString()),
        )
    }

    fun edit(session: ActivitySession) {
        if (mutableEditor.value?.saving == true) return
        mutableEditor.value = ActivityEditorState(
            id = session.id,
            original = session,
            zone = ZoneId.of(session.zoneId),
            draft = ActivityDraft.from(session),
        )
    }

    /** Same draft and save path as [edit]; only the surface differs. */
    fun editInline(session: ActivitySession) {
        if (mutableEditor.value?.saving == true) return
        mutableEditor.value = ActivityEditorState(
            id = session.id,
            original = session,
            zone = ZoneId.of(session.zoneId),
            draft = ActivityDraft.from(session),
            inline = true,
        )
    }

    private val mutableUndo = MutableStateFlow<ActivitySession?>(null)

    /** The record as it was before the last in-place save, offered for undo until the snackbar goes away. */
    internal val undo = mutableUndo.asStateFlow()

    internal fun undoInlineEdit() {
        val previous = mutableUndo.value ?: return
        mutableUndo.value = null
        viewModelScope.launch {
            try {
                if (db.activities().update(previous) == 1) refreshOrbitSurfaces(getApplication())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The edited record stays; nothing is lost.
            }
        }
    }

    internal fun clearUndo() {
        mutableUndo.value = null
    }

    internal fun change(draft: ActivityDraft) {
        val editing = mutableEditor.value ?: return
        if (!editing.saving) mutableEditor.value = editing.copy(draft = draft, issue = null, writeFailed = false)
    }

    internal fun dismiss() {
        if (mutableEditor.value?.saving != true) mutableEditor.value = null
    }

    internal suspend fun resolveMetric(id: Long?, date: LocalDate?, original: ActivitySession?): ActivityMetric? {
        val snapshot = activityMetric(id, original, policy = null)
        if (snapshot != null || id == null || date == null) return snapshot
        return activityMetric(id, original, TodayRepository(db).effectivePolicy(id, date))
    }

    internal fun save() {
        val editing = mutableEditor.value ?: return
        if (editing.saving) return
        performWrite(editing) {
            val draft = editing.draft
            val date = activityDate(draft.date)
            val metric = if (draft.progress.isBlank()) null else resolveMetric(draft.intentionId, date, editing.original)
            val preparation = prepareActivity(draft, editing.original, metric, editing.zone, editing.id, clock.millis())
            val record = preparation.session
            if (record == null) {
                mutableEditor.value = editing.copy(issue = preparation.issue)
                return@performWrite false
            }
            val dao = db.activities()
            val written = if (editing.original == null) {
                db.withTransaction {
                    if (dao.insert(record) == -1L) {
                        return@withTransaction dao.find(record.id)?.copy(createdAt = record.createdAt) == record
                    }
                    if (record.intentionId != null && editing.recommendationReasons != null) {
                        RecommendationFeedbackRepository(db).record(
                            record.intentionId, RecommendationAction.LOGGED_ACTIVITY, editing.recommendationReasons,
                        )
                    }
                    true
                }
            } else dao.update(record) == 1
            if (!written) mutableEditor.value = editing.copy(writeFailed = true)
            else if (editing.inline && editing.original != null) mutableUndo.value = editing.original
            written
        }
    }

    internal fun delete() {
        val editing = mutableEditor.value ?: return
        if (editing.saving || editing.original == null) return
        performWrite(editing) {
            val removed = db.activities().delete(editing.id) == 1
            if (!removed) mutableEditor.value = editing.copy(writeFailed = true)
            removed
        }
    }

    private fun performWrite(editing: ActivityEditorState, write: suspend () -> Boolean) {
        mutableEditor.value = editing.copy(saving = true, issue = null, writeFailed = false)
        viewModelScope.launch {
            val written = try {
                write()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableEditor.value = editing.copy(writeFailed = true)
                false
            }
            if (written) {
                mutableEditor.value = null
                refreshOrbitSurfaces(getApplication())
            }
        }
    }
}
