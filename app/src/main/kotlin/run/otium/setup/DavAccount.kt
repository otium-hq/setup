package run.otium.setup

import android.accounts.Account
import android.accounts.AccountManager
import android.app.admin.DevicePolicyManager
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File

private const val POLL_MS = 500L
private const val SYNC_MS = 20_000L

/** DAVx5's account on this phone. It takes no new password through its login page, so a new code needs the old account gone. Device owner only. */
object DavAccount {
    const val TYPE = "bitfire.at.davdroid"

    /** DAVx5 keeps the home's address book as an account of its own. */
    private const val CONTACTS_TYPE = "at.bitfire.davdroid.address_book"

    /** How many changes to appointments and contacts from an older login the home doesn't have. Setup leaves DAVx5 alone until the owner decides. */
    var unsent by mutableIntStateOf(0)
        private set

    /** Takes away the account of an older login. False while it has changes the home doesn't, unless the owner said to `letGo`. Blocking. */
    fun madeWay(context: Context, letGo: Boolean): Boolean {
        if (Logins.started(context, LoginApp.DAVX5) || !exists(context) || !context.getSystemService(DevicePolicyManager::class.java).isDeviceOwnerApp(context.packageName)) return true
        Grants.grant(context, listOf(context.packageName))
        unsent = if (letGo || changes(context) == 0) 0 else send(context)
        if (unsent == 0) remove(context)
        return unsent == 0
    }

    fun exists(context: Context): Boolean = accounts(context, TYPE).isNotEmpty()

    private fun changes(context: Context): Int = changes(context, CalendarContract.Events.CONTENT_URI, TYPE) + changes(context, ContactsContract.RawContacts.CONTENT_URI, CONTACTS_TYPE)

    /** Has DAVx5 send what it can, in case the home still takes the old password. Blocking. Returns what's left. */
    private fun send(context: Context): Int {
        val now = Bundle().apply {
            putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
            putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
        }
        accounts(context, TYPE).forEach { ContentResolver.requestSync(it, CalendarContract.AUTHORITY, now) }
        accounts(context, CONTACTS_TYPE).forEach { ContentResolver.requestSync(it, ContactsContract.AUTHORITY, now) }
        val deadline = SystemClock.elapsedRealtime() + SYNC_MS
        while (changes(context) > 0 && SystemClock.elapsedRealtime() < deadline) Thread.sleep(POLL_MS)
        return changes(context)
    }

    /** Takes the account off the phone, with its calendar and contacts, by installing DAVx5 anew. Blocking. */
    private fun remove(context: Context) {
        // Reason: DAVx5 lets nobody else remove its account (it only answers with its own page), and emptying the app leaves the account there
        val app = LoginApp.DAVX5.packageName
        // Reason: from its own APK, so a dropped connection can't leave the phone without it
        val apk = File(context.packageManager.getApplicationInfo(app, 0).sourceDir).copyTo(File(context.cacheDir, "davx5.apk"), overwrite = true)
        val installer = Installer(context)
        check(installer.uninstall(app) == PackageInstaller.STATUS_SUCCESS) { "couldn't remove DAVx5" }
        check(installer.install(app, apk) == PackageInstaller.STATUS_SUCCESS) { "couldn't put DAVx5 back" }
        apk.delete()
        Grants.grant(context, listOf(app))
    }

    private fun accounts(context: Context, type: String): Array<Account> = AccountManager.get(context).getAccountsByType(type)

    private fun changes(context: Context, rows: Uri, type: String): Int = checkNotNull(context.contentResolver.query(rows, arrayOf("_id"), "account_type = ? AND (dirty = 1 OR deleted = 1)", arrayOf(type), null)).use { it.count }
}
