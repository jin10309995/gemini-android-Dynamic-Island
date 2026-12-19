package com.jin.dynamicisland.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.GestureDetector
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.jin.dynamicisland.MainActivity
import com.jin.dynamicisland.R
import com.jin.dynamicisland.manager.IslandStateManager
import com.jin.dynamicisland.manager.IslandUiState
import com.jin.dynamicisland.manager.PrefsManager
import com.jin.dynamicisland.model.ActivityType
import com.jin.dynamicisland.monitor.PrivacyIndicatorMonitor
import com.jin.dynamicisland.monitor.SystemEventMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

class DynamicIslandAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private lateinit var layoutParams: WindowManager.LayoutParams
    private lateinit var prefs: PrefsManager
    private lateinit var systemMonitor: SystemEventMonitor
    private lateinit var privacyMonitor: PrivacyIndicatorMonitor

    private var rootView: View? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = PrefsManager(this)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        IslandStateManager.updateAppearance(
            offsetY = prefs.offsetY,
            petEnabled = prefs.petEnabled,
            petEmoji = prefs.currentPetEmoji()
        )

        setupOverlayView()

        systemMonitor = SystemEventMonitor(this).also { it.start() }
        privacyMonitor = PrivacyIndicatorMonitor(this).also { it.start() }

        serviceScope.launch {
            IslandStateManager.uiState.collectLatest { state ->
                renderState(state)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Overlay reacts to IslandStateManager StateFlow
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        if (::systemMonitor.isInitialized) systemMonitor.stop()
        if (::privacyMonitor.isInitialized) privacyMonitor.stop()
        rootView?.let { runCatching { windowManager.removeView(it) } }
        serviceScope.cancel()
    }

    private fun setupOverlayView() {
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.overlay_dynamic_island, null)
        rootView = view

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = prefs.offsetY
        }

        setupGesturesAndClicks(view)
        setupQuickLauncherStrip(view)
        windowManager.addView(view, layoutParams)
    }

    private fun setupGesturesAndClicks(view: View) {
        val mainPill = view.findViewById<View>(R.id.mainPill)
        val expandedPanel = view.findViewById<View>(R.id.expandedPanel)
        val satOne = view.findViewById<View>(R.id.satelliteOne)
        val satTwo = view.findViewById<View>(R.id.satelliteTwo)

        val gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                val state = IslandStateManager.uiState.value
                if (!state.isExpanded) {
                    val primary = state.primaryActivity
                    if (primary?.pendingIntent != null) {
                        runCatching { primary.pendingIntent.send() }
                    } else if (state.visibleActivities.size > 1) {
                        IslandStateManager.cycleActivity(1)
                    } else {
                        openControlApp()
                    }
                }
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                IslandStateManager.setExpanded(true)
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null) return false
                val dx = e2.x - e1.x
                val dy = e2.y - e1.y
                if (abs(dy) > abs(dx)) {
                    // Swipe Up -> collapse expanded island (background tasks keep running)
                    if (dy < -40f) {
                        IslandStateManager.setExpanded(false)
                        return true
                    }
                } else {
                    // Swipe Left / Right -> switch between up to 3 Live Activities
                    if (dx > 40f) {
                        IslandStateManager.cycleActivity(-1)
                        return true
                    } else if (dx < -40f) {
                        IslandStateManager.cycleActivity(1)
                        return true
                    }
                }
                return false
            }
        })

        val touchListener = View.OnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
        }
        mainPill.setOnTouchListener(touchListener)
        expandedPanel.setOnTouchListener(touchListener)

        // Satellite clicks -> promote that activity to main pill
        satOne.setOnClickListener {
            val sats = IslandStateManager.uiState.value.satelliteActivities
            sats.getOrNull(0)?.let { IslandStateManager.selectActivityById(it.id) }
        }
        satTwo.setOnClickListener {
            val sats = IslandStateManager.uiState.value.satelliteActivities
            sats.getOrNull(1)?.let { IslandStateManager.selectActivityById(it.id) }
        }

        // Expanded panel buttons
        view.findViewById<View>(R.id.btnOpenApp).setOnClickListener {
            val pi = IslandStateManager.uiState.value.primaryActivity?.pendingIntent
            if (pi != null) {
                runCatching { pi.send() }
            } else {
                openControlApp()
            }
            IslandStateManager.setExpanded(false)
        }

        view.findViewById<View>(R.id.btnSwitchNext).setOnClickListener {
            IslandStateManager.cycleActivity(1)
        }

        view.findViewById<View>(R.id.btnCollapse).setOnClickListener {
            IslandStateManager.setExpanded(false)
        }

        view.findViewById<ImageButton>(R.id.btnMediaPrev).setOnClickListener {
            IslandStateManager.mediaControlCallback?.onPrevious()
        }
        view.findViewById<ImageButton>(R.id.btnMediaPlayPause).setOnClickListener {
            IslandStateManager.mediaControlCallback?.onPlayPause()
        }
        view.findViewById<ImageButton>(R.id.btnMediaNext).setOnClickListener {
            IslandStateManager.mediaControlCallback?.onNext()
        }
    }

    private fun setupQuickLauncherStrip(view: View) {
        val launcherRow = view.findViewById<LinearLayout>(R.id.launcherRow)
        launcherRow.removeAllViews()
        val shortcuts = listOf(
            "⚙ 設定" to { openControlApp() },
            "🍅 番茄" to { com.jin.dynamicisland.manager.PomodoroManager.start(25) },
            "📅 課表" to { com.jin.dynamicisland.manager.ScheduleManager.showCurrentOrNextClass() }
        )
        for ((label, action) in shortcuts) {
            val chip = TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 11f
                setBackgroundResource(R.drawable.bg_chip)
                setPadding(24, 12, 24, 12)
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                lp.marginEnd = 12
                layoutParams = lp
                setOnClickListener { action() }
            }
            launcherRow.addView(chip)
        }
    }

    private fun openControlApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    private fun renderState(state: IslandUiState) {
        val view = rootView ?: return
        val container = view.findViewById<ViewGroup>(R.id.islandRootContainer)
        TransitionManager.beginDelayedTransition(container, AutoTransition().apply { duration = 220L })

        // Update Y position if changed
        if (layoutParams.y != state.offsetY) {
            layoutParams.y = state.offsetY
            runCatching { windowManager.updateViewLayout(view, layoutParams) }
        }

        // Desktop pet
        val tvPet = view.findViewById<TextView>(R.id.tvDesktopPet)
        tvPet.visibility = if (state.petEnabled) View.VISIBLE else View.GONE
        tvPet.text = state.petEmoji

        val compactRow = view.findViewById<View>(R.id.compactRow)
        val expandedPanel = view.findViewById<View>(R.id.expandedPanel)

        val primary = state.primaryActivity
        val satellites = state.satelliteActivities

        if (state.isExpanded) {
            compactRow.visibility = View.GONE
            expandedPanel.visibility = View.VISIBLE
            renderExpanded(view, state)
        } else {
            expandedPanel.visibility = View.GONE
            compactRow.visibility = View.VISIBLE
            renderCompact(view, state, primary, satellites)
        }
    }

    private fun renderCompact(
        view: View,
        state: IslandUiState,
        primary: com.jin.dynamicisland.model.IslandActivity?,
        satellites: List<com.jin.dynamicisland.model.IslandActivity>
    ) {
        val ivIcon = view.findViewById<ImageView>(R.id.ivCompactIcon)
        val tvTitle = view.findViewById<TextView>(R.id.tvCompactTitle)
        val tvRight = view.findViewById<TextView>(R.id.tvCompactRight)
        val dot = view.findViewById<View>(R.id.viewPrivacyDot)

        if (primary != null) {
            if (primary.artwork != null) {
                ivIcon.setImageBitmap(primary.artwork)
            } else {
                ivIcon.setImageResource(primary.iconRes)
            }
            tvTitle.text = primary.title
            tvRight.text = primary.rightText
            tvRight.visibility = if (primary.rightText.isNotBlank()) View.VISIBLE else View.GONE
        } else {
            ivIcon.setImageResource(R.drawable.ic_island_logo)
            tvTitle.text = if (state.privacyState.hasAnyActive) "隱私使用中" else "動態島"
            tvRight.visibility = View.GONE
        }

        // Privacy dot color: Red (screen rec) > Green (camera / cam+mic) > Orange (mic)
        if (state.privacyState.hasAnyActive) {
            dot.visibility = View.VISIBLE
            val color = when {
                state.privacyState.screenRecordingActive -> Color.parseColor("#F87171")
                state.privacyState.cameraActive -> Color.parseColor("#34D399")
                else -> Color.parseColor("#FB923C")
            }
            (dot.background as? GradientDrawable)?.setColor(color)
        } else {
            dot.visibility = View.GONE
        }

        // Satellites (2nd & 3rd simultaneous Live Activities)
        val satOne = view.findViewById<View>(R.id.satelliteOne)
        val ivSatOne = view.findViewById<ImageView>(R.id.ivSatelliteOne)
        val satTwo = view.findViewById<View>(R.id.satelliteTwo)
        val ivSatTwo = view.findViewById<ImageView>(R.id.ivSatelliteTwo)

        if (satellites.isNotEmpty()) {
            satOne.visibility = View.VISIBLE
            ivSatOne.setImageResource(satellites[0].iconRes)
        } else {
            satOne.visibility = View.GONE
        }

        if (satellites.size >= 2) {
            satTwo.visibility = View.VISIBLE
            ivSatTwo.setImageResource(satellites[1].iconRes)
        } else {
            satTwo.visibility = View.GONE
        }
    }

    private fun renderExpanded(view: View, state: IslandUiState) {
        val primary = state.primaryActivity
        val ivArt = view.findViewById<ImageView>(R.id.ivExpandedArt)
        val tvTitle = view.findViewById<TextView>(R.id.tvExpandedTitle)
        val tvSub = view.findViewById<TextView>(R.id.tvExpandedSubtitle)
        val tvBadge = view.findViewById<TextView>(R.id.tvActivityBadge)
        val pb = view.findViewById<ProgressBar>(R.id.pbExpandedProgress)
        val mediaRow = view.findViewById<View>(R.id.mediaControlsRow)
        val btnPlayPause = view.findViewById<ImageButton>(R.id.btnMediaPlayPause)
        val tvPrivacy = view.findViewById<TextView>(R.id.tvPrivacyStatus)

        val total = state.visibleActivities.size
        tvBadge.text = if (total > 0) "${state.activeIndex + 1}/$total" else "待命"

        if (primary != null) {
            if (primary.artwork != null) {
                ivArt.setImageBitmap(primary.artwork)
            } else {
                ivArt.setImageResource(primary.iconRes)
            }
            tvTitle.text = primary.title
            tvSub.text = primary.subtitle.ifBlank { "左右滑動切換活動 • 上滑收合" }

            if (primary.progress in 0..100) {
                pb.visibility = View.VISIBLE
                pb.max = primary.maxProgress
                pb.progress = primary.progress
            } else {
                pb.visibility = View.GONE
            }

            if (primary.type == ActivityType.MEDIA) {
                mediaRow.visibility = View.VISIBLE
                btnPlayPause.setImageResource(if (primary.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
            } else {
                mediaRow.visibility = View.GONE
            }
        } else {
            ivArt.setImageResource(R.drawable.ic_island_logo)
            tvTitle.text = "動態島待命中"
            tvSub.text = "長按展開 • 上滑收合 • 最多支援 3 項即時動態"
            pb.visibility = View.GONE
            mediaRow.visibility = View.GONE
        }

        if (state.privacyState.hasAnyActive) {
            val parts = mutableListOf<String>()
            if (state.privacyState.cameraActive) parts.add("🟢 相機使用中")
            if (state.privacyState.micActive) parts.add("🟠 麥克風使用中")
            if (state.privacyState.screenRecordingActive) parts.add("🔴 螢幕錄影中")
            tvPrivacy.text = parts.joinToString("  •  ")
            tvPrivacy.visibility = View.VISIBLE
        } else {
            tvPrivacy.visibility = View.GONE
        }
    }
}
