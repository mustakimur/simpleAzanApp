package com.azan.app.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.azan.app.R
import com.azan.app.alarm.AzanAlarmScheduler
import com.azan.app.calculation.IsnaPrayerCalculator
import com.azan.app.databinding.ActivityMainBinding
import com.azan.app.databinding.DialogSettingsBinding
import com.azan.app.location.DeviceLocationProvider
import com.azan.app.model.PrayerName
import com.azan.app.playback.AzanPlaybackService
import com.azan.app.playback.AzanPlaybackState
import com.azan.app.storage.AzanPreferences
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: AzanPreferences
    private lateinit var locationProvider: DeviceLocationProvider

    private val timeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
    private val dateFormatter = DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy", Locale.getDefault())

    private var activeSettingsTestButton: View? = null

    private val playbackListener: (Boolean) -> Unit = { playing ->
        runOnUiThread {
            binding.cardPlaying.visibility = if (playing) View.VISIBLE else View.GONE
            (activeSettingsTestButton as? com.google.android.material.button.MaterialButton)?.text =
                getString(if (playing) R.string.test_azan_stop else R.string.test_azan_play)
        }
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (granted) {
            fetchDeviceLocation()
        }
        updateNoticeBanner()
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        updateNoticeBanner()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = AzanPreferences(this)
        locationProvider = DeviceLocationProvider(this)

        binding.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_settings) {
                showSettingsDialog()
                true
            } else {
                false
            }
        }

        binding.btnRefreshLocation.setOnClickListener {
            if (hasLocationPermission()) {
                fetchDeviceLocation()
            } else {
                requestLocationPermissions()
            }
        }

        binding.btnStopAzan.setOnClickListener {
            stopAzanPlayback()
        }

        renderCachedOrDefaultState()
        requestStartupPermissions()
    }

    override fun onStart() {
        super.onStart()
        AzanPlaybackState.addListener(playbackListener)
    }

    override fun onResume() {
        super.onResume()
        renderCachedOrDefaultState()
        updateNoticeBanner()
        if (hasLocationPermission() && prefs.getSavedLocation() == null) {
            fetchDeviceLocation()
        }
        AzanAlarmScheduler.scheduleNextPrayer(this)
    }

    override fun onStop() {
        AzanPlaybackState.removeListener(playbackListener)
        locationProvider.cancelPending()
        super.onStop()
    }

    private fun requestStartupPermissions() {
        if (!hasLocationPermission()) {
            requestLocationPermissions()
        } else {
            fetchDeviceLocation()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission()) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun requestLocationPermissions() {
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        )
    }

    private fun fetchDeviceLocation() {
        binding.tvLocation.text = getString(R.string.location_detecting)
        locationProvider.fetchCurrentLocation(
            onResult = { resolved ->
                prefs.saveLocation(resolved.latitude, resolved.longitude, resolved.label)
                renderPrayerTimes(resolved.latitude, resolved.longitude, resolved.label)
                AzanAlarmScheduler.scheduleNextPrayer(this)
                updateNoticeBanner()
            },
            onError = {
                val saved = prefs.getSavedLocation()
                if (saved != null) {
                    renderPrayerTimes(saved.latitude, saved.longitude, saved.label)
                } else {
                    binding.tvLocation.text = getString(R.string.location_unavailable)
                }
            }
        )
    }

    private fun renderCachedOrDefaultState() {
        binding.tvDate.text = LocalDate.now().format(dateFormatter)
        val statusText = getString(
            if (prefs.isAzanEnabled) R.string.azan_enabled_status else R.string.azan_disabled_status
        )
        binding.tvMethodAndStatus.text = "${getString(R.string.method_label)} • $statusText"

        val saved = prefs.getSavedLocation()
        if (saved != null) {
            renderPrayerTimes(saved.latitude, saved.longitude, saved.label)
        } else if (!hasLocationPermission()) {
            binding.tvLocation.text = getString(R.string.location_permission_needed)
        }
    }

    private fun renderPrayerTimes(latitude: Double, longitude: Double, label: String) {
        val zoneId = ZoneId.systemDefault()
        val today = LocalDate.now(zoneId)
        val nowMillis = System.currentTimeMillis()

        binding.tvDate.text = today.format(dateFormatter)
        binding.tvLocation.text = label

        val schedule = IsnaPrayerCalculator.calculateForDate(today, latitude, longitude, zoneId)
        val nextPrayer = IsnaPrayerCalculator.findNextPrayer(nowMillis, latitude, longitude, zoneId)
        val nextToday = schedule.prayers.firstOrNull { it.epochMillis > nowMillis }?.prayer

        val rowViews = mapOf(
            PrayerName.FAJR to Triple(binding.rowFajr, binding.tvFajrNext, binding.tvFajrTime),
            PrayerName.DHUHR to Triple(binding.rowDhuhr, binding.tvDhuhrNext, binding.tvDhuhrTime),
            PrayerName.ASR to Triple(binding.rowAsr, binding.tvAsrNext, binding.tvAsrTime),
            PrayerName.MAGHRIB to Triple(binding.rowMaghrib, binding.tvMaghribNext, binding.tvMaghribTime),
            PrayerName.ISHA to Triple(binding.rowIsha, binding.tvIshaNext, binding.tvIshaTime)
        )

        val defaultRowBg = ContextCompat.getColor(this, R.color.card_bg)
        val nextRowBg = ContextCompat.getColor(this, R.color.next_prayer_bg)

        for (item in schedule.prayers) {
            val (row, badge, timeText) = rowViews.getValue(item.prayer)
            val localTime = Instant.ofEpochMilli(item.epochMillis).atZone(zoneId).toLocalTime()
            timeText.text = localTime.format(timeFormatter)

            val isHighlighted = item.prayer == (nextToday ?: nextPrayer.prayer) &&
                (nextToday != null || item.prayer == PrayerName.FAJR)
            row.setBackgroundColor(if (isHighlighted) nextRowBg else defaultRowBg)
            badge.visibility = if (isHighlighted) View.VISIBLE else View.GONE
        }
    }

    private fun updateNoticeBanner() {
        when {
            !hasLocationPermission() -> {
                showNotice(
                    message = getString(R.string.location_permission_needed),
                    actionLabel = getString(R.string.grant_location)
                ) { requestLocationPermissions() }
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission() -> {
                showNotice(
                    message = getString(R.string.notification_permission_needed),
                    actionLabel = getString(R.string.grant_notifications)
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            prefs.isAzanEnabled && !canScheduleExactAlarms() -> {
                showNotice(
                    message = getString(R.string.exact_alarm_needed),
                    actionLabel = getString(R.string.grant_exact_alarm)
                ) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                            data = Uri.parse("package:$packageName")
                        }
                        startActivity(intent)
                    }
                }
            }
            prefs.isAzanEnabled && !isIgnoringBatteryOptimizations() -> {
                showNotice(
                    message = getString(R.string.battery_optimization_needed),
                    actionLabel = getString(R.string.open_battery_settings)
                ) {
                    openBatteryOptimizationSettings()
                }
            }
            else -> {
                binding.cardNotice.visibility = View.GONE
            }
        }
    }

    private fun showNotice(message: String, actionLabel: String, onClick: () -> Unit) {
        binding.cardNotice.visibility = View.VISIBLE
        binding.tvNoticeMessage.text = message
        binding.btnNoticeAction.text = actionLabel
        binding.btnNoticeAction.setOnClickListener { onClick() }
    }

    private fun showSettingsDialog() {
        val dialogBinding = DialogSettingsBinding.inflate(LayoutInflater.from(this))
        dialogBinding.switchAzanEnabled.isChecked = prefs.isAzanEnabled
        dialogBinding.switchAzanEnabled.setOnCheckedChangeListener { _, isChecked ->
            prefs.isAzanEnabled = isChecked
            if (isChecked) {
                AzanAlarmScheduler.scheduleNextPrayer(this)
            } else {
                AzanAlarmScheduler.cancelScheduledAlarm(this)
            }
            renderCachedOrDefaultState()
            updateNoticeBanner()
        }

        activeSettingsTestButton = dialogBinding.btnTestAzan
        dialogBinding.btnTestAzan.text = getString(
            if (AzanPlaybackState.isPlaying) R.string.test_azan_stop else R.string.test_azan_play
        )
        dialogBinding.btnTestAzan.setOnClickListener {
            if (AzanPlaybackState.isPlaying) {
                stopAzanPlayback()
            } else {
                startTestAzanPlayback()
            }
        }

        val exactOk = canScheduleExactAlarms()
        val batteryOk = isIgnoringBatteryOptimizations()
        dialogBinding.tvDeviceHealthSummary.text =
            "Exact Alarms: ${if (exactOk) "Allowed" else "Restricted"}\n" +
                "Battery Mode: ${if (batteryOk) "Unrestricted" else "Optimized (may delay alarms)"}"

        dialogBinding.btnBatterySettings.visibility = if (batteryOk) View.GONE else View.VISIBLE
        dialogBinding.btnBatterySettings.setOnClickListener {
            openBatteryOptimizationSettings()
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_title)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.close, null)
            .setOnDismissListener {
                activeSettingsTestButton = null
            }
            .show()
    }

    private fun startTestAzanPlayback() {
        val intent = Intent(this, AzanPlaybackService::class.java).apply {
            action = AzanPlaybackService.ACTION_PLAY
            putExtra(AzanPlaybackService.EXTRA_PRAYER_NAME, getString(R.string.test_prayer_label))
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopAzanPlayback() {
        val intent = Intent(this, AzanPlaybackService::class.java).apply {
            action = AzanPlaybackService.ACTION_STOP
        }
        startService(intent)
    }

    private fun hasLocationPermission(): Boolean {
        val coarse = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return coarse || fine
    }

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun canScheduleExactAlarms(): Boolean {
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return AzanAlarmScheduler.canScheduleExact(alarmManager)
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        return powerManager.isIgnoringBatteryOptimizations(packageName)
    }

    private fun openBatteryOptimizationSettings() {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        startActivity(intent)
    }
}
