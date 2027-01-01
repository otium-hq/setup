package run.otium.setup

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SignInStepsTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    /** Element's pages after its login form. The recovery page takes the home password once: another try or "Can't confirm?" is only for the owner. */
    private val chats = listOf("Not now", "Chats")
    private val keys = listOf("Use recovery key", "the field", "Continue", "Device verified", "Done") + chats

    @Test
    fun `Element gets the home password again if it asks for the chat keys`() {
        assertThat(walk(keys)).isEqualTo(listOf("Sign in to", "user", "password", "Continue") + keys to null)
    }

    /** A home that has no keys yet, or a phone Element knows already. */
    @Test
    fun `Element goes on as before if it doesn't ask`() {
        assertThat(walk(chats)).isEqualTo(listOf("Sign in to", "user", "password", "Continue") + chats to null)
    }

    /** The owner made a key of their own. */
    @Test
    fun `a home password that doesn't open the keys is typed once and nothing else is pressed`() {
        // act
        val (done, stuck) = walk(listOf("Use recovery key", "the field", "Continue"))
        // assert
        assertThat(done).endsWith("Use recovery key", "the field", "Continue")
        assertThat(stuck).isEqualTo(7)
    }

    /** It locks up at any of these, and only a restart shows how far it got. */
    @Test
    fun `started anew, Element goes on from whichever page it shows`() {
        listOf(keys, chats, listOf("Chats"), listOf("Sign in manually")).forEach { pages ->
            assertThat(resumeElement(element(), Intent()).walk(pages)).isEqualTo(pages to null)
        }
    }

    /** Runs Element's script on an app that shows its login form and then `pages`. */
    private fun walk(pages: List<String>) = element().walk(listOf("Sign in to", "user", "password", "Continue") + pages)

    private fun element(): SignInScript {
        val screen = ComponentName(LoginApp.ELEMENT.packageName, "Main")
        shadowOf(context.packageManager).addActivityIfNotPresent(screen)
        shadowOf(context.packageManager).addIntentFilterForActivity(screen, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        return checkNotNull(signInScript(context, Login(LoginApp.ELEMENT, "https://matrix.example.org", "ada", "secret")))
    }

    /** What the script did on an app that shows `pages`, and the step it got stuck at. */
    private fun SignInScript.walk(pages: List<String>): Pair<List<String>, Int?> {
        val left = pages.toMutableList()
        val done = mutableListOf<String>()
        val stuck = steps.follow { options ->
            options.firstOrNull { it.fits(left.firstOrNull()) }?.also { done += left.removeAt(0) }
        }
        return done to stuck
    }

    private fun Step.fits(shown: String?): Boolean = when (this) {
        is Step.Type -> shown == mapOf("ada" to "user", "secret" to if (of == 1) "the field" else "password")[text]
        is Step.Tap -> shown == label
        is Step.See -> shown != null && shown in listOf(label, or)
        is Step.TurnOn, is Step.IfAsked -> false
    }
}
