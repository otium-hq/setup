package run.otium.setup

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.pm.PackageInfo
import android.os.Bundle
import android.os.Looper
import androidx.core.os.bundleOf
import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import java.net.InetAddress
import java.net.InetSocketAddress

private const val CARDS = "me.hackerchick.catima"
private const val FITNESS = "de.wger.flutter"

/** What a finished phone gets later: an app a newer setup brings, a service the home got since. */
@RunWith(RobolectricTestRunner::class)
class LateAppsTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val owner = OwnerConfig("example.org", "t".repeat(32), pairingToken = null, signedUp = true, guided = true, greeted = true, finished = true)
    private val dpm = context.getSystemService(DevicePolicyManager::class.java)
    private val admin = ComponentName(context, AdminReceiver::class.java)
    private val notices get() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.map { "${it.extras.getCharSequence(Notification.EXTRA_TITLE)}" }

    @Before
    fun aFinishedPhone() {
        shadowOf(dpm).setDeviceOwner(admin)
        (Phone.listed(context) - FITNESS).forEach(::install)
    }

    @After
    fun nothingIsMissing() = Missing.update(context, Missing.apps.map { Outcome(it, Outcome.State.INSTALLED) })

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
        assertThat(notices).containsExactly("New in your home: Documents")
        // act: the owner swipes it away, and the phone restarts
        context.getSystemService(NotificationManager::class.java).cancelAll()
        LateApps.announce(context)
        // assert
        assertThat(notices).isEmpty()
    }

    /** Whoever swipes it away would find out the day the phone is lost. */
    @Test
    fun `the notice about photos comes back until the owner is signed in`() {
        // arrange
        val photos = Login(LoginApp.IMMICH, "https://immich.example.org", "ada@example.org", "p")
        Logins.save(context, owner.enrolToken, listOf(photos))
        install(photos.app.packageName)
        fun tomorrow(): List<String> {
            context.getSystemService(NotificationManager::class.java).cancelAll()
            LateApps.announce(context)
            return notices
        }
        // act + assert
        repeat(2) { assertThat(tomorrow()).containsExactly("Your photos aren't saved in your home yet") }
        Logins.addSignedIn(context, setOf(photos.app))
        assertThat(tomorrow()).isEmpty()
    }

    @Test
    fun `a home that can't be reached is asked again later`() {
        assertThat(LateApps.ask(context, owner, "http://127.0.0.1:1")).isFalse()
    }

    /** Its owner has a new phone, or a new code. */
    @Test
    fun `a phone the home signed out stops asking, and says nothing`() {
        // arrange
        LateApps.schedule(context)
        val home = home("""{"detail": "This phone was signed out."}""", status = 409)
        // act
        LateApps.ask(context, owner, "http://127.0.0.1:${home.address.port}")
        LateApps.announce(context)
        home.stop(0)
        // assert
        assertThat(context.getSystemService(JobScheduler::class.java).allPendingJobs).isEmpty()
        assertThat(notices).isEmpty()
    }

    /** Nobody opens setup after its update, and Mercury needs a moment to sign in with what the new setup hands him. */
    @Test
    fun `the job goes on until Mercury is in, and takes the home password back`() {
        // arrange: a phone from before Mercury signed in by himself
        listOf(FITNESS, LoginApp.ELEMENT.packageName, MercuryApp.PACKAGE).forEach(::install)
        val handedOver = mutableListOf<Boolean>()
        val home = matrix { devicesAsked ->
            handedOver += config().containsKey("matrix_password")
            devicesAsked > 2
        }
        val url = "http://127.0.0.1:${home.address.port}"
        OwnerConfig.save(context, owner.copy(domain = "home.invalid"))
        Logins.save(context, owner.enrolToken, listOf(Login(LoginApp.ELEMENT, url, "ada", "ada-pass")))
        Logins.addSignedIn(context, setOf(LoginApp.ELEMENT))
        dpm.setApplicationRestrictions(admin, MercuryApp.PACKAGE, bundleOf("matrix_url" to url, "matrix_user" to "@ada:example.org", "matrix_token" to "tok"))
        val job = Robolectric.buildService(LateApps::class.java).create().get()
        // act
        job.onStartJob(Shadow.newInstanceOf(JobParameters::class.java))
        val deadline = System.nanoTime() + 20_000_000_000
        while ((Joining.going || !shadowOf(job).isJobFinished) && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(50)
        }
        home.stop(0)
        // assert
        assertThat(handedOver).containsExactly(false, true, true)
        assertThat(shadowOf(job).isJobFinished).isTrue()
        assertThat(config().keySet()).containsExactlyInAnyOrder("matrix_url", "matrix_user", "matrix_token")
    }

    private fun config(): Bundle = dpm.getApplicationRestrictions(admin, MercuryApp.PACKAGE)

    /** A Matrix home without chat keys. `mercuryIsIn` gets how often setup has asked for the owner's devices. */
    private fun matrix(mercuryIsIn: (Int) -> Boolean) = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        var asked = 0
        createContext("/") {
            val answer = if (it.requestURI.path.endsWith("/devices")) {
                val devices = if (mercuryIsIn(++asked)) """{"device_id": "M", "display_name": "Mercury"}""" else ""
                """{"devices": [$devices]}"""
            } else {
                "{}"
            }
            it.sendResponseHeaders(200, answer.length.toLong())
            it.responseBody.use { body -> body.write(answer.toByteArray()) }
        }
        start()
    }

    /** Like homecloud's sign-up service: the sign-ins this phone hasn't closed yet, then a 204. */
    private fun home(signIns: String, status: Int = 200) = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/enrol") {
            it.sendResponseHeaders(status, signIns.length.toLong())
            it.responseBody.use { body -> body.write(signIns.toByteArray()) }
        }
        createContext("/done") {
            it.sendResponseHeaders(204, -1)
            it.close()
        }
        start()
    }
}
