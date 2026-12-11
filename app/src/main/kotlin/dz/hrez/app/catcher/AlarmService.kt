package dz.hrez.app.catcher

import android.app.Notification
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.PendingIntent
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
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
 * It stops when the owner unlocks the phone correctly, or after 2 minutes (6 seconds for the test button).
 * Every step that can fail on some phones is guarded, and the outcome is saved so the Catch tab can show it.
 */
class AlarmService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var tone: ToneGenerator? = null
    private var audio: AudioManager? = null
    private var oldVolume = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { shutDown(); return START_NOT_STICKY }
        if (player != null || tone != null) return START_NOT_STICKY
        val test = intent?.getBooleanExtra(EXTRA_TEST, false) == true
        try {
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
            ServiceCompat.startForeground(this, 2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } catch (e: Exception) {
            return fail("service_" + e.javaClass.simpleName)
        }
        audio = getSystemService(AudioManager::class.java)
        // Some phones refuse volume changes (for example under Do Not Disturb). Play anyway at whatever level is set.
        runCatching {
            val am = audio!!
            oldVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        }
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        var why = ""
        player = try {
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                val id = Prefs.alarmSound(this@AlarmService)
                if (id == AlarmSounds.CUSTOM && AlarmSounds.hasCustom(this@AlarmService)) {
                    setDataSource(AlarmSounds.customFile(this@AlarmService).path)
                } else {
                    resources.openRawResourceFd(AlarmSounds.raw(id)).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                }
                isLooping = true
                setVolume(1f, 1f)
                setOnErrorListener { _, what, _ -> Prefs.setAlarmResult(this@AlarmService, false, "player_$what"); true }
                prepare()
                start()
            }
        } catch (e: Exception) {
            why = e.javaClass.simpleName
            null
        }
        if (player == null) {
            // Fallback so there is always some noise: the phone's emergency-style beeps on the alarm stream.
            tone = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 100) }.getOrNull()
            if (tone == null) return fail("sound_$why")
            beep()
        }
        Prefs.setAlarmResult(this, true, if (player == null) "beeps_only" else "")
        handler.postDelayed({ shutDown() }, if (test) 6_000L else 120_000L)
        return START_NOT_STICKY
    }

    private fun beep() {
        val t = tone ?: return
        t.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 600)
        handler.postDelayed({ beep() }, 700)
    }

    private fun fail(reason: String): Int {
        Prefs.setAlarmResult(this, false, reason)
        shutDown()
        return START_NOT_STICKY
    }

    private fun shutDown() {
        handler.removeCallbacksAndMessages(null)
        runCatching { player?.stop() }
        runCatching { player?.release() }
        runCatching { tone?.release() }
        player = null; tone = null
        if (oldVolume >= 0) runCatching { audio?.setStreamVolume(AudioManager.STREAM_ALARM, oldVolume, 0) }
        oldVolume = -1
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        if (player != null || tone != null) shutDown()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_STOP = "dz.hrez.app.ALARM_STOP"
        private const val EXTRA_TEST = "test"

        private fun pending(c: Context, test: Boolean) = PendingIntent.getForegroundService(
            c, 77, Intent(c, AlarmService::class.java).putExtra(EXTRA_TEST, test), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /**
         * Android blocks starting a sound service from the background, but allows it when an exact alarm fires.
         * So when "Alarms & reminders" is allowed we start through an alarm (about half a second later), and we
         * also try a direct start; the service ignores the second request if the first already made noise.
         */
        fun start(c: Context, test: Boolean): Boolean {
            var viaAlarm = false
            var direct = false
            run {
                try {
                    val am = c.getSystemService(AlarmManager::class.java)
                    if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
                        val show = PendingIntent.getActivity(c, 78, Intent(c, dz.hrez.app.MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                        am.setAlarmClock(AlarmManager.AlarmClockInfo(System.currentTimeMillis() + 500, show), pending(c, test))
                        viaAlarm = true
                    }
                } catch (_: Exception) { }
            }
            try {
                ContextCompat.startForegroundService(c, Intent(c, AlarmService::class.java).putExtra(EXTRA_TEST, test))
                direct = true
            } catch (e: Exception) {
                if (!viaAlarm) Prefs.setAlarmResult(c, false, "start_" + e.javaClass.simpleName)
            }
            return viaAlarm || direct
        }

        fun stop(c: Context) {
            runCatching { c.getSystemService(AlarmManager::class.java).cancel(pending(c, false)) }
            runCatching { c.startService(Intent(c, AlarmService::class.java).setAction(ACTION_STOP)) }
        }
    }
}
