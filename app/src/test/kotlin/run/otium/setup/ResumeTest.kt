package run.otium.setup

import android.app.Application
import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlin.random.Random

/** The browser is 369 MB: on a slow line that's one lost connection too many to start over each time. */
@RunWith(RobolectricTestRunner::class)
class ResumeTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val maps = Random.nextBytes(8 * 1024 * 1024)
    private val mail = Random.nextBytes(4 * 1024 * 1024)
    private val asked = mutableListOf<String>()
    private val store = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)

    /** Like both real stores: 206 with the rest, 416 if there is none. */
    @Before
    fun open() {
        store.createContext("/") {
            val app = if ("maps" in it.requestURI.path) maps else mail
            val range = it.requestHeaders.getFirst("Range")
            asked += "${it.requestURI.path} $range"
            val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
            if (from >= app.size) {
                it.sendResponseHeaders(416, -1)
            } else {
                it.sendResponseHeaders(if (range == null) 200 else 206, (app.size - from).toLong())
                try {
                    it.responseBody.use { body -> body.write(app, from, app.size - from) }
                } catch (_: IOException) {
                    // Reason: the phone hung up, as it should here
                }
            }
            it.close()
        }
        store.start()
    }

    @After
    fun close() = store.stop(0)

    private fun fetch(app: String, version: Long = 1, cutAt: Float = 2f): File = Phone.fetch(context, Release("org.example.$app", version, "http://127.0.0.1:${store.address.port}/$app-$version.apk", "sha")) {
        if (it >= cutAt) throw IOException("connection lost")
    }

    @Test
    fun `a download that was cut goes on where it stopped`() {
        // arrange: another app comes in between, as in a real round
        assertThatThrownBy { fetch("maps", cutAt = 0.5f) }.isInstanceOf(IOException::class.java)
        assertThat(fetch("mail").readBytes()).isEqualTo(mail)
        asked.clear()
        var first = 0f
        // act
        val apk = Phone.fetch(context, Release("org.example.maps", 1, "http://127.0.0.1:${store.address.port}/maps-1.apk", "sha")) { if (first == 0f) first = it }
        // assert
        assertThat(apk.readBytes()).isEqualTo(maps)
        assertThat(asked.single()).matches("/maps-1.apk bytes=[1-9][0-9]+-")
        assertThat(first).isGreaterThanOrEqualTo(0.5f)
    }

    /** Else two versions would be glued together, and the store's hash wouldn't fit. */
    @Test
    fun `a newer version starts from the beginning`() {
        // arrange
        assertThatThrownBy { fetch("maps", cutAt = 0.5f) }.isInstanceOf(IOException::class.java)
        asked.clear()
        // act
        fetch("maps", version = 2)
        // assert
        assertThat(asked).containsExactly("/maps-2.apk null")
    }

    /** Setup may die after the last byte. Asking for more then gets a no, and that must not be the answer for good. */
    @Test
    fun `a download that was all there but the end starts over`() {
        // arrange
        File(context.cacheDir, "org.example.maps-1.part").writeBytes(maps)
        // act + assert
        assertThatThrownBy { fetch("maps") }.isInstanceOf(IOException::class.java)
        assertThat(fetch("maps").readBytes()).isEqualTo(maps)
    }
}
