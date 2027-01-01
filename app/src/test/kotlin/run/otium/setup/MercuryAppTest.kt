package run.otium.setup

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageInfo
import androidx.core.os.bundleOf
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

private const val MERCURY = """{"device_id": "M", "display_name": "Mercury"}"""

/** A phone Mercury is signed in on, whose setup the home has signed out. */
@RunWith(RobolectricTestRunner::class)
class MercuryAppTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val dpm = context.getSystemService(DevicePolicyManager::class.java)
    private val admin = ComponentName(context, AdminReceiver::class.java)
    private val config get() = dpm.getApplicationRestrictions(admin, MercuryApp.PACKAGE)
    private var devices = MERCURY

    private val home = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/") {
            val path = it.requestURI.path
            val (status, answer) = when {
                path.endsWith("/whoami") && it.requestHeaders.getFirst("Authorization") == "Bearer old" -> 401 to "{}"
                path.endsWith("/login") -> 200 to """{"user_id": "@ada:example.org", "access_token": "new"}"""
                path.endsWith("/devices") -> 200 to """{"devices": [$devices]}"""
                else -> 200 to "{}"
            }
            it.sendResponseHeaders(status, answer.length.toLong())
            it.responseBody.use { body -> body.write(answer.toByteArray()) }
        }
        start()
    }

    @Before
    fun mercuryIsIn() {
        shadowOf(dpm).setDeviceOwner(admin)
        listOf(LoginApp.ELEMENT.packageName, MercuryApp.PACKAGE).forEach { app -> shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = app }) }
        val url = "http://127.0.0.1:${home.address.port}"
        Logins.save(context, "code", listOf(Login(LoginApp.ELEMENT, url, "ada", "ada-pass")))
        Logins.addSignedIn(context, setOf(LoginApp.ELEMENT))
        dpm.setApplicationRestrictions(admin, MercuryApp.PACKAGE, bundleOf("matrix_url" to url, "matrix_user" to "@ada:example.org", "matrix_token" to "old"))
        context.getSharedPreferences("mercury", Context.MODE_PRIVATE).edit().putStringSet("before", emptySet()).commit()
    }

    @After
    fun theHomeIsGone() = home.stop(0)

    /** The owner ended the session "OTIUM Setup", which they don't know. Mercury's app wouldn't use the password, so nothing would take it back. */
    @Test
    fun `Mercury gets no password while he's still signed in`() {
        // act
        MercuryApp.signIn(context)
        // assert
        assertThat(config.getString("matrix_token")).isEqualTo("new")
        assertThat(config.containsKey("matrix_password")).isFalse()
    }

    /** As after a home that came back from a backup. Without the password he'd stay signed out. */
    @Test
    fun `Mercury gets the password again once he's signed out too`() {
        // arrange
        devices = ""
        // act
        MercuryApp.signIn(context)
        // assert
        assertThat(config.getString("matrix_password")).isEqualTo("ada-pass")
    }
}
