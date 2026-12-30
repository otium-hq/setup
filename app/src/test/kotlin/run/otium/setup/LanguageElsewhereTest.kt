package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LanguageElsewhereTest {
    /** Without the permissions only our ROM gives, asking would crash setup on the owner's first tap. */
    @Test
    fun aPhoneWithoutOurRomIsNotAskedAndStillSignsIn() {
        // arrange
        val context = RuntimeEnvironment.getApplication()
        // act
        val due = Language.due(context)
        val signedIn = Language.inEnglish(context, "io.element.android.x") { true }
        // assert
        assertThat(due).isFalse()
        assertThat(signedIn).isTrue()
    }
}
