package run.otium.setup

import android.os.ParcelFileDescriptor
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

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }

    @Test
    fun launchShowsTheOwnersServer() {
        // arrange
        shell(
            "content call --uri content://run.otium.setup.owner --method configure " +
                "--extra domain:s:example.org --extra gatewayUrl:s:wss\\://claw.example.org --extra pairingToken:s:t",
        )
        // act
        ActivityScenario.launch(MainActivity::class.java).use {
            // assert
            compose.onNodeWithText("Server: example.org").assertIsDisplayed()
        }
    }
}
