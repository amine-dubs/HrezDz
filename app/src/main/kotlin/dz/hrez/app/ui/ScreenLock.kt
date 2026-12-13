package dz.hrez.app.ui

import android.app.Activity
import android.app.KeyguardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import dz.hrez.app.R

/** [prompt] is null when the phone has no screen lock. There is nothing to ask for then, so the action goes through. */
internal fun <T : Any> askThenRun(prompt: T?, ask: (T) -> Unit, action: () -> Unit) {
    if (prompt == null) action() else ask(prompt)
}

internal fun runIfConfirmed(resultCode: Int, action: () -> Unit) {
    if (resultCode == Activity.RESULT_OK) action()
}

/**
 * Puts the phone's own screen lock in front of [action], so that someone holding the unlocked phone cannot simply
 * switch the protection off. Use one gate per action and declare it where it is always composed: the answer then
 * still arrives if Android recreates the screen behind the lock (rotation, low memory).
 */
@Composable
fun rememberLockGate(action: () -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        runIfConfirmed(it.resultCode, action)
    }
    return {
        // Deprecated, but it is the one call that works on every version from minSdk 26 without a new library.
        @Suppress("DEPRECATION")
        val prompt = ctx.getSystemService(KeyguardManager::class.java)
            .createConfirmDeviceCredentialIntent(ctx.getString(R.string.lock_title), ctx.getString(R.string.lock_body))
        askThenRun(prompt, launcher::launch, action)
    }
}
