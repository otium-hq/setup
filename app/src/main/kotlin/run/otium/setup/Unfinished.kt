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
        startForeground(NOTIFICATION, notification())
        return START_STICKY
    }

    private fun notification(): Notification {
        // Reason: LOW makes no sound
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW))
        val back = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
            .setContentTitle(getString(R.string.unfinished_phone))
            .setContentText(getString(R.string.tap_to_go_on))
            .setContentIntent(back)
            .setOngoing(true)
            .build()
    }

    companion object {
        /** `going`: whether setup is still working. With the owner's chat there and nothing going, what's left is for them to do, on the Ready page. */
        fun due(owner: OwnerConfig?, going: Boolean): Boolean = owner == null || (owner.guided && (!owner.greeted || going))

        /** The owner leaves setup. */
        fun show(context: Context) {
            if (!context.getSystemService(DevicePolicyManager::class.java).isDeviceOwnerApp(context.packageName)) return
            // Reason: not startForegroundService: an owner who comes right back would stop it before it's up, and Android ends the app for that
            if (due(OwnerConfig.load(context), Joining.going)) context.startService(Intent(context, Unfinished::class.java))
        }

        fun hide(context: Context) {
            context.stopService(Intent(context, Unfinished::class.java))
        }
    }
}
