package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.MessageDigest

class ProvisionerTest {
    @get:Rule
    val dir = TemporaryFolder()

    private val apk = "apk bytes".toByteArray()
    private val sha = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    private val installs = mutableListOf<String>()

    private fun provisioner(
        release: Release?,
        installed: Long? = null,
    ) = Provisioner(
        sources = listOf(Source({ release }, listOf("org.example.app"))),
        installedVersion = { installed },
        fetch = { url ->
            check(url == "https://repo.example.org/repo/app.apk")
            dir.newFile().apply { writeBytes(apk) }
        },
        install = { pkg, file ->
            installs += pkg
            check(file.readBytes().contentEquals(apk))
            0
        },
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
}
