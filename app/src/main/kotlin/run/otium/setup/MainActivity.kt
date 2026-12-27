package run.otium.setup

import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.concurrent.thread

private const val TAG = "MainActivity"

/** Intent action that starts the installs; the laptop sends it after `configure`. */
const val ACTION_PROVISION = "run.otium.setup.PROVISION"

/**
 * First boot and provisioning status. As device owner, a new phone looks for its home on the Wi-Fi and joins after a yes;
 * a laptop can start it instead with `adb shell am start --activity-clear-task -a run.otium.setup.PROVISION -n run.otium.setup/.MainActivity`.
 * Opening it again finishes a sign-up that was cut short, and otherwise only shows status.
 */
class MainActivity : ComponentActivity() {
    private var domain by mutableStateOf<String?>(null)
    private var invite by mutableStateOf<Invite?>(null)
    private var looker by mutableStateOf<Thread?>(null)
    private var pushAtRisk by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val owner = OwnerConfig.load(this)
        domain = owner?.domain
        if (owner?.signedUp == true) logins = Logins.load(this)
        val deviceOwner = getSystemService(DevicePolicyManager::class.java).isDeviceOwnerApp(packageName)
        Log.i(TAG, "started, deviceOwner=$deviceOwner, configured=${owner != null}")
        if (deviceOwner) {
            // Reason: Android 17 drops connections to the home's own network without it
            Grants.grant(this, listOf(packageName))
            val asked = intent.action == ACTION_PROVISION
            // Reason: with a saved state too: Android may have killed setup halfway, and startProvision ignores a second start
            if (owner?.signedUp == false || (asked && savedInstanceState == null)) {
                startProvision(owner)
            } else if (owner == null && !asked) {
                lookForHome()
            }
        }
        setContent {
            // Reason: a phone that dozes stops downloading
            Column((if (provisioning) Modifier.keepScreenOn() else Modifier).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text("OTIUM Setup")
                domain?.let { Text(stringResource(R.string.server_is, it)) }
                if (!deviceOwner) NoControl()
                if (looker != null) invite?.let { Offer(it, ::join) } ?: Text(stringResource(R.string.looking))
                outcomes.forEach { Text(it.text()) }
                Installs(apps)
                if (pushAtRisk) PushWarning { startActivity(Push.askToRun()) }
                if (logins.isNotEmpty()) {
                    LoginRows(logins, !provisioning, { label, text -> SecretClipboard.copy(this@MainActivity, label, text) }, { launcher(it) != null }, { startActivity(launcher(it)) })
                }
                About()
            }
        }
    }

    private fun launcher(app: LoginApp): Intent? = packageManager.getLaunchIntentForPackage(app.packageName)

    override fun onResume() {
        super.onResume()
        val wasAtRisk = pushAtRisk
        pushAtRisk = Push.atRisk(this)
        if (!provisioning) SignIn.resume(applicationContext)
        if (!provisioning && !SignIn.running) MercuryApp.start(applicationContext)
        // Reason: Element X may have registered already, while ntfy wasn't allowed to start
        if (wasAtRisk && !pushAtRisk) Push.wake(this)
    }

    private fun lookForHome() {
        invite = null
        // Reason: keeps looking while the offer shows, or a tap after 10 minutes or a second press would send an old code
        looker = thread(start = false, name = "look") {
            Phone.homeFinder().watch({ looker == Thread.currentThread() && !isDestroyed }) { invite = it }
        }.apply { start() }
    }

    private fun join(accepted: Invite) {
        looker = null
        val owner = OwnerConfig(accepted.domain, accepted.code, pairingToken = null)
        OwnerConfig.save(this, owner)
        domain = owner.domain
        startProvision(owner)
    }

    private fun startProvision(owner: OwnerConfig?) {
        // Reason: a run outlives the screen, so closing and reopening setup must not start a second one beside it
        if (provisioning) return
        provisioning = true
        outcomes.clear()
        apps = emptyList()
        thread(name = "provision") {
            try {
                provision(owner)
            } finally {
                provisioning = false
            }
        }
    }

    private fun provision(owner: OwnerConfig?) {
        if (owner == null) {
            installApps()
        } else if (!joinHome(owner)) {
            OwnerConfig.clear(this)
            domain = null
            runOnUiThread(::lookForHome)
            return
        }
        outcomes += Note(Accessibility.enableOpenClaw(this))
        owner?.pairingToken?.let { handOffPairing(it) }
        outcomes += Note(R.string.done)
    }

    /** Signs up, installs the apps and signs them in. False if the home refused this phone. */
    private fun joinHome(owner: OwnerConfig): Boolean {
        outcomes += Note(R.string.waiting_for_home, owner.domain)
        val result = Phone.signUp(this, "https://signup.${owner.domain}", owner.enrolToken).run { signIns ->
            outcomes += Note(R.string.home_let_in)
            Logins.save(this, owner.enrolToken, signIns.logins)
            nameOwner(this, Logins.load(this))
            var pushReady = signIns.ntfy == null
            installApps {
                if (!pushReady) pushReady = signIns.ntfy?.let(::setUpPush) ?: true
                logins = Logins.load(this).filter { launcher(it.app) != null }
            }
            pushReady
        }
        when (result) {
            SignUpResult.SignedUp -> {
                OwnerConfig.save(this, owner.copy(signedUp = true))
                outcomes += Note(R.string.signed_up)
            }

            SignUpResult.Unfinished -> outcomes += Note(R.string.unfinished)

            is SignUpResult.Refused -> outcomes += result.sentence?.let { Note(null, it) } ?: Note(R.string.home_misread, "${result.status}")
        }
        return result !is SignUpResult.Refused
    }

    /** Installs every app. `afterPass` runs each time some are in, even while others can't be downloaded. */
    private fun installApps(afterPass: () -> Unit = {}) {
        outcomes += Note(R.string.installing)
        Phone.provisioner(this).run { soFar ->
            Grants.grant(this, soFar.map { it.packageName })
            apps = soFar
            afterPass()
        }
    }

    /** Signs ntfy in, then opens it for a moment. False if ntfy isn't installed. */
    private fun setUpPush(signIn: NtfySignIn): Boolean {
        packageManager.getLaunchIntentForPackage(Push.NTFY) ?: return false
        Push.configure(this, signIn)
        Push.wake(this)
        outcomes += Note(R.string.push_uses, signIn.url)
        return true
    }

    /** OpenClaw pairs only from its own UI: put the code on the clipboard and open OpenClaw. */
    private fun handOffPairing(setupCode: String) {
        val openClaw = packageManager.getLaunchIntentForPackage(Accessibility.OPENCLAW_PACKAGE) ?: return
        SecretClipboard.copy(this, "OpenClaw setup code", setupCode)
        outcomes += Note(R.string.openclaw_code)
        // Reason: after setup comes back from ntfy, or it would cover OpenClaw
        Handler(Looper.getMainLooper()).postDelayed({ startActivity(openClaw) }, NTFY_OPEN_MS)
    }

    private companion object {
        /** One run per process, and what it has brought so far, shown by whichever screen is open. */
        var provisioning by mutableStateOf(false)
        val outcomes = mutableStateListOf<Note>()
        var apps by mutableStateOf(emptyList<Outcome>())
        var logins by mutableStateOf(emptyList<Login>())
    }
}
