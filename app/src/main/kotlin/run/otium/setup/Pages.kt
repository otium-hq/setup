package run.otium.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Reading: TextStyle
    @Composable get() = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp, lineHeight = 28.sp)

/** A title and content at the top, `actions` at the bottom under the thumb. */
@Composable
private fun Step(title: Int, actions: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 48.dp), Arrangement.spacedBy(16.dp)) {
            Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            content()
        }
        actions()
    }
}

@Composable
private fun Body(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = Reading)
}

@Composable
fun MainButton(label: Int, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().height(56.dp)) { Text(stringResource(label)) }
}

@Composable
fun WifiPage(choose: () -> Unit) = Step(R.string.wifi_title, { MainButton(R.string.choose_wifi, choose) }) { Body(stringResource(R.string.wifi_text)) }

/** `refusal` is why a home said no before, if one did; it says itself what to do. */
@Composable
fun LookingPage(refusal: Note?) = Step(R.string.looking_title, { LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 26.dp)) }) {
    Body(refusal?.text() ?: stringResource(R.string.looking))
}

// Reason: always asks, even with no old phone: anything on the Wi-Fi can answer to otium.local, so the owner sees whose home it is
@Composable
fun YourHomePage(invite: Invite, join: (Invite) -> Unit) = Step(R.string.found_home, { MainButton(R.string.my_home) { join(invite) } }) {
    Text(invite.domain, style = MaterialTheme.typography.headlineSmall)
    if (invite.signsOutPhone) Body(stringResource(R.string.signs_out_phone))
}

@Composable
fun LockPage(choose: () -> Unit, skip: () -> Unit) = Step(
    R.string.lock_title,
    {
        MainButton(R.string.choose_lock, choose)
        TextButton(skip, Modifier.fillMaxWidth()) { Text(stringResource(R.string.not_now)) }
    },
) { Body(stringResource(R.string.lock_text)) }

/** `doing` is what setup is at; `ownPasswords` is false where a laptop does the sign-up. */
@Composable
fun ProgressPage(doing: Note?, apps: List<Outcome>, ownPasswords: Boolean) {
    val done = apps.filter { it.state != Outcome.State.WAITING }
    Step(R.string.progress_title, {
        if (ownPasswords) Text(stringResource(R.string.your_passwords), Modifier.padding(bottom = 16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        if (apps.isEmpty() || done.size == apps.size) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator({ done.size / apps.size.toFloat() }, Modifier.fillMaxWidth())
        }
    }) {
        doing?.let { Body(it.text()) }
        if (done.isNotEmpty()) Text(stringResource(R.string.apps_done, done.size, apps.size), style = MaterialTheme.typography.titleMedium)
        Text(done.joinToString { it.name }, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
