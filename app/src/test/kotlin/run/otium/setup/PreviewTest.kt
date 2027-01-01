package run.otium.setup

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.provider.MediaStore
import org.assertj.core.api.Assertions.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Which app shows a picture, now that there are two for it. */
@RunWith(RobolectricTestRunner::class)
class PreviewTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val photo = Uri.parse("content://media/external/images/media/25")
    private val immich = ComponentName(LoginApp.IMMICH.packageName, "Main")

    @Before
    fun aPhoneWithAGallery() {
        shadowOf(context.getSystemService(DevicePolicyManager::class.java)).setDeviceOwner(ComponentName(context, AdminReceiver::class.java))
        app(ComponentName(Grants.GALLERY, "${Grants.GALLERY}.activities.PhotoActivity"), pictures(Intent.ACTION_VIEW))
        app(ComponentName(Grants.GALLERY, "Viewer"), pictures(MediaStore.ACTION_REVIEW))
        Logins.save(context, "code", listOf(Login(LoginApp.IMMICH, "https://immich.example.org", "ada@example.org", "p")))
    }

    private fun app(page: ComponentName, filter: IntentFilter) = shadowOf(context.packageManager).run {
        addActivityIfNotPresent(page)
        addIntentFilterForActivity(page, filter)
    }

    private fun pictures(action: String) = IntentFilter(action).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        addDataType("image/*")
    }

    private fun immichComes() {
        app(immich, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        app(immich, pictures(Intent.ACTION_VIEW))
        Grants.makeDefault(context, LoginApp.IMMICH.packageName)
    }

    private fun opens(action: String) = context.packageManager.resolveActivity(Intent(action).setDataAndType(photo, "image/jpeg"), 0)?.activityInfo?.let { it.packageName to it.name.substringAfterLast('.') }

    /** Immich stays blank for a picture in a message, and Android would ask each time. */
    @Test
    fun `messages open the gallery and the camera opens setup's preview, without a question`() {
        // arrange
        assertThat(opens(MediaStore.ACTION_REVIEW)).isEqualTo(Grants.GALLERY to "Viewer")
        // act
        immichComes()
        // assert
        assertThat(opens(Intent.ACTION_VIEW)).isEqualTo(Grants.GALLERY to "PhotoActivity")
        assertThat(opens(MediaStore.ACTION_REVIEW)).isEqualTo(context.packageName to "Preview")
    }

    /** What the owner deletes in the gallery stays in their home. */
    @Test
    fun `the camera's preview is Immich, at its newest photo`() {
        // arrange
        immichComes()
        Logins.addSignedIn(context, setOf(LoginApp.IMMICH))
        // act
        val opened = preview()
        // assert
        assertThat(opened.component).isEqualTo(immich)
        assertThat(opened.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK).isNotZero()
    }

    /** They'd look for their photo and get a login page. */
    @Test
    fun `until the owner is signed in, the preview is the gallery with their photo`() {
        // arrange
        immichComes()
        // act
        val opened = preview()
        // assert
        assertThat(opened.`package`).isEqualTo(Grants.GALLERY)
        assertThat(opened.data).isEqualTo(photo)
        assertThat(opened.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION).isNotZero()
    }

    private fun preview(): Intent {
        val page = Robolectric.buildActivity(Preview::class.java, Intent(MediaStore.ACTION_REVIEW).setDataAndType(photo, "image/jpeg")).create().get()
        assertThat(page.isFinishing).isTrue()
        return shadowOf(page).nextStartedActivity
    }
}
