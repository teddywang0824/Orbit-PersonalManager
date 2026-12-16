package com.orbit.personalmanager

import android.app.Application
import android.database.sqlite.SQLiteException
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.personalmanager.data.ClearResult
import com.orbit.personalmanager.data.ClearScope
import com.orbit.personalmanager.data.ActivitySession
import com.orbit.personalmanager.data.DailyItem
import com.orbit.personalmanager.data.DeleteResult
import com.orbit.personalmanager.reminder.ReminderPlatform
import com.orbit.personalmanager.data.Disposition
import com.orbit.personalmanager.data.Intention
import com.orbit.personalmanager.data.IntentionDatabase
import com.orbit.personalmanager.data.IntentionRepository
import com.orbit.personalmanager.data.IntentionStatus
import com.orbit.personalmanager.data.PolicyEntity
import com.orbit.personalmanager.data.TodayRepository
import com.orbit.personalmanager.data.TrackingMode
import androidx.room.withTransaction
import com.orbit.personalmanager.data.RecommendationAction
import com.orbit.personalmanager.data.RecommendationFeedbackRepository
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class IntentionScreenState(
    val title: String = "",
    val intentions: List<Intention>? = null,
    val readFailed: Boolean = false,
    val sessions: List<ActivitySession> = emptyList(),
    val activitiesFailed: Boolean = false,
    val activitiesLoaded: Boolean = false,
    val createdId: Long? = null,
    val saving: Boolean = false,
    @param:StringRes val saveMessage: Int? = null,
    val edit: TitleEdit? = null,
    val management: ManagementState = ManagementState(),
)

data class ManagementState(
    val id: Long? = null,
    val policy: PolicyEntity? = null,
    /** The tracking and schedule settings today's list uses, which differ from [policy] while a change waits for tomorrow. */
    val todayPolicy: PolicyEntity? = null,
    val details: Boolean = false,
    val busy: Boolean = false,
    val failed: Boolean = false,
)

data class TitleEdit(
    val id: Long,
    val draft: String,
    val saving: Boolean = false,
    @param:StringRes val error: Int? = null,
)

class IntentionViewModel(application: Application) : AndroidViewModel(application) {
    private val feedback = RecommendationFeedbackRepository(IntentionDatabase.get(application))
    private val recommendationDao = IntentionDatabase.get(application).recommendations()
    internal val snapshots = recommendationDao.observeDailySnapshots()
    internal val recommendationPolicies = recommendationDao.observePolicies()

    /**
     * Exposure days and the latest recommendation action per item, for the exposure penalty. Best effort:
     * if either cannot be read, recommendations are ranked without a penalty instead of failing.
     */
    internal val exposureHistory: kotlinx.coroutines.flow.Flow<ExposureHistory> = kotlinx.coroutines.flow.combine(
        recommendationDao.observeExposures(), recommendationDao.observeLastFeedback(),
    ) { exposures, touches ->
        val zone = java.time.ZoneId.systemDefault()
        ExposureHistory(
            exposures.groupBy({ it.intentionId }, { java.time.LocalDate.parse(it.localDate) }).mapValues { it.value.toSet() },
            touches.associate { it.intentionId to com.orbit.personalmanager.data.logicalDate(it.occurredAtMillis, zone) },
        )
    }.catch { emit(ExposureHistory()) }

    private val recordedExposures = java.util.Collections.synchronizedSet(HashSet<Pair<java.time.LocalDate, Long>>())

    /** A recommendation card stayed on screen; stored once per item and day, never shown as an error. */
    internal fun recordExposure(date: java.time.LocalDate, id: Long) {
        if (!recordedExposures.add(date to id)) return
        viewModelScope.launch {
            try {
                feedback.recordExposure(date, id)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                recordedExposures.remove(date to id)
            }
        }
    }

