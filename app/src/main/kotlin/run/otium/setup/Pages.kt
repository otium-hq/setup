package run.otium.setup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** A title and text at the top, `actions` at the bottom under the thumb. */
@Composable
private fun Step(title: String, text: String, actions: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 48.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(16.dp))
            Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        }
        actions()
    }
}

@Composable
private fun MainButton(label: Int, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().height(56.dp)) { Text(stringResource(label)) }
}

@Composable
fun WifiPage(choose: () -> Unit) {
    Step(stringResource(R.string.wifi_title), stringResource(R.string.wifi_text)) { MainButton(R.string.choose_wifi, choose) }
}

/** `refusal` is why a home said no before, if one did. */
@Composable
fun LookingPage(refusal: Note?) {
    val text = listOfNotNull(refusal?.text(), stringResource(R.string.looking)).joinToString("\n\n")
    Step(stringResource(R.string.looking_title), text) { LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 26.dp)) }
}

// Reason: always asks, even with no old phone: anything on the Wi-Fi can answer to otium.local, so the owner sees whose home it is
@Composable
fun YourHomePage(invite: Invite, refusal: Note?, join: (Invite) -> Unit) {
    val text = listOfNotNull(refusal?.text(), invite.domain, stringResource(R.string.signs_out_phone).takeIf { invite.signsOutPhone }).joinToString("\n\n")
    Step(stringResource(R.string.found_home), text) { MainButton(R.string.my_home) { join(invite) } }
}

@Composable
fun LockPage(choose: () -> Unit, skip: () -> Unit) {
    Step(stringResource(R.string.lock_title), stringResource(R.string.lock_text)) {
        MainButton(R.string.choose_lock, choose)
        TextButton(skip, Modifier.fillMaxWidth()) { Text(stringResource(R.string.not_now)) }
    }
}

/** What setup did, and the logins. */
@Composable
fun StatusPage(domain: String?, deviceOwner: Boolean, pushAtRisk: Boolean) {
    val context = LocalContext.current
    fun launcher(app: LoginApp) = context.packageManager.getLaunchIntentForPackage(app.packageName)
    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("OTIUM Setup")
        domain?.let { Text(stringResource(R.string.server_is, it)) }
        if (!deviceOwner) NoControl()
        Joining.outcomes.forEach { Text(it.text()) }
        Installs(Joining.apps)
        if (pushAtRisk) PushWarning { context.startActivity(Push.askToRun()) }
        if (Joining.logins.isNotEmpty()) {
            LoginRows(Joining.logins, !Joining.running, { label, text -> SecretClipboard.copy(context, label, text) }, { launcher(it) != null }, { context.startActivity(launcher(it)) })
        }
        About()
    }
}
