package run.otium.setup

import android.app.Application
import android.os.Looper
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class MissingTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    private val maps = "app.comaps.fdroid"
    private val mail = "com.fsck.k9"
    private val cards = "me.hackerchick.catima"

    /** Else the page says "Ready" after a restart, and the owner never learns why the app isn't there. */
    @Test
    fun `an app that couldn't be installed is still known after a restart`() {
        // act
        Missing.update(context, listOf(Outcome(maps, Outcome.State.FAILED, "CoMaps"), Outcome(mail, Outcome.State.BAD_HASH, "K-9"), Outcome(cards, Outcome.State.WAITING, "Catima"), Outcome(Push.NTFY, Outcome.State.INSTALLED, "ntfy")))
        Missing.load(context)
        // assert
        assertThat(Missing.apps.values).containsExactlyInAnyOrder("CoMaps", "K-9", "Catima")
    }

    @Test
    fun `an app is no longer missing once it's in, and keeps its name until then`() {
        // arrange
        Missing.update(context, listOf(Outcome(maps, Outcome.State.FAILED, "CoMaps"), Outcome(mail, Outcome.State.FAILED, "K-9")))
        // act: a store that can't be reached knows no names
        Missing.update(context, listOf(Outcome(maps, Outcome.State.INSTALLED, "CoMaps"), Outcome(mail, Outcome.State.WAITING)))
        Missing.load(context)
        // assert
        assertThat(Missing.apps).isEqualTo(mapOf(mail to "K-9"))
    }

    /** Else a phone would lack it for good, with a button that does nothing. */
    @Test
    fun `an app that a newer setup doesn't bring any more isn't missing`() {
        // act
        Missing.update(context, listOf(Outcome("org.mozilla.fennec_fdroid", Outcome.State.FAILED, "Fennec")))
        Missing.load(context)
        // assert
        assertThat(Missing.apps).isEmpty()
    }

    /** The browser alone is 369 MB: it would lie around twice on every phone. */
    @Test
    fun `what a download leaves behind goes, but for the half of an app that's still missing`() {
        // arrange
        Missing.update(context, listOf(Outcome(maps, Outcome.State.WAITING, "CoMaps")))
        listOf("download.apk", "$mail-1.part", "$maps-2.part").forEach { File(context.cacheDir, it).writeText("bytes") }
        // act
        Joining.tryAgain(context, { emptySet() })
        repeat(100) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            if (Joining.going) Thread.sleep(10)
        }
        // assert
        assertThat(context.cacheDir.listFiles { it.isFile }?.map { it.name }).containsExactly("$maps-2.part")
    }

    @After
    fun nothingIsMissing() = Missing.update(context, Missing.apps.keys.map { Outcome(it, Outcome.State.INSTALLED) })
}
