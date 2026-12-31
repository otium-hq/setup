package run.otium.setup

import android.Manifest
import android.app.LocaleManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.provider.Settings
import android.util.Log
import androidx.core.content.edit

private const val TAG = "Language"
private const val CHOSEN = "chosen"

/** The phone's language, and an app's own. Android lets only a privileged app of the ROM change them, so both calls go by reflection. */
object Language {
    /** Whether this phone lets setup change its language. */
    fun allowed(context: Context): Boolean = context.checkSelfPermission(Manifest.permission.CHANGE_CONFIGURATION) == PackageManager.PERMISSION_GRANTED && Settings.System.canWrite(context)

    /** Whether the owner still has to choose. */
    fun due(context: Context): Boolean = allowed(context) && !prefs(context).getBoolean(CHOSEN, false)

    fun choose(context: Context, tag: String) {
        // Reason: first, as Android starts the page anew for the change
        prefs(context).edit(commit = true) { putBoolean(CHOSEN, true) }
        setPhone(context, tag)
    }

    fun setPhone(context: Context, tag: String) = change(context, "setSystemLocales", LocaleList.forLanguageTags(tag))

    /** Runs `work` with an app in English, for the labels setup looks for, then gives the app the phone's language again. */
    fun <T> inEnglish(context: Context, packageName: String, work: () -> T): T {
        if (!toEnglish(context, packageName)) return work()
        try {
            return work()
        } finally {
            setApp(context, packageName, "")
        }
    }

    /** Puts an app in English until [inEnglish] ends; again if it got emptied since, as Android forgets its language then. False if there's no need. */
    fun toEnglish(context: Context, packageName: String): Boolean {
        // Reason: Paperless keeps the language it's first opened in, and Bitwarden goes back to the phone's by itself, so they're signed in in the owner's
        if (packageName == LoginApp.PAPERLESS.packageName || packageName == LoginApp.BITWARDEN.packageName) return false
        // Reason: a needless change would restart the app's page
        if (!allowed(context) || Resources.getSystem().configuration.locales[0].language == "en") return false
        setApp(context, packageName, "en-US")
        return true
    }

    /** An empty `tag` is the phone's language. */
    private fun setApp(context: Context, packageName: String, tag: String) = change(context, "setApplicationLocales", packageName, LocaleList.forLanguageTags(tag))

    private fun change(context: Context, method: String, vararg arguments: Any) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        try {
            LocaleManager::class.java.getMethod(method, *arguments.map { it.javaClass }.toTypedArray()).invoke(context.getSystemService(LocaleManager::class.java), *arguments)
        } catch (refused: ReflectiveOperationException) {
            // Reason: Android hides these calls unless the ROM lists setup; the wrong language is better than a first boot that ends here
            Log.w(TAG, "$method refused", refused)
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("language", Context.MODE_PRIVATE)
}
