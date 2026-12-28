package dz.hrez.app.catcher

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.KeyguardManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
 * Plays the chosen siren/voice on the alarm volume until the owner unlocks correctly, or for 2 minutes.
 * Every step that can fail on some phones is guarded and written to the step log shown in the Catch tab.
 */
class AlarmService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var tone: ToneGenerator? = null
    private var audio: AudioManager? = null
    private var oldVolume = -1
    private var unlockWatcher: BroadcastReceiver? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Foreground first, before any early return: Android closes the app if a service started this way
        // stops before calling startForeground().
        goForeground()
        if (player != null || tone != null) return START_NOT_STICKY  // already sounding
        Prefs.alarmLog(this, "service started")
        if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            Prefs.alarmLog(this, "phone is already unlocked: no alarm")
            shutDown()
            return START_NOT_STICKY
        }
        audio = getSystemService(AudioManager::class.java)
        return startSound()
    }

    private fun goForeground() {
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
            ServiceCompat.startForeground(this, NoticeId.ALARM, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            Prefs.alarmLog(this, "foreground ok")
        } catch (e: Exception) {
            // Keep going: the siren can still play for a while even if Android refused the foreground status.
            Prefs.alarmLog(this, "foreground refused: " + e.javaClass.simpleName)
        }
    }

    private fun startSound(): Int {
        runCatching {
            val am = audio!!
            oldVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
            Prefs.alarmLog(this, "alarm volume ${oldVolume} -> max")
        }.onFailure { Prefs.alarmLog(this, "volume change refused: " + it.javaClass.simpleName) }
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        var why = ""
        val id = Prefs.alarmSound(this)
        player = try {
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                if (id == AlarmSounds.CUSTOM && AlarmSounds.hasCustom(this@AlarmService)) {
                    setDataSource(AlarmSounds.customFile(this@AlarmService).path)
                } else {
                    resources.openRawResourceFd(AlarmSounds.raw(id)).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                }
                isLooping = true
                setVolume(1f, 1f)
                setOnErrorListener { _, what, extra -> Prefs.alarmLog(this@AlarmService, "player error $what/$extra"); true }
                prepare()
                start()
            }
        } catch (e: Exception) {
            why = e.javaClass.simpleName
            Prefs.alarmLog(this, "player failed: $why")
            null
        }
        if (player == null) {
            tone = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 100) }.getOrNull()
            if (tone == null) { Prefs.setAlarmResult(this, false, "sound_$why"); shutDown(); return START_NOT_STICKY }
            Prefs.alarmLog(this, "beeps only")
            beep()
        } else Prefs.alarmLog(this, "playing $id")
        Prefs.setAlarmResult(this, true, if (player == null) "beeps_only" else "")
        watchForUnlock()
        if (oldVolume >= 0) keepLoud()
        handler.postDelayed({ shutDown() }, 120_000L)
        return START_NOT_STICKY
    }

    /** Fingerprint and face unlock do not tell device-admin apps anything, so listen for the unlock itself. */
    private fun watchForUnlock() {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                Prefs.alarmLog(c, "phone unlocked: alarm stops")
                Prefs.setAlarmFails(c, 0); Prefs.setFails(c, 0)
                OwnerNotice.flush(c)
                shutDown()
            }
        }
        runCatching {
            ContextCompat.registerReceiver(this, r, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_NOT_EXPORTED)
            unlockWatcher = r
        }.onFailure { Prefs.alarmLog(this, "unlock watcher failed: " + it.javaClass.simpleName) }
    }

    /** A thief's first move is the volume button, so the alarm volume is put back to maximum while it sounds. */
    private fun keepLoud() {
        runCatching { audio?.let { it.setStreamVolume(AudioManager.STREAM_ALARM, it.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0) } }
        handler.postDelayed({ keepLoud() }, 500)
    }

    private fun beep() {
        val t = tone ?: return
        t.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 600)
        handler.postDelayed({ beep() }, 700)
    }

    private fun shutDown() {
        handler.removeCallbacksAndMessages(null)
        unlockWatcher?.let { runCatching { unregisterReceiver(it) } }
        unlockWatcher = null
        runCatching { player?.stop() }
        runCatching { player?.release() }
        runCatching { tone?.release() }
        val wasOn = player != null || tone != null
        player = null; tone = null
        if (oldVolume >= 0) runCatching { audio?.setStreamVolume(AudioManager.STREAM_ALARM, oldVolume, 0) }
        oldVolume = -1
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        if (wasOn) Prefs.alarmLog(this, "alarm stopped")
        stopSelf()
    }

    override fun onDestroy() {
        if (player != null || tone != null) shutDown()
        super.onDestroy()
    }

    companion object {
        private fun pending(c: Context) = PendingIntent.getForegroundService(
            c, 77, Intent(c, AlarmService::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /**
         * Starts the siren. First the plain way; if Android refuses a sound service from the background, through an
         * alarm-clock entry (apps are allowed to start sound services when their alarm fires). Returns false if both fail.
         */
        fun start(c: Context): Boolean {
            try {
                ContextCompat.startForegroundService(c, Intent(c, AlarmService::class.java))
                Prefs.alarmLog(c, "start: direct ok")
                return true
            } catch (e: Exception) {
                Prefs.alarmLog(c, "start: direct refused " + e.javaClass.simpleName)
            }
            try {
                val am = c.getSystemService(AlarmManager::class.java)
                if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
                    val show = PendingIntent.getActivity(c, 78, Intent(c, dz.hrez.app.MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                    am.setAlarmClock(AlarmManager.AlarmClockInfo(System.currentTimeMillis() + 300, show), pending(c))
                    Prefs.alarmLog(c, "start: via alarm clock")
                    return true
                }
                Prefs.alarmLog(c, "start: exact alarms not allowed")
            } catch (e: Exception) {
                Prefs.alarmLog(c, "start: alarm clock failed " + e.javaClass.simpleName)
            }
            return false
        }

        fun stop(c: Context) {
            runCatching { c.getSystemService(AlarmManager::class.java).cancel(pending(c)) }
            runCatching { c.stopService(Intent(c, AlarmService::class.java)) }
        }
    }
}
