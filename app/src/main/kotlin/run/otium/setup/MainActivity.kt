package run.otium.setup

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import kotlin.concurrent.thread

private const val TAG = "MainActivity"

/** Intent action that starts the installs; the laptop sends it after `configure`. */
const val ACTION_PROVISION = "run.otium.setup.PROVISION"

/**
 * First boot and provisioning status, one [Page] at a time. As device owner, a new phone gets on the Wi-Fi, looks for its home there and joins after a yes;
 * a laptop can start it instead with `adb shell am start --activity-clear-task -a run.otium.setup.PROVISION -n run.otium.setup/.MainActivity`.
 * Opening it again goes on with a first boot that was cut short, up to Mercury's chat, and otherwise only shows status.
 */
class MainActivity : ComponentActivity() {
    private var domain by mutableStateOf<String?>(null)
    private var invite by mutableStateOf<Invite?>(null)
    private var looker by mutableStateOf<Thread?>(null)
    private var online by mutableStateOf(false)
    private var languageDue by mutableStateOf(false)
    private var pushAtRisk by mutableStateOf(false)

    private val wifi = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            online = true
        }

        override fun onLost(network: Network) {
            online = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Reason: Android tints its button bar on a screen but not on the cover, and that would show the switch
        window.isNavigationBarContrastEnforced = false
        // Reason: without INTERNET: the home may be on a Wi-Fi that isn't connected to anything else
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
        getSystemService(ConnectivityManager::class.java).registerNetworkCallback(request, wifi)
        val owner = OwnerConfig.load(this)
        domain = owner?.domain
        if (owner?.signedUp == true) Joining.logins = Logins.load(this)
        Missing.load(this)
        val deviceOwner = isDeviceOwner()
        Log.i(TAG, "started, deviceOwner=$deviceOwner, configured=${owner != null}")
        if (deviceOwner) {
            if (!Joining.running && !SignIn.running) Grants.tidyUp(this)
            // Reason: Android 17 drops connections to the home's own network without it
            if (owner?.signedUp != true) Grants.grant(this, listOf(packageName))
            val asked = intent.action == ACTION_PROVISION
            // Reason: with a saved state too: Android may have killed setup halfway, and Joining ignores a second start
            if (owner?.signedUp == false || (asked && savedInstanceState == null)) {
                Joining.start(applicationContext, owner, guided = !asked, askForLock = !asked && owner?.guided == true && !hasLock())
            } else if (owner == null && !asked) {
                languageDue = Language.due(this)
                lookForHome()
            }
        }
        setContent {
            LaunchedEffect(Joining.refusal) {
                if (Joining.refusal != null && looker == null) {
                    domain = null
                    lookForHome()
                }
            }
            // Reason: a phone that has a home can go on without a new code
            BackHandler(looker != null && domain != null) {
                looker = null
            }
            OtiumTheme {
                // Reason: a phone that dozes stops downloading
                Surface(if (Joining.running) Modifier.fillMaxSize().keepScreenOn() else Modifier.fillMaxSize()) {
                    when (Page.of(looker != null, online, invite, Joining.lockDue, Joining.refusal?.code, Joining.running || SignIn.running, languageDue)) {
                        Page.LANGUAGE -> LanguagePage {
                            languageDue = false
                            Language.choose(this, it)
                        }

                        Page.WIFI -> WifiPage { startActivity(Intent(Settings.Panel.ACTION_WIFI)) }

                        Page.LOOKING -> LookingPage(Joining.refusal?.reason)

                        Page.YOUR_HOME -> invite?.let { YourHomePage(it, ::join) }

                        // Reason: Android's own screens; they offer the fingerprint after the PIN
                        Page.LOCK -> LockPage({ startActivity(Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD)) }) { startActivity(emergencyCall()) }

                        Page.PROGRESS -> ProgressPage({ SignInService.connected?.stop() }, ::lookForHome) { startActivity(emergencyCall()) }

                        Page.STATUS -> StatusPage(domain, deviceOwner, pushAtRisk, ::lookForHome)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val wasAtRisk = pushAtRisk
        pushAtRisk = Push.atRisk(this)
        if (Joining.lockDue && hasLock()) Joining.settleLock()
        if (isDeviceOwner()) OwnerConfig.load(this)?.let { Joining.goOn(applicationContext, it, askForLock = !hasLock()) }
        if (!Joining.running) SignIn.resume(applicationContext)
        if (!Joining.running && !SignIn.running) MercuryApp.start(applicationContext)
        // Reason: Element X may have registered already, while ntfy wasn't allowed to start
        if (wasAtRisk && !pushAtRisk) Push.wake(this)
    }

    override fun onStart() {
        super.onStart()
        Unfinished.ownerHere = true
        Unfinished.hide(this)
        LateApps.hide(this)
    }

    override fun onStop() {
        super.onStop()
        Unfinished.ownerHere = false
        if (!isChangingConfigurations) Unfinished.show(this)
    }

    override fun onDestroy() {
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(wifi)
        super.onDestroy()
    }

    private fun isDeviceOwner() = getSystemService(DevicePolicyManager::class.java).isDeviceOwnerApp(packageName)

    private fun hasLock() = getSystemService(KeyguardManager::class.java).isDeviceSecure

    private fun lookForHome() {
        invite = null
        // Reason: keeps looking while the offer shows, or a tap after 10 minutes or a second press would send an old code
        looker = thread(start = false, name = "look") {
            Phone.homeFinder().watch({ looker == Thread.currentThread() && !isDestroyed }) { invite = it }
        }.apply { start() }
    }

    private fun join(accepted: Invite) {
        looker = null
        val owner = OwnerConfig(accepted.domain, accepted.code, pairingToken = null, guided = true)
        OwnerConfig.save(this, owner)
        domain = owner.domain
        Joining.start(applicationContext, owner, guided = true, askForLock = !hasLock())
    }
}
