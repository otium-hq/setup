package run.otium.setup

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkInfo
import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkInfo
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress

private const val KROMITE = "org.askanen.kromite"
private const val APK_BYTES = 8 * 1024 * 1024

// Reason: Robolectric knows whether a network is metered only by its old type
@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
class PhoneTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val photos = Login(LoginApp.IMMICH, "https://immich.example.org", "ada@example.org", "p")

    /** 369 MB and 195 MB: any app behind them would wait for all of that. Without photos in the home, nobody could sign in to Immich. */
    @Test
    fun `the browser is Kromite and comes last, but for the photos of a home that has some`() {
        // arrange
        fun apps() = Phone.sources(context).flatMap { it.apps }
        assertThat(apps().last()).isEqualTo(KROMITE)
        // act
        Logins.save(context, "code", listOf(photos))
        // assert
        assertThat(apps().takeLast(2)).containsExactly(KROMITE, LoginApp.IMMICH.packageName)
    }

    /** F-Droid's list is 75 MB, and setup would read it anew every 10 seconds. */
    @Test
    fun `away from Wi-Fi not even the list with Immich is read`() {
        // arrange
        Logins.save(context, "code", listOf(photos))
        network(ConnectivityManager.TYPE_MOBILE)
        val store = Phone.sourcesOf(context, setOf(LoginApp.IMMICH.packageName)).single()
        // act + assert
        assertThatThrownBy { store.latest(LoginApp.IMMICH.packageName) }.isInstanceOf(IOException::class.java).hasMessageContaining("Wi-Fi")
    }

    /** Nobody could sign in to it otherwise. */
    @Test
    fun `Bitwarden only comes once the home has a vault`() {
        // arrange
        fun apps() = Phone.firstSources(context).flatMap { it.apps }
        val before = apps()
        // act
        Logins.save(context, "code", listOf(Login(LoginApp.BITWARDEN, "https://vault.example.org", "ada@example.org", "p")))
        // assert
        assertThat(apps() - before).containsExactly(LoginApp.BITWARDEN.packageName)
    }

    /** The owner may have left the house, and F-Droid's list alone is 75 MB. */
    @Test
    fun `a list is only read for an app that comes from it`() {
        assertThat(Phone.sourcesOf(context, setOf(Push.NTFY, KROMITE)).map { it.apps }).containsExactly(listOf(Push.NTFY), listOf(KROMITE))
    }

    @Test
    fun `the browser isn't fetched over mobile data`() {
        // arrange
        network(ConnectivityManager.TYPE_MOBILE)
        // act + assert
        assertThatThrownBy { fetch(KROMITE) }.isInstanceOf(IOException::class.java)
        assertThat(requests).isZero()
        assertThat(fetch("org.example.app")).hasSize(APK_BYTES.toLong())
    }

    @Test
    fun `the browser's download stops when the owner leaves the Wi-Fi`() {
        // arrange
        network(ConnectivityManager.TYPE_WIFI)
        var last = 0f
        // act + assert
        assertThatThrownBy {
            fetch(KROMITE) {
                last = it
                network(ConnectivityManager.TYPE_MOBILE)
            }
        }.isInstanceOf(IOException::class.java)
        assertThat(last).isLessThan(0.5f)
        // act + assert: back at home
        network(ConnectivityManager.TYPE_WIFI)
        assertThat(fetch(KROMITE)).hasSize(APK_BYTES.toLong())
    }

    private var requests = 0

    private fun network(type: Int) {
        val info = ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED, type, 0, true, NetworkInfo.State.CONNECTED)
        shadowOf(context.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(info)
    }

    private fun fetch(packageName: String, progress: (Float) -> Unit = {}): File {
        val store = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        store.createContext("/") {
            requests++
            it.sendResponseHeaders(200, APK_BYTES.toLong())
            it.responseBody.use { body -> body.write(ByteArray(APK_BYTES)) }
        }
        store.start()
        return try {
            Phone.fetch(context, Release(packageName, 1, "http://127.0.0.1:${store.address.port}/app.apk", "sha"), progress)
        } finally {
            store.stop(0)
        }
    }

    /** The home answers the owner in this language, for example why it says no. */
    @Test
    @Config(qualifiers = "es-rES")
    fun aSpanishPhoneAsksTheHomeInSpanish() {
        // arrange
        var asked: String? = null
        val home = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        home.createContext("/") {
            asked = it.requestHeaders.getFirst("Accept-Language")
            it.sendResponseHeaders(204, -1)
            it.close()
        }
        home.start()
        // act
        Phone.ask("http://127.0.0.1:${home.address.port}/enrol", "{}")
        home.stop(0)
        // assert
        assertThat(asked).isEqualTo("es-ES")
    }
}
