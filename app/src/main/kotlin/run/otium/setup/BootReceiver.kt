package run.otium.setup

import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Opens setup again after a restart, until the first boot is finished. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!context.getSystemService(DevicePolicyManager::class.java).isDeviceOwnerApp(context.packageName)) return
        val owner = OwnerConfig.load(context)
        // Reason: a phone set up from a laptop goes on from there
        val open = owner == null || (owner.guided && !owner.finished)
        if (open) context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
