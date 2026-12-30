package dz.hrez.app.data

import android.app.Activity
import android.content.Context

/** No-op stub for the direct website APK (uses activation codes instead of Google Play Billing). */
object Billing {
    fun init(activity: Activity) {}
    fun refresh(activity: Activity) {}
    fun ensureSync(context: Context) {}
    fun scheduleSync(context: Context) {}
    fun cancelSync(context: Context) {}
}