    /**
     * IDs whose current tracking mode is Completion. Checking off is a lifecycle action, so it follows the
     * saved setting at once rather than the daily version, which only changes tomorrow.
     */
    internal val oneOffIds = recommendationPolicies
        .map { list -> list.filter { it.trackingMode == TrackingMode.COMPLETION }.map { it.intentionId }.toSet() }
        .catch { failure ->
            if (failure !is SQLiteException && failure !is IllegalStateException) throw failure
            emit(emptySet())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** Importance set in each item's recommendation settings, for sorting the item list; unset items are absent. */
    internal val importanceById = recommendationPolicies
        .map { list -> list.mapNotNull { policy -> policy.recommendationImportance?.let { policy.intentionId to it } }.toMap() }
        .catch { failure ->
            if (failure !is SQLiteException && failure !is IllegalStateException) throw failure
            emit(emptyMap())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    internal fun addRecommendation(date: LocalDate, item: Recommendation) = writeToday(date) {
        feedback.addToToday(date, item.intention.id, item.codes())
    }

    internal fun snoozeRecommendation(date: LocalDate, item: Recommendation, days: Long) = writeToday(date) {
        feedback.snooze(date, item.intention.id, date.plusDays(days - 1), item.codes())
    }

    internal fun review(item: Recommendation) {
        viewModelScope.launch {
            try {
                feedback.record(item.intention.id, RecommendationAction.REVIEWED, item.codes())
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                showTodayMessage(R.string.review_write_failed)
            }
        }
    }

    private val repository = IntentionRepository(IntentionDatabase.get(application).intentions())
    private val policies = IntentionDatabase.get(application).policies()
    private val todayRepository = TodayRepository(IntentionDatabase.get(application))
    private val activities = IntentionDatabase.get(application).activities()
    private var activityObservation: Job? = null
    private val mutableState = MutableStateFlow(IntentionScreenState())
    val state = mutableState.asStateFlow()

    private val mutableToday = MutableStateFlow(TodayScreenState(todayRepository.date()))
    val today = mutableToday.asStateFlow()
    private var todayObservation: Job? = null
    private var summaryObservation: Job? = null
    private val mutableSummaries = MutableStateFlow<Map<Long, IntentionSummary>?>(emptyMap())
    internal val summaries = mutableSummaries.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun refreshSummaries() {
        summaryObservation?.cancel()
        val date = today.value.date
        mutableSummaries.value = emptyMap()
        summaryObservation = viewModelScope.launch {
            try {
                // Daily policy edits take effect tomorrow. Load once for this local date.
                val versions = policies.effectiveVersions(date.toString())
                state.map { screen ->
                    screen.intentions.orEmpty() to screen.sessions.takeIf {
                        screen.activitiesLoaded && !screen.activitiesFailed
                    }
                }.distinctUntilChanged().mapLatest { (items, sessions) ->
                    if (sessions == null) emptyMap()
                    else withContext(Dispatchers.Default) {
                        intentionSummaries(date, items, versions, sessions)
                    }
                }.collect { mutableSummaries.value = it }
            } catch (failure: Exception) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                if (failure !is SQLiteException && failure !is IllegalStateException) throw failure
                mutableSummaries.value = null
            }
        }
    }

    init {
        observeIntentions()
        observeActivities()
        refreshToday()
    }

    fun observeActivities() {
        activityObservation?.cancel()
        activityObservation = viewModelScope.launch {
            activities.observeAll()
                .catch { failure ->
                    if (failure !is SQLiteException && failure !is IllegalStateException) throw failure
                    mutableState.update { it.copy(activitiesFailed = true) }
                }
                .collect { sessions ->
                    mutableState.update { it.copy(sessions = sessions, activitiesLoaded = true, activitiesFailed = false) }
                }
        }
    }

    fun decisions(id: Long, date: LocalDate) = todayRepository.observeDecisions(date, id)

    fun nextDayStartMillis(): Long = todayRepository.nextDayStartMillis()

    fun refreshToday() {
        val date = todayRepository.date()
        if (date == mutableToday.value.date && todayObservation?.isActive == true) return
        todayObservation?.cancel()
        mutableToday.update { TodayScreenState(date) }
        refreshSummaries()
        todayObservation = viewModelScope.launch {
            todayRepository.observeDays(date)
                .catch { failure ->
                    if (failure !is SQLiteException && failure !is IllegalStateException) throw failure
                    mutableToday.update { it.copy(readFailed = true) }
                }
                .collect { days ->
                    mutableToday.update { it.copy(days = days) }
                }
        }
    }

    fun setTodayMembership(date: LocalDate, id: Long, included: Boolean) = writeToday(date) {
        todayRepository.setMembership(date, id, included)
    }

    fun decide(date: LocalDate, item: DailyItem, to: Disposition, reason: String?) = writeToday(date) {
        todayRepository.decide(date, item.intention.id, item.disposition, to, reason)
    }

    fun unmuteReminder(date: LocalDate, id: Long) = writeToday(date) {
        if (todayRepository.date() != date) return@writeToday false
        IntentionDatabase.get(getApplication()).reminders().unmute(id, date.toString())
        true
    }

    private fun writeToday(date: LocalDate, write: suspend () -> Boolean) {
        if (mutableToday.value.writing) return
        mutableToday.update { it.copy(writing = true, message = null) }
        viewModelScope.launch {
            try {
                if (write()) {
                    refreshOrbitSurfaces(getApplication())
                } else {
                    refreshToday()
                    showTodayMessage(if (todayRepository.date() != date) R.string.today_date_changed else R.string.today_update_failed)
                }
            } catch (_: SQLiteException) {
                showTodayMessage(R.string.today_update_failed)
            } catch (_: IllegalStateException) {
                showTodayMessage(R.string.today_update_failed)
            } finally {
                mutableToday.update { it.copy(writing = false) }
            }
        }
    }

    private fun showTodayMessage(@StringRes message: Int) {
        mutableToday.update { it.copy(message = message) }
    }

    fun changeTitle(title: String) {
        mutableState.update { current ->
            if (current.saving) current else current.copy(title = title, saveMessage = null)
        }
    }

    /** [oneOff] only presets the Completion tracking mode so the item can be checked off from lists. */
    fun saveTitle(oneOff: Boolean = false) {
        val current = mutableState.value
        if (current.saving || current.title.isBlank()) return

        mutableState.update { it.copy(saving = true, saveMessage = null) }
        viewModelScope.launch {
            try {
                val id = IntentionDatabase.get(getApplication()).withTransaction {
                    repository.create(current.title).also { id ->
                        if (oneOff) policies.save(PolicyEntity(id, trackingMode = TrackingMode.COMPLETION), todayRepository.date())
                    }
                }
                mutableState.update { it.copy(title = "", createdId = id, saveMessage = R.string.intention_saved) }
            } catch (_: SQLiteException) {
                showSaveFailure()
            } catch (_: IllegalStateException) {
                showSaveFailure()
            } finally {
                mutableState.update { it.copy(saving = false) }
            }
        }
    }

    fun clearCaptureResult() {
        mutableState.update { it.copy(createdId = null, saveMessage = null) }
    }

    fun editTitle(edit: TitleEdit?) {
        mutableState.update { current ->
            if (current.edit?.saving == true) current else current.copy(edit = edit)
        }
    }

    fun saveEdit() {
        val edit = mutableState.value.edit ?: return
        if (edit.saving || edit.draft.isBlank()) return
        mutableState.update { it.copy(edit = edit.copy(saving = true, error = null)) }
        viewModelScope.launch {
            val error = try {
                if (repository.rename(edit.id, edit.draft)) null else R.string.intention_unavailable
            } catch (_: SQLiteException) {
                R.string.intention_save_failed
            } catch (_: IllegalStateException) {
                R.string.intention_save_failed
            }
            mutableState.update { it.copy(edit = error?.let { message -> edit.copy(error = message) }) }
            if (error == null) refreshOrbitSurfaces(getApplication())
        }
    }

    fun dismissManagement() = manage(ManagementState())

    private fun manage(next: ManagementState) {
        mutableState.update { it.copy(management = next) }
    }

    fun openDetailsEditor(id: Long) = manage(ManagementState(id, details = true))

    fun openPolicies(id: Long) {
        val loading = ManagementState(id, busy = true)
        manage(loading)
        viewModelScope.launch {
            val loaded = try {
                val policy = policies.observe(id).first() ?: PolicyEntity(id)
                policy to todayRepository.effectivePolicy(id, todayRepository.date())
            } catch (_: SQLiteException) {
                null
            } catch (_: IllegalStateException) {
                null
            }
            if (state.value.management === loading) {
                manage(ManagementState(id, policy = loaded?.first, todayPolicy = loaded?.second, failed = loaded == null))
            }
        }
    }

    fun savePolicies(policy: PolicyEntity, applyToday: Boolean) = writeChange(policy.intentionId, refreshWidget = true) {
        todayRepository.savePolicy(policy, applyToday)
        true
    }

    /** A changed deadline can move or remove its reminder, so reminders are rescheduled after saving. */
    fun saveDetails(id: Long, description: String, tags: List<String>, related: List<Long>, deadline: java.time.LocalDate?) =
        writeChange(id, refreshWidget = true) { repository.updateDetails(id, description, tags, related, deadline) }

    fun changeStatus(item: Intention, to: IntentionStatus) = writeChange(item.id, refreshWidget = true) {
        repository.changeStatus(item.id, item.status, to)
    }

    fun complete(item: Intention, outcome: String) = writeChange(item.id, refreshWidget = true) {
        repository.complete(item.id, item.status, outcome)
    }

    private val mutableQuickCompleted = MutableStateFlow<Intention?>(null)

    /** The item last checked off from a list, offered for undo until the snackbar goes away. */
    val quickCompleted = mutableQuickCompleted.asStateFlow()

    /** One-tap completion for one-off items; keeps any outcome written earlier. */
    fun quickComplete(item: Intention) = writeChange(item.id, refreshWidget = true) {
        repository.complete(item.id, item.status, item.outcome).also { if (it) mutableQuickCompleted.value = item }
    }

    /** Undo reopens the item; reopening clears completed_at, which a brand-new completion just set. */
    fun undoQuickComplete(item: Intention) {
        mutableQuickCompleted.value = null
        changeStatus(item.copy(status = IntentionStatus.COMPLETED), IntentionStatus.ACTIVE)
    }

    fun clearQuickCompleted() {
        mutableQuickCompleted.value = null
    }

    /**
     * Bulk cleanup of completed one-off items, in one transaction. Activities are kept regardless, so an
     * activity logged after the list was shown is never lost; a running timer aborts the whole batch.
     */
    fun deleteFinished(items: List<Intention>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val db = IntentionDatabase.get(getApplication())
            val deleted = try {
                db.withTransaction {
                    items.map { db.deletion().deletePermanently(it.id, keepActivities = true) }.also { results ->
                        if (results.any { it == DeleteResult.TIMER_RUNNING }) throw IllegalStateException("Timer running")
                    }.count { it == DeleteResult.DELETED }
                }
            } catch (_: SQLiteException) {
                null
            } catch (_: IllegalStateException) {
                null
            }
            if (deleted == null) {
                showTodayMessage(R.string.management_failed)
                return@launch
            }
            val platform = ReminderPlatform(getApplication())
            items.forEach { platform.cancel(it.id) }
            refreshOrbitSurfaces(getApplication())
            mutableCleanupCount.value = deleted
        }
    }

