package run.otium.setup

import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** After a restart or an update of setup: tidies up a sign-in it cut short, and has a finished phone look for [LateApps], at once and then every day. Until the first boot is finished, a restart also opens setup again, and an update brings back the notice. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!context.getSystemService(DevicePolicyManager::class.java).isDeviceOwnerApp(context.packageName)) return
        Grants.tidyUp(context)
        val owner = OwnerConfig.load(context)
        if (owner?.finished == true) LateApps.schedule(context)
        // Reason: an update comes at any time, and a page out of nowhere would only startle the owner
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) return Unfinished.afterUpdate(context)
        // Reason: a phone set up from a laptop goes on from there
        val open = owner == null || (owner.guided && !owner.finished)
        if (open) context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
