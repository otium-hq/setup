package run.otium.setup

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The apps setup couldn't bring, from package to name. Kept on the phone: after a restart the status page still names them and offers another try. */
object Missing {
    var apps by mutableStateOf(emptyMap<String, String>())
        private set

    fun load(context: Context) {
        // Reason: a newer setup may not bring an app any more, and no try would ever settle it
        val listed = BuildConfig.OTIUM_APPS + BuildConfig.FDROID_ORG_APPS + BuildConfig.OTIUM_APPS_LAST
        apps = prefs(context).all.filterKeys { it in listed }.mapValues { "${it.value}" }
    }

    /** Takes in how `outcomes` went: what's missing is added, what isn't any more goes. */
    fun update(context: Context, outcomes: List<Outcome>) {
        val before = apps
        val now = before - outcomes.map { it.packageName }.toSet() + outcomes.filter { it.missing }.associate { app ->
            // Reason: a store that can't be reached doesn't know the name
            app.packageName to if (app.name == app.packageName) before[app.packageName] ?: app.name else app.name
        }
        if (now == before) return
        // Reason: commit, not apply: it's for after a restart
        prefs(context).edit().clear().apply { now.forEach(::putString) }.commit()
        apps = now
    }

    private fun prefs(context: Context) = context.getSharedPreferences("missing", Context.MODE_PRIVATE)
}
