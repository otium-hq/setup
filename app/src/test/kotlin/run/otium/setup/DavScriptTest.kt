package run.otium.setup

import android.accounts.Account
import android.content.Intent
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DavScriptTest {
    /** Making the account a second time can't work: DAVx5 has one by that name now. */
    @Test
    fun theSecondTryOpensTheNewAccountAndLooksAgainForWhatItTurnsOn() {
        // arrange
        val turnOn = listOf(Step.Tap("CardDAV"), Step.TurnOn("sync"), Step.Tap("CalDAV"), Step.TurnOn("sync"))
        val first = SignInScript("at.bitfire.davdroid", Intent().putExtra("username", "ada"), listOf(Step.Tap("Login"), Step.Tap("Finish")) + turnOn)
        // act
        val second = finishDav(first)
        // assert
        val look = Step.Tap("Refresh list", again = true)
        assertThat(second.steps).containsExactly(Step.Tap("CardDAV"), look, Step.TurnOn("sync"), Step.Tap("CalDAV"), look, Step.TurnOn("sync"))
        assertThat(second.open.component?.shortClassName).isEqualTo(".ui.account.AccountActivity")
        assertThat(second.open.getParcelableExtra("account", Account::class.java)?.name).isEqualTo("ada")
    }
}
