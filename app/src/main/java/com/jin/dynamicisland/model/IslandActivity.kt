package com.jin.dynamicisland.model

import android.app.PendingIntent
import android.graphics.Bitmap
import androidx.annotation.DrawableRes

enum class ActivityType {
    MEDIA,
    CALL,
    RECORDER,
    TIMER,
    POMODORO,
    SCHEDULE,
    NAVIGATION,
    DELIVERY_RIDE,
    SPORTS,
    SYSTEM_CHARGING,
    SYSTEM_LOW_BATTERY,
    SYSTEM_BLUETOOTH,
    SYSTEM_HOTSPOT,
    SYSTEM_RINGER,
    SYSTEM_QUICK_SHARE,
    SYSTEM_UNLOCK,
    SYSTEM_PAYMENT
}

data class IslandActivity(
    val id: String,
    val type: ActivityType,
    val title: String,
    val subtitle: String = "",
    val rightText: String = "",
    @DrawableRes val iconRes: Int,
    val artwork: Bitmap? = null,
    val progress: Int = -1,
    val maxProgress: Int = 100,
    val priority: Int = 50,
    val isTransient: Boolean = false,
    val transientDurationMs: Long = 3500L,
    val pendingIntent: PendingIntent? = null,
    val isPlaying: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

data class PrivacyState(
    val micActive: Boolean = false,
    val cameraActive: Boolean = false,
    val screenRecordingActive: Boolean = false
) {
    val hasAnyActive: Boolean
        get() = micActive || cameraActive || screenRecordingActive
}
