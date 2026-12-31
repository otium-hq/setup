package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.security.MessageDigest

/** A store that's being published hands out new files before its new list, so a wrong file can be right a moment later. */
@RunWith(RobolectricTestRunner::class)
class WrongHashTest {
    @get:Rule
    val dir = TemporaryFolder()

    private val apk = "apk bytes".toByteArray()
    private val right = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    private val installs = mutableListOf<String>()
    private var waits = 0

    /** A store whose list says each of `hashes` in turn; the next one only once the old list is forgotten. */
    private inner class Store(private val app: String, private vararg val hashes: String) {
        var forgotten = 0
        val source = Source({ Release(app, 5, "https://repo.example.org/repo/$app.apk", hashes[minOf(forgotten, hashes.lastIndex)]) }, listOf(app), { forgotten++ })
    }

    private fun run(vararg stores: Store) = Provisioner(
        sources = stores.map { it.source },
        sdk = 30,
        installedVersion = { null },
        fetch = { _, _ -> dir.newFile().apply { writeBytes(apk) } },
        install = { app, _ ->
            installs += app
            0
        },
        wait = { check(++waits < 5) { "tries the same file forever" } },
        awake = { it() },
    ).run().map { it.state }

    @Test
    fun `a wrong file is tried again with that store's new list`() {
        // arrange
        val publishing = Store("org.example.app", "old", right)
        val other = Store("org.example.other", right)
        // act
        val states = run(publishing, other)
        // assert
        assertThat(states).containsExactly(Outcome.State.INSTALLED, Outcome.State.INSTALLED)
        assertThat(publishing.forgotten to other.forgotten).isEqualTo(1 to 0)
    }

    @Test
    fun `a file that's wrong twice by the same hash is never installed`() {
        // act
        val states = run(Store("org.example.app", "wrong"))
        // assert
        assertThat(states).containsExactly(Outcome.State.BAD_HASH)
        assertThat(waits).isEqualTo(1)
        assertThat(installs).isEmpty()
    }

    @Test
    fun `a different hash is a new try`() {
        // act
        val states = run(Store("org.example.app", "old", "newer", right))
        // assert
        assertThat(states).containsExactly(Outcome.State.INSTALLED)
        assertThat(waits).isEqualTo(2)
    }
}
