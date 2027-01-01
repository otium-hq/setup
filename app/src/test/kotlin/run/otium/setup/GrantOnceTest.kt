package run.otium.setup

import android.Manifest
import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.pm.PackageInfo
import org.assertj.core.api.Assertions.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

private const val MAIL = "com.fsck.k9"
private const val OFF = DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED

@RunWith(RobolectricTestRunner::class)
class GrantOnceTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val dpm = context.getSystemService(DevicePolicyManager::class.java)
    private val admin = ComponentName(context, AdminReceiver::class.java)

    @Before
    fun aPhoneWithMail() {
        shadowOf(dpm).setDeviceOwner(admin)
        shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = MAIL })
        dpm.setPermissionGrantState(admin, MAIL, Manifest.permission.POST_NOTIFICATIONS, OFF)
    }

    private fun off() = dpm.getPermissionGrantState(admin, MAIL, Manifest.permission.POST_NOTIFICATIONS) == OFF

    /** Joining the home again goes over every app, and would bring back notifications the owner has had enough of. */
    @Test
    fun `what the owner turned off stays off`() {
        // arrange
        Grants.grantOnce(context, listOf(MAIL))
        assertThat(off()).isFalse()
        dpm.setPermissionGrantState(admin, MAIL, Manifest.permission.POST_NOTIFICATIONS, OFF)
        // act
        Grants.grantOnce(context, listOf(MAIL))
        // assert
        assertThat(off()).isTrue()
    }

    /** In Immich, Android would ask in the middle of the sign-in, and setup's taps would go nowhere. The gallery opens the pictures in messages and files. */
    @Test
    fun `Immich and the gallery get to the photos without a question`() {
        // arrange
        val apps = listOf(LoginApp.IMMICH.packageName, Grants.GALLERY)
        val needed = listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        apps.forEach { app ->
            shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = app })
            needed.forEach { dpm.setPermissionGrantState(admin, app, it, OFF) }
        }
        // act
        Grants.grantOnce(context, apps)
        // assert
        apps.forEach { app -> assertThat(needed.map { dpm.getPermissionGrantState(admin, app, it) }).describedAs(app).doesNotContain(OFF) }
    }

    @Test
    fun `an app that's installed anew gets its permissions again`() {
        // arrange
        Grants.grantOnce(context, listOf(MAIL))
        dpm.setPermissionGrantState(admin, MAIL, Manifest.permission.POST_NOTIFICATIONS, OFF)
        // act
        Grants.forget(context, MAIL)
        Grants.grantOnce(context, listOf(MAIL))
        // assert
        assertThat(off()).isFalse()
    }
}
