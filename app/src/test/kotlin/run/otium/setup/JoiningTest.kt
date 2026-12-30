package run.otium.setup

import android.app.Application
import android.os.Looper
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

private const val PATIENCE_MS = 20_000L

@RunWith(RobolectricTestRunner::class)
class JoiningTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    /** A phone the home signed out may still be busy with an app it can't download, or with a home that's gone. */
    @Test
    fun `a new code ends the run of the old one`() {
        // arrange: .invalid never answers, so this run goes on for good
        start("old.invalid", "code-1")
        assertThat(waitsFor("old.invalid")).isTrue()
        assertThat(Joining.unanswered).isTrue()
        // act
        start("new.invalid", "code-2")
        // assert
        assertThat(waitsFor("new.invalid")).isTrue()
        assertThat(OwnerConfig.load(context)?.enrolToken).isEqualTo("code-2")
    }

    /** Mercury may take too long to say hello. "Your phone isn't finished yet" must end all the same. */
    @Test
    fun `an owner who goes to Mercury by themselves is done`() {
        // arrange
        val owner = OwnerConfig("example.org", "code", pairingToken = null, signedUp = true, guided = true)
        OwnerConfig.save(context, owner)
        // act
        MercuryApp.openChat(context)
        // assert
        assertThat(Unfinished.due(OwnerConfig.load(context), going = false)).isFalse()
    }

    private fun start(domain: String, code: String) {
        val owner = OwnerConfig(domain, code, pairingToken = null)
        OwnerConfig.save(context, owner)
        Joining.start(context, owner, guided = false)
    }

    private fun waitsFor(domain: String): Boolean {
        val deadline = System.currentTimeMillis() + PATIENCE_MS
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (Joining.outcomes.toList().any { domain in it.detail }) return true
            Thread.sleep(50)
        }
        return false
    }
}
