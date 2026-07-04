package com.rokid.dialmenu

import android.content.Context
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.atan2
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity(), SensorEventListener {

    private lateinit var menuView: HorizontalMenuView
    private lateinit var hintView: View
    private var menuItems: List<MenuItem> = emptyList()

    private var selectedIndex = -1
    private var stableIndex = -1
    private var menuOpen = false

    // Gyro / orientation tracking (1-DOF: yaw / left-right only).
    private lateinit var sensorManager: SensorManager
    private var rotationVectorSensor: Sensor? = null
    private val rotationMatrix = FloatArray(9)
    private var baseHeading = 0.0
    private var baseCaptured = false

    private val yawSign = 1        // turn head right -> selection moves right
    private val degPerIcon = 7.0   // head-turn degrees to advance one icon

    private var lastToggleMs = 0L
    private var lastLogMs = 0L

    // Touchpad key broadcast
    private val keyReceiver = KeyReceiver().apply {
        listener = KeyReceiverListener { keyType ->
            when (keyType) {
                KeyType.AI_START -> {
                    // Long-press toggles the menu (debounced: AI_START can repeat).
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastToggleMs > 800) {
                        lastToggleMs = now
                        toggleMenu()
                    }
                }
                else -> {}
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        menuView = findViewById(R.id.menuView)
        hintView = findViewById(R.id.hintView)
        menuItems = MenuConfig.load(this)
        menuView.setMenuItems(menuItems)

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        // Glasses lack TYPE_ROTATION_VECTOR (no magnetometer); fall back to the
        // game rotation vector. We only need *relative* yaw from the baseline.
        rotationVectorSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)

        registerTouchpadReceiver()
    }

    private fun registerTouchpadReceiver() {
        val filter = IntentFilter().apply {
            KeyType.values().forEach { addAction(it.action) }
            priority = 100
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(keyReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(keyReceiver, filter)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(keyReceiver) }
    }

    override fun onPause() {
        super.onPause()
        if (menuOpen) hideMenu()
    }

    private fun toggleMenu() {
        if (menuOpen) hideMenu() else showMenu()
    }

    private fun showMenu() {
        if (menuOpen) return
        menuOpen = true
        baseCaptured = false
        menuView.visibility = View.VISIBLE
        hintView.visibility = View.GONE

        // Start at the middle icon; baseline heading captured on first sample.
        val mid = (menuItems.size - 1) / 2
        stableIndex = mid
        selectedIndex = mid
        menuView.setSelectedIndex(mid)
        menuView.setScrollOffset(mid.toFloat())

        rotationVectorSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        Log.d(TAG, "menu shown")
    }

    private fun hideMenu() {
        if (!menuOpen) return
        menuOpen = false
        sensorManager.unregisterListener(this)
        menuView.visibility = View.GONE
        hintView.visibility = View.VISIBLE
        Log.d(TAG, "menu hidden")
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!menuOpen) return
        val type = event.sensor.type
        if (type != Sensor.TYPE_ROTATION_VECTOR && type != Sensor.TYPE_GAME_ROTATION_VECTOR) return

        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)

        // Heading of the device-Z (forward) vector in the world frame.
        // Robust vs getOrientation()'s gimbal-lock on a vertically worn device.
        val heading = Math.toDegrees(
            atan2(rotationMatrix[2].toDouble(), rotationMatrix[5].toDouble())
        )
        if (!baseCaptured) {
            baseHeading = heading
            baseCaptured = true
        }
        var d = heading - baseHeading
        if (d > 180) d -= 360.0
        if (d < -180) d += 360.0

        val n = menuItems.size
        if (n == 0) return
        val halfRange = (n - 1) / 2.0
        var offset = (halfRange + yawSign * d / degPerIcon).toFloat()
        offset = offset.coerceIn(0f, (n - 1).toFloat())
        menuView.setScrollOffset(offset)

        val idx = offset.roundToInt().coerceIn(0, n - 1)
        if (idx != stableIndex) {
            stableIndex = idx
            selectedIndex = idx
            menuView.setSelectedIndex(idx)
        }

        logThrottled(d, offset, idx)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // No-op
    }

    private fun logThrottled(d: Double, offset: Float, idx: Int) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastLogMs < 200) return // ~5 Hz
        lastLogMs = now
        Log.d(TAG, "yawΔ=${"%.1f".format(d)} offset=${"%.2f".format(offset)} idx=$idx")
    }

    // Single tap activates the currently selected icon (menu stays open).
    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (menuOpen && isTouchpadConfirmKey(keyCode)) {
            Log.d(TAG, "tap -> execute idx=$selectedIndex")
            executeAction()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (menuOpen && isTouchpadConfirmKey(keyCode)) return true
        return super.onKeyDown(keyCode, event)
    }

    private fun isTouchpadConfirmKey(keyCode: Int): Boolean {
        return keyCode == KeyEvent.KEYCODE_NOTIFICATION ||
            keyCode == KeyEvent.KEYCODE_ENTER
    }

    private fun executeAction() {
        if (selectedIndex < 0 || selectedIndex >= menuItems.size) return
        val item = menuItems[selectedIndex]
        Log.d(TAG, "executeAction: index=$selectedIndex action=${item.action}")
        when (item.action) {
            "ACTION_VOLUME_UP" -> adjustVolume(1)
            "ACTION_VOLUME_DOWN" -> adjustVolume(-1)
            "ACTION_MUTE" -> toggleMute()
            "ACTION_EXIT" -> { hideMenu(); finish() }
            "ACTION_BRIGHTNESS_UP" -> adjustBrightness(1)
            "ACTION_BRIGHTNESS_DOWN" -> adjustBrightness(-1)
            "ACTION_SETTINGS" -> openSettings()
            // ACTION_SWITCH_MODE is intentionally ignored.
        }
    }

    private fun adjustVolume(direction: Int) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            if (direction > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            AudioManager.FLAG_SHOW_UI
        )
    }

    private fun toggleMute() {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            AudioManager.ADJUST_TOGGLE_MUTE,
            AudioManager.FLAG_SHOW_UI
        )
    }

    private fun adjustBrightness(direction: Int) {
        if (!Settings.System.canWrite(this)) {
            val intent = android.content.Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)
            intent.data = android.net.Uri.parse("package:$packageName")
            startActivity(intent)
            return
        }
        try {
            val cur = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
            var v = cur + direction * 25
            v = v.coerceIn(0, 255)
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, v)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun openSettings() {
        startActivity(android.content.Intent(Settings.ACTION_SETTINGS))
    }

    companion object {
        private const val TAG = "DialMenu"
    }
}
