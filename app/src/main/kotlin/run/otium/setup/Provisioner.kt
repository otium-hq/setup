package run.otium.setup

import java.io.File
import java.security.MessageDigest

/** A repo (its latest-release lookup) and the apps setup takes from it. */
class Source(val latest: (String) -> Release?, val apps: List<String>)

data class Outcome(val packageName: String, val state: State) {
    enum class State { INSTALLED, CURRENT, NOT_IN_REPO, BAD_HASH, FAILED }
}

/** Brings every listed app to its repo's latest version. Blocking. */
class Provisioner(
    private val sources: List<Source>,
    private val installedVersion: (String) -> Long?,
    private val fetch: (String) -> File,
    private val install: (String, File) -> Int,
) {
    fun run(): List<Outcome> = sources.flatMap { source -> source.apps.map { provision(source, it) } }

    private fun provision(source: Source, packageName: String): Outcome {
        val release = source.latest(packageName) ?: return Outcome(packageName, Outcome.State.NOT_IN_REPO)
        if ((installedVersion(packageName) ?: -1) >= release.versionCode) return Outcome(packageName, Outcome.State.CURRENT)
        val apk = fetch(release.apkUrl)
        // Reason: the signed index vouches for this hash; installing anything else would trust the network
        if (sha256(apk) != release.sha256.lowercase()) return Outcome(packageName, Outcome.State.BAD_HASH)
        val status = install(packageName, apk)
        return Outcome(packageName, if (status == 0) Outcome.State.INSTALLED else Outcome.State.FAILED)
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
