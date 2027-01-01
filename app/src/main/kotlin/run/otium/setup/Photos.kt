package run.otium.setup

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore

private const val PICTURE = "otium-setup"
private const val PICTURE_SIZE = 64
private const val QUALITY = 90

/** Immich, the app for the photos in the home, and what it sends there by itself: pictures and videos from the folders everybody's are in. */
object Photos {
    // Reason: Android lets an app save a picture to Download only as a download
    private val FOLDERS = mapOf(
        "DCIM/Camera" to MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        "Pictures/Screenshots" to MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        "Download" to MediaStore.Downloads.EXTERNAL_CONTENT_URI,
    )

    /** What Immich calls them. */
    private val NAMES = FOLDERS.keys.map { it.substringAfterLast('/') }

    /** From Immich's first page after the sign-in: picks the folders. */
    val PICK = listOf(Step.Tap("Backup"), Step.Tap("Select")) + NAMES.map { Step.Tap(it) }

    /**
     * Runs `signIn`, which has to end with [PICK], and then turns on that Immich sends the folders home. `run` runs a script. Blocking.
     * True only once Immich itself says it's on, and for each of the folders.
     */
    fun sendHome(context: Context, signIn: () -> Boolean, run: (SignInScript) -> Boolean): Boolean {
        val open = context.packageManager.getLaunchIntentForPackage(LoginApp.IMMICH.packageName) ?: return false
        val picked = try {
            // Reason: Immich offers only folders with a picture in them, and a new phone has none
            FOLDERS.forEach { (folder, collection) -> savePicture(context, folder, collection) }
            signIn()
        } finally {
            tidyUp(context)
        }
        // Reason: turned on only now that the pictures are gone, and with CLEAR_TASK, which has Immich look at the folders again: else it would send them home
        val turnOn = SignInScript(
            LoginApp.IMMICH.packageName,
            open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK),
            listOf(Step.Tap("Backup"), Step.TurnOn("Enable Backup")) + NAMES.map { Step.See("Backup Albums", with = it) },
        )
        return picked && run(turnOn)
    }

    /** Deletes setup's pictures, also those of a setup that died before it got to it. Android shows it only its own. */
    fun tidyUp(context: Context) {
        val pictures = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        context.contentResolver.query(pictures, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?", arrayOf("$PICTURE%"), null)?.use {
            while (it.moveToNext()) context.contentResolver.delete(ContentUris.withAppendedId(pictures, it.getLong(0)), null, null)
        }
    }

    private fun savePicture(context: Context, folder: String, collection: Uri) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$PICTURE.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
        }
        val picture = checkNotNull(context.contentResolver.insert(collection, values)) { "no picture in $folder" }
        checkNotNull(context.contentResolver.openOutputStream(picture)).use {
            Bitmap.createBitmap(PICTURE_SIZE, PICTURE_SIZE, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, QUALITY, it)
        }
    }
}
