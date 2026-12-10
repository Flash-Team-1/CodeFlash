package dev.ide.android

import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import dev.ide.platform.log.Log
import dev.ide.ui.backend.UiVcsActivity
import dev.ide.ui.backend.VcsService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Keeps a Git clone (or fetch, pull, push) going while the user is on another screen or in another app.
 *
 * The work itself runs on the backend's own scope, so leaving the Clone screen does not stop it. Android still
 * freezes a process with nothing in the foreground, so while the work is busy this service keeps the process in
 * the foreground with a progress notification. When the work ends while the app is out of sight, a second
 * notification says so, and tapping it opens the app.
 */
class CloneForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val progress = CloneForeground.progress
        if (progress == null) {
            // The work ended between the request and this call. A service started for the foreground must enter it once.
            enter(CloneForeground.Progress("CodeAssist", "Finished", percent = -1))
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        enter(progress)
        return START_NOT_STICKY
    }

    private fun enter(progress: CloneForeground.Progress) {
        runCatching {
            val notification = CloneForeground.progressNotification(this, progress)
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(CloneForeground.PROGRESS_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(CloneForeground.PROGRESS_ID, notification)
            }
        }.onFailure {
            // Not allowed from the background on Android 12+. The work still runs while the app is in front.
            Log.logger("ide.vcs").warn("clone foreground service did not start: ${it.message}")
        }
    }
}

/** Watches the Git work and keeps [CloneForegroundService] in step with it. One per process. */
object CloneForeground {
    private val log = Log.logger("ide.vcs")

    private const val PROGRESS_CHANNEL = "vcs_progress"
    private const val DONE_CHANNEL = "vcs_done"
    internal const val PROGRESS_ID = 7303
    private const val DONE_ID = 7304

    /** What the progress notification says now, or null when no work is running. */
    @Volatile var progress: Progress? = null
        private set

    /** How many of the app's activities are on screen. Zero means the user is in another app. */
    @Volatile private var visibleActivities = 0

    private var running = false

    /** [percent] is 0 to 100, or -1 when the work does not report how far it has got. */
    data class Progress(val title: String, val text: String, val percent: Int)

    fun attach(context: Context, vcs: VcsService, scope: CoroutineScope) {
        val app = context.applicationContext
        (app as? Application)?.registerActivityLifecycleCallbacks(visibility)
        scope.launch(Dispatchers.Main) {
            var wasBusy = false
            var last: Progress? = null
            vcs.activity.collect { activity ->
                if (activity.busy) {
                    val next = progressFor(activity)
                    if (next != last) {
                        last = next
                        progress = next
                        apply(app, next)
                    }
                } else {
                    if (wasBusy) finished(app)
                    last = null
                    progress = null
                    apply(app, null)
                }
                wasBusy = activity.busy
            }
        }
    }

    private fun progressFor(activity: UiVcsActivity): Progress {
        val percent = if (activity.fraction >= 0f) (activity.fraction * 100f).toInt().coerceIn(0, 100) else -1
        val title = "Git is working"
        val text = activity.task.ifBlank { "Working…" }
        return Progress(title, text, percent)
    }

    private fun apply(context: Context, next: Progress?) {
        val intent = Intent(context, CloneForegroundService::class.java)
        when {
            next == null -> if (running) {
                running = false
                runCatching { context.stopService(intent) }
            }
            !running -> {
                // Allowed only while the app is in front, which is when a clone starts from the Clone screen.
                runCatching { context.startForegroundService(intent) }
                    .onSuccess { running = true }
                    .onFailure { log.warn("clone foreground service could not be started: ${it.message}") }
            }
            else -> runCatching {
                context.getSystemService(NotificationManager::class.java)
                    ?.notify(PROGRESS_ID, progressNotification(context, next))
            }
        }
    }

    /**
     * The work ended. If the user is still looking at the app there is nothing to add: the Clone screen shows the
     * result. If they are somewhere else, say so, and let a tap bring them back.
     */
    private fun finished(context: Context) {
        if (visibleActivities > 0) return
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            ensureChannel(manager, DONE_CHANNEL, "Git tasks", NotificationManager.IMPORTANCE_DEFAULT,
                "Shown when a Git task such as a clone finishes while the app is in the background")
            val notification = Notification.Builder(context, DONE_CHANNEL)
                .setContentTitle("Git task finished")
                .setContentText("Open CodeAssist to see the result.")
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setAutoCancel(true)
                .apply { openAppIntent(context)?.let { setContentIntent(it) } }
                .build()
            manager.notify(DONE_ID, notification)
        }.onFailure { log.warn("could not post the finished notification: ${it.message}") }
    }

    fun progressNotification(context: Context, p: Progress): Notification {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager?.let {
            ensureChannel(it, PROGRESS_CHANNEL, "Git progress", NotificationManager.IMPORTANCE_LOW,
                "Shown while a Git task such as a clone is running")
        }
        return Notification.Builder(context, PROGRESS_CHANNEL)
            .setContentTitle(p.title)
            .setContentText(p.text)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .setOnlyAlertOnce(true) // each progress update re-posts; only the first may make a sound
            .apply {
                openAppIntent(context)?.let { setContentIntent(it) }
                if (p.percent >= 0) setProgress(100, p.percent, false) else setProgress(0, 0, true)
            }
            .build()
    }

    private fun ensureChannel(manager: NotificationManager, id: String, name: String, importance: Int, description: String) {
        if (manager.getNotificationChannel(id) == null) {
            manager.createNotificationChannel(NotificationChannel(id, name, importance).apply { this.description = description })
        }
    }

    private fun openAppIntent(context: Context): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }

    private val visibility = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) { visibleActivities++ }
        override fun onActivityStopped(activity: Activity) { visibleActivities = (visibleActivities - 1).coerceAtLeast(0) }
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
        override fun onActivityResumed(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
    }
}
