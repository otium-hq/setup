package run.otium.setup

import android.app.BroadcastOptions
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

private const val DISTRIBUTOR = "org.unifiedpush.android.distributor"
private const val CONNECTOR = "org.unifiedpush.android.connector"

// test-home.sh on the laptop, seen from the emulator
private const val SIGN_UP = "http://10.0.2.2:2598"
private const val NTFY = "http://10.0.2.2:2599"
private const val TOKEN = "test-token-test-token-test-token"

/**
 * Sign-up against homecloud's own service gives our ntfy build the login that lets a push through.
 * Needs an API 34+ emulator with setup as device owner and our ntfy installed, and a fresh test-home.sh (see readme).
 */
@RunWith(AndroidJUnit4::class)
class PushDeliveryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val endpoints = LinkedBlockingQueue<String>()
    private val messages = LinkedBlockingQueue<String>()
    private val token = UUID.randomUUID().toString()
    private val app = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getStringExtra("token") != token) return
            intent.getStringExtra("endpoint")?.let { endpoints += it }
            intent.getByteArrayExtra("bytesMessage")?.let { messages += it.decodeToString() }
        }
    }

    @Before
    fun listen() {
        val filter = IntentFilter("$CONNECTOR.NEW_ENDPOINT").apply { addAction("$CONNECTOR.MESSAGE") }
        context.registerReceiver(app, filter, Context.RECEIVER_EXPORTED)
    }

    @After
    fun unregister() {
        send("$DISTRIBUTOR.UNREGISTER")
        context.unregisterReceiver(app)
    }

    @Test
    fun aPushArrivesOnceThePhoneSignedUp() {
        // arrange
        Grants.grant(context, listOf(context.packageName))
        Push.configure(context, NtfySignIn(NTFY, "phone", "wrong-password"))
        context.startActivity(context.packageManager.getLaunchIntentForPackage(Push.NTFY)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val endpoint = register()
        // act
        val before = pushUntilReceived(endpoint, tries = 4)
        val signedUp = Phone.signUp(context, SIGN_UP, TOKEN).run { signIns -> signIns.ntfy?.let { Push.configure(context, it) } != null }
        val after = pushUntilReceived(endpoint, tries = 15)
        val again = Phone.signUp(context, SIGN_UP, TOKEN).run { signIns -> signIns == SignIns() }
        // assert
        assertThat(endpoint).startsWith("$NTFY/up")
        assertThat(before).isNull()
        assertThat(signedUp).isEqualTo(SignUpResult.SignedUp)
        assertThat(after).isEqualTo("hello")
        assertThat(again).isEqualTo(SignUpResult.SignedUp)
    }

    /** Reason: a just-launched ntfy misses broadcasts until it's running, so ask until it answers. */
    private fun register(): String {
        repeat(20) {
            send("$DISTRIBUTOR.REGISTER")
            endpoints.poll(2, TimeUnit.SECONDS)?.let { return it }
        }
        error("ntfy never registered us")
    }

    /** Reason: ntfy skips messages sent before a new subscription first connects, so one push alone could be missed. */
    private fun pushUntilReceived(endpoint: String, tries: Int): String? {
        repeat(tries) {
            publish(endpoint, "hello")
            messages.poll(2, TimeUnit.SECONDS)?.let { return it }
        }
        return null
    }

    private fun send(action: String) {
        val intent = Intent(action).setPackage(Push.NTFY).putExtra("token", token)
        // Reason: ntfy trusts the sender's package only from a shared identity
        context.sendBroadcast(intent, null, BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle())
    }

    private fun publish(endpoint: String, message: String) {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        connection.doOutput = true
        connection.outputStream.use { it.write(message.toByteArray()) }
        assertThat(connection.responseCode).isEqualTo(HttpURLConnection.HTTP_OK)
        connection.disconnect()
    }
}
