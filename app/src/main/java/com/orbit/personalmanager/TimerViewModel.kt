package com.orbit.personalmanager

import android.app.Application
import android.database.sqlite.SQLiteException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.orbit.personalmanager.data.RecommendationAction
import com.orbit.personalmanager.data.RecommendationFeedbackRepository
import com.orbit.personalmanager.data.Intention
import com.orbit.personalmanager.data.IntentionDatabase
import com.orbit.personalmanager.data.TimerEntity
import com.orbit.personalmanager.data.TimerRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

internal data class TimerPanel(val requested: Intention?)
internal enum class TimerLoadStatus { LOADING, READY, FAILED }

internal class TimerViewModel(application: Application) : AndroidViewModel(application) {
    private val clock = AndroidTimerClock(application)
    private val db = IntentionDatabase.get(application)
    private val repository = TimerRepository(db, clock::sample)
    private val expiry = TimerExpiry(application, clock)
    private val refreshCount = MutableStateFlow(0)
    private val current = MutableStateFlow<TimerEntity?>(null)
    private val displayed = MutableStateFlow<TimerPanel?>(null)
    private val loadStatus = MutableStateFlow(TimerLoadStatus.LOADING)
    private val operating = MutableStateFlow(false)
    private val operationFailed = MutableStateFlow(false)

    val timer: StateFlow<TimerEntity?> = current.asStateFlow()
    val panel = displayed.asStateFlow()
    val status = loadStatus.asStateFlow()
    val busy = operating.asStateFlow()
    val failed = operationFailed.asStateFlow()

    init {
        viewModelScope.launch {
            refreshCount.collectLatest {
                loadStatus.value = TimerLoadStatus.LOADING
                repository.observe()
                    .catch { failure ->
                        if (!failure.isStorageFailure()) throw failure
                        loadStatus.value = TimerLoadStatus.FAILED
                    }
                    .collect { active ->
                        current.value = active
                        loadStatus.value = TimerLoadStatus.READY
                        refreshAlarm()
                    }
            }
        }
    }

    fun open(item: Intention?) {
        operationFailed.value = false
        if (displayed.value == null) displayed.value = TimerPanel(item)
    }

    // An explicit play tap starts a stopwatch. If a timer exists, simply reveal it.
    fun play(item: Intention, reasons: List<String>? = null) {
        open(item)
        if (current.value == null && loadStatus.value == TimerLoadStatus.READY) {
            operate {
                db.withTransaction {
                    repository.start(item.id, item.title, null)
                    if (reasons != null) {
                        RecommendationFeedbackRepository(db).record(item.id, RecommendationAction.STARTED_ACTIVITY, reasons)
                    }
                }
            }
        }
    }

    fun close() {
        if (!operating.value) displayed.value = null
    }

    fun retry() {
        refreshCount.value += 1
    }

    fun start(item: Intention?, title: String, plannedSeconds: Long?) = operate {
        repository.start(item?.id, item?.title ?: title, plannedSeconds)
    }

    fun pause(id: String) = operate { repository.pause(id) }

    fun resume(id: String) = operate { repository.resume(id) }

    fun stop(id: String) = operate(closeOnSuccess = true) {
        if (repository.stop(id)) refreshOrbitSurfaces(getApplication())
    }

    fun discard(id: String) = operate(closeOnSuccess = true) {
        repository.discard(id)
    }

    fun refreshAlarm() {
        viewModelScope.launch {
            try {
                expiry.synchronize(repository)
            } catch (failure: Exception) {
                if (!failure.isStorageFailure() && failure !is SecurityException) throw failure
                // Countdown remains available in the app if Android or storage rejects the alarm.
            }
        }
    }

    private fun operate(closeOnSuccess: Boolean = false, action: suspend () -> Unit) {
        if (operating.value) return
        operating.value = true
        operationFailed.value = false
        viewModelScope.launch {
            try {
                action()
                if (closeOnSuccess) displayed.value = null
            } catch (failure: Exception) {
                if (!failure.isStorageFailure() && failure !is IllegalArgumentException) throw failure
                operationFailed.value = true
            } finally {
                operating.value = false
            }
        }
    }

    private fun Throwable.isStorageFailure() = this !is CancellationException &&
        (this is SQLiteException || this is IllegalStateException)
}
