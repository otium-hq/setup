package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.junit.Test

class PageTest {
    private val invite = Invite("c0de", "example.org", signsOutPhone = false)

    @Test
    fun aNewPhoneGoesFromTheLanguageAndWifiToItsHomeToTheLock() {
        // act
        val pages = listOf(
            Page.of(looking = true, online = false, invite = null, lockDue = false, languageDue = true),
            Page.of(looking = true, online = false, invite = null, lockDue = false),
            Page.of(looking = true, online = true, invite = null, lockDue = false),
            Page.of(looking = true, online = true, invite = invite, lockDue = false),
            Page.of(looking = false, online = true, invite = invite, lockDue = true),
            Page.of(looking = false, online = true, invite = invite, lockDue = false),
        )
        // assert
        assertThat(pages).containsExactly(Page.LANGUAGE, Page.WIFI, Page.LOOKING, Page.YOUR_HOME, Page.LOCK, Page.STATUS)
    }

    @Test
    fun aWifiThatDropsOutLaterDoesNotHideTheStatus() {
        // act
        val page = Page.of(looking = false, online = false, invite = null, lockDue = false)
        // assert
        assertThat(page).isEqualTo(Page.STATUS)
    }

    @Test
    fun aCodeTheHomeRefusedWaitsForANewPress() {
        // act
        val same = Page.of(looking = true, online = true, invite = invite, lockDue = false, refused = "c0de")
        val fresh = Page.of(looking = true, online = true, invite = invite.copy(code = "new"), lockDue = false, refused = "c0de")
        // assert
        assertThat(listOf(same, fresh)).containsExactly(Page.LOOKING, Page.YOUR_HOME)
    }
}
