package run.otium.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private const val HIDDEN = "••••••••"

/** Each login with a copy button per field and one that opens the app. `copy` gets a label and the text; `canOpen` is false if it isn't installed. */
@Composable
fun LoginRows(logins: List<Login>, copy: (String, String) -> Unit, canOpen: (LoginApp) -> Boolean, open: (LoginApp) -> Unit) {
    Text("Sign in to your apps", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
    Text("Copy each line, then paste it into the app. The clipboard is cleared after about 3 minutes.")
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
