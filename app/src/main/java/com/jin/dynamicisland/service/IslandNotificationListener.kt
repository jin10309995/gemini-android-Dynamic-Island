package com.jin.dynamicisland.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.jin.dynamicisland.R
import com.jin.dynamicisland.manager.IslandStateManager
import com.jin.dynamicisland.model.ActivityType
import com.jin.dynamicisland.model.IslandActivity

/**
 * Listens to active MediaSessions and ongoing notifications to power:
 * - Music controls (album art, play/pause, next/prev)
 * - Calls & Voice Recorder
 * - Clock Timers
 * - Google Maps Navigation
 * - Delivery / Ride-hailing / Sports live notifications
 * - Quick Share (AirDrop alternative) & Wallet payment confirmation
 */
class IslandNotificationListener : NotificationListenerService(),
    IslandStateManager.MediaControlCallback {

    private var mediaSessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null

    private val mediaCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            pushMediaState()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            pushMediaState()
        }
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        attachPrimaryController(controllers)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        IslandStateManager.mediaControlCallback = this
        setupMediaSessionTracking()
        activeNotifications?.forEach { processNotification(it) }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        IslandStateManager.mediaControlCallback = null
        detachMediaTracking()
    }

    private fun setupMediaSessionTracking() {
        runCatching {
            val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            mediaSessionManager = msm
            val component = ComponentName(this, IslandNotificationListener::class.java)
            msm.addOnActiveSessionsChangedListener(sessionsListener, component)
            attachPrimaryController(msm.getActiveSessions(component))
        }
    }

    private fun detachMediaTracking() {
        runCatching {
            activeController?.unregisterCallback(mediaCallback)
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
        }
        activeController = null
    }

    private fun attachPrimaryController(controllers: List<MediaController>?) {
        activeController?.unregisterCallback(mediaCallback)
        val chosen = controllers?.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers?.firstOrNull()

        activeController = chosen
        if (chosen != null) {
            chosen.registerCallback(mediaCallback)
            pushMediaState()
        } else {
            IslandStateManager.removeActivity("live_media")
        }
    }

    private fun pushMediaState() {
        val controller = activeController ?: return
        val metadata = controller.metadata
        val state = controller.playbackState
        val isPlaying = state?.state == PlaybackState.STATE_PLAYING
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: return
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        val art: Bitmap? = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)

        IslandStateManager.upsertActivity(
            IslandActivity(
                id = "live_media",
                type = ActivityType.MEDIA,
                title = title,
                subtitle = artist.ifBlank { "媒體播放中" },
                rightText = if (isPlaying) "♫" else "⏸",
                iconRes = R.drawable.ic_music,
                artwork = art,
                priority = if (isPlaying) 95 else 60,
                pendingIntent = controller.sessionActivity,
                isPlaying = isPlaying
            )
        )
    }

    override fun onPlayPause() {
        val controller = activeController ?: return
        val isPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING
        if (isPlaying) controller.transportControls.pause() else controller.transportControls.play()
    }

    override fun onNext() {
        activeController?.transportControls?.skipToNext()
    }

    override fun onPrevious() {
        activeController?.transportControls?.skipToPrevious()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null) processNotification(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val id = "notif_${sbn.packageName}_${sbn.id}"
        IslandStateManager.removeActivity(id)
        if (isScreenRecorderNotification(sbn)) {
            IslandStateManager.updatePrivacy(screenRecordingActive = false)
        }
    }

    private fun processNotification(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val combined = "$title $text".lowercase()
        val pkg = sbn.packageName.lowercase()
        val progress = extras.getInt(Notification.EXTRA_PROGRESS, -1)
        val maxProgress = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 100).coerceAtLeast(1)

        // 1. Screen recording detection via notification fallback (Red dot)
        if (isScreenRecorderNotification(sbn)) {
            IslandStateManager.updatePrivacy(screenRecordingActive = true)
            return
        }

        // 2. Payment confirmation (Google Wallet / Samsung Pay)
        if (pkg.contains("walletnfcrel") || pkg.contains("spay") || pkg.contains("samsungpay")) {
            if (title.isNotBlank()) {
                IslandStateManager.showTransient(
                    IslandActivity(
                        id = "sys_pay_${sbn.id}",
                        type = ActivityType.SYSTEM_PAYMENT,
                        title = title,
                        subtitle = text.ifBlank { "付款完成" },
                        rightText = "付款",
                        iconRes = R.drawable.ic_pay,
                        pendingIntent = notification.contentIntent,
                        isTransient = true,
                        transientDurationMs = 4500L
                    )
                )
            }
            return
        }

        // 3. Quick Share / Nearby Share (AirDrop equivalent)
        if ((pkg.contains("nearby") || pkg.contains("quickshare") || combined.contains("快速分享") || combined.contains("quick share")) && progress >= 0) {
            val pct = (progress * 100) / maxProgress
            IslandStateManager.upsertActivity(
                IslandActivity(
                    id = "notif_${sbn.packageName}_${sbn.id}",
                    type = ActivityType.SYSTEM_QUICK_SHARE,
                    title = title.ifBlank { "快速分享傳送中" },
                    subtitle = text.ifBlank { "進度 $pct%" },
                    rightText = "$pct%",
                    iconRes = R.drawable.ic_share,
                    progress = pct,
                    maxProgress = 100,
                    priority = 92,
                    pendingIntent = notification.contentIntent
                )
            )
            return
        }

        // Only track ongoing notifications for live activities below
        if (!sbn.isOngoing) return

        // 4. Ongoing Call
        if (notification.category == Notification.CATEGORY_CALL || pkg.contains("dialer") || pkg.contains("incallui")) {
            IslandStateManager.upsertActivity(
                IslandActivity(
                    id = "notif_${sbn.packageName}_${sbn.id}",
                    type = ActivityType.CALL,
                    title = title.ifBlank { "通話中" },
                    subtitle = text.ifBlank { "進行中通話" },
                    rightText = "通話",
                    iconRes = R.drawable.ic_call,
                    priority = 100,
                    pendingIntent = notification.contentIntent
                )
            )
            return
        }

        // 5. Voice Recorder
        if (pkg.contains("voicenote") || pkg.contains("recorder") || combined.contains("錄音")) {
            IslandStateManager.upsertActivity(
                IslandActivity(
                    id = "notif_${sbn.packageName}_${sbn.id}",
                    type = ActivityType.RECORDER,
                    title = title.ifBlank { "語音錄製中" },
                    subtitle = text,
                    rightText = "REC",
                    iconRes = R.drawable.ic_mic,
                    priority = 90,
                    pendingIntent = notification.contentIntent
                )
            )
            return
        }

        // 6. Clock Timer
        if (pkg.contains("clock") || pkg.contains("deskclock") || combined.contains("計時器") || combined.contains("timer")) {
            IslandStateManager.upsertActivity(
                IslandActivity(
                    id = "notif_${sbn.packageName}_${sbn.id}",
                    type = ActivityType.TIMER,
                    title = title.ifBlank { "計時器" },
                    subtitle = text,
                    rightText = "計時",
                    iconRes = R.drawable.ic_timer,
                    priority = 88,
                    pendingIntent = notification.contentIntent
                )
            )
            return
        }

        // 7. Google Maps Navigation
        if (pkg.contains("apps.maps") || pkg.contains("waze")) {
            IslandStateManager.upsertActivity(
                IslandActivity(
                    id = "notif_${sbn.packageName}_${sbn.id}",
                    type = ActivityType.NAVIGATION,
                    title = title.ifBlank { "導航中" },
                    subtitle = text,
                    rightText = "導航",
                    iconRes = R.drawable.ic_navigation,
                    priority = 93,
                    pendingIntent = notification.contentIntent
                )
            )
            return
        }

        // 8. Delivery & Ride-hailing (Uber Eats, foodpanda, Uber, 55688)
        if (pkg.contains("ubercab") || pkg.contains("foodpanda") || pkg.contains("taiwantaxi") || pkg.contains("yoxi")) {
            val pct = if (progress >= 0) (progress * 100) / maxProgress else -1
            IslandStateManager.upsertActivity(
                IslandActivity(
                    id = "notif_${sbn.packageName}_${sbn.id}",
                    type = ActivityType.DELIVERY_RIDE,
                    title = title.ifBlank { "外送 / 叫車追蹤" },
                    subtitle = text,
                    rightText = if (pct >= 0) "$pct%" else "追蹤",
                    iconRes = R.drawable.ic_delivery,
                    progress = pct,
                    priority = 86,
                    pendingIntent = notification.contentIntent
                )
            )
            return
        }

        // 9. Live Sports Scores (FotMob, Sofascore, ESPN, Yahoo Sports)
        if (pkg.contains("fotmob") || pkg.contains("sofascore") || pkg.contains("espn") || pkg.contains("sport")) {
            IslandStateManager.upsertActivity(
                IslandActivity(
                    id = "notif_${sbn.packageName}_${sbn.id}",
                    type = ActivityType.SPORTS,
                    title = title.ifBlank { "即時比分" },
                    subtitle = text,
                    rightText = "LIVE",
                    iconRes = R.drawable.ic_sports,
                    priority = 80,
                    pendingIntent = notification.contentIntent
                )
            )
        }
    }

    private fun isScreenRecorderNotification(sbn: StatusBarNotification): Boolean {
        val pkg = sbn.packageName.lowercase()
        val extras = sbn.notification?.extras ?: return false
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().lowercase()
        return pkg.contains("screenrecorder") ||
            title.contains("螢幕錄製") ||
            title.contains("螢幕錄影") ||
            title.contains("screen recording")
    }
}
