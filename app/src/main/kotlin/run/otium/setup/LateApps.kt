package run.otium.setup

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import java.io.IOException

private const val TAG = "LateApps"
private const val JOB = 1
private const val CHANNEL = "late_apps"

/** Not the one of [Unfinished]. */
private const val NOTIFICATION = 2

/**
 * Brings a finished phone what came later: apps a newer setup has on its list, and sign-ins for services the home got since.
 * Installs without a word; a sign-in needs the screen, so that's one notification.
 */
class LateApps : JobService() {
    /** Only this job's own run may be ended with it. */
    @Volatile
    private var run: Thread? = null

    @Volatile
    private var stopped = false

    override fun onStartJob(params: JobParameters): Boolean {
        val owner = OwnerConfig.load(this)?.takeIf { it.finished } ?: return false
        if (Joining.going || SignIn.running) {
            jobFinished(params, true)
            return true
        }
        var answered = false
        Joining.tryAgain(applicationContext, {
            run = Thread.currentThread()
            answered = ask(applicationContext, owner)
            // Reason: a network call swallows the interrupt, and the rest would go over mobile data
            if (stopped) throw InterruptedException()
            due(applicationContext)
        }) {
            announce(applicationContext)
            jobFinished(params, !answered)
        }
        return true
    }

    /** The Wi-Fi is gone, or Android's time for a job is up. True: go on later. */
    override fun onStopJob(params: JobParameters): Boolean {
        stopped = true
        run?.interrupt()
        return true
    }

    companion object {
        fun schedule(context: Context) {
            val job = JobInfo.Builder(JOB, ComponentName(context, LateApps::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).build()
            context.getSystemService(JobScheduler::class.java).schedule(job)
        }

        /** Gets the sign-ins the home has for this phone and it hasn't closed. False if the home can't say right now. */
        fun ask(context: Context, owner: OwnerConfig, url: String = owner.signUp): Boolean = try {
            // Reason: at a first boot setup waits for the home as long as it takes; here the next job asks again
            Phone.signUp(context, url, owner.enrolToken, wait = { throw IOException("the home isn't ready") }).run { signIns ->
                signIns.ntfy?.let { Push.configure(context, it) }
                Logins.save(context, owner.enrolToken, signIns.logins)
                true
            }
            true
        } catch (later: IOException) {
            Log.i(TAG, "asking the home again later: ${later.message}")
            false
        }

        /** The apps on setup's list this phone has never had. Not those the owner took off. */
        fun due(context: Context): Set<String> {
            // Reason: a phone set up before setup kept this list
            if (Grants.granted(context).isEmpty()) Grants.remember(context, Phone.listed.filter { Phone.installed(context, it) })
            return Phone.listed.filter { it !in Grants.granted(context) && !Phone.installed(context, it) }.toSet()
        }

        /** Tells the owner about apps that wait for a sign-in, once for each. */
        fun announce(context: Context) {
            val new = Logins.left(context).map { it.app } - Logins.announced(context)
            if (new.isEmpty()) return
            // Reason: LOW makes no sound; phones update their apps at night
            manager(context).createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.late_apps_channel), NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val notification = Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.logo_small)
                .setContentTitle(context.getString(R.string.late_apps, new.joinToString { it.label }))
                .setContentText(context.getString(R.string.tap_to_sign_in))
                .setContentIntent(open)
                .build()
            manager(context).notify(NOTIFICATION, notification)
            Logins.addAnnounced(context, new)
        }

        /** The owner is in setup, where they can sign in. */
        fun hide(context: Context) = manager(context).cancel(NOTIFICATION)

        private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
    }
}
