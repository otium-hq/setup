package run.otium.setup

import android.content.Context
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.PowerManager
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Real-world wiring for the provisioner: the HTTP, PackageManager and PackageInstaller behind its functions. */
object Phone {
    private const val DOWNLOAD = "download.apk"
    private const val TIMEOUT_MS = 15_000

    /** How long one app may keep the phone awake. A hung download mustn't empty the battery. */
    private const val AWAKE_MS = 30 * 60_000L
    private const val CODE_PAGE = "http://otium.local:8788/code"

    /** The OTIUM repo, then f-droid.org: what a phone needs before its owner is signed in. */
    fun firstSources(context: Context) = listOf(
        source(context, "otium", BuildConfig.OTIUM_REPO_URL, BuildConfig.OTIUM_REPO_FINGERPRINT, useful(context, BuildConfig.OTIUM_APPS)),
        source(context, "fdroid", BuildConfig.FDROID_ORG_URL, BuildConfig.FDROID_ORG_FINGERPRINT, BuildConfig.FDROID_ORG_APPS.toList()),
    )

    /** Without the apps nobody could sign in to: a home may have no vault, or no photos. */
    private fun useful(context: Context, apps: Array<String>): List<String> {
        val signIns = Logins.load(context).map { it.app }
        val useless = listOf(LoginApp.BITWARDEN, LoginApp.IMMICH).filter { it !in signIns }.map { it.packageName }
        return apps.filter { it !in useless }
    }

    /** Every app setup brings to this phone. */
    fun listed(context: Context): List<String> = sources(context).flatMap { it.apps }

    /** All of them, the big ones last. */
    fun sources(context: Context): List<Source> {
        val fdroid = source(context, "fdroid", BuildConfig.FDROID_ORG_URL, BuildConfig.FDROID_ORG_FINGERPRINT, useful(context, BuildConfig.FDROID_ORG_APPS_LAST))
        return firstSources(context) + listOf(
            source(context, "otium-last", BuildConfig.OTIUM_REPO_URL, BuildConfig.OTIUM_REPO_FINGERPRINT, BuildConfig.OTIUM_APPS_LAST.toList()),
            // Reason: F-Droid's list waits for Wi-Fi too, as it's 75 MB
            Source({ app -> checkWifi(context, app).let { fdroid.latest(app) } }, fdroid.apps, fdroid.forget),
        )
    }

    /** Only `apps`, and only the sources that have them. */
    // Reason: a source without apps would still download its index, and F-Droid's is 75 MB
    fun sourcesOf(context: Context, apps: Set<String>): List<Source> = sources(context)
        .map { Source(it.latest, it.apps.filter(apps::contains), it.forget) }
        .filter { it.apps.isNotEmpty() }

    private fun big(packageName: String) = packageName in BuildConfig.OTIUM_APPS_LAST + BuildConfig.FDROID_ORG_APPS_LAST

    /** The big apps that aren't on the phone yet. */
    fun bigToCome(context: Context): List<String> = listed(context).filter { big(it) && !installed(context, it) }

    /** Throws while the network costs something: the owner may have left the house with a phone that looks done. */
    private fun checkWifi(context: Context, packageName: String) {
        if (context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered) throw IOException("$packageName waits for Wi-Fi")
    }

    fun provisioner(context: Context, sources: List<Source>) = Provisioner(
        sources,
        Build.VERSION.SDK_INT,
        installedVersion = { installedVersion(context, it) },
        fetch = { release, progress -> fetch(context, release, progress) },
        install = { app, apk -> install(context, app, apk) },
        wait = Thread::sleep,
        awake = { awake(context, it) },
    )

    private fun install(context: Context, packageName: String, apk: File): Int {
        val new = !installed(context, packageName)
        if (new) Grants.forget(context, packageName)
        return Installer(context).install(packageName, apk).also { if (new && it == PackageInstaller.STATUS_SUCCESS) Grants.makeDefault(context, packageName) }
    }

