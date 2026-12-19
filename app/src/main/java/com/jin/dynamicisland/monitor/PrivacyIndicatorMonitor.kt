package com.jin.dynamicisland.monitor

import android.content.Context
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import com.jin.dynamicisland.manager.IslandStateManager

/**
 * Monitors privacy & recording indicators:
 * - Orange dot: Microphone in use (AudioRecordingCallback)
 * - Green dot: Camera (or Camera + Mic) in use (CameraManager.AvailabilityCallback)
 * - Red dot: Screen recording / VirtualDisplay detected (+ notification fallback)
 */
class PrivacyIndicatorMonitor(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val activeCameras = mutableSetOf<String>()

    private val audioManager by lazy {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    private val cameraManager by lazy {
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    }
    private val displayManager by lazy {
        context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    }

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
            val active = !configs.isNullOrEmpty()
            IslandStateManager.updatePrivacy(micActive = active)
        }
    }

    private val cameraCallback = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(cameraId: String) {
            activeCameras.add(cameraId)
            IslandStateManager.updatePrivacy(cameraActive = activeCameras.isNotEmpty())
        }

        override fun onCameraAvailable(cameraId: String) {
            activeCameras.remove(cameraId)
            IslandStateManager.updatePrivacy(cameraActive = activeCameras.isNotEmpty())
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {
            checkVirtualDisplay()
        }

        override fun onDisplayRemoved(displayId: Int) {
            checkVirtualDisplay()
        }

        override fun onDisplayChanged(displayId: Int) {}
    }

    private fun checkVirtualDisplay() {
        val displays = displayManager.displays
        val hasVirtual = displays.any { it.displayId != Display.DEFAULT_DISPLAY }
        IslandStateManager.updatePrivacy(screenRecordingActive = hasVirtual)
    }

    fun start() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            audioManager.registerAudioRecordingCallback(recordingCallback, mainHandler)
        }
        runCatching {
            cameraManager.registerAvailabilityCallback(cameraCallback, mainHandler)
        }
        runCatching {
            displayManager.registerDisplayListener(displayListener, mainHandler)
            checkVirtualDisplay()
        }
    }

    fun stop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { audioManager.unregisterAudioRecordingCallback(recordingCallback) }
        }
        runCatching { cameraManager.unregisterAvailabilityCallback(cameraCallback) }
        runCatching { displayManager.unregisterDisplayListener(displayListener) }
    }
}
