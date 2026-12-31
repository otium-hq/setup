package run.otium.setup

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val INSTALL_MS = 120_000L

/** A phone that lacks an app after its first boot. Integration (network): OTIUM's own store. Needs setup as device owner. */
@RunWith(AndroidJUnit4::class)
class MissingAppTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun oneTapBringsTheMissingApp() {
        // arrange
        Installer(context).uninstall(Accessibility.OPENCLAW_PACKAGE)
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
        Logins.save(context, "missing-${System.nanoTime()}", emptyList())
        Missing.update(context, listOf(Outcome(Accessibility.OPENCLAW_PACKAGE, Outcome.State.FAILED, "OpenClaw")))
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Almost ready").assertIsDisplayed()
            compose.onNodeWithText("Not installed: OpenClaw").assertIsDisplayed()
            // act
            compose.onNodeWithText("Try again").performClick()
            // assert
            compose.waitUntil(INSTALL_MS) { compose.onAllNodesWithText("Ready").fetchSemanticsNodes().isNotEmpty() }
            assertThat(Phone.installed(context, Accessibility.OPENCLAW_PACKAGE)).isTrue()
        }
    }
}
