package run.otium.setup

import android.app.LocaleManager
import android.app.admin.DevicePolicyManager
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ComponentName
import android.os.LocaleList
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val PIN = "1234"

@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation

    /** Ends a sign-up still waiting for a home that doesn't exist, or setup stays on its progress page for every later test. */
    @After
    fun endTheRun() {
        val run = Thread.getAllStackTraces().keys.firstOrNull { it.name == "provision" } ?: return
        run.setUncaughtExceptionHandler { _, _ -> }
        run.interrupt()
        run.join()
    }

    @After
    fun noPin() {
        shell("locksettings clear --old $PIN")
    }

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(uiAutomation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    @Test
    fun launchShowsTheOwnersServer() {
        // arrange
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
        // act
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Details").performClick()
            // assert
            compose.onNodeWithText("Server: example.org").assertIsDisplayed()
        }
    }

    /** "Ready" over a phone that's signed in to nothing would send the owner off without their apps. */
    @Test
    fun notReadyWhileASignInIsMissing() {
        // arrange
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
        Logins.save(context, "t", listOf(Login(LoginApp.PAPERLESS, "https://paperless.example.org", null, "t0k-123")))
        // act
        ActivityScenario.launch(MainActivity::class.java).use {
            // assert
            compose.onNodeWithText("Almost ready").assertIsDisplayed()
        }
    }

    @Test
    fun aHomeThatGaveNoNotificationLoginIsSaid() {
        // arrange
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        dpm.setApplicationRestrictions(ComponentName(context, AdminReceiver::class.java), Push.NTFY, null)
        // act
        ActivityScenario.launch(MainActivity::class.java).use {
            // assert
            compose.onNodeWithText("Your home didn't set up notifications", substring = true).assertIsDisplayed()
        }
    }

    /** A phone its home signed out has no other way back in without a laptop. */
    @Test
    fun aPhoneThatIsSetUpCanLookForItsHomeAgain() {
        // arrange
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            // act
            compose.onNodeWithText("Details").performScrollTo().performClick()
            compose.onNodeWithText("Connect to my home again").performScrollTo().performClick()
            // assert
            compose.onNodeWithText("Looking for your home", substring = true).assertIsDisplayed()
            // act
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            // assert
            compose.onNodeWithText("Ready").assertIsDisplayed()
        }
    }

    /** Its home may be gone for good. Without a way out only a laptop or a factory reset would help. */
    @Test
    fun aPhoneWhoseHomeNeverAnswersCanLookForAnother() {
        // arrange
        OwnerConfig.save(context, OwnerConfig("home.invalid", "t", pairingToken = null))
        ActivityScenario.launch(MainActivity::class.java).use {
            // act
            compose.onNodeWithText("Connect to my home again").performClick()
            // assert
            compose.onNodeWithText("Looking for your home", substring = true).assertIsDisplayed()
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
                compose.onNodeWithText("Detalles").performClick()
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

    /** Restarted or killed after the sign-up, the owner would otherwise never get to Mercury. */
    @Test
    fun aFirstBootCutShortAfterTheSignUpGoesOn() {
        // arrange
        OwnerConfig.save(context, OwnerConfig("home.invalid", "t", pairingToken = null, signedUp = true, guided = true, greeted = true))
        // act
        ActivityScenario.launch(MainActivity::class.java).use {
            // assert
            compose.onNodeWithText("Waiting for your home at home.invalid", substring = true).assertIsDisplayed()
        }
    }

    /** Killed on the PIN page, a phone must not end up signed in and unlocked. */
    @Test
    fun aSignUpCutShortAsksForThePinAgain() {
        // arrange
        OwnerConfig.save(context, OwnerConfig("home.invalid", "t", pairingToken = null, guided = true))
        // act
        ActivityScenario.launch(MainActivity::class.java).use {
            // assert
            compose.onNodeWithText("Lock your phone").assertIsDisplayed()
        }
    }

    @Test
    fun aLoginCanBeCopiedOnlyAfterThePin() {
        // arrange
        shell("locksettings set-pin $PIN")
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
        Logins.save(context, "t", listOf(Login(LoginApp.PAPERLESS, "https://paperless.example.org", null, "t0k-123")))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            // act
            compose.onNodeWithText("Show my login").performScrollTo().performClick()
            // Reason: Android's own prompt, so real keys. Its window is up a while before its PIN pad takes them, and what's typed earlier gets lost
            compose.waitUntil(20_000) { uiAutomation.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.packageName == "com.android.systemui" }
            compose.onNodeWithContentDescription("Copy Documents: Token").assertDoesNotExist()
            shell("input text $PIN")
            shell("input keyevent KEYCODE_ENTER")
            compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Copy Documents: Token").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Copy Documents: Token").performScrollTo().performClick()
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
