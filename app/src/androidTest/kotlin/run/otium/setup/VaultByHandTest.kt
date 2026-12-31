package run.otium.setup

import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val AUTOFILL = "autofill_service"
private val STAND_IN = LoginApp.PAPERLESS.packageName

/** An update gave Bitwarden pages setup doesn't know, so the owner signs in there themself. */
@RunWith(AndroidJUnit4::class)
class VaultByHandTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private val login = Login(LoginApp.BITWARDEN, "https://vault.example.org", "ada@example.org", "p")

    @Before
    fun aHomeWithAVault() {
        shell("pm grant run.otium.setup android.permission.WRITE_SECURE_SETTINGS")
        noPasswordApp()
        Logins.save(context, "vault-by-hand", listOf(login))
        openSetup(::shell)
    }

    @After
    fun noPasswordApp() {
        listOf(AUTOFILL, "credential_service", "credential_service_primary").forEach { shell("settings delete secure $it") }
    }

    @Test
    fun setupGoesOnAndSaysWhatToDo() {
        // arrange
        // Reason: Paperless stands in for the changed Bitwarden: it has none of the labels setup looks for
        val open = checkNotNull(context.packageManager.getLaunchIntentForPackage(STAND_IN))
        val script = SignInScript(STAND_IN, open, listOf(Step.Tap("Log in to Bitwarden"), Step.See("My vault")))
        // act
        SignIn.run(context, mapOf(LoginApp.BITWARDEN to script))
        // assert
        assertThat(SignIn.running).isFalse()
        compose.onNodeWithText(context.getString(R.string.vault_by_hand, "Passwords")).performScrollTo().assertExists()
        // Reason: else the passwords fill in nowhere until the owner finds Android's own page for that
        assertThat(shell("settings get secure $AUTOFILL")).startsWith(LoginApp.BITWARDEN.packageName)
    }

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes().decodeToString() }
}
