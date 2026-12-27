package run.otium.setup

import android.app.LocaleManager
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.LocaleList
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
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

    @Test
    fun setupSpeaksThePhonesLanguage() {
        // arrange
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
        val language = context.getSystemService(LocaleManager::class.java)
        language.applicationLocales = LocaleList.forLanguageTags("es")
        try {
            // act
            ActivityScenario.launch(MainActivity::class.java).use {
                // assert
                compose.onNodeWithText("Servidor: example.org").assertIsDisplayed()
            }
        } finally {
            language.applicationLocales = LocaleList.getEmptyLocaleList()
        }
    }

    @Test
    fun aSignUpCutShortGoesOnWhenAndroidRestoresTheScreen() {
        // arrange
        OwnerConfig.save(context, OwnerConfig("home.invalid", "t", pairingToken = null, signedUp = true))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            OwnerConfig.save(context, OwnerConfig("home.invalid", "t", pairingToken = null))
            // act: like reopening setup from recents after Android killed it
            scenario.recreate()
            // assert
            compose.onNodeWithText("Waiting for your home at home.invalid", substring = true).assertIsDisplayed()
        }
    }

    @Test
    fun aLoginCanBeCopiedAfterSignUpWithoutShowingIt() {
        // arrange
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
        Logins.save(context, "t", listOf(Login(LoginApp.PAPERLESS, "https://paperless.example.org", null, "t0k-123")))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            // act
            compose.onNodeWithContentDescription("Copy Paperless: Token").performScrollTo().performClick()
            // assert
            compose.onNodeWithText("t0k-123").assertDoesNotExist()
            scenario.onActivity { activity ->
                // Reason: Android 10+ lets only the focused app read the clipboard, so read it from the activity
                val clip = checkNotNull(activity.getSystemService(ClipboardManager::class.java).primaryClip)
                assertThat(clip.getItemAt(0).text.toString()).isEqualTo("t0k-123")
                assertThat(clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE)).isTrue()
            }
        }
    }
}
