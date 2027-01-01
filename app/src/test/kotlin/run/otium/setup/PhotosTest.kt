package run.otium.setup

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import org.assertj.core.api.Assertions.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PhotosTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    @Before
    fun aPhoneWithImmich() {
        val immich = ComponentName(LoginApp.IMMICH.packageName, "Main")
        shadowOf(context.packageManager).run {
            addActivityIfNotPresent(immich)
            addIntentFilterForActivity(immich, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
    }

    /** Immich shows only folders with a picture in them. Still there once it's on, setup's pictures would be the first thing in the owner's home. */
    @Test
    fun `setup's pictures are there for the sign-in and gone before Immich sends anything`() {
        // arrange
        savePhoto("DCIM/Camera", "2027-01-01.jpg")
        val seen = mutableListOf<List<String>>()
        fun look() = seen.add(folders())
        // act
        val on = Photos.sendHome(context, signIn = ::look) { look() }
        // assert
        assertThat(on).isTrue()
        assertThat(seen).containsExactly(listOf("DCIM/Camera", "DCIM/Camera", "Download", "Pictures/Screenshots"), listOf("DCIM/Camera"))
    }

    @Test
    fun `after a failed sign-in the pictures are gone too, and it counts as failed`() {
        // arrange
        var turnedOn = false
        // act
        val on = Photos.sendHome(context, signIn = { false }) { true.also { turnedOn = true } }
        // assert
        assertThat(on).isFalse()
        assertThat(turnedOn).isFalse()
        assertThat(folders()).isEmpty()
    }

    /** They'd be in the owner's camera folder for good, and in their home. */
    @Test
    fun `what a dying setup left in the folders goes at its next start`() {
        // arrange
        shadowOf(context.getSystemService(DevicePolicyManager::class.java)).setDeviceOwner(ComponentName(context, AdminReceiver::class.java))
        savePhoto("DCIM/Camera", "otium-setup.jpg")
        // act
        Grants.tidyUp(context)
        // assert
        assertThat(folders()).isEmpty()
    }

    private fun savePhoto(folder: String, name: String) {
        val photo = ContentValues().apply {
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
        }
        context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, photo)
    }

    /** The folder of each picture on the phone. */
    private fun folders(): List<String> = context.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH), null, null, null).use { pictures ->
        generateSequence { pictures?.takeIf { it.moveToNext() }?.getString(0)?.trimEnd('/') }.sorted().toList()
    }

    /** The owner would think their photos are safe. Immich lists the folders in any order. */
    @Test
    @Suppress("DEPRECATION")
    fun `a folder Immich doesn't name isn't sent home`() {
        // arrange
        val page = AccessibilityNodeInfo.obtain().apply { contentDescription = "Backup Albums\nAlbums to be backed up\nSelected: Download, Camera" }
        // act + assert
        assertThat(listOf(page).perform(Step.See("Backup Albums", with = "Camera"))).isTrue()
        assertThat(listOf(page).perform(Step.See("Backup Albums", with = "Screenshots"))).isFalse()
    }
}
