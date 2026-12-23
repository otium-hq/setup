package run.otium.setup

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun launchShowsTheOwnersServer() {
        // arrange
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
        // act
        ActivityScenario.launch(MainActivity::class.java).use {
            // assert
            compose.onNodeWithText("Server: example.org").assertIsDisplayed()
        }
    }
}
