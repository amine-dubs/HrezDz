package dz.hrez.app.catcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dz.hrez.app.R
import dz.hrez.app.data.Locales
import dz.hrez.app.data.Prefs

/**
 * Plays a loud siren with a voice shouting "thief, thief" (Arabic) on the alarm volume.
 * It stops when the owner unlocks the phone correctly, or after 2 minutes (5 seconds for the test button).
 */
class AlarmService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var audio: AudioManager? = null
    private var oldVolume = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { shutDown(); return START_NOT_STICKY }
        if (player != null) return START_NOT_STICKY
        val test = intent?.getBooleanExtra(EXTRA_TEST, false) == true
        val text = Locales.wrap(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("alarm", text.getString(R.string.alarm_title), NotificationManager.IMPORTANCE_HIGH),
        )
        val n: Notification = NotificationCompat.Builder(this, "alarm")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(text.getString(R.string.alarm_notif))
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .build()
        try {
            ServiceCompat.startForeground(this, 2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } catch (e: Exception) {
            stopSelf(); return START_NOT_STICKY
        }
        audio = getSystemService(AudioManager::class.java)
        audio?.let { am ->
            oldVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        }
        player = runCatching {
            MediaPlayer.create(
                this, R.raw.thief_alarm,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                audio!!.generateAudioSessionId(),
            )?.apply { isLooping = true; start() }
        }.getOrNull()
        if (player == null) { shutDown(); return START_NOT_STICKY }
        handler.postDelayed({ shutDown() }, if (test) 6_000L else 120_000L)
        return START_NOT_STICKY
    }

    private fun shutDown() {
        handler.removeCallbacksAndMessages(null)
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        if (oldVolume >= 0) runCatching { audio?.setStreamVolume(AudioManager.STREAM_ALARM, oldVolume, 0) }
        oldVolume = -1
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        if (player != null) shutDown()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_STOP = "dz.hrez.app.ALARM_STOP"
        private const val EXTRA_TEST = "test"

        fun start(c: Context, test: Boolean) {
            runCatching { ContextCompat.startForegroundService(c, Intent(c, AlarmService::class.java).putExtra(EXTRA_TEST, test)) }
        }

        fun stop(c: Context) {
            runCatching { c.startService(Intent(c, AlarmService::class.java).setAction(ACTION_STOP)) }
        }
    }
}
