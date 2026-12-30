package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
class ProvisionerTest {
    @get:Rule
    val dir = TemporaryFolder()

    private val apk = "apk bytes".toByteArray()
    private val sha = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    private val installs = mutableListOf<String>()
    private val waits = mutableListOf<Long>()

    private fun provisioner(
        release: Release?,
        installed: Long? = null,
        dropouts: Int = 0,
    ) = Provisioner(
        sources = listOf(Source({ release }, listOf("org.example.app"))),
        sdk = 30,
        installedVersion = { installed },
        fetch = { asked, _ ->
            if (waits.size < dropouts) throw IOException("Wi-Fi dropped")
            check(asked.apkUrl == "https://repo.example.org/repo/app.apk")
            dir.newFile().apply { writeBytes(apk) }
        },
        install = { pkg, file ->
            installs += pkg
            check(file.readBytes().contentEquals(apk))
            0
        },
        wait = { waits += it },
        awake = { it() },
    )

    private fun release(sha256: String = sha) = Release("org.example.app", 5, "https://repo.example.org/repo/app.apk", sha256)

    @Test
    fun `missing app is installed after its hash checks out`() {
        // act
        val outcomes = provisioner(release()).run()
        // assert
        assertThat(outcomes).containsExactly(Outcome("org.example.app", Outcome.State.INSTALLED))
        assertThat(installs).containsExactly("org.example.app")
    }

    @Test
    fun `the screen gets every app's name first, then how far the download is`() {
        // arrange
        val shown = mutableListOf<List<Outcome>>()
        val apps = listOf("org.example.app", "org.example.other")
        val provisioner = Provisioner(
            sources = apps.map { app -> Source({ release().copy(name = "Name of $it") }, listOf(app)) },
            sdk = 30,
            installedVersion = { null },
            fetch = { _, progress ->
                progress(0.5f)
                dir.newFile().apply { writeBytes(apk) }
            },
            install = { _, _ -> 0 },
            wait = { waits += it },
            awake = { it() },
        )
        // act
        provisioner.run(show = { shown += it })
        // assert
        assertThat(shown.first()).isEqualTo(apps.map { Outcome(it, Outcome.State.WAITING, "Name of $it") })
        assertThat(shown.map { it.first() }.distinct().map { it.state to it.progress }).containsExactly(
            Outcome.State.WAITING to null,
            Outcome.State.WAITING to 0f,
            Outcome.State.WAITING to 0.5f,
            Outcome.State.WAITING to 1f,
            Outcome.State.INSTALLED to null,
        )
    }

    @Test
    fun `a dropped connection is tried again until the app is in`() {
        // act
        val outcomes = provisioner(release(), dropouts = 2).run()
        // assert
        assertThat(outcomes).containsExactly(Outcome("org.example.app", Outcome.State.INSTALLED))
        assertThat(waits).hasSize(2)
    }

    @Test
    fun `a dead repo doesn't hold up the other one`() {
        // arrange
        var deadLookups = 0
        val passes = mutableListOf<List<Outcome>>()
        val dead = Source({ if (deadLookups++ == 0) throw IOException("repo down") else release() }, listOf("org.example.late", "org.example.later"))
        val provisioner = Provisioner(
            sources = listOf(dead, Source({ release() }, listOf("org.example.app"))),
            sdk = 30,
            installedVersion = { null },
            fetch = { _, _ -> dir.newFile().apply { writeBytes(apk) } },
            install = { pkg, _ ->
                installs += pkg
                0
            },
            wait = { waits += it },
            awake = { it() },
        )
        // act
        provisioner.run { passes += it }
        // assert
        assertThat(installs).containsExactly("org.example.app", "org.example.late", "org.example.later")
        assertThat(passes.map { pass -> pass.map { it.state } }).containsExactly(
            listOf(Outcome.State.WAITING, Outcome.State.WAITING, Outcome.State.INSTALLED),
            listOf(Outcome.State.INSTALLED, Outcome.State.INSTALLED, Outcome.State.INSTALLED),
        )
        assertThat(waits).hasSize(1)
    }

    @Test
    fun `the first boot goes on without an app that can't be downloaded`() {
        // arrange
        val apps = listOf("org.example.gone", "org.example.app")
        val provisioner = Provisioner(
            sources = apps.map { app -> Source({ release().copy(apkUrl = it) }, listOf(app)) },
            sdk = 30,
            installedVersion = { null },
            fetch = { asked, _ -> if (asked.apkUrl == "org.example.gone") throw IOException("HTTP 404") else dir.newFile().apply { writeBytes(apk) } },
            install = { _, _ -> 0 },
            awake = { it() },
            wait = {
                waits += it
                check(waits.size < 5) { "waits for the missing app forever" }
            },
        )
        // act
        val outcomes = provisioner.run(enough = { true })
        // assert
        assertThat(outcomes.map { it.state }).containsExactly(Outcome.State.WAITING, Outcome.State.INSTALLED)
    }

    @Test
    fun `an app that needs a newer Android says so and isn't downloaded`() {
        // act
        val outcomes = provisioner(release().copy(minSdk = 31, apkUrl = "https://repo.example.org/not-fetched")).run()
        // assert
        assertThat(outcomes).containsExactly(Outcome("org.example.app", Outcome.State.NEEDS_NEWER_ANDROID))
    }

    @Test
    fun `older install is updated`() {
        // act
        val outcomes = provisioner(release(), installed = 4).run()
        // assert
        assertThat(outcomes).containsExactly(Outcome("org.example.app", Outcome.State.INSTALLED))
    }

    @Test
    fun `current app is left alone`() {
        // act
        val outcomes = provisioner(release(), installed = 5).run()
        // assert
        assertThat(outcomes).containsExactly(Outcome("org.example.app", Outcome.State.CURRENT))
        assertThat(installs).isEmpty()
    }

    @Test
    fun `apk that doesn't match the signed index is not installed`() {
        // act
        val outcomes = provisioner(release(sha256 = "00".repeat(32))).run()
        // assert
        assertThat(outcomes).containsExactly(Outcome("org.example.app", Outcome.State.BAD_HASH))
        assertThat(installs).isEmpty()
    }

    @Test
    fun `app the repo doesn't carry is reported`() {
        // act
        val outcomes = provisioner(null).run()
        // assert
        assertThat(outcomes).containsExactly(Outcome("org.example.app", Outcome.State.NOT_IN_REPO))
    }

    @Test
    fun `the phone stays awake for each app, not for the wait in between`() {
        // arrange
        var awake = false
        val seen = mutableListOf<Pair<String, Boolean>>()
        val provisioner = Provisioner(
            sources = listOf(Source({ release() }, listOf("org.example.app"))),
            sdk = 30,
            installedVersion = { null },
            fetch = { _, _ ->
                seen += "fetch" to awake
                if (seen.size == 1) throw IOException("Wi-Fi dropped")
                dir.newFile().apply { writeBytes(apk) }
            },
            install = { _, _ ->
                seen += "install" to awake
                0
            },
            wait = { seen += "wait" to awake },
            awake = { work ->
                awake = true
                work()
                awake = false
            },
        )
        // act
        provisioner.run()
        // assert
        assertThat(seen).containsExactly("fetch" to true, "wait" to false, "fetch" to true, "install" to true)
    }
}
