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
import java.net.HttpURLConnection
import kotlin.concurrent.thread

private const val TAG = "LateApps"
private const val JOB = 1
private const val DAY_MS = 24 * 60 * 60_000L
private const val CHANNEL = "late_apps"

/** Not the one of [Unfinished]. */
private const val NOTIFICATION = 2

/**
 * Brings a finished phone what came later: apps a newer setup has on its list, sign-ins for services the home got since, and what a newer Mercury needs.
 * Installs without a word; a sign-in needs the screen, so that's one notification.
 */
class LateApps : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val owner = OwnerConfig.load(this)?.takeIf { it.finished } ?: return false
        if (Joining.going || SignIn.running) {
            jobFinished(params, true)
            return true
        }
        var answered = false
        var handedOver = false
        Joining.tryAgain(applicationContext, {
            answered = ask(applicationContext, owner)
            handedOver = MercuryApp.look(applicationContext)
            // Reason: the job comes back sooner until the home answers, and the apps get one try a day
            if (answered) due(applicationContext) else emptySet()
        }) {
            announce(applicationContext)
            // Reason: Mercury needs a moment to sign in, and Android may end setup once its job is over. Not part of the run, as the owner may open setup meanwhile
            thread(name = "late-mercury") {
                if (handedOver) MercuryApp.settle(applicationContext)
                jobFinished(params, !answered)
            }
        }
        return true
    }

    /** The Wi-Fi is gone, or Android's time for a job is up. True: go on later. */
    override fun onStopJob(params: JobParameters): Boolean {
        Joining.stop()
        return true
    }

    companion object {
        /** Once a day, the first time as soon as there's Wi-Fi: a home gets a new service, or has its photos back after a restore, and nobody restarts a phone for that. */
        fun schedule(context: Context) {
            val job = JobInfo.Builder(JOB, ComponentName(context, LateApps::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setPeriodic(DAY_MS)
            jobs(context).schedule(job.build())
        }

        /** Gets the sign-ins the home has for this phone and it hasn't closed. False if the home can't say right now. */
        fun ask(context: Context, owner: OwnerConfig, url: String = owner.signUp): Boolean = try {
            // Reason: at a first boot setup waits for the home as long as it takes; here the next job asks again
            val result = Phone.signUp(context, url, owner.enrolToken, wait = { throw IOException("the home isn't ready") }).run { signIns ->
                signIns.ntfy?.let { Push.configure(context, it) }
                Logins.save(context, owner.enrolToken, signIns.logins)
                true
            }
            // Reason: the home has signed this phone out, and would only say so again every day. A new code schedules the job anew
            if (result is SignUpResult.Refused && result.status == HttpURLConnection.HTTP_CONFLICT) jobs(context).cancel(JOB)
            true
        } catch (later: IOException) {
            Log.i(TAG, "asking the home again later: ${later.message}")
            false
        }

        /** The apps on setup's list that never came, as they're new or couldn't be had. Not those the owner took off. One they got elsewhere is here once: the round then counts it as there. */
        fun due(context: Context): Set<String> {
            // Reason: a phone set up before setup kept this list
            if (Grants.granted(context).isEmpty()) Grants.remember(context, Phone.listed(context).filter { Phone.installed(context, it) })
            return Phone.listed(context).filter { it !in Grants.granted(context) }.toSet()
        }

        /** Tells the owner about apps that wait for a sign-in: once for each, but every time for Immich. Whoever swiped that away would think their photos are safe. */
        fun announce(context: Context) {
            val waiting = Logins.left(context).map { it.app }.filter { it == LoginApp.IMMICH || it !in Logins.announced(context) }
            if (waiting.isEmpty()) return
            val names = waiting.joinToString { context.getString(it.label) }
            val photos = LoginApp.IMMICH in waiting
            // Reason: LOW makes no sound; phones update their apps at night
            manager(context).createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.late_apps_channel), NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val notification = Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.logo_small)
                .setContentTitle(if (photos) context.getString(R.string.photos_not_saved) else context.getString(R.string.late_apps, names))
                .setContentText(if (photos) context.getString(R.string.tap_to_sign_in_to, names) else context.getString(R.string.tap_to_sign_in))
                .setContentIntent(open)
                .build()
            manager(context).notify(NOTIFICATION, notification)
            Logins.addAnnounced(context, waiting)
        }

        /** The owner is in setup, where they can sign in. */
        fun hide(context: Context) = manager(context).cancel(NOTIFICATION)

        private fun jobs(context: Context) = context.getSystemService(JobScheduler::class.java)

        private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
    }
}
