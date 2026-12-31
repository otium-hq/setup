package run.otium.setup

import android.os.Looper
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import java.util.concurrent.CountDownLatch

@RunWith(RobolectricTestRunner::class)
class OneRunTest {
    /** Android swallows an interrupt that comes while setup reads another app's screen. */
    @Test
    fun `a new code ends the old run even if one interrupt gets lost`() {
        // arrange
        val lost = CountDownLatch(1)
        val oneRun = OneRun()
        var started = false
        oneRun.start("old") {
            try {
                Thread.sleep(Long.MAX_VALUE)
            } catch (_: InterruptedException) {
                lost.countDown()
            }
            Thread.sleep(Long.MAX_VALUE)
        }
        // act
        oneRun.free("new") { started = true }
        lost.await()
        // assert
        repeat(100) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            Thread.sleep(10)
        }
        assertThat(started).isTrue()
    }

    /** Else a job whose Wi-Fi is gone goes on over mobile data: Android's downloads swallow an interrupt too. */
    @Test
    fun `a run can be ended for good, even if one interrupt gets lost`() {
        // arrange
        val oneRun = OneRun()
        oneRun.start("code") {
            try {
                Thread.sleep(Long.MAX_VALUE)
            } catch (_: InterruptedException) {
                Thread.sleep(Long.MAX_VALUE)
            }
        }
        // act
        oneRun.stop()
        // assert
        repeat(100) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            Thread.sleep(10)
        }
        assertThat(oneRun.going).isFalse()
    }
}
