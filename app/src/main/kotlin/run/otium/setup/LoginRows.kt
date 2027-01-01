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
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private const val HIDDEN = "••••••••"

/** The button that has setup sign the owner in, and what it couldn't do. */
@Composable
fun SignMeIn(logins: List<Login>) {
    val context = LocalContext.current
    // Reason: an app may come while this page is open, and only this tells it to look again
    val signIns = key(Joining.apps) { SignIn.possible(context, logins) }
    val left = logins.map { it.app } - SignIn.done(context)
    // Reason: the owner may have signed in to these themself since, and only they can say
    val tried = left.filter { it in SecondTry.MUTE && Logins.started(context, it) }
    val locked = if (SecondTry.ownKey) left.filter { it == LoginApp.ELEMENT } else emptyList()
    val possible = signIns - tried - locked - if (DavAccount.unsent == 0) emptySet() else setOf(LoginApp.DAVX5)
    if (DavAccount.unsent > 0) {
        Text(pluralStringResource(R.plurals.unsent, DavAccount.unsent, DavAccount.unsent))
        OutlinedButton(onClick = { Joining.signMeIn(context.applicationContext, signIns.filterKeys { it == LoginApp.DAVX5 }, letGo = true) }, enabled = !SignIn.running) {
            Text(stringResource(R.string.let_go))
        }
    }
    if (possible.isNotEmpty()) {
        Text(stringResource(R.string.can_sign_in, possible.keys.map { stringResource(it.label) }.joinToString()))
        Button(onClick = { Joining.signMeIn(context.applicationContext, possible) }, enabled = !SignIn.running) { Text(stringResource(R.string.sign_me_in)) }
    }
    locked.forEach { app ->
        Text(stringResource(R.string.own_key))
        Button({ context.startActivity(context.packageManager.getLaunchIntentForPackage(app.packageName)) }) { Text(stringResource(R.string.open_app)) }
        OutlinedButton({ SignIn.byHand(context.applicationContext, app) }) { Text(stringResource(R.string.i_signed_in)) }
    }
    val failed = left.filter { it in tried || SignIn.results[it] == false } - locked.toSet()
    failed.forEach { app ->
        val words = when (app) {
            LoginApp.BITWARDEN -> R.string.vault_by_hand
            LoginApp.IMMICH -> R.string.photos_by_hand
            else -> R.string.app_not_signed_in
        }
        Text(stringResource(words, stringResource(app.label)))
        if (app in tried) {
            OutlinedButton({ SignIn.byHand(context.applicationContext, app) }) { Text(stringResource(R.string.i_signed_in)) }
            if (app in signIns) TextButton({ Joining.signMeIn(context.applicationContext, signIns.filterKeys { it == app }, letGo = true) }) { Text(stringResource(R.string.empty_it)) }
        }
    }
    // Reason: a big app may take hours to come, and there's nothing to sign in to before
    val byHand = (left - signIns.keys - failed.toSet() - locked.toSet()).filter { it.packageName !in Phone.bigToCome(context) }
    byHand.forEach { Text(stringResource(R.string.app_by_hand, stringResource(it.label))) }
    if (SecondTry.homeAway) Text(stringResource(R.string.home_away))
    if (MercuryApp.state == MercuryApp.State.TRYING) Text(stringResource(R.string.mercury_trying))
    if (MercuryApp.state == MercuryApp.State.REFUSED) Text(stringResource(R.string.mercury_refused))
}

/** What setup got the owner in to. */
@Composable
fun SignedIn(apps: List<LoginApp>) {
    // Reason: nobody knows DAVx5, only what it brings
    apps.forEach { Text(stringResource(R.string.app_signed_in, stringResource(if (it == LoginApp.DAVX5) R.string.calendar_and_contacts else it.label))) }
    if (MercuryApp.state == MercuryApp.State.SIGNED_IN) Text(stringResource(R.string.app_signed_in, stringResource(R.string.name_mercury)))
}

/** Each login with a copy button per field and one that opens the app. `copy` gets a label and the text; `canOpen` is false if it isn't installed. */
@Composable
fun LoginRows(logins: List<Login>, copy: (String, String) -> Unit, canOpen: (LoginApp) -> Boolean, open: (LoginApp) -> Unit) {
    Text(stringResource(R.string.by_hand))
    logins.forEach { login ->
        Column(Modifier.padding(top = 16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(stringResource(login.app.label), style = MaterialTheme.typography.titleSmall)
                OutlinedButton(onClick = { open(login.app) }, enabled = canOpen(login.app)) { Text(stringResource(R.string.open_app)) }
            }
            Field(login, stringResource(R.string.server), login.url, login.url, copy)
            login.user?.let { Field(login, stringResource(R.string.user_name), it, it, copy) }
            Field(login, stringResource(if (login.app == LoginApp.PAPERLESS) R.string.token else R.string.password), HIDDEN, login.secret, copy)
        }
    }
}

@Composable
private fun Field(login: Login, name: String, shown: String, text: String, copy: (String, String) -> Unit) {
    val app = stringResource(login.app.label)
    val copyWhat = stringResource(R.string.copy_what, app, name)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.labelMedium)
            Text(shown)
        }
        // Reason: a screen reader would otherwise read a list of identical "Copy" buttons
        TextButton(onClick = { copy("$app $name", text) }, Modifier.semantics { contentDescription = copyWhat }) { Text(stringResource(R.string.copy)) }
    }
}
