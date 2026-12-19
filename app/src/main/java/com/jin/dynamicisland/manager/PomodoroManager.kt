package com.jin.dynamicisland.manager

import com.jin.dynamicisland.R
import com.jin.dynamicisland.model.ActivityType
import com.jin.dynamicisland.model.IslandActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object PomodoroManager {
    private const val ACTIVITY_ID = "builtin_pomodoro"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var timerJob: Job? = null

    fun start(durationMinutes: Int = 25) {
        stop()
        val totalSeconds = durationMinutes * 60
        timerJob = scope.launch {
            for (remaining in totalSeconds downTo 0) {
                val mins = remaining / 60
                val secs = remaining % 60
                val formatted = String.format("%02d:%02d", mins, secs)
                val progress = (((totalSeconds - remaining).toFloat() / totalSeconds) * 100).toInt()
                IslandStateManager.upsertActivity(
                    IslandActivity(
                        id = ACTIVITY_ID,
                        type = ActivityType.POMODORO,
                        title = "番茄鐘專注中",
                        subtitle = "剩餘 $formatted • 保持專心！",
                        rightText = formatted,
                        iconRes = R.drawable.ic_timer,
                        progress = progress,
                        maxProgress = 100,
                        priority = 85
                    )
                )
                if (remaining == 0) {
                    IslandStateManager.showTransient(
                        IslandActivity(
                            id = "pomodoro_done",
                            type = ActivityType.POMODORO,
                            title = "番茄鐘完成！",
                            subtitle = "休息 5 分鐘吧",
                            rightText = "完成",
                            iconRes = R.drawable.ic_timer,
                            isTransient = true,
                            transientDurationMs = 5000L
                        )
                    )
                    IslandStateManager.removeActivity(ACTIVITY_ID)
                }
                delay(1000L)
            }
        }
    }

    fun stop() {
        timerJob?.cancel()
        timerJob = null
        IslandStateManager.removeActivity(ACTIVITY_ID)
    }
}
