package run.otium.setup

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/** Permissions setup grants each installed app up front, so none has to ask the owner. Device owner only. */
object Grants {
    // Reason: no Manifest constant for it in every SDK setup builds against
    const val ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

    // Reason: Android 17 drops a targetSdk-37 app's LAN connections (Home Assistant's server, say) until it
    // holds this; it doesn't exist before SDK 37
    private const val LOCAL_NETWORK_SDK = 37

    /** What DAVx5 needs to put the home's calendar and contacts on the phone. */
    private val DAV = listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

    /** What to grant an app on `sdk`, given the permissions it `requested`. */
    fun forApp(sdk: Int, requested: List<String>): List<String> {
        val localNetwork = ACCESS_LOCAL_NETWORK.takeIf { sdk >= LOCAL_NETWORK_SDK && it in requested }
        return listOfNotNull(Manifest.permission.POST_NOTIFICATIONS, localNetwork)
    }

    /** Grants each installed app in `packages` what [forApp] gives it. */
    fun grant(context: Context, packages: List<String>) {
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val admin = ComponentName(context, AdminReceiver::class.java)
        packages.forEach { pkg ->
            val dav = if (pkg == LoginApp.DAVX5.packageName) DAV else emptyList()
            (forApp(Build.VERSION.SDK_INT, requested(context, pkg)) + dav).forEach {
                // Reason: Android skips a grant it has already made, even if the app was removed and installed again since
                dpm.setPermissionGrantState(admin, pkg, it, DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT)
                // Reason: returns false (no throw) for apps that don't request it; those just stay as they are
                dpm.setPermissionGrantState(admin, pkg, it, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED)
            }
        }
    }

    private fun requested(context: Context, packageName: String): List<String> = try {
        context.packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toList()
    } catch (_: PackageManager.NameNotFoundException) {
        // Reason: a failed install leaves nothing to grant
        emptyList()
    }
}
