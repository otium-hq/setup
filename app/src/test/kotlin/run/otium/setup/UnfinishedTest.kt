package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.junit.Test

class UnfinishedTest {
    private val joined = OwnerConfig("example.org", "t", pairingToken = null, signedUp = true, guided = true)

    @Test
    fun `an owner who leaves gets a way back until they have their chat and their apps`() {
        assertThat(Unfinished.due(null, going = false)).isTrue()
        assertThat(Unfinished.due(joined, going = true)).isTrue()
        assertThat(Unfinished.due(joined, going = false)).isTrue()
        assertThat(Unfinished.due(joined.copy(greeted = true), going = true)).isTrue()
    }

    /** Else a phone with one app that can't be signed in would show it for good. */
    @Test
    fun `it ends once there's nothing more setup can do by itself`() {
        assertThat(Unfinished.due(joined.copy(greeted = true), going = false)).isFalse()
        assertThat(Unfinished.due(joined.copy(guided = false), going = true)).isFalse()
        // Reason: another try for a missing app, which the owner asked for
        assertThat(Unfinished.due(joined.copy(greeted = true, finished = true), going = true)).isFalse()
    }
}
