package com.jin.dynamicisland.manager

import com.jin.dynamicisland.model.IslandActivity
import com.jin.dynamicisland.model.PrivacyState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class IslandUiState(
    val activities: List<IslandActivity> = emptyList(),
    val transientToast: IslandActivity? = null,
    val activeIndex: Int = 0,
    val isExpanded: Boolean = false,
    val privacyState: PrivacyState = PrivacyState(),
    val offsetY: Int = 12,
    val petEnabled: Boolean = true,
    val petEmoji: String = "🐱"
) {
    /** Returns up to 3 Live Activities (iPhone 18 Pro style multitasking) */
    val visibleActivities: List<IslandActivity>
        get() = activities.take(3)

    val primaryActivity: IslandActivity?
        get() {
            if (transientToast != null) return transientToast
            val list = visibleActivities
            if (list.isEmpty()) return null
            val safeIndex = activeIndex.coerceIn(0, list.lastIndex)
            return list[safeIndex]
        }

    val satelliteActivities: List<IslandActivity>
        get() {
            if (transientToast != null) return emptyList()
            val list = visibleActivities
            if (list.size <= 1) return emptyList()
            val safeIndex = activeIndex.coerceIn(0, list.lastIndex)
            return list.filterIndexed { index, _ -> index != safeIndex }.take(2)
        }
}

object IslandStateManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var transientJob: Job? = null

    private val _uiState = MutableStateFlow(IslandUiState())
    val uiState: StateFlow<IslandUiState> = _uiState.asStateFlow()

    var mediaControlCallback: MediaControlCallback? = null

    interface MediaControlCallback {
        fun onPlayPause()
        fun onNext()
        fun onPrevious()
    }

    fun upsertActivity(activity: IslandActivity) {
        if (activity.isTransient) {
            showTransient(activity)
            return
        }
        val current = _uiState.value.activities.toMutableList()
        val idx = current.indexOfFirst { it.id == activity.id }
        if (idx >= 0) {
            current[idx] = activity
        } else {
            current.add(0, activity)
        }
        val sorted = current.sortedWith(
            compareByDescending<IslandActivity> { it.priority }
                .thenByDescending { it.timestamp }
        )
        _uiState.value = _uiState.value.copy(
            activities = sorted,
            activeIndex = _uiState.value.activeIndex.coerceIn(0, (sorted.take(3).size - 1).coerceAtLeast(0))
        )
    }

    fun removeActivity(id: String) {
        val updated = _uiState.value.activities.filterNot { it.id == id }
        val newExpanded = if (updated.isEmpty()) false else _uiState.value.isExpanded
        _uiState.value = _uiState.value.copy(
            activities = updated,
            activeIndex = 0,
            isExpanded = newExpanded
        )
    }

    fun clearSimulationActivities() {
        val updated = _uiState.value.activities.filterNot { it.id.startsWith("sim_") }
        _uiState.value = _uiState.value.copy(
            activities = updated,
            transientToast = null,
            activeIndex = 0,
            isExpanded = false
        )
    }

    fun showTransient(activity: IslandActivity) {
        transientJob?.cancel()
        _uiState.value = _uiState.value.copy(transientToast = activity)
        transientJob = scope.launch {
            delay(activity.transientDurationMs)
            _uiState.value = _uiState.value.copy(transientToast = null)
        }
    }

    fun setExpanded(expanded: Boolean) {
        _uiState.value = _uiState.value.copy(isExpanded = expanded)
    }

    fun cycleActivity(delta: Int) {
        val count = _uiState.value.visibleActivities.size
        if (count <= 1) return
        val next = (_uiState.value.activeIndex + delta + count) % count
        _uiState.value = _uiState.value.copy(activeIndex = next)
    }

    fun selectActivityById(id: String) {
        val idx = _uiState.value.visibleActivities.indexOfFirst { it.id == id }
        if (idx >= 0) {
            _uiState.value = _uiState.value.copy(activeIndex = idx)
        }
    }

    fun updatePrivacy(
        micActive: Boolean? = null,
        cameraActive: Boolean? = null,
        screenRecordingActive: Boolean? = null
    ) {
        val prev = _uiState.value.privacyState
        _uiState.value = _uiState.value.copy(
            privacyState = prev.copy(
                micActive = micActive ?: prev.micActive,
                cameraActive = cameraActive ?: prev.cameraActive,
                screenRecordingActive = screenRecordingActive ?: prev.screenRecordingActive
            )
        )
    }

    fun updateAppearance(offsetY: Int, petEnabled: Boolean, petEmoji: String) {
        _uiState.value = _uiState.value.copy(
            offsetY = offsetY,
            petEnabled = petEnabled,
            petEmoji = petEmoji
        )
    }
}
