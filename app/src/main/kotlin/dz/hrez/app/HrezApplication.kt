package dz.hrez.app

import android.app.Application
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import dz.hrez.app.data.Prefs

class HrezApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Android tells apps about a correct PIN, but not about a fingerprint or face unlock. While Hrez is in memory
        // (it is, for a while after a wrong attempt woke it up), any unlock restarts the wrong-attempt count.
        // Android may hold this event while the app sleeps and hand it over later, so it only counts if the phone
        // is really unlocked at that moment: a late one arriving during a thief's attempts changes nothing.
        val unlocked = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (!c.getSystemService(KeyguardManager::class.java).isKeyguardLocked) Prefs.resetAttempts(c)
            }
        }
        ContextCompat.registerReceiver(this, unlocked, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_NOT_EXPORTED)
    }
}
