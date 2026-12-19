package com.jin.dynamicisland.monitor

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import com.jin.dynamicisland.R
import com.jin.dynamicisland.manager.IslandStateManager
import com.jin.dynamicisland.model.ActivityType
import com.jin.dynamicisland.model.IslandActivity

class SystemEventMonitor(private val context: Context) {
    private var isRegistered = false
    private var lastLowBatteryAlerted = false

    private val receiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    val level = getBatteryPercentage(ctx)
                    IslandStateManager.showTransient(
                        IslandActivity(
                            id = "sys_charging",
                            type = ActivityType.SYSTEM_CHARGING,
                            title = "正在充電",
                            subtitle = "目前電量 $level%",
                            rightText = "$level%",
                            iconRes = R.drawable.ic_battery_charging,
                            progress = level,
                            isTransient = true,
                            transientDurationMs = 3500L
                        )
                    )
                }

                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL
                    if (level >= 0 && scale > 0) {
                        val pct = (level * 100) / scale
                        if (!isCharging && pct <= 15 && !lastLowBatteryAlerted) {
                            lastLowBatteryAlerted = true
                            IslandStateManager.showTransient(
                                IslandActivity(
                                    id = "sys_low_battery",
                                    type = ActivityType.SYSTEM_LOW_BATTERY,
                                    title = "低電量警示",
                                    subtitle = "剩餘電量 $pct%，建議接上電源",
                                    rightText = "$pct%",
                                    iconRes = R.drawable.ic_battery_low,
                                    isTransient = true,
                                    transientDurationMs = 4500L
                                )
                            )
                        } else if (pct > 20 || isCharging) {
                            lastLowBatteryAlerted = false
                        }
                    }
                }

                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val (label, icon) = when (audio.ringerMode) {
                        AudioManager.RINGER_MODE_SILENT -> "靜音模式" to R.drawable.ic_silent
                        AudioManager.RINGER_MODE_VIBRATE -> "震動模式" to R.drawable.ic_silent
                        else -> "響鈴模式" to R.drawable.ic_ring
                    }
                    IslandStateManager.showTransient(
                        IslandActivity(
                            id = "sys_ringer",
                            type = ActivityType.SYSTEM_RINGER,
                            title = label,
                            subtitle = "系統音效狀態已切換",
                            rightText = label.take(2),
                            iconRes = icon,
                            isTransient = true,
                            transientDurationMs = 2600L
                        )
                    )
                }

                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val name = try {
                        device?.name ?: "藍牙裝置"
                    } catch (_: SecurityException) {
                        "藍牙耳機"
                    }
                    val battery = getBluetoothBatteryLevel(device)
                    val batteryText = if (battery in 0..100) "$battery%" else "已連線"
                    IslandStateManager.showTransient(
                        IslandActivity(
                            id = "sys_bt",
                            type = ActivityType.SYSTEM_BLUETOOTH,
                            title = name,
                            subtitle = if (battery in 0..100) "藍牙已連線 • 電量 $battery%" else "藍牙裝置已連線",
                            rightText = batteryText,
                            iconRes = R.drawable.ic_bluetooth,
                            progress = battery,
                            isTransient = true,
                            transientDurationMs = 4000L
                        )
                    )
                }

                Intent.ACTION_USER_PRESENT -> {
                    // Android alternative to Face ID / Apple Watch unlock animation
                    IslandStateManager.showTransient(
                        IslandActivity(
                            id = "sys_unlock",
                            type = ActivityType.SYSTEM_UNLOCK,
                            title = "已解鎖",
                            subtitle = "歡迎回來",
                            rightText = "OK",
                            iconRes = R.drawable.ic_unlock,
                            isTransient = true,
                            transientDurationMs = 1800L
                        )
                    )
                }

                "android.net.wifi.WIFI_AP_STATE_CHANGED" -> {
                    val state = intent.getIntExtra("wifi_state", 0)
                    // 13 == WIFI_AP_STATE_ENABLED
                    if (state == 13) {
                        IslandStateManager.upsertActivity(
                            IslandActivity(
                                id = "sys_hotspot",
                                type = ActivityType.SYSTEM_HOTSPOT,
                                title = "個人熱點已開啟",
                                subtitle = "正在分享行動網路",
                                rightText = "熱點",
                                iconRes = R.drawable.ic_hotspot,
                                priority = 40
                            )
                        )
                    } else if (state == 11) {
                        IslandStateManager.removeActivity("sys_hotspot")
                    }
                }
            }
        }
    }

    fun start() {
        if (isRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction("android.net.wifi.WIFI_AP_STATE_CHANGED")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        isRegistered = true
    }

    fun stop() {
        if (!isRegistered) return
        runCatching { context.unregisterReceiver(receiver) }
        isRegistered = false
    }

    private fun getBatteryPercentage(ctx: Context): Int {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
    }

    private fun getBluetoothBatteryLevel(device: BluetoothDevice?): Int {
        if (device == null) return -1
        return try {
            val method = device.javaClass.getMethod("getBatteryLevel")
            (method.invoke(device) as? Int) ?: -1
        } catch (_: Exception) {
            -1
        }
    }
}
