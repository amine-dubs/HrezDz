package dz.hrez.app.catcher

import android.content.BroadcastReceiver
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import dz.hrez.app.data.Prefs

/**
 * Last resort when Android refuses to start the alarm service from the background: play the siren straight from
 * the unlock-failure broadcast. A broadcast may only run for about ten seconds, so this lasts nine.
 */
object AlarmFallback {
    fun play(c: Context, pending: BroadcastReceiver.PendingResult) {
        val handler = Handler(Looper.getMainLooper())
        var player: MediaPlayer? = null
        var old = -1
        val am = c.getSystemService(AudioManager::class.java)
        try {
            runCatching { old = am.getStreamVolume(AudioManager.STREAM_ALARM); am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0) }
            val id = Prefs.alarmSound(c)
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                if (id == AlarmSounds.CUSTOM && AlarmSounds.hasCustom(c)) setDataSource(AlarmSounds.customFile(c).path)
                else c.resources.openRawResourceFd(AlarmSounds.raw(id)).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                isLooping = true
                prepare(); start()
            }
            Prefs.setAlarmResult(c, true, "short_fallback")
            Prefs.alarmLog(c, "fallback siren playing (9 s)")
        } catch (e: Exception) {
            Prefs.setAlarmResult(c, false, "fallback_" + e.javaClass.simpleName)
            Prefs.alarmLog(c, "fallback failed: " + e.javaClass.simpleName)
        }
        handler.postDelayed({
            runCatching { player?.stop() }; runCatching { player?.release() }
            if (old >= 0) runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, old, 0) }
            pending.finish()
        }, 9_000)
    }
}
