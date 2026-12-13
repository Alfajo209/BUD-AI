package com.bud.ai.assistant

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.MediaStore
import android.provider.Settings
import android.text.format.Formatter

class ActionFailedException(message: String) : Exception(message)

/** Real device operations used by the on-device engine. */
class DeviceActions(context: Context) {

    private val app = context.applicationContext
    private val cameraManager = app.getSystemService(CameraManager::class.java)
    private val torchCameraId: String? = runCatching {
        cameraManager?.cameraIdList?.firstOrNull { id ->
            cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }.getOrNull()

    @Volatile
    private var torchOn = false

    init {
        val id = torchCameraId
        if (id != null) {
            cameraManager?.registerTorchCallback(
                object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        if (cameraId == id) torchOn = enabled
                    }
                },
                Handler(Looper.getMainLooper()),
            )
        }
    }

    val hasFlashlight: Boolean get() = torchCameraId != null

    /** Returns the new torch state. */
    fun setFlashlight(turnOn: Boolean?): Boolean {
        val id = torchCameraId ?: throw ActionFailedException("This device has no flashlight BUD can control.")
        val target = turnOn ?: !torchOn
        try {
            cameraManager!!.setTorchMode(id, target)
        } catch (e: Exception) {
            throw ActionFailedException("The flashlight is unavailable right now. Another app may be using the camera.")
        }
        torchOn = target
        return target
    }

    fun batteryStatus(): String {
        val bm = app.getSystemService(BatteryManager::class.java)
            ?: throw ActionFailedException("Battery information is unavailable on this device.")
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (level !in 0..100) throw ActionFailedException("Battery information is unavailable on this device.")
        val charging = bm.isCharging
        return "Your battery is at $level%" + if (charging) " and charging." else "."
    }

    fun storageStatus(): String {
        val stat = StatFs(Environment.getDataDirectory().path)
        val free = Formatter.formatShortFileSize(app, stat.availableBytes)
        val total = Formatter.formatShortFileSize(app, stat.totalBytes)
        return "You have $free free out of $total of internal storage."
    }

    fun openCamera() = launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "camera")
    fun openWifiSettings() = launch(Intent(Settings.ACTION_WIFI_SETTINGS), "Wi-Fi settings")
    fun openBluetoothSettings() = launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "Bluetooth settings")

    private fun launch(intent: Intent, what: String) {
        try {
            app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            throw ActionFailedException("I couldn't find an app to open $what.")
        } catch (e: SecurityException) {
            throw ActionFailedException("Android blocked BUD from opening $what.")
        }
    }
}
