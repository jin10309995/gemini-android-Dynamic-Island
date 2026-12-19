package com.jin.dynamicisland.manager

import com.jin.dynamicisland.R
import com.jin.dynamicisland.model.ActivityType
import com.jin.dynamicisland.model.IslandActivity
import java.util.Calendar

object ScheduleManager {
    private const val ACTIVITY_ID = "builtin_schedule"

    data class ClassSlot(val startHour: Int, val startMin: Int, val subject: String, val room: String)

    // Default sample timetable (can be extended to JSON editor)
    private val weekdaySlots = listOf(
        ClassSlot(8, 20, "國文課", "教室"),
        ClassSlot(9, 15, "數學課", "教室"),
        ClassSlot(10, 15, "英文課", "教室"),
        ClassSlot(11, 10, "自然課", "實驗室"),
        ClassSlot(13, 15, "社會課", "教室"),
        ClassSlot(14, 15, "資訊科技", "電腦教室"),
        ClassSlot(15, 15, "音樂課", "音樂教室")
    )

    fun showCurrentOrNextClass() {
        val now = Calendar.getInstance()
        val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val next = weekdaySlots.firstOrNull { (it.startHour * 60 + it.startMin) >= nowMinutes }
            ?: weekdaySlots.first()
        val timeStr = String.format("%02d:%02d", next.startHour, next.startMin)
        IslandStateManager.upsertActivity(
            IslandActivity(
                id = ACTIVITY_ID,
                type = ActivityType.SCHEDULE,
                title = "課表：${next.subject}",
                subtitle = "$timeStr • 地點：${next.room}",
                rightText = timeStr,
                iconRes = R.drawable.ic_schedule,
                priority = 65
            )
        )
    }
}
