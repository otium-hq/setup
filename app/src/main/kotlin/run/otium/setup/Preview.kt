package run.otium.setup

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore

/**
 * What the camera opens for the photo it just took: Immich, as from the home screen, because a photo deleted there is gone from the home too. Shows nothing itself.
 * Off until Immich is on the phone; until then the camera opens the gallery by itself.
 */
class Preview : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val gallery = Intent(MediaStore.ACTION_REVIEW).setDataAndType(intent.data, intent.type).setPackage(Grants.GALLERY).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        listOfNotNull(photos(), gallery).firstOrNull { it.resolveActivity(packageManager) != null }?.let(::startActivity)
        finish()
    }

    /** Null before the owner is signed in: they'd get a login page instead of their photo. */
    private fun photos(): Intent? = if (LoginApp.IMMICH in Logins.signedIn(this)) {
        // Reason: CLEAR_TASK, or it shows what the owner last looked at there, not the newest photo
        packageManager.getLaunchIntentForPackage(LoginApp.IMMICH.packageName)?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
    } else {
        null
    }
}
