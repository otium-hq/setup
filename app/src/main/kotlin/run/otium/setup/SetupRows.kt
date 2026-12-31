package run.otium.setup

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** What happened to each app. Those another try may still bring are in [StillMissing]. */
@Composable
fun Installs(apps: List<Outcome>) {
    apps.forEach { app -> sentence(app.state)?.let { Text(stringResource(it, stringResource(appName(app.packageName)))) } }
}

/** The apps that aren't in, by their packages, and another try for them once setup has stopped trying by itself. */
@Composable
fun StillMissing(apps: Set<String>, trying: Boolean, tryAgain: () -> Unit) {
    if (apps.isEmpty()) return
    Text(stringResource(if (trying) R.string.still_missing else R.string.not_installed, apps.map { stringResource(appName(it)) }.joinToString()))
    if (!trying) Button(tryAgain) { Text(stringResource(R.string.try_again)) }
}

private fun sentence(state: Outcome.State): Int? = when (state) {
    Outcome.State.INSTALLED -> R.string.app_installed
    Outcome.State.CURRENT -> R.string.app_current
    Outcome.State.NOT_IN_REPO -> R.string.app_not_in_repo
    Outcome.State.NEEDS_NEWER_ANDROID -> R.string.app_needs_newer_android
    Outcome.State.WAITING, Outcome.State.BAD_HASH, Outcome.State.FAILED -> null
}

@Composable
fun NoControl() {
    Text(stringResource(R.string.no_control))
}

@Composable
fun PushWarning(allow: () -> Unit) {
    Text(stringResource(R.string.push_at_risk))
    Button(onClick = allow) { Text(stringResource(R.string.let_messages_through)) }
}

@Composable
fun About() {
    Licenses.entries.forEach { Text("${it.name}\n${it.text}") }
}

/** A line about what setup did, in the phone's language whenever it's shown. Without an `id` it's `detail` as it is: the home's own words. */
data class Note(val id: Int?, val detail: String = "") {
    @Composable
    fun text(): String = id?.let { stringResource(it, detail) } ?: detail
}
