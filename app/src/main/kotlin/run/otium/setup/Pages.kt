package run.otium.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The height of a row in the list of apps. */
val ROW = 40.dp

private val Reading: TextStyle
    @Composable get() = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp, lineHeight = 28.sp)

/** A title and content at the top, `actions` at the bottom under the thumb. Only the content scrolls; `sentence` stays with the title. */
@Composable
fun Framed(title: Int, actions: @Composable () -> Unit = {}, sentence: @Composable () -> Unit = {}, content: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
        Column(Modifier.padding(top = 48.dp, bottom = 16.dp), Arrangement.spacedBy(16.dp)) {
            Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            sentence()
        }
        Box(Modifier.weight(1f)) {
            Column(Modifier.wholeRows().verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp)) { content() }
        }
        actions()
    }
}

/** As high as fits, in steps of [ROW]: a scrolled list would show a sliver of the row above otherwise. */
private fun Modifier.wholeRows() = layout { content, limits ->
    val height = limits.maxHeight - limits.maxHeight % ROW.roundToPx()
    val placed = content.measure(limits.copy(minHeight = 0, maxHeight = height))
    layout(placed.width, placed.height) { placed.place(0, 0) }
}

@Composable
fun Body(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = Reading)
}

@Composable
fun MainButton(label: Int, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().height(56.dp)) { Text(stringResource(label)) }
}

/** Before anything else, so in both languages at once. */
@Composable
fun LanguagePage(choose: (String) -> Unit) = Framed(
    R.string.language_title,
    {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MainButton(R.string.english) { choose("en-US") }
            MainButton(R.string.spanish) { choose("es-US") }
        }
    },
)

@Composable
fun WifiPage(choose: () -> Unit) = Framed(R.string.wifi_title, { MainButton(R.string.choose_wifi, choose) }) { Body(stringResource(R.string.wifi_text)) }

/** `refusal` is why a home said no before, if one did; it says itself what to do. */
@Composable
fun LookingPage(refusal: Note?) = Framed(R.string.looking_title, { LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 26.dp)) }) {
    Body(refusal?.text() ?: stringResource(R.string.looking))
}

// Reason: always asks, even with no old phone: anything on the Wi-Fi can answer to otium.local, so the owner sees whose home it is
@Composable
fun YourHomePage(invite: Invite, join: (Invite) -> Unit) = Framed(R.string.found_home, { MainButton(R.string.my_home) { join(invite) } }) {
    Text(invite.domain, style = MaterialTheme.typography.headlineSmall)
    if (invite.signsOutPhone) Body(stringResource(R.string.signs_out_phone))
}

/** No way past it: the fingerprint opens the home's login, and Android has none without a PIN. */
@Composable
fun LockPage(choose: () -> Unit, emergency: () -> Unit) = Framed(
    R.string.lock_title,
    {
        MainButton(R.string.choose_lock, choose)
        TextButton(emergency, Modifier.fillMaxWidth()) { Text(stringResource(R.string.emergency_call)) }
    },
) { Body(stringResource(R.string.lock_text)) }
