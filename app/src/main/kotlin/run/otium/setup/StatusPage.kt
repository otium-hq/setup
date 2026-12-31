package run.otium.setup

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** After the first boot: what's left for the owner to do and the way to Mercury. All else is behind Details. */
@Composable
fun StatusPage(domain: String?, deviceOwner: Boolean, pushAtRisk: Boolean, connect: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val signedIn = SignIn.done(context)
    val allIn = Joining.logins.all { it.app in signedIn }
    val refused = MercuryApp.state == MercuryApp.State.REFUSED
    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(8.dp)) {
        val title = if (domain != null) statusTitle(Joining.logins, signedIn, Missing.apps) else R.string.app_name
        Text(stringResource(title), Modifier.padding(top = 48.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        if (!deviceOwner) NoControl()
        if (!Joining.guided) Joining.outcomes.forEach { Text(it.text()) }
        StillMissing(Missing.apps, Joining.going) { Joining.tryAgain(context.applicationContext) }
        if (deviceOwner && domain != null && !Push.configured(context)) Text(stringResource(R.string.push_missing))
        if (pushAtRisk) PushWarning { context.startActivity(Push.askToRun()) }
        SignMeIn(Joining.logins)
        if (Vault.touchDue(context)) Text(stringResource(R.string.touch_by_hand, *Vault.touchWords(context).toTypedArray()))
        // Reason: whoever has to sign in by hand needs it
        if (!allIn) MyLogin()
        if (refused) ConnectAgain(connect)
        if (MercuryApp.chat != null) MainButton(R.string.to_mercury) { activity?.let(Hello::open) }
        Folded(R.string.details) {
            domain?.let { Text(stringResource(R.string.server_is, it)) }
            Installs(if (Joining.guided) Joining.apps.filter { it.state != Outcome.State.INSTALLED && it.state != Outcome.State.CURRENT } else Joining.apps)
            SignedIn(Joining.logins.map { it.app }.filter { it in signedIn })
            if (allIn && Joining.logins.isNotEmpty()) MyLogin()
            // Reason: the home signs a phone out for a new one, or for a new code; without this the only way back is a laptop
            if (deviceOwner && domain != null && !refused) ConnectAgain(connect)
            Folded(R.string.about) { About() }
        }
    }
}

@Composable
private fun MyLogin() {
    val context = LocalContext.current
    fun launcher(app: LoginApp) = context.packageManager.getLaunchIntentForPackage(app.packageName)
    LockedLogins(Joining.logins) {
        LoginRows(Joining.logins, { label, text -> SecretClipboard.copy(context, label, text) }, { launcher(it) != null }, { context.startActivity(launcher(it)) })
    }
}

@Composable
private fun ConnectAgain(connect: () -> Unit) {
    TextButton(connect, Modifier.fillMaxWidth()) { Text(stringResource(R.string.connect_again)) }
}

/** Whether an app or a sign-in is still missing. */
fun statusTitle(logins: List<Login>, signedIn: Set<LoginApp>, missing: Set<String>): Int = if (logins.all { it.app in signedIn } && missing.isEmpty()) R.string.ready else R.string.almost_ready

/** A link that opens and closes `content`. */
@Composable
private fun Folded(label: Int, content: @Composable () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton({ open = !open }, Modifier.fillMaxWidth()) { Text(stringResource(label)) }
    if (open) content()
}