    private val mutableDataMessage = MutableStateFlow<Int?>(null)
    /** A one-off line for Settings after clearing data or changing a tag. */
    val dataMessage = mutableDataMessage.asStateFlow()

    fun clearDataMessage() {
        mutableDataMessage.value = null
    }

    /** Settings → 資料, after the typed and the final confirmation. */
    fun clearData(scope: ClearScope) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val dao = IntentionDatabase.get(app).deletion()
            val result = try {
                val ids = if (scope == ClearScope.EVERYTHING) dao.allIntentionIds() else emptyList()
                dao.clear(scope).also { if (it == ClearResult.CLEARED) ids.forEach { ReminderPlatform(app).cancel(it) } }
            } catch (_: SQLiteException) {
                null
            } catch (_: IllegalStateException) {
                null
            }
            mutableDataMessage.value = when (result) {
                ClearResult.CLEARED -> {
                    refreshOrbitSurfaces(app)
                    refreshSummaries()
                    if (scope == ClearScope.EVERYTHING) R.string.clear_done_all else R.string.clear_done_activities
                }
                ClearResult.TIMER_RUNNING -> R.string.clear_timer_running
                null -> R.string.management_failed
            }
        }
    }

    /** Settings → 標籤: rename a tag on every item, or remove it when [to] is null. */
    fun changeTag(from: String, to: String?) {
        val name = to?.trim()
        // A blank new name is not a removal; removal is asked for explicitly with null.
        if (to != null && (name.isNullOrEmpty() || name == from)) return
        viewModelScope.launch {
            val saved = try {
                IntentionDatabase.get(getApplication()).deletion().changeTag(from, name)
                true
            } catch (_: SQLiteException) {
                false
            } catch (_: IllegalStateException) {
                false
            }
            if (!saved) mutableDataMessage.value = R.string.management_failed
        }
    }

    private val mutableCleanupCount = MutableStateFlow<Int?>(null)
    val cleanupCount = mutableCleanupCount.asStateFlow()

    fun clearCleanupCount() {
        mutableCleanupCount.value = null
    }

    /** Permanent delete after explicit confirmation; [onDeleted] runs only once the transaction commits. */
    fun delete(item: Intention, keepActivities: Boolean, onDeleted: () -> Unit) {
        viewModelScope.launch {
            val result = try {
                IntentionDatabase.get(getApplication()).deletion().deletePermanently(item.id, keepActivities)
            } catch (_: SQLiteException) {
                null
            } catch (_: IllegalStateException) {
                null
            }
            when (result) {
                DeleteResult.DELETED -> {
                    // The reminder engine no longer sees this ID, so clear any notification still on screen.
                    ReminderPlatform(getApplication()).cancel(item.id)
                    refreshOrbitSurfaces(getApplication())
                    onDeleted()
                }
                DeleteResult.TIMER_RUNNING -> showTodayMessage(R.string.delete_timer_running)
                DeleteResult.NOT_FOUND, null -> showTodayMessage(R.string.management_failed)
            }
        }
    }

    private fun writeChange(id: Long, refreshWidget: Boolean = false, write: suspend () -> Boolean) {
        val previous = state.value.management
        if (previous.busy) return
        val pending = previous.copy(id = id, busy = true, failed = false)
        manage(pending)
        viewModelScope.launch {
            val saved = try {
                write()
            } catch (_: SQLiteException) {
                false
            } catch (_: IllegalStateException) {
                false
            }
            if (state.value.management === pending) {
                manage(if (saved) ManagementState() else pending.copy(busy = false, failed = true))
            }
            if (saved && refreshWidget) refreshOrbitSurfaces(getApplication())
        }
    }

    fun retryRead() {
        if (mutableState.value.readFailed) {
            mutableState.update { it.copy(readFailed = false) }
            observeIntentions()
        }
    }

    private fun observeIntentions() {
        viewModelScope.launch {
            repository.observeAll()
                .catch { failure ->
                    if (failure !is SQLiteException && failure !is IllegalStateException) throw failure
                    mutableState.update { it.copy(readFailed = true) }
                }
                .collect { intentions ->
                    mutableState.update { it.copy(intentions = intentions) }
                }
        }
    }

    private fun showSaveFailure() {
        mutableState.update { it.copy(saveMessage = R.string.intention_save_failed) }
    }
}

data class TodayScreenState(
    val date: LocalDate,
    val days: List<DailyItem>? = null,
    val readFailed: Boolean = false,
    val writing: Boolean = false,
    @param:StringRes val message: Int? = null,
)

internal data class ExposureHistory(
    val shownOn: Map<Long, Set<java.time.LocalDate>> = emptyMap(),
    val lastFeedback: Map<Long, java.time.LocalDate> = emptyMap(),
)
