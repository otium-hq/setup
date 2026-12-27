package run.otium.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private const val HIDDEN = "••••••••"

/** The button that has setup sign the owner in, and how it went. */
@Composable
fun SignMeIn(logins: List<Login>, ready: Boolean) {
    val context = LocalContext.current
    val possible = SignIn.possible(context, logins)
    if (possible.isNotEmpty()) {
        Text("Setup can sign you in to ${possible.keys.joinToString(" and ") { it.label }}. Each app opens by itself; don't touch the screen until setup is back.")
        Button(onClick = { SignIn.start(context.applicationContext, possible) }, enabled = ready && !SignIn.running) { Text("Sign me in") }
    }
    SignIn.results.forEach { (app, signedIn) ->
        Text(if (signedIn) "${app.label}: signed in" else "${app.label}: setup couldn't sign you in. Open it: if it asks you to sign in, copy the lines below.")
    }
    if (SignIn.homeAway) Text("Your home doesn't answer right now, so setup left Element X as it was. Check the connection and try again.")
    when (MercuryApp.state) {
        MercuryApp.State.TRYING -> Text("Mercury: your home isn't taking the sign-in yet. Keep setup open; it keeps trying.")
        MercuryApp.State.SIGNED_IN -> Text("Mercury: signed in")
        MercuryApp.State.REFUSED -> Text("Mercury: your home has new passwords. Set this phone up again with a new code.")
        null -> Unit
    }
}

/** Each login with a copy button per field and one that opens the app. `copy` gets a label and the text; `canOpen` is false if it isn't installed;
 * `ready` is false while the installs still bring other apps to the front. */
@Composable
fun LoginRows(logins: List<Login>, ready: Boolean, copy: (String, String) -> Unit, canOpen: (LoginApp) -> Boolean, open: (LoginApp) -> Unit) {
    Text("Sign in to your apps", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
    SignMeIn(logins, ready)
    Text("To sign in by hand, copy each line, then paste it into the app. The clipboard is cleared after about 3 minutes.")
    logins.forEach { login ->
        Column(Modifier.padding(top = 16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(login.app.label, style = MaterialTheme.typography.titleSmall)
                OutlinedButton(onClick = { open(login.app) }, enabled = canOpen(login.app)) { Text("Open app") }
            }
            Field(login, "server", login.url, login.url, copy)
            login.user?.let { Field(login, "user name", it, it, copy) }
            Field(login, login.app.secret, HIDDEN, login.secret, copy)
        }
    }
}

@Composable
private fun Field(login: Login, name: String, shown: String, text: String, copy: (String, String) -> Unit) {
    val label = "${login.app.label} $name"
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name.replaceFirstChar(Char::uppercase), style = MaterialTheme.typography.labelMedium)
            Text(shown)
        }
        // Reason: a screen reader would otherwise read a list of identical "Copy" buttons
        TextButton(onClick = { copy(label, text) }, Modifier.semantics { contentDescription = "Copy $label" }) { Text("Copy") }
    }
}
