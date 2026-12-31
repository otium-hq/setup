package run.otium.setup

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.pm.PackageInfo
import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.net.InetAddress
import java.net.InetSocketAddress

private const val CARDS = "me.hackerchick.catima"
private const val FITNESS = "de.wger.flutter"

/** What a finished phone gets later: an app a newer setup brings, a service the home got since. */
@RunWith(RobolectricTestRunner::class)
class LateAppsTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val owner = OwnerConfig("example.org", "t".repeat(32), pairingToken = null, signedUp = true, guided = true, greeted = true, finished = true)
    private val notices get() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.map { "${it.extras.getCharSequence(Notification.EXTRA_TITLE)}" }

    @Before
    fun aFinishedPhone() {
        shadowOf(context.getSystemService(DevicePolicyManager::class.java)).setDeviceOwner(ComponentName(context, AdminReceiver::class.java))
        (Phone.listed(context) - FITNESS).forEach(::install)
    }

    @After
    fun nothingIsMissing() = Missing.update(context, Missing.apps.keys.map { Outcome(it, Outcome.State.INSTALLED) })

    private fun install(app: String) = shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = app })

    @Test
    fun `an app that's new on setup's list is due, one the owner removed isn't`() {
        // arrange
        Grants.grantOnce(context, Phone.listed(context))
        shadowOf(context.packageManager).removePackage(CARDS)
        // act + assert
        assertThat(LateApps.due(context)).containsExactly(FITNESS)
    }

    /** The first setup that knows late apps finds a phone it has kept no list for. */
    @Test
    fun `a phone from before keeps the apps it has as its list`() {
        // arrange
        LateApps.due(context)
        // act
        shadowOf(context.packageManager).removePackage(CARDS)
        // assert
        assertThat(LateApps.due(context)).containsExactly(FITNESS)
    }

    /** Setup couldn't bring it at first, so it's tried again. Once it came, only the owner can have taken it off. */
    @Test
    fun `an app that came late and that the owner removed stays removed, restart after restart`() {
        // arrange
        Missing.update(context, listOf(Outcome(FITNESS, Outcome.State.FAILED)))
        Grants.grantOnce(context, Phone.listed(context))
        assertThat(LateApps.due(context)).containsExactly(FITNESS)
        install(FITNESS)
        Grants.grantOnce(context, listOf(FITNESS))
        // act
        shadowOf(context.packageManager).removePackage(FITNESS)
        // assert
        repeat(2) { assertThat(LateApps.due(context)).isEmpty() }
    }

    /** Else setup never counts it as there, and brings it back once the owner removes it. */
    @Test
    fun `an app the owner got elsewhere is looked at once`() {
        // arrange
        Grants.grantOnce(context, Phone.listed(context))
        // act
        install(FITNESS)
        // assert
        assertThat(LateApps.due(context)).containsExactly(FITNESS)
    }

    @Test
    fun `a service the home got later is offered once`() {
        // arrange
        Logins.save(context, owner.enrolToken, emptyList())
        val home = home("""{"paperless_url": "https://paperless.example.org", "paperless_token": "tok"}""")
        // act
        val answered = LateApps.ask(context, owner, "http://127.0.0.1:${home.address.port}")
        LateApps.announce(context)
        home.stop(0)
        // assert
        assertThat(answered).isTrue()
        assertThat(Logins.left(context).map { it.app }).containsExactly(LoginApp.PAPERLESS)
        assertThat(notices).containsExactly("New in your home: Paperless")
        // act: the owner swipes it away, and the phone restarts
        context.getSystemService(NotificationManager::class.java).cancelAll()
        LateApps.announce(context)
        // assert
        assertThat(notices).isEmpty()
    }

    @Test
    fun `a home that can't be reached is asked again later`() {
        assertThat(LateApps.ask(context, owner, "http://127.0.0.1:1")).isFalse()
    }

    /** Like homecloud's sign-up service: the sign-ins this phone hasn't closed yet, then a 204. */
    private fun home(signIns: String) = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/enrol") {
            it.sendResponseHeaders(200, signIns.length.toLong())
            it.responseBody.use { body -> body.write(signIns.toByteArray()) }
        }
        createContext("/done") {
            it.sendResponseHeaders(204, -1)
            it.close()
        }
        start()
    }
}
