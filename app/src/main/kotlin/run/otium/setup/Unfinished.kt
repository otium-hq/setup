package run.otium.setup

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent

private const val CHANNEL = "unfinished"
private const val NOTIFICATION = 1

/** While the owner is elsewhere: their way back to a phone that isn't finished, and what keeps Android from ending setup's work meanwhile. */
class Unfinished : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION, notification(this))
        return START_STICKY
    }

    companion object {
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
                .build()
        }

        private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

        /** `going`: whether setup is still working. With the owner's chat there and nothing going, what's left is for them to do, on the Ready page. */
        fun due(owner: OwnerConfig?, going: Boolean): Boolean = owner == null || (owner.guided && (!owner.greeted || going))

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

        fun hide(context: Context) {
            context.stopService(Intent(context, Unfinished::class.java))
        }
    }
}
