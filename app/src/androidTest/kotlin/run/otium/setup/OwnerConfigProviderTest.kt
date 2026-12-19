package run.otium.setup

import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OwnerConfigProviderTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    @Test
    fun adbShellConfiguresTheOwnersServer() {
        // act: `content` splits bindings on ':', so a colon inside a value is escaped as '\:'

        shell(
            "content call --uri content://run.otium.setup.owner --method configure " +
                "--extra domain:s:example.org --extra gatewayUrl:s:wss\\://claw.example.org --extra pairingToken:s:t0k3n",
        )
        // assert
        assertThat(OwnerConfig.load(context)).isEqualTo(OwnerConfig("example.org", "wss://claw.example.org", "t0k3n"))
    }

    @Test
    fun rootTakesTheNodePairCodeExactlyOnce() {
        // arrange
        shell(
            "content call --uri content://run.otium.setup.owner --method configure " +
                "--extra domain:s:example.org --extra gatewayUrl:s:wss\\://claw.example.org --extra pairingToken:s:t " +
                "--extra nodePairCode:s:oc-pair\\://abc123",
        )
        // act
        val first = shell("su 0 content call --uri content://run.otium.setup.owner --method takeNodePairCode")
        val second = shell("su 0 content call --uri content://run.otium.setup.owner --method takeNodePairCode")
        // assert
        assertThat(first).contains("code=oc-pair://abc123")
        assertThat(second).doesNotContain("code=")
    }

    @Test
    fun shellCannotTakeTheNodePairCode() {
        // act
        val stderr = instrumentation.uiAutomation
            .executeShellCommandRwe("content call --uri content://run.otium.setup.owner --method takeNodePairCode")
            .let { (out, input, err) ->
                out.close()
                input.close()
                ParcelFileDescriptor.AutoCloseInputStream(err).use { it.readBytes().decodeToString() }
            }
        // assert
        assertThat(stderr).contains("SecurityException")
    }

    @Test
    fun appsCannotConfigure() {
        // act + assert: the test runs in setup's own process, so it's an app uid, not shell
        assertThatThrownBy { context.contentResolver.call(Uri.parse("content://run.otium.setup.owner"), "configure", null, null) }
            .isInstanceOf(SecurityException::class.java)
    }
}
