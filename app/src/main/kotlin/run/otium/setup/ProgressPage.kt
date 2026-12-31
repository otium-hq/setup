package run.otium.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Every app in one list, from the first download to Mercury's hello. Setup's screen and the [Cover] both draw this, from the same state,
 * so the owner can't see one take over from the other.
 */
@Composable
fun ProgressPage(stop: () -> Unit, connect: (() -> Unit)? = null, emergency: () -> Unit) = Framed(
    R.string.progress_title,
    {
        Text(stringResource(R.string.cover_text), Modifier.padding(top = 8.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        if (connect != null && Joining.unanswered) TextButton(connect) { Text(stringResource(R.string.connect_again)) }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            TextButton(emergency) { Text(stringResource(R.string.emergency_call)) }
            // Reason: keeps its place while there's no sign-in to stop, or the page would jump
            TextButton(stop, Modifier.alpha(if (SignIn.running) 1f else 0f), enabled = SignIn.running) { Text(stringResource(R.string.stop)) }
        }
    },
    // Reason: "you don't have to do anything" has to be there just when the list has scrolled down to the sign-ins
    {
        val now = Joining.outcomes.lastOrNull()?.text().takeIf { Joining.running } ?: stringResource(R.string.signing_in)
        Body(if (Joining.stalled) stringResource(R.string.stalled) else now)
    },
) {
    val context = LocalContext.current
    // Reason: from the start, or an app would get its checkmark and lose it again. A laptop leaves the sign-ins for later
    val logins = if (Joining.guided || SignIn.running) Logins.load(context).map { it.app } else emptyList()
    // Reason: opened again after the installs, setup knows only the apps it has logins for. During them it has no list yet
    val apps = if (Joining.running) Joining.apps else Joining.apps.ifEmpty { logins.map { Outcome(it.packageName, Outcome.State.CURRENT) } }
    val signingIn = SignIn.current
    val signedIn = Logins.signedIn(context) + SignIn.results.filterValues { it }.keys
    val failed = SignIn.results.filterValues { !it }.keys
    val rows = appRows(apps, (logins - signedIn).packages(), signingIn, failed.packages())
    // Reason: the lists of apps take a while to download, and a still page looks stuck
    if (rows.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
    Column { rows.forEach { AppRow(it) } }
}

private fun Collection<LoginApp>.packages() = map { it.packageName }.toSet()

@Composable
private fun AppRow(row: AppRow) {
    val step = row.step
    val busy = step is AppStep.Downloading || step == AppStep.Installing || step == AppStep.SigningIn
    val place = remember { BringIntoViewRequester() }
    LaunchedEffect(busy) { if (busy) place.bringIntoView() }
    Column(Modifier.bringIntoViewRequester(place).height(ROW).semantics(mergeDescendants = true) {}, Arrangement.Center) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(stringResource(row.name), Modifier.weight(1f), if (step == AppStep.Waiting) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, maxLines = 1)
            Words(step)
        }
        val bar = Modifier.fillMaxWidth().padding(top = 4.dp)
        if (step is AppStep.Downloading) {
            LinearProgressIndicator({ step.progress }, bar)
        } else if (busy) {
            LinearProgressIndicator(bar)
        }
    }
}

@Composable
private fun Words(step: AppStep) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    when (step) {
        AppStep.Waiting -> Text(stringResource(R.string.row_waiting), color = dim)

        is AppStep.Downloading -> Text(stringResource(R.string.row_downloading), color = dim)

        AppStep.Installing -> Text(stringResource(R.string.row_installing), color = dim)

        AppStep.Installed -> Text(stringResource(R.string.row_installed), color = dim)

        AppStep.SigningIn -> Text(stringResource(R.string.row_signing_in), color = dim)

        AppStep.Done -> {
            val done = stringResource(R.string.row_done)
            Text("✓", Modifier.semantics { contentDescription = done }, MaterialTheme.colorScheme.primary)
        }

        is AppStep.Problem -> Text(stringResource(step.words), color = MaterialTheme.colorScheme.error)
    }
}
