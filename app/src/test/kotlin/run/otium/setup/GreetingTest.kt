package run.otium.setup

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.pm.PackageInfo
import org.assertj.core.api.Assertions.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Only a greeted phone is ever finished, and setup stops coming back for it. */
@RunWith(RobolectricTestRunner::class)
class GreetingTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val paperless = Login(LoginApp.PAPERLESS, "https://paperless.example.org", null, "token")

    @Before
    fun aPhoneWithPaperless() {
        SignIn.back()
        OwnerConfig.save(context, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true, guided = true))
        Logins.save(context, "t", listOf(paperless))
        shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = LoginApp.PAPERLESS.packageName })
    }

    @Test
    fun `a phone with an app nobody signed in isn't done`() {
        // act: setup can't sign in here, as nobody gave it the permission
        signInAndGreet(context)
        // assert
        assertThat(OwnerConfig.load(context)?.greeted).isFalse()
    }

    @Test
    fun `a phone where everything is signed in is done, even without the Mercury app`() {
        // arrange: the owner is elsewhere, so the notice is up
        Robolectric.buildService(Unfinished::class.java).create().startCommand(0, 1)
        Logins.addSignedIn(context, setOf(LoginApp.PAPERLESS))
        // act
        signInAndGreet(context)
        // assert
        assertThat(OwnerConfig.load(context)?.greeted).isTrue()
        val notice = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertThat(notice.extras.getCharSequence(Notification.EXTRA_TITLE)).hasToString(context.getString(R.string.unfinished_browser))
    }
}
