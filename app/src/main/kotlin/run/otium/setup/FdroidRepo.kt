package run.otium.setup

import android.util.JsonReader
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.jar.JarFile

/** One installable APK from a repo index. `name` is what people call the app; the package name if the repo has none.
 * `minSdk` is the oldest Android it runs on. */
data class Release(val packageName: String, val versionCode: Long, val apkUrl: String, val sha256: String, val name: String = packageName, val minSdk: Int = 1)

/**
 * An F-Droid repo (index v2), trusted only through its signing key: entry.jar must be signed by `fingerprint`
 * (SHA-256 of the signer certificate) and index-v2.json must match the hash entry.json signs.
 * `download(url, file)` saves a URL to a file; the index goes through `dir` because f-droid.org's is ~75 MB.
 */
class FdroidRepo(
    private val url: String,
    private val fingerprint: String,
    private val dir: File,
    private val abis: List<String>,
    private val download: (String, File) -> Unit,
) {
    private var newest: Map<String, Release>? = null

    /** Highest versionCode of the package that runs on this phone's processor (`abis`), or null if the repo has none. */
    fun latest(packageName: String): Release? = (newest ?: verifiedIndex().also { newest = it })[packageName]

    /** Has the next [latest] read the index again. */
    fun forget() {
        newest = null
    }

    private fun verifiedIndex(): Map<String, Release> {
        val jar = File(dir, "entry.jar").also { download("$url/entry.jar", it) }
        val meta = signedEntry(jar).getJSONObject("index")
        val index = File(dir, "index-v2.json").also { download(url.trimEnd('/') + meta.getString("name"), it) }
        val digest = MessageDigest.getInstance("SHA-256")
        // Reason: one pass both hashes and parses; nothing parsed is used unless the hash then checks out
        val releases = JsonReader(DigestInputStream(index.inputStream(), digest).reader()).use(::releases)
        // Reason: not a SecurityException: a store being published has its new index up a moment before the entry that signs it
        if (digest.digest().hex() != meta.getString("sha256").lowercase()) throw IOException("index-v2.json doesn't match entry.json")
        return releases
    }

    /** packages → { package → metadata → { name → { language → text } }, versions → { * → { file { name, sha256 }, manifest { versionCode } } } }, newest per package. */
    private fun releases(json: JsonReader): Map<String, Release> {
        val newest = mutableMapOf<String, Release>()
        val names = mutableMapOf<String, String>()
        json.obj { key ->
            if (key != "packages") return@obj json.skipValue()
            json.obj { packageName ->
                json.obj { field ->
                    when (field) {
                        "metadata" -> name(json)?.let { names[packageName] = it }

                        "versions" -> json.obj { _ ->
                            val release = version(json, packageName) ?: return@obj
                            if (release.versionCode > (newest[packageName]?.versionCode ?: -1)) newest[packageName] = release
                        }

                        else -> json.skipValue()
                    }
                }
            }
        }
        return newest.mapValues { (packageName, release) -> release.copy(name = names[packageName] ?: packageName) }
    }

    /** The English name, like the rest of setup's screen. */
    private fun name(json: JsonReader): String? {
        var name: String? = null
        json.obj { field ->
            if (field != "name") return@obj json.skipValue()
            json.obj { language -> if (language == "en-US") name = json.nextString() else json.skipValue() }
        }
        return name
    }

    /** Null if it's built only for other processors: some apps ship one APK for each, under one name. */
    private fun version(json: JsonReader, packageName: String): Release? {
        var file = ""
        var sha256 = ""
        var versionCode = -1L
        var minSdk = 1
        val nativeCode = mutableListOf<String>()
        json.obj { field ->
            when (field) {
                "file" -> json.obj {
                    if (it == "name") {
                        file = json.nextString()
                    } else if (it == "sha256") {
                        sha256 = json.nextString()
                    } else {
                        json.skipValue()
                    }
                }

                "manifest" -> json.obj {
                    when (it) {
                        "versionCode" -> versionCode = json.nextLong()

                        "nativecode" -> {
                            json.beginArray()
                            while (json.hasNext()) nativeCode += json.nextString()
                            json.endArray()
                        }

                        "usesSdk" -> json.obj { sdk -> if (sdk == "minSdkVersion") minSdk = json.nextInt() else json.skipValue() }

                        else -> json.skipValue()
                    }
                }

                else -> json.skipValue()
            }
        }
        if (nativeCode.isNotEmpty() && nativeCode.none(abis::contains)) return null
        return Release(packageName, versionCode, url.trimEnd('/') + file, sha256, minSdk = minSdk)
    }

    private inline fun JsonReader.obj(each: (String) -> Unit) {
        beginObject()
        while (hasNext()) each(nextName())
        endObject()
    }

    /** entry.json, after checking the JAR signature and its signer. */
    private fun signedEntry(jar: File): JSONObject {
        // Reason: JarFile reads the central directory, so it verifies whatever the entry order; JarInputStream needs MANIFEST.MF first
        JarFile(jar, true).use { file ->
            val item = file.getJarEntry("entry.json") ?: throw SecurityException("entry.jar has no entry.json")
            // Reason: an entry's signers are known only once it has been read to the end
            val json = file.getInputStream(item).use { it.readBytes() }
            val signer = item.codeSigners?.singleOrNull()?.signerCertPath?.certificates?.firstOrNull()
                ?: throw SecurityException("entry.json is not signed")
            if (MessageDigest.getInstance("SHA-256").digest(signer.encoded).hex() != fingerprint.lowercase()) {
                throw SecurityException("entry.jar signed by an unknown key")
            }
            return JSONObject(json.decodeToString())
        }
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
}
