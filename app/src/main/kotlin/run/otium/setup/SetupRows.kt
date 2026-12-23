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

@Composable
fun About() {
    Text("About & licenses", Modifier.padding(top = 16.dp))
    Licenses.entries.forEach { Text("${it.name}\n${it.text}") }
}
