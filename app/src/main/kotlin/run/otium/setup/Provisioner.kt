package run.otium.setup

import android.util.Log
import java.io.File
import java.io.IOException
import java.security.MessageDigest

private const val TAG = "Provisioner"
private const val RETRY_MS = 10_000L

/** How many passes in a row may bring nothing before setup considers going on without the rest. */
private const val STALLED_PASSES = 2

/** A repo (its latest-release lookup) and the apps setup takes from it. `forget` has the next lookup read the repo's list anew. */
class Source(val latest: (String) -> Release?, val apps: List<String>, val forget: () -> Unit = {})

/** What happened to an app. `name` is its package name while its repo can't be reached; `progress` is how far its download is, 1 once it's being installed. */
data class Outcome(val packageName: String, val state: State, val name: String = packageName, val progress: Float? = null) {
    enum class State { INSTALLED, CURRENT, NOT_IN_REPO, BAD_HASH, FAILED, NEEDS_NEWER_ANDROID, WAITING }

    /** Whether another try may still bring it. */
    val missing get() = state == State.WAITING || state == State.BAD_HASH || state == State.FAILED
}

/** Brings every listed app to its repo's latest version. Blocking, and waits as long as the downloads need. */
class Provisioner(
    private val sources: List<Source>,
    private val sdk: Int,
    private val installedVersion: (String) -> Long?,
    private val fetch: (Release, (Float) -> Unit) -> File,
    private val install: (String, File) -> Int,
    private val wait: (Long) -> Unit,
    private val awake: (() -> Unit) -> Unit,
) {
    /** The hash each app's download didn't match, last time. */
    private val wrong = mutableMapOf<String, String>()

    /**
     * Goes over the apps until each is settled. `afterPass` gets every outcome so far; WAITING ones are tried again.
     * `show` gets them after each app, for the screen. Once the passes bring nothing more, `enough` can end the run with some still WAITING.
     */
    fun run(show: (List<Outcome>) -> Unit = {}, enough: (List<Outcome>) -> Boolean = { false }, afterPass: (List<Outcome>) -> Unit = {}): List<Outcome> {
        val outcomes = sources.flatMap { it.apps }.associateWithTo(linkedMapOf()) { Outcome(it, Outcome.State.WAITING) }
        var stalled = 0
        while (true) {
            val waiting = outcomes.values.count { it.state == Outcome.State.WAITING }
            // Reason: looked up before any download, so the screen can list every app, and a dead repo costs one timeout a pass, not one per app
            val found = sources.map { source ->
                val apps = source.apps.filter { outcomes[it]?.state == Outcome.State.WAITING }
                online { apps.associateWith { source.latest(it) } }.orEmpty()
            }.fold(emptyMap<String, Release?>()) { all, some -> all + some }
            found.forEach { (app, release) -> outcomes[app] = Outcome(app, Outcome.State.WAITING, release?.name ?: app) }
            show(outcomes.values.toList())
            found.forEach { (app, release) ->
                val name = release?.name ?: app
                fun settle(state: Outcome.State, progress: Float? = null) {
                    outcomes[app] = Outcome(app, state, name, progress)
                    show(outcomes.values.toList())
                }
                awake { settle(provision(app, release) { settle(Outcome.State.WAITING, it) }) }
            }
            val soFar = outcomes.values.toList()
            afterPass(soFar)
            if (soFar.none { it.state == Outcome.State.WAITING }) return soFar
            stalled = if (soFar.count { it.state == Outcome.State.WAITING } < waiting) 0 else stalled + 1
            if (stalled >= STALLED_PASSES && enough(soFar)) return soFar
            wait(RETRY_MS)
        }
    }

    private fun provision(packageName: String, release: Release?, progress: (Float) -> Unit): Outcome.State {
        if (release == null) return Outcome.State.NOT_IN_REPO
        if ((installedVersion(packageName) ?: -1) >= release.versionCode) return Outcome.State.CURRENT
        if (release.minSdk > sdk) return Outcome.State.NEEDS_NEWER_ANDROID
        progress(0f)
        val apk = online { fetch(release, progress) } ?: return Outcome.State.WAITING
        progress(1f)
        // Reason: the signed index vouches for this hash; installing anything else would trust the network
        if (sha256(apk) != release.sha256.lowercase()) {
            // Reason: a store being published has its new apps up before its new list. Wrong by the same hash again means the file itself is bad
            if (wrong.put(packageName, release.sha256) == release.sha256) return Outcome.State.BAD_HASH
            sources.first { packageName in it.apps }.forget()
            return Outcome.State.WAITING
        }
        return if (install(packageName, apk) == 0) Outcome.State.INSTALLED else Outcome.State.FAILED
    }

    /** Null if the connection failed. */
    private fun <T> online(download: () -> T): T? = try {
        download()
    } catch (dropped: IOException) {
        Log.i(TAG, "download failed, trying again later: ${dropped.message}")
        null
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
