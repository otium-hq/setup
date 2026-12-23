package run.otium.setup

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.ui.unit.dp
import kotlin.concurrent.thread

private const val TAG = "MainActivity"

private const val OPENCLAW_PACKAGE = "ai.openclaw.app"
private const val NTFY_OPEN_MS = 3_000L

/** Intent action that starts the installs; the laptop sends it after `configure`. */
const val ACTION_PROVISION = "run.otium.setup.PROVISION"

/**
 * First boot and provisioning status. As device owner, a new phone looks for its home on the Wi-Fi and joins after a yes;
 * a laptop can start it instead with `adb shell am start -a run.otium.setup.PROVISION -n run.otium.setup/.MainActivity`.
 * Opening it again finishes a sign-up that was cut short, and otherwise only shows status.
 */
class MainActivity : ComponentActivity() {
    private var domain by mutableStateOf<String?>(null)
    private var invite by mutableStateOf<Invite?>(null)
    private var looking by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val owner = OwnerConfig.load(this)
        domain = owner?.domain
        if (owner?.signedUp == true) logins = Logins.load(this)
        val deviceOwner = getSystemService(DevicePolicyManager::class.java).isDeviceOwnerApp(packageName)
        Log.i(TAG, "started, deviceOwner=$deviceOwner, configured=${owner != null}")
        // Reason: Android 17 drops connections to the home's own network without it
        if (deviceOwner) Grants.grant(this, listOf(packageName))
        val asked = intent.action == ACTION_PROVISION
        when {
            !deviceOwner -> outcomes += "Not device owner."
            asked || owner?.signedUp == false -> if (savedInstanceState == null) startProvision(owner)
            owner == null -> lookForHome()
        }
        setContent {
            // Reason: a phone that dozes stops downloading
            val awake = if (provisioning) Modifier.keepScreenOn() else Modifier
            Column(awake.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text("OTIUM Setup")
                domain?.let { Text("Server: $it") }
                if (looking) Text("Looking for your home server. Press its power button.")
                invite?.let { Offer(it, ::join) }
                outcomes.forEach { Text(it) }
                Installs(apps)
                if (logins.isNotEmpty()) {
                    LoginRows(logins, { label, text -> SecretClipboard.copy(this@MainActivity, label, text) }, { launcher(it) != null }, { startActivity(launcher(it)) })
                }
                About()
            }
        }
    }

    private fun launcher(app: LoginApp): Intent? = packageManager.getLaunchIntentForPackage(app.packageName)

    private fun lookForHome() {
        looking = true
        thread(name = "look") {
            invite = Phone.homeFinder().find { !isDestroyed }
            looking = false
        }
    }

    private fun join(accepted: Invite) {
        invite = null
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
        // Reason: only after the installs; Android drops services that aren't installed from the enabled list
        if (checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED) {
            Accessibility.enable(this, Accessibility.OPENCLAW)
            outcomes += "OpenClaw UI control: enabled"
        } else {
            outcomes += "OpenClaw UI control: WRITE_SECURE_SETTINGS not granted"
        }
        owner?.pairingToken?.let { handOffPairing(it) }
        outcomes += "Done"
    }

    /** Signs up, installs the apps and signs them in. False if the home refused this phone. */
    private fun joinHome(owner: OwnerConfig): Boolean {
        outcomes += "Waiting for your home at ${owner.domain}. It can take a few minutes."
        val result = Phone.signUp(this, "https://signup.${owner.domain}", owner.enrolToken).run { signIns ->
            outcomes += "Your home let this phone in."
            Logins.save(this, owner.enrolToken, signIns.logins)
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
                outcomes += "Signed up"
            }

            SignUpResult.Unfinished -> outcomes += "Some apps aren't signed in yet. Open setup again to finish."

            is SignUpResult.Refused -> outcomes += result.message
        }
        return result !is SignUpResult.Refused
    }

    /** Installs every app. `afterPass` runs each time some are in, even while others can't be downloaded. */
    private fun installApps(afterPass: () -> Unit = {}) {
        outcomes += "Installing your apps. Stay on the Wi-Fi; this can take a while."
        Phone.provisioner(this).run { soFar ->
            Grants.grant(this, soFar.map { it.packageName })
            apps = soFar
            afterPass()
        }
    }

    /**
     * Signs ntfy in, then opens it for a moment: a never-launched app ignores UnifiedPush registrations.
     * False if ntfy isn't installed.
     */
    private fun setUpPush(signIn: NtfySignIn): Boolean {
        val ntfy = packageManager.getLaunchIntentForPackage(Push.NTFY) ?: return false
        Push.configure(this, signIn)
        val main = Handler(Looper.getMainLooper())
        main.post { startActivity(ntfy) }
        main.postDelayed({ startActivity(packageManager.getLaunchIntentForPackage(packageName)) }, NTFY_OPEN_MS)
        outcomes += "Push: ntfy uses ${signIn.url}"
        return true
    }

    /** OpenClaw pairs only from its own UI: put the code on the clipboard and open OpenClaw. */
    private fun handOffPairing(setupCode: String) {
        val openClaw = packageManager.getLaunchIntentForPackage(OPENCLAW_PACKAGE) ?: return
        SecretClipboard.copy(this, "OpenClaw setup code", setupCode)
        outcomes += "OpenClaw: tap Enter setup code and paste. The code leaves the clipboard after a few minutes."
        // Reason: after setup comes back from ntfy, or it would cover OpenClaw
        Handler(Looper.getMainLooper()).postDelayed({ startActivity(openClaw) }, NTFY_OPEN_MS)
    }

    private companion object {
        /** One run per process, and what it has brought so far, shown by whichever screen is open. */
        var provisioning by mutableStateOf(false)
        val outcomes = mutableStateListOf<String>()
        var apps by mutableStateOf(emptyList<Outcome>())
        var logins by mutableStateOf(emptyList<Login>())
    }
}
