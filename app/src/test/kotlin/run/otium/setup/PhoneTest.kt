package run.otium.setup

import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
class PhoneTest {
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
