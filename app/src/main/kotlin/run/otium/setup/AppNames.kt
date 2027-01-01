package run.otium.setup

/** What people know the apps on setup's lists by. The home screen has the same words under the icons. */
private val NAMES = mapOf(
    "org.askanen.kromite" to R.string.name_browser,
    "com.x8bit.bitwarden" to R.string.name_passwords,
    "com.fsck.k9" to R.string.name_mail,
    "org.fossify.phone" to R.string.name_phone,
    "org.fossify.messages" to R.string.name_messages,
    "org.fossify.contacts" to R.string.name_contacts,
    "org.fossify.calendar" to R.string.name_calendar,
    "app.alextran.immich" to R.string.name_photos,
    "org.fossify.gallery" to R.string.name_gallery,
    "io.element.android.x" to R.string.name_chat,
    "app.comaps.fdroid" to R.string.name_maps,
    "de.astubenbord.paperless_mobile" to R.string.name_documents,
    "de.wger.flutter" to R.string.name_workouts,
    "org.schabi.newpipe" to R.string.name_videos,
    "me.hackerchick.catima" to R.string.name_cards,
    "run.otium.ntfy" to R.string.name_ntfy,
    "ai.openclaw.app" to R.string.name_openclaw,
    "at.bitfire.davdroid" to R.string.name_davx5,
)

/** The name of an app on setup's lists, as a string resource. */
fun appName(packageName: String): Int = NAMES.getValue(packageName)
