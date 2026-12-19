package com.jin.dynamicisland

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.jin.dynamicisland.databinding.ActivityMainBinding
import com.jin.dynamicisland.manager.IslandStateManager
import com.jin.dynamicisland.manager.PomodoroManager
import com.jin.dynamicisland.manager.PrefsManager
import com.jin.dynamicisland.manager.ScheduleManager
import com.jin.dynamicisland.model.ActivityType
import com.jin.dynamicisland.model.IslandActivity
import com.jin.dynamicisland.service.DynamicIslandAccessibilityService
import com.jin.dynamicisland.service.IslandNotificationListener

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsManager

    private val bluetoothPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val msg = if (granted) "已取得藍牙附近裝置權限" else "未授權藍牙權限，將無法顯示耳機名稱"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        refreshPermissionStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prefs = PrefsManager(this)

        setupControls()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
    }

    private fun setupControls() {
        binding.btnAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        binding.btnNotificationAccess.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        binding.btnBluetoothPerm.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                bluetoothPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                Toast.makeText(this, "Android 11 以下不需額外授權", Toast.LENGTH_SHORT).show()
            }
        }

        // Offset Y slider
        binding.seekOffsetY.progress = prefs.offsetY
        binding.tvOffsetYLabel.text = "垂直位置微調 (Y): ${prefs.offsetY} px"
        binding.seekOffsetY.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                prefs.offsetY = progress
                binding.tvOffsetYLabel.text = "垂直位置微調 (Y): $progress px"
                IslandStateManager.updateAppearance(prefs.offsetY, prefs.petEnabled, prefs.currentPetEmoji())
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // Desktop pet
        binding.switchDesktopPet.isChecked = prefs.petEnabled
        binding.switchDesktopPet.setOnCheckedChangeListener { _, isChecked ->
            prefs.petEnabled = isChecked
            IslandStateManager.updateAppearance(prefs.offsetY, prefs.petEnabled, prefs.currentPetEmoji())
        }
        binding.btnCyclePet.setOnClickListener {
            val emoji = prefs.cyclePet()
            IslandStateManager.updateAppearance(prefs.offsetY, prefs.petEnabled, emoji)
            Toast.makeText(this, "目前桌寵：$emoji", Toast.LENGTH_SHORT).show()
        }

        // Built-in Pomodoro & Schedule
        binding.btnStartPomodoro.setOnClickListener {
            PomodoroManager.start(25)
            Toast.makeText(this, "已啟動 25 分鐘番茄鐘", Toast.LENGTH_SHORT).show()
        }
        binding.btnStopPomodoro.setOnClickListener {
            PomodoroManager.stop()
            Toast.makeText(this, "已停止番茄鐘", Toast.LENGTH_SHORT).show()
        }
        binding.btnShowSchedule.setOnClickListener {
            ScheduleManager.showCurrentOrNextClass()
            Toast.makeText(this, "已在動態島顯示課表", Toast.LENGTH_SHORT).show()
        }

        // Simulators
        binding.btnSimCharging.setOnClickListener {
            IslandStateManager.showTransient(
                IslandActivity(
                    id = "sim_charge",
                    type = ActivityType.SYSTEM_CHARGING,
                    title = "正在充電",
                    subtitle = "模擬充電動畫 • 電量 80%",
                    rightText = "80%",
                    iconRes = R.drawable.ic_battery_charging,
                    progress = 80,
                    isTransient = true,
                    transientDurationMs = 4000L
                )
            )
        }

        binding.btnSimTripleTask.setOnClickListener {
            IslandStateManager.upsertActivity(
                IslandActivity(
                    id = "sim_music",
                    type = ActivityType.MEDIA,
                    title = "轉眼 - 五月天",
                    subtitle = "音樂播放中 • 左右滑動切換",
                    rightText = "♫",
                    iconRes = R.drawable.ic_music,
                    priority = 95,
                    isPlaying = true
                )
            )
            IslandStateManager.upsertActivity(
                IslandActivity(
                    id = "sim_delivery",
                    type = ActivityType.DELIVERY_RIDE,
                    title = "外送員即將抵達",
                    subtitle = "預計 5 分鐘送達",
                    rightText = "5分",
                    iconRes = R.drawable.ic_delivery,
                    progress = 78,
                    priority = 86
                )
            )
            IslandStateManager.upsertActivity(
                IslandActivity(
                    id = "sim_nav",
                    type = ActivityType.NAVIGATION,
                    title = "前方 200 公尺右轉",
                    subtitle = "往中清路方向",
                    rightText = "200m",
                    iconRes = R.drawable.ic_navigation,
                    priority = 90
                )
            )
            Toast.makeText(this, "已啟動 3 項即時動態！試著左右滑動或點圓球切換", Toast.LENGTH_SHORT).show()
        }

        binding.btnSimClear.setOnClickListener {
            IslandStateManager.clearSimulationActivities()
        }
    }

    private fun refreshPermissionStatus() {
        val accOk = isAccessibilityEnabled()
        val notifOk = isNotificationListenerEnabled()
        val btOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else true

        binding.tvPermStatus.text = buildString {
            appendLine(if (accOk) "✅ 無障礙懸浮服務：已啟用" else "❌ 無障礙懸浮服務：未啟用")
            appendLine(if (notifOk) "✅ 通知存取權限：已啟用" else "❌ 通知存取權限：未啟用")
            append(if (btOk) "✅ 附近藍牙裝置權限：已啟用" else "⚠️ 附近藍牙裝置權限：未啟用")
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        val expected = ComponentName(this, DynamicIslandAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expected, ignoreCase = true)) return true
        }
        return false
    }

    private fun isNotificationListenerEnabled(): Boolean {
        val expected = ComponentName(this, IslandNotificationListener::class.java).flattenToString()
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        return flat.contains(expected, ignoreCase = true)
    }
}
