package com.azan.app.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.azan.app.R
import com.azan.app.ui.MainActivity
import java.util.concurrent.CopyOnWriteArraySet

object AzanPlaybackState {
    @Volatile
    var isPlaying: Boolean = false
        private set

    private val listeners = CopyOnWriteArraySet<(Boolean) -> Unit>()

    fun addListener(listener: (Boolean) -> Unit) {
        listeners.add(listener)
        listener(isPlaying)
    }

    fun removeListener(listener: (Boolean) -> Unit) {
        listeners.remove(listener)
    }

    internal fun update(playing: Boolean) {
        isPlaying = playing
        for (listener in listeners) {
            listener(playing)
        }
    }
}

class AzanPlaybackService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopPlaybackAndSelf()
                return START_NOT_STICKY
            }
            ACTION_PLAY, null -> {
                val prayerName = intent?.getStringExtra(EXTRA_PRAYER_NAME)
                    ?: getString(R.string.app_name)
                val notification = buildNotification(prayerName)
                val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
                startAzanPlayback()
                return START_NOT_STICKY
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    override fun onDestroy() {
        releasePlayerAndFocus()
        AzanPlaybackState.update(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startAzanPlayback() {
        releasePlayerAndFocus()
        requestAudioFocus()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val player = MediaPlayer()
        try {
            resources.openRawResourceFd(R.raw.azan_makkah).use { afd ->
                player.setAudioAttributes(audioAttributes)
                player.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                player.prepare()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize MediaPlayer for R.raw.azan_makkah", e)
            player.release()
            stopPlaybackAndSelf()
            return
        }

        player.setOnCompletionListener { stopPlaybackAndSelf() }
        player.setOnErrorListener { _, what, extra ->
            Log.e(TAG, "MediaPlayer error: what=$what extra=$extra")
            stopPlaybackAndSelf()
            true
        }

        mediaPlayer = player
        AzanPlaybackState.update(true)
        player.start()
    }

    private fun stopPlaybackAndSelf() {
        releasePlayerAndFocus()
        AzanPlaybackState.update(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun requestAudioFocus() {
        val manager = audioManager ?: return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { focusChange ->
                if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
                    stopPlaybackAndSelf()
                }
            }
            .build()
        audioFocusRequest = request
        manager.requestAudioFocus(request)
    }

    private fun releasePlayerAndFocus() {
        mediaPlayer?.let { player ->
            try {
                if (player.isPlaying) {
                    player.stop()
                }
            } catch (_: IllegalStateException) {
                // Ignore if already stopped.
            }
            player.release()
        }
        mediaPlayer = null

        audioFocusRequest?.let { request ->
            audioManager?.abandonAudioFocusRequest(request)
        }
        audioFocusRequest = null
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(prayerName: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            2001,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            2002,
            Intent(this, AzanPlaybackService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_azan)
            .setContentTitle(getString(R.string.notification_playing_title, prayerName))
            .setContentText(getString(R.string.notification_playing_text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(R.drawable.ic_stop, getString(R.string.stop_azan), stopIntent)
            .build()
    }

    companion object {
        private const val TAG = "AzanApp"
        private const val CHANNEL_ID = "azan_playback_channel"
        private const val NOTIFICATION_ID = 4001
        const val ACTION_PLAY = "com.azan.app.action.PLAY_AZAN"
        const val ACTION_STOP = "com.azan.app.action.STOP_AZAN"
        const val EXTRA_PRAYER_NAME = "extra_prayer_name"
    }
}
