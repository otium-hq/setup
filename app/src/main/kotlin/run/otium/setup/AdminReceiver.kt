package run.otium.setup

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context

/** Device-owner anchor: `adb shell dpm set-device-owner run.otium.setup/.AdminReceiver` makes setup the phone manager. */
class AdminReceiver : DeviceAdminReceiver()

/** Puts the owner's name on the lock screen: "This device belongs to Ada". Without one Android says "your organization". Device owner only. */
fun nameOwner(context: Context, logins: List<Login>) {
    val owner = logins.firstNotNullOfOrNull { it.user } ?: return
    context.getSystemService(DevicePolicyManager::class.java)
        .setOrganizationName(ComponentName(context, AdminReceiver::class.java), owner.replaceFirstChar(Char::uppercase))
}
