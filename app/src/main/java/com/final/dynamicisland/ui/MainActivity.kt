package com.final.dynamicisland.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.final.dynamicisland.R
import com.final.dynamicisland.data.IslandPrefs
import com.final.dynamicisland.service.IslandAccessibilityService
import com.final.dynamicisland.util.PermissionUtils
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: IslandPrefs

    private lateinit var tvAccessibilityStatus: TextView
    private lateinit var tvNotificationStatus: TextView
    private lateinit var tvBatteryStatus: TextView

    private lateinit var seekXOffset: SeekBar
    private lateinit var seekYOffset: SeekBar
    private lateinit var seekWidth: SeekBar
    private lateinit var seekHeight: SeekBar
    private lateinit var seekDuration: SeekBar

    private lateinit var tvXOffsetValue: TextView
    private lateinit var tvYOffsetValue: TextView
    private lateinit var tvWidthValue: TextView
    private lateinit var tvHeightValue: TextView
    private lateinit var tvDurationValue: TextView

    private lateinit var switchKeepUntilSwiped: MaterialSwitch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = IslandPrefs(this)
        bindViews()
        setupButtons()
        setupSlidersAndSwitches()
        syncUiFromPrefs()
        requestNotificationPermissionIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatuses()
    }

    private fun bindViews() {
        tvAccessibilityStatus = findViewById(R.id.tvAccessibilityStatus)
        tvNotificationStatus = findViewById(R.id.tvNotificationStatus)
        tvBatteryStatus = findViewById(R.id.tvBatteryStatus)

        seekXOffset = findViewById(R.id.seekXOffset)
        seekYOffset = findViewById(R.id.seekYOffset)
        seekWidth = findViewById(R.id.seekWidth)
        seekHeight = findViewById(R.id.seekHeight)
        seekDuration = findViewById(R.id.seekDuration)

        tvXOffsetValue = findViewById(R.id.tvXOffsetValue)
        tvYOffsetValue = findViewById(R.id.tvYOffsetValue)
        tvWidthValue = findViewById(R.id.tvWidthValue)
        tvHeightValue = findViewById(R.id.tvHeightValue)
        tvDurationValue = findViewById(R.id.tvDurationValue)

        switchKeepUntilSwiped = findViewById(R.id.switchKeepUntilSwiped)
    }

    private fun setupButtons() {
        findViewById<MaterialButton>(R.id.btnTestPopup).setOnClickListener {
            val service = IslandAccessibilityService.instance
            if (service != null) {
                service.showTestPopup()
            } else {
                Toast.makeText(
                    this,
                    getString(R.string.toast_enable_accessibility),
                    Toast.LENGTH_LONG
                ).show()
                PermissionUtils.openAccessibilitySettings(this)
            }
        }

        findViewById<MaterialButton>(R.id.btnSetupAccessibility).setOnClickListener {
            PermissionUtils.openAccessibilitySettings(this)
        }

        findViewById<MaterialButton>(R.id.btnSetupNotification).setOnClickListener {
            PermissionUtils.openNotificationAccessSettings(this)
        }

        findViewById<MaterialButton>(R.id.btnSetupBattery).setOnClickListener {
            PermissionUtils.openBatteryOptimizationSettings(this)
        }

        findViewById<MaterialButton>(R.id.btnSetupAutostart).setOnClickListener {
            PermissionUtils.openMiuiAutostartSettings(this)
        }

        findViewById<TextView>(R.id.btnResetLayout).setOnClickListener {
            prefs.resetLayoutDefaults()
            syncUiFromPrefs()
            IslandAccessibilityService.instance?.updateOverlayLayout()
        }

        findViewById<MaterialButton>(R.id.btnAllowedApps).setOnClickListener {
            startActivity(Intent(this, AllowedAppsActivity::class.java))
        }
    }

    private fun setupSlidersAndSwitches() {
        seekXOffset.max = IslandPrefs.MAX_OFFSET_X - IslandPrefs.MIN_OFFSET_X
        seekXOffset.setOnSeekBarChangeListener(simpleSeekListener { progress ->
            val value = progress + IslandPrefs.MIN_OFFSET_X
            prefs.offsetX = value
            tvXOffsetValue.text = "$value px"
            IslandAccessibilityService.instance?.updateOverlayLayout()
        })

        seekYOffset.max = IslandPrefs.MAX_OFFSET_Y - IslandPrefs.MIN_OFFSET_Y
        seekYOffset.setOnSeekBarChangeListener(simpleSeekListener { progress ->
            val value = progress + IslandPrefs.MIN_OFFSET_Y
            prefs.offsetY = value
            tvYOffsetValue.text = "$value px"
            IslandAccessibilityService.instance?.updateOverlayLayout()
        })

        seekWidth.max = IslandPrefs.MAX_WIDTH_DP - IslandPrefs.MIN_WIDTH_DP
        seekWidth.setOnSeekBarChangeListener(simpleSeekListener { progress ->
            val value = progress + IslandPrefs.MIN_WIDTH_DP
            prefs.pillWidthDp = value
            tvWidthValue.text = "$value dp"
            IslandAccessibilityService.instance?.updateOverlayLayout()
        })

        seekHeight.max = IslandPrefs.MAX_HEIGHT_DP - IslandPrefs.MIN_HEIGHT_DP
        seekHeight.setOnSeekBarChangeListener(simpleSeekListener { progress ->
            val value = progress + IslandPrefs.MIN_HEIGHT_DP
            prefs.pillHeightDp = value
            tvHeightValue.text = "$value dp"
            IslandAccessibilityService.instance?.updateOverlayLayout()
        })

        seekDuration.max = IslandPrefs.MAX_DURATION_SEC - IslandPrefs.MIN_DURATION_SEC
        seekDuration.setOnSeekBarChangeListener(simpleSeekListener { progress ->
            val seconds = progress + IslandPrefs.MIN_DURATION_SEC
            prefs.durationSeconds = seconds
            tvDurationValue.text = "${seconds}s"
        })

        switchKeepUntilSwiped.setOnCheckedChangeListener { _, isChecked ->
            prefs.keepUntilSwiped = isChecked
            updateDurationSliderState(isChecked)
        }
    }

    private fun syncUiFromPrefs() {
        val x = prefs.offsetX
        val y = prefs.offsetY
        val w = prefs.pillWidthDp
        val h = prefs.pillHeightDp
        val duration = prefs.durationSeconds
        val keep = prefs.keepUntilSwiped

        seekXOffset.progress = x - IslandPrefs.MIN_OFFSET_X
        tvXOffsetValue.text = "$x px"

        seekYOffset.progress = y - IslandPrefs.MIN_OFFSET_Y
        tvYOffsetValue.text = "$y px"

        seekWidth.progress = w - IslandPrefs.MIN_WIDTH_DP
        tvWidthValue.text = "$w dp"

        seekHeight.progress = h - IslandPrefs.MIN_HEIGHT_DP
        tvHeightValue.text = "$h dp"

        seekDuration.progress = duration - IslandPrefs.MIN_DURATION_SEC
        tvDurationValue.text = "${duration}s"

        switchKeepUntilSwiped.isChecked = keep
        updateDurationSliderState(keep)
    }

    private fun updateDurationSliderState(keepUntilSwiped: Boolean) {
        seekDuration.isEnabled = !keepUntilSwiped
        seekDuration.alpha = if (keepUntilSwiped) 0.45f else 1f
    }

    private fun refreshPermissionStatuses() {
        val accessibilityOn = PermissionUtils.isAccessibilityServiceEnabled(this) &&
            IslandAccessibilityService.instance != null
        tvAccessibilityStatus.text = getString(
            if (accessibilityOn) R.string.status_enabled else R.string.status_disabled
        )
        tvAccessibilityStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (accessibilityOn) R.color.status_ok else R.color.status_bad
            )
        )

        val notifOn = PermissionUtils.isNotificationServiceEnabled(this)
        tvNotificationStatus.text = getString(
            if (notifOn) R.string.status_granted else R.string.status_not_granted
        )
        tvNotificationStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (notifOn) R.color.status_ok else R.color.status_bad
            )
        )

        val batteryUnrestricted = PermissionUtils.isIgnoringBatteryOptimizations(this)
        tvBatteryStatus.text = getString(
            if (batteryUnrestricted) R.string.status_unrestricted else R.string.status_optimized
        )
        tvBatteryStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (batteryUnrestricted) R.color.status_ok else R.color.status_warn
            )
        )
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    REQ_POST_NOTIFICATIONS
                )
            }
        }
    }

    private inline fun simpleSeekListener(
        crossinline onChanged: (progress: Int) -> Unit
    ): SeekBar.OnSeekBarChangeListener {
        return object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    onChanged(progress)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        }
    }

    companion object {
        private const val REQ_POST_NOTIFICATIONS = 2001
    }
}
