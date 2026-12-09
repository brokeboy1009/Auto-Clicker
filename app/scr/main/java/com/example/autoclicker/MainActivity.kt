package com.example.autoclicker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.switchmaterial.SwitchMaterial

class MainActivity : AppCompatActivity() {

    private lateinit var btnBigStart: LinearLayout
    private lateinit var tvPermissionStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnBigStart = findViewById(R.id.btnBigStart)
        tvPermissionStatus = findViewById(R.id.tvPermissionStatus)

        requestNotificationPermissionIfNeeded()

        btnBigStart.setOnClickListener {
            handleBigStartClick()
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionStatusBadge()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    2001
                )
            }
        }
    }

    private fun hasOverlayPermission(): Boolean {
        return Settings.canDrawOverlays(this)
    }

    private fun hasAccessibilityPermission(): Boolean {
        return AutoClickAccessibilityService.isServiceConnected()
    }

    private fun updatePermissionStatusBadge() {
        val overlayOk = hasOverlayPermission()
        val accessOk = hasAccessibilityPermission()

        tvPermissionStatus.text = when {
            overlayOk && accessOk -> "Permissions Ready • Tap START to choose mode"
            !overlayOk && !accessOk -> "2 Permissions Needed (Overlay & Accessibility)"
            !overlayOk -> "1 Permission Needed: Display Over Other Apps"
            else -> "1 Permission Needed: Accessibility Service"
        }
    }

    private fun handleBigStartClick() {
        if (!hasOverlayPermission()) {
            showOverlayPermissionDialog()
            return
        }
        if (!hasAccessibilityPermission()) {
            showAccessibilityPermissionDialog()
            return
        }
        showModePickerBottomSheet()
    }

    private fun showOverlayPermissionDialog() {
        AlertDialog.Builder(this)
            .setTitle("Step 1: Allow Floating Overlay")
            .setMessage("To show the floating auto-clicker buttons over other apps, please enable 'Display over other apps'.")
            .setPositiveButton("Open Settings") { _, _ ->
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAccessibilityPermissionDialog() {
        AlertDialog.Builder(this)
            .setTitle("Step 2: Enable Accessibility Service")
            .setMessage("To perform taps and auto-swipes without root, turn ON 'Auto Clicker Pro' in Accessibility > Installed apps.\n\n(On Android 13+, if blocked, open App Info > ⋮ menu > Allow restricted settings first.)")
            .setPositiveButton("Open Accessibility") { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showModePickerBottomSheet() {
        val dialog = BottomSheetDialog(this)
        val sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_mode_picker, null)
        dialog.setContentView(sheetView)

        val rgMode = sheetView.findViewById<RadioGroup>(R.id.rgModeSelector)
        val etInterval = sheetView.findViewById<EditText>(R.id.etIntervalMs)
        val etSwipeDuration = sheetView.findViewById<EditText>(R.id.etSwipeDurationMs)
        val etMaxCycles = sheetView.findViewById<EditText>(R.id.etMaxCycles)
        val switchHumanize = sheetView.findViewById<SwitchMaterial>(R.id.switchAntiDetection)
        val switchScreenOff = sheetView.findViewById<SwitchMaterial>(R.id.switchScreenOffStop)
        val btnLaunch = sheetView.findViewById<Button>(R.id.btnLaunchOverlay)

        btnLaunch.setOnClickListener {
            val selectedMode = when (rgMode.checkedRadioButtonId) {
                R.id.rbMultiClick -> OverlayFloatingService.MODE_MULTI
                R.id.rbAutoSwipe -> OverlayFloatingService.MODE_SWIPE
                R.id.rbHybridCombo -> OverlayFloatingService.MODE_COMBO
                else -> OverlayFloatingService.MODE_SINGLE
            }

            val interval = etInterval.text.toString().toLongOrNull()?.coerceAtLeast(35L) ?: 150L
            val swipeDur = etSwipeDuration.text.toString().toLongOrNull()?.coerceAtLeast(100L) ?: 350L
            val cycles = etMaxCycles.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0

            val serviceIntent = Intent(this, OverlayFloatingService::class.java).apply {
                putExtra(OverlayFloatingService.EXTRA_MODE, selectedMode)
                putExtra(OverlayFloatingService.EXTRA_INTERVAL_MS, interval)
                putExtra(OverlayFloatingService.EXTRA_SWIPE_DURATION_MS, swipeDur)
                putExtra(OverlayFloatingService.EXTRA_MAX_CYCLES, cycles)
                putExtra(OverlayFloatingService.EXTRA_HUMANIZE, switchHumanize.isChecked)
                putExtra(OverlayFloatingService.EXTRA_SCREEN_OFF_STOP, switchScreenOff.isChecked)
            }

            ContextCompat.startForegroundService(this, serviceIntent)
            dialog.dismiss()
            Toast.makeText(this, "Floating controller started!", Toast.LENGTH_SHORT).show()
            moveTaskToBack(true)
        }

        dialog.show()
    }
}
