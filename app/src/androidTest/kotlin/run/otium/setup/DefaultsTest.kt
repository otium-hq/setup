package run.otium.setup

import android.app.role.RoleManager
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val PHONE = "org.fossify.phone"
private const val MESSAGES = "org.fossify.messages"
private const val ANDROIDS_MESSAGES = "com.android.messaging"

/** Integration (network): who gets the owner's calls and texts once setup has installed our apps. */
@RunWith(AndroidJUnit4::class)
class DefaultsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    private fun holder(role: String) = shell("cmd role get-role-holders $role").trim()

    @Before
    fun aPhoneWithoutOurApps() {
        shell("dpm set-device-owner run.otium.setup/.AdminReceiver")
        noneOfOurs()
    }

    @After
    fun noneOfOurs() {
        shell("pm uninstall $PHONE")
        shell("pm uninstall $MESSAGES")
    }

    @Test
    fun ourAppsGetCallsAndTextsUntilTheOwnerPicksAnother() {
        // arrange
        val source = Phone.source(context, "fdroid", BuildConfig.FDROID_ORG_URL, BuildConfig.FDROID_ORG_FINGERPRINT, listOf(PHONE, MESSAGES))
        // act
        Phone.provisioner(context, listOf(source)).run()
        // assert
        assertThat(holder(RoleManager.ROLE_DIALER)).isEqualTo(PHONE)
        assertThat(holder(RoleManager.ROLE_SMS)).isEqualTo(MESSAGES)
        // act: the owner picks another, then setup runs again
        shell("cmd role add-role-holder ${RoleManager.ROLE_SMS} $ANDROIDS_MESSAGES")
        Phone.provisioner(context, listOf(source)).run()
        // assert
        assertThat(holder(RoleManager.ROLE_SMS)).isEqualTo(ANDROIDS_MESSAGES)
    }
}