    /** Downloads the app. A big one only on Wi-Fi. */
    fun fetch(context: Context, release: Release, progress: (Float) -> Unit): File {
        fun check() {
            if (big(release.packageName)) checkWifi(context, release.packageName)
        }
        check()
        return File(context.cacheDir, DOWNLOAD).also { file ->
            // Reason: one per app and version, as a round goes on with the other apps before it comes back to this one
            download(release.apkUrl, file, File(context.cacheDir, "${release.packageName}-${release.versionCode}.part")) {
                check()
                progress(it)
            }
        }
    }

    /** Whether the owner is in their chat, and in every app but the big ones. */
    fun signedIn(context: Context, owner: OwnerConfig) = owner.greeted && Logins.left(context).all { big(it.app.packageName) }

    /** Whether the owner has everything but the big apps. */
    fun settled(context: Context, owner: OwnerConfig) = signedIn(context, owner) && firstSources(context).flatMap { it.apps }.all { installed(context, it) }

    /** Deletes what downloads left behind, but for the halves of the apps in `wanted`. */
    fun tidyUp(context: Context, wanted: Set<String>) {
        val leftovers = context.cacheDir.listFiles { it.name == DOWNLOAD || (it.extension == "part" && it.name.substringBeforeLast("-") !in wanted) }
        leftovers?.forEach { it.delete() }
    }

    /** Runs `work` with the processor kept on: with the screen off it would sleep, and a download with it. */
    private fun awake(context: Context, work: () -> Unit) {
        val lock = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "otium-setup:app")
        // Reason: the limit may have let go already, and a counted lock throws at a second release
        lock.setReferenceCounted(false)
        lock.acquire(AWAKE_MS)
        try {
            work()
        } finally {
            lock.release()
        }
    }

    fun source(context: Context, name: String, url: String, fingerprint: String, apps: List<String>, abis: List<String> = Build.SUPPORTED_ABIS.toList()): Source {
        val dir = File(context.cacheDir, "repo-$name").apply { mkdirs() }
        val repo = FdroidRepo(url, fingerprint, dir, abis) { url, file -> download(url, file) }
        return Source(repo::latest, apps, repo::forget)
    }

    /** Looks for the home on the Wi-Fi, at `url`. */
    fun homeFinder(url: String = CODE_PAGE) = HomeFinder({ ask(url) }, Thread::sleep)

    /** Signs this phone up at `url`, the home's sign-up service. */
    fun signUp(context: Context, url: String, token: String, wait: (Long) -> Unit = Thread::sleep, busy: (String) -> Unit = {}) = SignUp(token, PhoneKey.get(context, token), { path, json -> ask("$url/$path", json) }, wait, busy)

    /** POSTs `json`, or GETs without it. `token` signs the request. */
    fun ask(url: String, json: String? = null, token: String? = null): HttpReply {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            // Reason: setup shows the home's own words to the owner
            connection.setRequestProperty("Accept-Language", Locale.getDefault().toLanguageTag())
            if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
            if (json != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(json.toByteArray()) }
            }
            val status = connection.responseCode
            // Reason: HttpURLConnection puts a refusal's body on errorStream, and has neither when the body is empty
            val body = if (status < HttpURLConnection.HTTP_BAD_REQUEST) connection.inputStream else connection.errorStream
            return HttpReply(status, body?.use { it.readBytes().decodeToString() }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }

    /** Whether anything answers at `url`, whatever it says. */
    fun answers(url: String): Boolean = try {
        ask(url)
        true
    } catch (_: IOException) {
        false
    }

    fun installed(context: Context, packageName: String): Boolean = installedVersion(context, packageName) != null

    fun installedVersion(context: Context, packageName: String): Long? = try {
        context.packageManager.getPackageInfo(packageName, 0).longVersionCode
    } catch (missing: PackageManager.NameNotFoundException) {
        null
    }
}
