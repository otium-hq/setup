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

    /** 369 MB: any app behind it would wait for all of that. */
    @Test
    fun `the browser is Kromite and comes last`() {
        // act
        val apps = Phone.sources(context).flatMap { it.apps }
        // assert
        assertThat(apps.last()).isEqualTo(KROMITE)
        assertThat(apps).doesNotContain("org.mozilla.fennec_fdroid")
    }

    /** The owner may have left the house. Going through every list again would also fetch F-Droid's 75 MB index again. */
    @Test
    fun `once the owner is signed in, only what's missing is fetched`() {
        // arrange
        val soFar = listOf(
            Outcome("com.fsck.k9", Outcome.State.INSTALLED),
            Outcome("de.wger.flutter", Outcome.State.WAITING),
            Outcome("de.astubenbord.paperless_mobile", Outcome.State.BAD_HASH),
            Outcome("app.comaps.fdroid", Outcome.State.FAILED),
        )
        // act
        val left = Phone.sourcesLeft(context, soFar).flatMap { it.apps }
        // assert
        assertThat(left).containsExactly("de.wger.flutter", "de.astubenbord.paperless_mobile", "app.comaps.fdroid", KROMITE)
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
