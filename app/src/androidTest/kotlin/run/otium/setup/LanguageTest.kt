package run.otium.setup

import android.content.res.Resources
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val APP = "org.fdroid.fdroid"

/** Only on OTIUM's ROM, where setup may change the phone's language. */
@RunWith(AndroidJUnit4::class)
class LanguageTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun onOurRom() = assumeTrue(Language.allowed(context))

    // Reason: JUnit cleans up after a skipped test too
    @After
    fun backToEnglish() {
        if (Language.allowed(context)) Language.setPhone(context, "en-US")
    }

    @Test
    fun theWholePhoneSpeaksTheChosenLanguage() {
        // act + assert
        toSpanish()
    }

    @Test
    fun anAppIsInEnglishOnlyWhileItSignsIn() {
        // arrange
        toSpanish()
        // act
        val during = Language.inEnglish(context, APP) { languageOfApp() }
        // assert
        assertThat(during).contains("[en-US]")
        assertThat(languageOfApp()).contains("[]")
    }

    /** Android forgets an emptied app's language, and the sign-in goes on looking for English labels. */
    @Test
    fun anAppThatGetsEmptiedStaysInEnglishUntilItIsSignedIn() {
        // arrange
        toSpanish()
        // act
        val during = Language.inEnglish(context, APP) {
            Grants.startOver(context, APP)
            languageOfApp()
        }
        // assert
        assertThat(during).contains("[en-US]")
        assertThat(languageOfApp()).contains("[]")
    }

    /** It keeps the language it's first opened in, so a Spanish owner would have it in English for good. */
    @Test
    fun paperlessIsNeverInEnglish() {
        // arrange
        toSpanish()
        // act
        val during = Language.inEnglish(context, LoginApp.PAPERLESS.packageName) { languageOfApp(LoginApp.PAPERLESS.packageName) }
        // assert
        assertThat(during).contains("[]")
    }

    private fun languageOfApp(app: String = APP): String = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("cmd locale get-app-locales $app"),
    ).use { it.readBytes().decodeToString() }

    /** Setup itself has to know, or it sees no need to change an app. */
    private fun toSpanish() {
        Language.setPhone(context, "es-US")
        assertThat(language()).isEqualTo("es")
    }

    /** Android tells running apps a moment later. */
    private fun language(): String {
        repeat(50) { if (Resources.getSystem().configuration.locales[0].language != "en") return@repeat else Thread.sleep(100) }
        return Resources.getSystem().configuration.locales[0].language
    }
}
