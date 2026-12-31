package run.otium.setup

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.os.Build

private const val CHANNEL = "unfinished"
private const val NOTIFICATION = 1

/** While the owner is elsewhere: their way back to a phone that isn't finished, and what keeps Android from ending setup's work meanwhile. */
class Unfinished : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION, notification(this))
        // Reason: no intent means Android ended setup and brings back only this
        if (intent == null) goOn(applicationContext)
        return START_STICKY
    }

    companion object {
        /** Whether the owner sees setup. */
        var ownerHere = false

        private fun notification(context: Context): Notification {
            // Reason: LOW makes no sound
            manager(context).createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW))
            val back = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            // Reason: with the chat there, only the big apps are left, and the owner has nothing to do for them
            val greeted = OwnerConfig.load(context)?.greeted == true
            return Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.logo_small)
                .setContentTitle(context.getString(if (greeted) R.string.unfinished_browser else R.string.unfinished_phone))
                .setContentText(context.getString(if (greeted) R.string.goes_on_by_itself else R.string.tap_to_go_on))
                .setContentIntent(back)
                .setOngoing(true)
                // Reason: else Android holds it back for 10 seconds, and refresh finds nothing to change
                .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }
                .build()
        }

        private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

        /** `going`: whether setup is still working. With the owner's chat there and nothing going, what's left is for them to do, on the Ready page; so is another try for a missing app. */
        fun due(owner: OwnerConfig?, going: Boolean): Boolean = owner == null || (owner.guided && (!owner.greeted || (going && !owner.finished)))

        /** Setup was ended while the owner is elsewhere. Sign-ins need the screen, so it goes on by itself only once they're done. */
        private fun goOn(context: Context) {
            OwnerConfig.load(context)?.takeIf { it.greeted }?.let { Joining.goOn(context, it, askForLock = false) }
        }

        /** Setup was ended by its own update. Android brings back the page if it was open, but not this. */
        fun afterUpdate(context: Context) {
            if (ownerHere) return
            goOn(context.applicationContext)
            show(context)
        }

        /** The owner leaves setup. */
        fun show(context: Context) {
            if (!context.getSystemService(DevicePolicyManager::class.java).isDeviceOwnerApp(context.packageName)) return
            // Reason: not startForegroundService: an owner who comes right back would stop it before it's up, and Android ends the app for that
            if (due(OwnerConfig.load(context), Joining.going)) context.startService(Intent(context, Unfinished::class.java))
        }

        /** New words for the notice, if it's there. */
        fun refresh(context: Context) {
            if (manager(context).activeNotifications.any { it.id == NOTIFICATION }) manager(context).notify(NOTIFICATION, notification(context))
        }

        /** The run is over: only an owner who still has something to do keeps the notice. */
        fun hideOnceDone(context: Context) {
            if (!due(OwnerConfig.load(context), going = false)) hide(context)
        }

        fun hide(context: Context) {
            context.stopService(Intent(context, Unfinished::class.java))
        }
    }
}
