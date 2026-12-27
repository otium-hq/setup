package run.otium.setup

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

// Reason: always asks, even with no old phone: anything on the Wi-Fi can answer to otium.local, so the owner sees whose home it is
@Composable
fun Offer(invite: Invite, join: (Invite) -> Unit) {
    Text(stringResource(R.string.found_home, invite.domain))
    if (invite.signsOutPhone) Text(stringResource(R.string.signs_out_phone))
    Button(onClick = { join(invite) }) { Text(stringResource(R.string.set_up_phone)) }
}

/** What happened to each app, and which ones are still missing. */
@Composable
fun Installs(apps: List<Outcome>) {
    val (missing, settled) = apps.partition { it.state == Outcome.State.WAITING }
    settled.forEach { Text(stringResource(sentence(it.state), it.name)) }
    if (missing.isNotEmpty()) Text(stringResource(R.string.still_missing, missing.joinToString { it.name }))
}

private fun sentence(state: Outcome.State): Int = when (state) {
    Outcome.State.INSTALLED -> R.string.app_installed
    Outcome.State.CURRENT -> R.string.app_current
    Outcome.State.NOT_IN_REPO -> R.string.app_not_in_repo
    Outcome.State.BAD_HASH -> R.string.app_bad_hash
    Outcome.State.FAILED -> R.string.app_failed
    Outcome.State.NEEDS_NEWER_ANDROID -> R.string.app_needs_newer_android
    Outcome.State.WAITING -> R.string.still_missing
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
    Text(stringResource(R.string.about), Modifier.padding(top = 16.dp))
    Licenses.entries.forEach { Text("${it.name}\n${it.text}") }
}

/** A line about what setup did, in the phone's language whenever it's shown. Without an `id` it's `detail` as it is: the home's own words. */
data class Note(val id: Int?, val detail: String = "") {
    @Composable
    fun text(): String = id?.let { stringResource(it, detail) } ?: detail
}
