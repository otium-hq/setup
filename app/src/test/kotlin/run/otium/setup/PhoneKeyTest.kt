package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PhoneKeyTest {
    @Test
    fun `a retry keeps the key and a new code makes a new one`() {
        // arrange
        val context = RuntimeEnvironment.getApplication()
        // act
        val first = PhoneKey.get(context, "code-1")
        val retry = PhoneKey.get(context, "code-1")
        val signedOutThenBack = PhoneKey.get(context, "code-2")
        // assert
        assertThat(retry).isEqualTo(first)
        assertThat(signedOutThenBack).isNotEqualTo(first)
    }
}
