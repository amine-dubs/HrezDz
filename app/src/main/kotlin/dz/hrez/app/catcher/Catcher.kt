package dz.hrez.app.catcher

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.location.Location
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import dz.hrez.app.R
import dz.hrez.app.data.IntruderStore
import dz.hrez.app.data.Locales
import dz.hrez.app.data.Prefs

/** One number per notification. A shared number makes one replace the other, and the end of a service then removes both. */
object NoticeId { const val CAPTURE = 1; const val ALARM = 2; const val PHOTO = 3; const val EXPIRY = 4; const val FOUND = 5 }

/**
 * Android calls this only when an unlock attempt fails. Nothing runs in between,
 * so there is no battery cost while the phone is just sitting in a pocket.
 */
/** Pure rules for capturing a photo when the phone is unlocked shortly after a failed attempt. */
internal object BreakInRule {
    const val WINDOW_MS = 10 * 60 * 1000L
    fun shouldCapture(dueAt: Long, now: Long, breakInOn: Boolean, captureOn: Boolean, premium: Boolean): Boolean =
        breakInOn && captureOn && premium && dueAt > 0L && now >= dueAt && (now - dueAt) <= WINDOW_MS
}

/** Defers failed-unlock and intruder-photo alerts until the owner unlocks, so an intruder never sees them. */
object OwnerNotice {
    private fun isLocked(c: Context): Boolean =
        c.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true

    fun recordFail(c: Context, wrongCount: Int) {
        if (!isLocked(c)) return
        Prefs.setPendingFailCount(c, maxOf(Prefs.pendingFailCount(c), wrongCount))
    }

    fun recordPhoto(c: Context, ts: Long) {
        // Never notify immediately (especially during a break-in unlock): wait until the owner opens Hrez.
        Prefs.setPendingPhotoTs(c, ts)
    }

