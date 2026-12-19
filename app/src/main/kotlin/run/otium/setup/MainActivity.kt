package run.otium.setup

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.concurrent.thread

private const val TAG = "MainActivity"

/** Intent action that starts the installs; the laptop sends it after `configure`. */
private const val OPENCLAW_PACKAGE = "ai.openclaw.app"
private const val PAIRING_CLIPBOARD_MS = 2 * 60 * 1000L

const val ACTION_PROVISION = "run.otium.setup.PROVISION"

/**
 * Provisioning status. Opening it only shows status; installs run on
 * `adb shell am start -a run.otium.setup.PROVISION -n run.otium.setup/.MainActivity`, as device owner.
 */
class MainActivity : ComponentActivity() {
    private val outcomes = mutableStateListOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val owner = OwnerConfig.load(this)
        val deviceOwner = getSystemService(DevicePolicyManager::class.java).isDeviceOwnerApp(packageName)
        Log.i(TAG, "started, deviceOwner=$deviceOwner, configured=${owner != null}")
        if (intent.action == ACTION_PROVISION && deviceOwner && savedInstanceState == null) {
            thread(name = "provision") {
                val results = Phone.provisioner(this).run()
                results.forEach { outcomes += "${it.packageName}: ${it.state}" }
                Grants.grant(this, results.map { it.packageName })
                owner?.let { setUpPush(Push.serverUrl(it.domain)) }
                // Reason: only after the installs; Android drops services that aren't installed from the enabled list
                if (checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED) {
                    Accessibility.enable(this, Accessibility.OPENCLAW)
                    outcomes += "OpenClaw UI control: enabled"
                } else {
                    outcomes += "OpenClaw UI control: WRITE_SECURE_SETTINGS not granted"
                }
                owner?.let { handOffPairing(it.pairingToken) }
                outcomes += "Done"
            }
        }
        setContent {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text("OTIUM Setup")
                Text(owner?.let { "Server: ${it.domain}" } ?: "Not configured. Provision from the laptop.")
                if (!deviceOwner) Text("Not device owner.")
                outcomes.forEach { Text(it) }
                Spacer(Modifier.height(16.dp))
                Text("About & licenses")
                Licenses.entries.forEach { entry ->
                    Text(entry.name)
                    Text(entry.text)
                }
            }
        }
    }

    /** Points ntfy at the home's server, then opens it once: a never-launched app ignores UnifiedPush registrations. */
    private fun setUpPush(serverUrl: String) {
        Push.configure(this, serverUrl)
        val ntfy = packageManager.getLaunchIntentForPackage(Push.NTFY) ?: return
        Handler(Looper.getMainLooper()).post { startActivity(ntfy) }
        outcomes += "Push: ntfy uses $serverUrl"
    }

    /** OpenClaw pairs only from its own UI: put the code on the clipboard, open OpenClaw, clear the code later. */
    private fun handOffPairing(setupCode: String) {
        val openClaw = packageManager.getLaunchIntentForPackage(OPENCLAW_PACKAGE) ?: return
        PairingHandoff.copy(this, setupCode)
        outcomes += "OpenClaw: tap Enter setup code and paste. The code leaves the clipboard in 2 minutes."
        val main = Handler(Looper.getMainLooper())
        main.post { startActivity(openClaw) }
        main.postDelayed({ PairingHandoff.clear(applicationContext) }, PAIRING_CLIPBOARD_MS)
    }
}
