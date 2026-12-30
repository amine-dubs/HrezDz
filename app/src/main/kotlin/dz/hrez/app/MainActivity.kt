package dz.hrez.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dz.hrez.app.data.Locales
import dz.hrez.app.ui.HrezApp
import dz.hrez.app.ui.HrezTheme
import dz.hrez.app.ui.PhotoToOpen

class MainActivity : ComponentActivity() {
    private var justCreated = false

    // Not Locales.wrap: printing only works from a context that belongs to the activity, and a wrapped one does not.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        Locales.override(newBase)?.let(::applyOverrideConfiguration)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A camera photo left unencrypted by an interrupted capture. Not on a restore: that capture may still deliver.
        if (savedInstanceState == null) java.io.File(cacheDir, "shots").deleteRecursively()
        // Not on a restore or a start from the recent-apps list: both repeat the old intent.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) readPhoto(intent)
        dz.hrez.app.data.Entitlement.load(this)
        dz.hrez.app.catcher.ExpiryReminder.sync(this)
        dz.hrez.app.catcher.FoundNotice.sync(this, force = false)
        dz.hrez.app.data.Billing.ensureSync(this)
        dz.hrez.app.data.Billing.init(this)
        justCreated = true
        dz.hrez.app.ads.Ads.init(this)
        setContent { HrezTheme { HrezApp(onLanguageChanged = { recreate() }) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readPhoto(intent)
    }

    private fun readPhoto(intent: Intent) {
        val ts = intent.getLongExtra(PhotoToOpen.EXTRA, 0L)
        if (ts != 0L) PhotoToOpen.ts = ts
    }

    override fun onResume() {
        super.onResume()
        // Hrez cannot open over the lock screen, so whoever sees it has unlocked the phone: start counting again.
        dz.hrez.app.data.Prefs.resetAttempts(this)
        dz.hrez.app.catcher.OwnerNotice.flush(this)
        if (justCreated) justCreated = false else dz.hrez.app.data.Billing.refresh(this)
    }
}
