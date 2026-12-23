package run.otium.setup

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// Reason: always asks, even with no old phone: anything on the Wi-Fi can answer to otium.local, so the owner sees whose home it is
@Composable
fun Offer(invite: Invite, join: (Invite) -> Unit) {
    Text("Found your home: ${invite.domain}")
    if (invite.signsOutPhone) Text("This signs out your current phone.")
    Button(onClick = { join(invite) }) { Text("Set up this phone") }
}

/** What happened to each app, and which ones are still missing. */
@Composable
fun Installs(apps: List<Outcome>) {
    val (missing, settled) = apps.partition { it.state == Outcome.State.WAITING }
    settled.forEach { Text(if (it.state == Outcome.State.NEEDS_NEWER_ANDROID) "${it.name}: not installed, it needs a newer Android" else "${it.name}: ${it.state}") }
    if (missing.isNotEmpty()) Text("Couldn't download yet: ${missing.joinToString { it.name }}. Keep setup open; it keeps trying.")
}

@Composable
fun NoControl() {
    Text(
        "Setup can't do anything yet: it doesn't control this device. Reset the device or remove every account from it, " +
            "then make setup the device owner from a computer (see Dev phone in setup's readme).",
    )
}

@Composable
fun PushWarning(allow: () -> Unit) {
    Text("Messages won't reach this phone yet: Android has to let ntfy run in the background.")
    Button(onClick = allow) { Text("Let messages through") }
}

@Composable
fun About() {
    Text("About & licenses", Modifier.padding(top = 16.dp))
    Licenses.entries.forEach { Text("${it.name}\n${it.text}") }
}
