package com.azan.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.azan.app.playback.AzanPlaybackService
import com.azan.app.storage.AzanPreferences

class AzanAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val prefs = AzanPreferences(context)
        if (!prefs.isAzanEnabled) {
            return
        }

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "AzanApp:AlarmReceiverWakeLock"
        )
        wakeLock.acquire(10_000L)

        try {
            val prayerName = intent.getStringExtra(AzanAlarmScheduler.EXTRA_PRAYER_NAME) ?: "Prayer"
            val serviceIntent = Intent(context, AzanPlaybackService::class.java).apply {
                action = AzanPlaybackService.ACTION_PLAY
                putExtra(AzanPlaybackService.EXTRA_PRAYER_NAME, prayerName)
            }
            ContextCompat.startForegroundService(context, serviceIntent)
            AzanAlarmScheduler.scheduleNextPrayer(context)
        } finally {
            if (wakeLock.isHeld) {
                wakeLock.release()
            }
        }
    }
}
