package com.rokid.dialmenu

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.provider.Settings
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.atan2

class MainActivity : AppCompatActivity() {

    private lateinit var dialView: DialView
    private var menuItems: List<MenuItem> = emptyList()
    
    // State
    private var currentMode = Mode.MOUSE // Default to Mouse? PRD says A Mouse B Wheel.
    private var selectedIndex = -1
    private var lastSwitchTime = 0L
    
    // Mouse tracking
    private var centerX = 0f
    private var centerY = 0f
    
    enum class Mode {
        MOUSE, WHEEL
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        dialView = findViewById(R.id.dialView)
        menuItems = MenuConfig.load(this)
        dialView.setMenuItems(menuItems)

        // Calculate center when layout is ready
        dialView.post {
            centerX = dialView.width / 2f
            centerY = dialView.height / 2f
        }
        
        // Initial setup
        // Set mouse to center?
        // Note: Apps cannot move mouse pointer without ROOT or Accessibility.
        // We will assume the user manually recenters or we treat the first event as relative.
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (currentMode == Mode.MOUSE) {
            if (event.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) {
                handleMouseInput(event)
                return true
            }
        } else if (currentMode == Mode.WHEEL) {
            if (event.isFromSource(InputDevice.SOURCE_CLASS_POINTER) && event.action == MotionEvent.ACTION_SCROLL) {
                handleWheelInput(event)
                return true
            }
        }
        return super.onGenericMotionEvent(event)
    }
    
    private fun handleMouseInput(event: MotionEvent) {
        // Use raw coordinates to match screen space, then map to view
        val location = IntArray(2)
        dialView.getLocationOnScreen(location)
        val viewX = event.rawX - location[0]
        val viewY = event.rawY - location[1]

        val centerX = dialView.width / 2f
        val centerY = dialView.height / 2f

        val dx = viewX - centerX
        val dy = viewY - centerY
        
        // atan2 = 0 at Right (East), increases Clockwise (Screen coords)
        // 0=Right, 90=Down, 180=Left, 270=Up
        val angleRad = atan2(dy, dx)
        var angleDeg = Math.toDegrees(angleRad.toDouble())
        if (angleDeg < 0) angleDeg += 360.0
        
        // Transform so 0 is Top (270 original)
        val topCenteredAngle = (angleDeg + 90) % 360
        
        // Calculate candidate index (pure geometric)
        // Sector 0 is centered at 0 (Top).
        val normalizedForIndex = (topCenteredAngle + 22.5) % 360
        val geometricIndex = (normalizedForIndex / 45).toInt() % 8
        
        updateSelectionWithHysteresis(geometricIndex, topCenteredAngle)
    }

    private var currentStableIndex = -1

    private fun updateSelectionWithHysteresis(geometricIndex: Int, currentAngle: Double) {
        if (currentStableIndex == -1) {
            updateSelection(geometricIndex)
            currentStableIndex = geometricIndex
            return
        }
        
        val currentCenter = currentStableIndex * 45.0
        var diff = currentAngle - currentCenter
        if (diff > 180) diff -= 360
        if (diff < -180) diff += 360
        
        // Hysteresis: Keep current if within +/- 32.5 deg (22.5 + 10 deadzone)
        if (Math.abs(diff) <= 32.5) {
             return
        }
        
        if (currentStableIndex != geometricIndex) {
            currentStableIndex = geometricIndex
            updateSelection(geometricIndex)
        }
    }

    private fun handleWheelInput(event: MotionEvent) {
        val vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
        if (vScroll == 0f) return
        
        val direction = if (vScroll > 0) -1 else 1 
        
        if (selectedIndex == -1) selectedIndex = 0
        
        var nextIndex = (selectedIndex + direction) % 8
        if (nextIndex < 0) nextIndex += 8
        
        currentStableIndex = nextIndex
        updateSelection(nextIndex)
    }
    
    // Legacy debounce field, still used for visual stability if needed, 
    // but Hysteresis handles the main jitter.
    private var pendingIndex = -1
    private var pendingStartTime = 0L

    private fun updateSelection(newIndex: Int) {
        selectedIndex = newIndex
        dialView.setSelectedIndex(selectedIndex)
    }

    override fun onTouchEvent(event: MotionEvent?): Boolean {
        // PRD: "Mouse Left Click release -> Execute"
        // "Wheel mode: Click Left -> Execute"
        if (event?.action == MotionEvent.ACTION_UP) {
            executeAction()
            return true
        }
        return super.onTouchEvent(event)
    }
    
    // Also handle mouse click if it comes via GenericMotion or separate touch
    // Usually Mouse Left Click comes as ACTION_DOWN/UP on Touch source.
    
    private fun executeAction() {
        if (selectedIndex < 0 || selectedIndex >= menuItems.size) return
        
        val item = menuItems[selectedIndex]
        when (item.action) {
            "ACTION_SWITCH_MODE" -> switchMode()
            "ACTION_VOLUME_UP" -> adjustVolume(1)
            "ACTION_VOLUME_DOWN" -> adjustVolume(-1)
            "ACTION_MUTE" -> toggleMute()
            "ACTION_EXIT" -> finish()
            "ACTION_BRIGHTNESS_UP" -> adjustBrightness(1)
            "ACTION_BRIGHTNESS_DOWN" -> adjustBrightness(-1)
            "ACTION_SETTINGS" -> openSettings()
        }
    }
    
    private fun switchMode() {
        currentMode = if (currentMode == Mode.MOUSE) Mode.WHEEL else Mode.MOUSE
        
        // Update Icon for Mode Switch item if needed (PRD: "Switch mode icon displays CURRENT mode")
        // But the item is in the menu. Does the menu item icon change?
        // PRD: "Switch Mode input: Icon shows CURRENT mode mouse/wheel".
        // If I am in Mouse mode, showing Mouse icon? Or showing the target mode?
        // Usually "Show what you are".
        // I need to update the menu item list probably.
        
        // Also "Move mouse to center".
        // "If wheel, default to 0 pos".
        if (currentMode == Mode.WHEEL) {
            selectedIndex = 0
            dialView.setSelectedIndex(0)
        }
        
        updateModeIcon()
    }
    
    private fun updateModeIcon() {
        // Find the mode item and update icon
        // We need a mutable list or copy
        val newItems = menuItems.map { 
            if (it.action == "ACTION_SWITCH_MODE") {
                val newIcon = if (currentMode == Mode.MOUSE) "icon_mode_mouse" else "icon_mode_scroll"
                it.copy(icon = newIcon)
            } else {
                it
            }
        }
        menuItems = newItems
        dialView.setMenuItems(menuItems)
    }

    private fun adjustVolume(direction: Int) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, 
            if (direction > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 
            AudioManager.FLAG_SHOW_UI)
    }
    
    private fun toggleMute() {
         val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
         // Mute support
         audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
    }
    
    private fun adjustBrightness(direction: Int) {
        // Need WRITE_SETTINGS permission
        if (!Settings.System.canWrite(this)) {
            // Request permission
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)
            intent.data = android.net.Uri.parse("package:$packageName")
            startActivity(intent)
            return
        }
        
        try {
            val curBrightness = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
            var newBrightness = curBrightness + (direction * 25) // Step 25/255 approx 10%
            newBrightness = newBrightness.coerceIn(0, 255)
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, newBrightness)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    private fun openSettings() {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}
