package run.otium.setup

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The packages of the apps setup couldn't bring. Kept on the phone: after a restart the status page still names them and offers another try. */
object Missing {
    var apps by mutableStateOf(emptySet<String>())
        private set

    fun load(context: Context) {
        // Reason: a newer setup may not bring an app any more, and no try would ever settle it
        val listed = Phone.listed(context)
        apps = prefs(context).all.keys.filter { it in listed }.toSet()
    }

    /** Takes in how `outcomes` went: what's missing is added, what isn't any more goes. */
    fun update(context: Context, outcomes: List<Outcome>) {
        val now = apps - outcomes.map { it.packageName }.toSet() + outcomes.filter { it.missing }.map { it.packageName }
        if (now == apps) return
        // Reason: commit, not apply: it's for after a restart
        prefs(context).edit().clear().apply { now.forEach { putBoolean(it, true) } }.commit()
        apps = now
    }

    private fun prefs(context: Context) = context.getSharedPreferences("missing", Context.MODE_PRIVATE)
}
