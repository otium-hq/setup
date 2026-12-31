package run.otium.setup

import android.view.accessibility.AccessibilityNodeInfo
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val APP = "org.example.vault"
private const val SWITCH = "Unlock with Biometrics"

@RunWith(RobolectricTestRunner::class)
class QuestionTest {
    private var closed = 0

    @Test
    fun `the owner's touch turns the switch on`() {
        // act
        val on = answered(page(APP), page(SYSTEM_UI), page(APP, on = true))
        // assert
        assertThat(on).isTrue()
        assertThat(closed).isZero()
    }

    /** Else it would lie over setup's last page. */
    @Test
    fun `a question nobody answers is closed`() {
        // act
        val on = answered(page(SYSTEM_UI), wait = 500.milliseconds)
        // assert
        assertThat(on).isFalse()
        assertThat(closed).isEqualTo(1)
    }

    /** Back would close the call's page. */
    @Test
    fun `a call that comes instead of an answer is left alone`() {
        // act
        val on = answered(page(SYSTEM_UI), page("org.fossify.phone"), wait = 500.milliseconds)
        // assert
        assertThat(on).isFalse()
        assertThat(closed).isZero()
    }

    /** What setup makes of `pages`, one after the other in front; the last one stays. */
    private fun answered(vararg pages: AccessibilityNodeInfo, wait: Duration = 10.seconds): Boolean {
        val coming = pages.toMutableList()
        return answered(APP, SWITCH, front = { if (coming.size > 1) coming.removeAt(0) else coming.single() }, close = { closed++ }, wait = wait)
    }

    private fun page(app: String, on: Boolean = false) = AccessibilityNodeInfo().apply {
        packageName = app
        text = SWITCH
        isCheckable = true
        isChecked = on
    }
}