    /** Shows any queued intruder photo or failed-unlock notice once the owner opens Hrez (suppressed in discreet mode). */
    fun flush(c: Context) = runCatching {
        val photoTs = Prefs.pendingPhotoTs(c)
        val fails = Prefs.pendingFailCount(c)
        if (photoTs == 0L && fails <= 0) return@runCatching
        Prefs.clearPendingOwnerAlert(c)
        if (Prefs.discreetMode(c)) return@runCatching
        if (!androidx.core.app.NotificationManagerCompat.from(c).areNotificationsEnabled()) return@runCatching
        val text = Locales.wrap(c)
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("photos", text.getString(R.string.notif_photo_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            },
        )
        val intent = Intent(c, dz.hrez.app.MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (photoTs != 0L) intent.putExtra(dz.hrez.app.ui.PhotoToOpen.EXTRA, photoTs)
        val open = android.app.PendingIntent.getActivity(
            c, 0, intent,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = text.getString(if (photoTs != 0L) R.string.notif_photo_title else R.string.notif_attempts_title)
        val body = if (photoTs != 0L) text.getString(R.string.notif_photo_text)
            else text.getString(R.string.notif_attempts_text, fails)
        nm.notify(
            NoticeId.PHOTO,
            NotificationCompat.Builder(c, "photos")
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle(title)
                .setContentText(body)
                .setVisibility(Notification.VISIBILITY_SECRET)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}

class AdminReceiver : DeviceAdminReceiver() {
    private companion object { const val ATTEMPT_WINDOW_MS = BreakInRule.WINDOW_MS }

    private fun startCapture(context: Context, breakIn: Boolean = false) {
        try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, CaptureService::class.java)
                    .putExtra(CaptureService.REAL, true)
                    .putExtra(CaptureService.BREAK_IN, breakIn),
            )
        } catch (e: Exception) {
            // Android refused to start the camera service from the background; the Catch screen shows why.
            Prefs.setResult(context, false, e.javaClass.simpleName)
        }
    }

    override fun onPasswordFailed(context: Context, intent: Intent, user: UserHandle) {
        // Fingerprint and face unlocks never reset the counter, so attempts only add up when they are close in time.
        val now = System.currentTimeMillis()
        val stale = (Prefs.lastFail(context)?.second ?: 0L) < now - ATTEMPT_WINDOW_MS
        val wrong = (if (stale) 0 else Prefs.alarmFails(context)) + 1
        Prefs.setLastFail(context, wrong)  // shown on the Catch tab, so a silent alarm can be diagnosed
        Prefs.alarmLog(context, "wrong code #$wrong")
        val premium = dz.hrez.app.data.Entitlement.isPremium(context)
        val capOn = Prefs.captureEnabled(context)
        val alarmOn = Prefs.alarmEnabled(context)
        val minTrigger = minOf(
            if (capOn) Prefs.threshold(context) else Int.MAX_VALUE,
            if (alarmOn) Prefs.alarmThreshold(context) else Int.MAX_VALUE,
        )
        // Never notify free users, disabled setups, or a single typo (unless explicitly set to trigger at 1).
        if (premium && (capOn || alarmOn) && wrong >= (if (minTrigger == 1) 1 else 2)) {
            OwnerNotice.recordFail(context, wrong)
        }
        // The alarm is Premium: from the chosen wrong attempt count it shouts "thief" until the phone is unlocked.
        Prefs.setAlarmFails(context, wrong)
        if (wrong >= Prefs.alarmThreshold(context)) {
            if (!dz.hrez.app.data.Entitlement.isPremium(context)) Prefs.alarmLog(context, "alarm needs Premium")
            else if (!Prefs.alarmEnabled(context)) Prefs.alarmLog(context, "alarm switch is off")
            // A wrong code typed on an unlocked phone (a "confirm your PIN" screen, Hrez's own lock prompt) is the
            // owner's typo far more often than a thief's: no siren then. The intruder photo below still runs.
            else if (!context.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked) {
                Prefs.alarmLog(context, "phone is unlocked: no alarm")
            } else {
                val pending = goAsync()
                if (AlarmService.start(context)) pending.finish() else AlarmFallback.play(context, pending)
            }
        }
        // The intruder photo and the email alert are the premium part.
        if (!dz.hrez.app.data.Entitlement.isPremium(context)) return
        if (!Prefs.captureEnabled(context)) return
        val n = (if (stale) 0 else Prefs.fails(context)) + 1
        if (n < Prefs.threshold(context)) {
            Prefs.setFails(context, n)
            Prefs.setBreakInDueAt(context, now)  // photo did not trigger yet; catch a lucky guess on unlock
            return
        }
        Prefs.setFails(context, 0)
        Prefs.setBreakInDueAt(context, 0L)  // photo is already running for this attempt; skip duplicate break-in shot
        startCapture(context)
    }

    override fun onPasswordSucceeded(context: Context, intent: Intent, user: UserHandle) {
        val now = System.currentTimeMillis()
        val dueAt = Prefs.breakInDueAt(context)
        Prefs.setBreakInDueAt(context, 0L)
        Prefs.setFails(context, 0)
        Prefs.setAlarmFails(context, 0)
        AlarmService.stop(context)
        OwnerNotice.flush(context)
        if (BreakInRule.shouldCapture(
                dueAt = dueAt, now = now,
                breakInOn = Prefs.breakInEnabled(context),
                captureOn = Prefs.captureEnabled(context),
                premium = dz.hrez.app.data.Entitlement.isPremium(context),
            )
        ) {
            startCapture(context, breakIn = true)
        }
    }
}

/** Runs for a few seconds: one front-camera photo, last known location, encrypted save, then stops itself. */
class CaptureService : LifecycleService() {
    companion object {
        /** Set when a wrong unlock started the capture (not the "test" button): the owner then gets a notice. */
        const val REAL = "real"
        /** Set when triggered right after unlock (break-in photo): skips queueing a notification. */
        const val BREAK_IN = "break_in"
        private const val FIX_WAIT_MS = 10_000L
    }
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: View? = null
    private var provider: ProcessCameraProvider? = null
    private var busy = false
    private var done = false
    private var real = false
    private var breakIn = false
    private var takeBack = false
    private var frontShot: Triple<ByteArray, Int, Long>? = null
    private var backShot: Triple<ByteArray, Int, Long>? = null
    private val fixes = mutableListOf<Location>()
    private val fixRequests = mutableListOf<android.os.CancellationSignal>()
    private var startedAt = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (busy) return START_NOT_STICKY
        busy = true
        real = intent?.getBooleanExtra(REAL, false) == true
        breakIn = intent?.getBooleanExtra(BREAK_IN, false) == true
        takeBack = Prefs.backCameraEnabled(this) && dz.hrez.app.data.Entitlement.isAdFree(this)
        frontShot = null
        backShot = null
        startedAt = System.currentTimeMillis()
        val text = Locales.wrap(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("capture", text.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val discreet = Prefs.discreetMode(this)
        val notification: Notification = NotificationCompat.Builder(this, "capture")
            .setSmallIcon(if (discreet) android.R.drawable.ic_menu_manage else android.R.drawable.ic_menu_camera)
            .setContentTitle(text.getString(if (discreet) R.string.notif_discreet_title else R.string.notif_title))
            .setContentText(text.getString(if (discreet) R.string.notif_discreet_text else R.string.notif_text))
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .build()
        var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        if (hasLocation()) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        try {
            ServiceCompat.startForeground(this, NoticeId.CAPTURE, notification, types)
        } catch (e: Exception) {
            finish(false, e.javaClass.simpleName)
            return START_NOT_STICKY
        }
        addOverlay()
        handler.postDelayed({
            if (frontShot != null) saveShots() else finish(false, "timeout")
        }, if (takeBack) 25_000L else 20_000L)
        askFreshLocation()
        captureLens(CameraSelector.DEFAULT_FRONT_CAMERA, isBack = false)
        return START_NOT_STICKY
    }

    private fun hasLocation() =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** A 1-pixel invisible window. On some phones it lets the camera start while the screen is locked. */
    private fun addOverlay() {
        if (!Settings.canDrawOverlays(this)) return
        runCatching {
            val v = View(this)
            val lp = WindowManager.LayoutParams(
                1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT,
            )
            getSystemService(WindowManager::class.java).addView(v, lp)
            overlay = v
        }
    }

    private fun captureLens(selector: CameraSelector, isBack: Boolean) {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (done) return@addListener
            try {
                val p = future.get().also { provider = it }
                val ic = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                p.unbindAll()
                p.bindToLifecycle(this, selector, ic)
                // Short pause so the sensor can settle exposure before the shot.
                handler.postDelayed({
                    if (done) return@postDelayed
                    ic.takePicture(
                        ContextCompat.getMainExecutor(this),
                        object : ImageCapture.OnImageCapturedCallback() {
                            override fun onCaptureSuccess(image: ImageProxy) {
                                if (done) { image.close(); return }
                                val buf = image.planes[0].buffer
                                val bytes = ByteArray(buf.remaining()).also { buf.get(it) }
                                val rotation = image.imageInfo.rotationDegrees
                                image.close()
                                val ts = System.currentTimeMillis()
                                if (isBack) {
                                    backShot = Triple(bytes, rotation, ts)
                                    saveShots()
                                } else {
                                    frontShot = Triple(bytes, rotation, ts)
                                    // Brief pause lets OEM camera HALs release the front lens cleanly before binding the rear one.
                                    if (takeBack) handler.postDelayed({ if (!done) captureLens(CameraSelector.DEFAULT_BACK_CAMERA, isBack = true) }, 250)
                                    else saveShots()
                                }
                            }

                            override fun onError(exception: ImageCaptureException) {
                                // A back-camera failure must not drop the front selfie we already captured.
                                if (isBack) saveShots() else finish(false, "camera_${exception.imageCaptureError}")
                            }
                        },
                    )
                }, 700)
            } catch (e: Exception) {
                if (isBack) saveShots() else finish(false, e.javaClass.simpleName)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    /**
     * The "last known" position can be minutes old and only cell-tower accurate, so a fresh fix is asked from
     * every location source at once (satellite, network, and the combined one on Android 12+), in parallel with the photo.
     */
    @android.annotation.SuppressLint("MissingPermission")  // hasLocation() is checked first
    private fun askFreshLocation() {
        if (!hasLocation() || android.os.Build.VERSION.SDK_INT < 30) return
        val lm = getSystemService(LocationManager::class.java)
        val sources = buildList {
            if (android.os.Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER); add(LocationManager.NETWORK_PROVIDER)
        }
        for (p in sources) runCatching {
            if (lm.isProviderEnabled(p)) {
                val signal = android.os.CancellationSignal().also { fixRequests += it }
                lm.getCurrentLocation(p, signal, ContextCompat.getMainExecutor(this)) { loc -> if (loc != null) fixes += loc }
            }
        }
    }

    /** Picks the most accurate position from the last two minutes, fresh fixes first; else the newest one known. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun bestLocation(): Location? {
        if (!hasLocation()) return null
        val lm = getSystemService(LocationManager::class.java)
        val known = runCatching { lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) } }.getOrDefault(emptyList())
        val all = fixes + known
        val recent = all.filter { System.currentTimeMillis() - it.time < 2 * 60_000L }
        return recent.minByOrNull { if (it.hasAccuracy()) it.accuracy else Float.MAX_VALUE } ?: all.maxByOrNull { it.time }
    }

    /** Waits for a precise fix (at most FIX_WAIT_MS from the start), then saves captured photo(s) with the best position. */
    private fun saveShots() {
        if (done) return
        val front = frontShot ?: run { finish(false, "no_photo"); return }
        val precise = fixes.any { it.hasAccuracy() && it.accuracy <= 50f }
        if (!precise && hasLocation() && System.currentTimeMillis() - startedAt < FIX_WAIT_MS) {
            handler.postDelayed({ if (!done) saveShots() }, 500)
            return
        }
        try {
            val loc = bestLocation()
            val store = IntruderStore(this)
            val frontTs = front.third
            store.save(frontTs, front.first, front.second, loc?.latitude, loc?.longitude, lens = "front")
            dz.hrez.app.data.SafExport.enqueue(this, frontTs)
            val backTs = backShot?.let { back ->
                val ts = maxOf(back.third, frontTs + 1L)
                store.save(ts, back.first, back.second, loc?.latitude, loc?.longitude, lens = "back")
                dz.hrez.app.data.SafExport.enqueue(this, ts)
                ts
            } ?: 0L
            AlertWorker.enqueue(this, frontTs, extraTs = backTs)  // 1 email with both photos; Telegram sends each cleanly
            if (real && !breakIn) OwnerNotice.recordPhoto(this, frontTs)
            finish(true, "")
        } catch (e: Exception) {
            finish(false, e.javaClass.simpleName)
        }
    }

    private fun finish(ok: Boolean, reason: String) {
        if (done) return
        done = true
        handler.removeCallbacksAndMessages(null)
        fixRequests.forEach { runCatching { it.cancel() } }
        Prefs.setResult(this, ok, reason)
        runCatching { provider?.unbindAll() }
        overlay?.let { v -> runCatching { getSystemService(WindowManager::class.java).removeView(v) } }
        overlay = null
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
