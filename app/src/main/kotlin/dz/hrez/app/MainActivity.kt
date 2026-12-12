package dz.hrez.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dz.hrez.app.data.Locales
import dz.hrez.app.ui.HrezApp
import dz.hrez.app.ui.HrezTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Locales.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A camera photo left unencrypted by an interrupted capture. Not on a restore: that capture may still deliver.
        if (savedInstanceState == null) java.io.File(cacheDir, "shots").deleteRecursively()
        dz.hrez.app.data.Entitlement.load(this)
        dz.hrez.app.ads.Ads.init(this)
        setContent { HrezTheme { HrezApp(onLanguageChanged = { recreate() }) } }
    }
}
