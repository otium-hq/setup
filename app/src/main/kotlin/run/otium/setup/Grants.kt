package run.otium.setup

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.UserManager
import android.provider.MediaStore
import android.util.Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private const val TAG = "Grants"
private const val PHONE = "org.fossify.phone"
private const val GRANTED = "granted"
private const val MESSAGES = "org.fossify.messages"
private const val EMPTYING_MS = 10_000L

/** Permissions setup grants each installed app up front, so none has to ask the owner. Device owner only. */
object Grants {
    /** Opens the pictures in messages and files. */
    const val GALLERY = "org.fossify.gallery"

    // Reason: no Manifest constant for it in every SDK setup builds against
    const val ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

    // Reason: Android 17 drops a targetSdk-37 app's LAN connections (Home Assistant's server, say) until it
    // holds this; it doesn't exist before SDK 37
    private const val LOCAL_NETWORK_SDK = 37

    /** What DAVx5 needs to put the home's calendar and contacts on the phone. */
    private val DAV = listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

    /** What Immich needs to send the phone's photos home, with the place they were taken at, and the gallery to show them. */
    private val PHOTOS = listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.ACCESS_MEDIA_LOCATION)

    /** What setup itself needs to see whether DAVx5 has something the home doesn't. */
    private val UNSENT = listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALENDAR)

    /** What to grant an app on `sdk`, given the permissions it `requested`. */
    fun forApp(sdk: Int, requested: List<String>): List<String> {
        val localNetwork = ACCESS_LOCAL_NETWORK.takeIf { sdk >= LOCAL_NETWORK_SDK && it in requested }
        return listOfNotNull(Manifest.permission.POST_NOTIFICATIONS, localNetwork)
    }

    /** Grants each installed app in `packages` what [forApp] gives it. Only for new apps: it turns on again what the owner turned off. */
    fun grant(context: Context, packages: List<String>) {
        packages.forEach { pkg -> permissions(context, pkg).forEach { give(context, pkg, it) } }
    }

    /** [grant] for those of `packages` that never got theirs. What the owner turned off since stays off. */
    fun grantOnce(context: Context, packages: List<String>) {
        val granted = granted(context)
        val due = packages.filter { it !in granted && Phone.installed(context, it) }
        grant(context, due)
        // Reason: only now, so an app whose turn a dying setup cut short is still due
        if (due.isNotEmpty()) remember(context, due)
    }

    /** Counts `packages` as granted. */
    fun remember(context: Context, packages: List<String>) = save(context, granted(context) + packages)

    /** `packageName` is about to be installed anew, and Android gives it none of its old permissions. */
    fun forget(context: Context, packageName: String) = save(context, granted(context) - packageName)

    /** The apps setup has brought or found, on the phone or removed since. */
    fun granted(context: Context): Set<String> = prefs(context).getStringSet(GRANTED, null).orEmpty()

    private fun save(context: Context, granted: Set<String>) {
        prefs(context).edit().putStringSet(GRANTED, granted).commit()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(GRANTED, Context.MODE_PRIVATE)

    /** Gives our phone and messages apps the owner's calls and texts, and says what opens pictures once there are two apps for it. Only right after an install, or it would overrule an owner who picked another app. */
    fun makeDefault(context: Context, packageName: String) {
        if (!isDeviceOwner(context)) return
        when (packageName) {
            MESSAGES -> dpm(context).setDefaultSmsApplication(admin(context), packageName)

            PHONE -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                try {
                    dpm(context).setDefaultDialerApplication(packageName)
                } catch (refused: IllegalArgumentException) {
                    // Reason: Android's own phone app still takes the calls, and that's no reason to end a first boot
                    Log.w(TAG, "$packageName can't be the phone app", refused)
                }
            }

            // Reason: Immich stays blank for a picture from a message, and what's deleted in the gallery stays in the home. So each opens what it's good at
            LoginApp.IMMICH.packageName -> {
                open(context, Intent.ACTION_VIEW, "image/*", ComponentName(GALLERY, "$GALLERY.activities.PhotoActivity"))
                open(context, Intent.ACTION_VIEW, "video/*", ComponentName(GALLERY, "$GALLERY.activities.VideoActivity"))
                val preview = ComponentName(context, Preview::class.java)
                listOf("image/*", "video/*").forEach { open(context, MediaStore.ACTION_REVIEW, it, preview) }
                context.packageManager.setComponentEnabledSetting(preview, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            }
        }
    }

    /** Has Android open `type` with `page` and never ask. */
    private fun open(context: Context, action: String, type: String, page: ComponentName) {
        val filter = IntentFilter(action).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addCategory(Intent.CATEGORY_BROWSABLE)
            addDataType(type)
        }
        dpm(context).addPersistentPreferredActivity(admin(context), filter, page)
    }

    /** Takes a permission away and gives it back. Android ends the app's process for that, and its data stays. */
    fun endProcess(context: Context, packageName: String) {
        if (!isDeviceOwner(context)) return
        // Reason: turned off by the owner already; taking it again wouldn't end anything, and giving it back would overrule them
        if (context.packageManager.checkPermission(ACCESS_LOCAL_NETWORK, packageName) != PackageManager.PERMISSION_GRANTED) return
        dpm(context).setPermissionGrantState(admin(context), packageName, ACCESS_LOCAL_NETWORK, DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED)
        give(context, packageName, ACCESS_LOCAL_NETWORK)
    }

    /** Empties an app, as if just installed. Device owner only. */
    fun startOver(context: Context, packageName: String) {
        if (!isDeviceOwner(context)) return
        val done = CountDownLatch(1)
        dpm(context).clearApplicationUserData(admin(context), packageName, Runnable::run) { _, _ -> done.countDown() }
        done.await(EMPTYING_MS, TimeUnit.MILLISECONDS)
        // Reason: Android takes an emptied app's permissions and language away too
        grant(context, listOf(packageName))
        Language.toEnglish(context, packageName)
    }

    /**
     * Has Android close an app that freezes or crashes, without asking the owner: setup opens it again. And has nobody offer to save the passwords setup types.
     * Only while setup signs in; it's the owner's choice otherwise.
     */
    fun hideQuestions(context: Context, hide: Boolean) {
        Vault.rest(context, hide)
        if (!isDeviceOwner(context)) return
        if (hide) {
            dpm(context).addUserRestriction(admin(context), UserManager.DISALLOW_SYSTEM_ERROR_DIALOGS)
        } else {
            dpm(context).clearUserRestriction(admin(context), UserManager.DISALLOW_SYSTEM_ERROR_DIALOGS)
        }
    }

    /** Tidies up after a setup that died while it signed in. */
    fun tidyUp(context: Context) {
        hideQuestions(context, false)
        Photos.tidyUp(context)
        repair(context, LoginApp.entries.map { it.packageName }.filter { Phone.installed(context, it) })
    }

    /** Gives back what [endProcess] took, should setup have died right in between. Leaves alone what the owner turned off. */
    fun repair(context: Context, packages: List<String>) {
        packages.filter { dpm(context).getPermissionGrantState(admin(context), it, ACCESS_LOCAL_NETWORK) == DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED }
            .forEach { give(context, it, ACCESS_LOCAL_NETWORK) }
    }

    private fun give(context: Context, packageName: String, permission: String) {
        // Reason: first DEFAULT, as Android skips a grant it has already made, even if the app was removed and installed again since.
        // Last DEFAULT, which keeps the grant and lets the owner turn it off in Android's settings.
        // It returns false (no throw) for apps that don't request it; those just stay as they are
        listOf(DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED, DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT)
            .forEach { dpm(context).setPermissionGrantState(admin(context), packageName, permission, it) }
    }

    private fun permissions(context: Context, packageName: String): List<String> {
        val extra = when (packageName) {
            LoginApp.DAVX5.packageName -> DAV
            LoginApp.IMMICH.packageName, GALLERY -> PHOTOS
            context.packageName -> UNSENT
            else -> emptyList()
        }
        return forApp(Build.VERSION.SDK_INT, requested(context, packageName)) + extra
    }

    private fun isDeviceOwner(context: Context) = dpm(context).isDeviceOwnerApp(context.packageName)

    private fun dpm(context: Context) = context.getSystemService(DevicePolicyManager::class.java)

    private fun admin(context: Context) = ComponentName(context, AdminReceiver::class.java)

    private fun requested(context: Context, packageName: String): List<String> = try {
        context.packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toList()
    } catch (_: PackageManager.NameNotFoundException) {
        // Reason: a failed install leaves nothing to grant
        emptyList()
    }
}
