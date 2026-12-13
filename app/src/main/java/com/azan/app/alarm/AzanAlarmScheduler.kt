package com.azan.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.azan.app.calculation.IsnaPrayerCalculator
import com.azan.app.storage.AzanPreferences
import com.azan.app.ui.MainActivity
import java.time.ZoneId

object AzanAlarmScheduler {

    private const val TAG = "AzanApp"
    private const val REQUEST_CODE_AZAN_ALARM = 1001
    private const val REQUEST_CODE_SHOW_APP = 1002
    const val EXTRA_PRAYER_NAME = "extra_prayer_name"

    fun scheduleNextPrayer(context: Context) {
        val appContext = context.applicationContext
        val prefs = AzanPreferences(appContext)
        if (!prefs.isAzanEnabled) {
            cancelScheduledAlarm(appContext)
            return
        }

        val savedLocation = prefs.getSavedLocation() ?: return
        val nextPrayer = IsnaPrayerCalculator.findNextPrayer(
            nowMillis = System.currentTimeMillis(),
            latitude = savedLocation.latitude,
            longitude = savedLocation.longitude,
            zoneId = ZoneId.systemDefault()
        )

        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val alarmIntent = Intent(appContext, AzanAlarmReceiver::class.java).apply {
            putExtra(EXTRA_PRAYER_NAME, nextPrayer.prayer.displayName)
        }
        val alarmPendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_AZAN_ALARM,
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val showIntent = PendingIntent.getActivity(
            appContext,
            REQUEST_CODE_SHOW_APP,
            Intent(appContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (canScheduleExact(alarmManager)) {
            val clockInfo = AlarmManager.AlarmClockInfo(nextPrayer.epochMillis, showIntent)
            alarmManager.setAlarmClock(clockInfo, alarmPendingIntent)
            Log.d(TAG, "Scheduled exact Azan for ${nextPrayer.prayer.displayName} at ${nextPrayer.epochMillis}")
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                nextPrayer.epochMillis,
                alarmPendingIntent
            )
            Log.w(TAG, "Exact alarm permission missing; scheduled inexact Azan for ${nextPrayer.prayer.displayName}")
        }
    }

    fun cancelScheduledAlarm(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_AZAN_ALARM,
            Intent(appContext, AzanAlarmReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    fun canScheduleExact(alarmManager: AlarmManager): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }
}
