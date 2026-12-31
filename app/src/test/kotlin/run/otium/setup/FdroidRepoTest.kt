package run.otium.setup

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

// Reason: android.util.JsonReader (the streaming parser) needs Robolectric on the JVM
@RunWith(RobolectricTestRunner::class)
class FdroidRepoTest {
    @get:Rule
    val dir = TemporaryFolder()

    private val fingerprint = "F3F4C10D99B94F3CB4F013E9FCB24932DAF866F0A9C998CD44212A992BFB1ED8"

    private fun fixture(name: String): ByteArray = javaClass.getResource("/fdroid/$name")!!.readBytes()

    private fun repo(
        entry: String = "entry.jar",
        index: ByteArray = fixture("index-v2.json"),
        signer: String = fingerprint,
        abis: List<String> = listOf("arm64-v8a"),
    ) = FdroidRepo("https://repo.example.org/repo", signer, dir.root, abis) { url, file ->
        file.writeBytes(
            when (url) {
                "https://repo.example.org/repo/entry.jar" -> fixture(entry)
                "https://repo.example.org/repo/index-v2.json" -> index
                else -> error("unexpected fetch $url")
            },
        )
    }

    @Test
    fun `latest release of a package comes from the verified index`() {
        // act
        val release = repo().latest("ai.openclaw.app")
        // assert
        assertThat(release).isEqualTo(
            Release(
                "ai.openclaw.app",
                2026120601,
                "https://repo.example.org/repo/ai.openclaw.app_2026120601.apk",
                "1111111111111111111111111111111111111111111111111111111111111111",
            ),
        )
    }

    @Test
    fun `entry signed the way fdroidserver writes it, entry json before META-INF, verifies`() {
        // act
        val release = repo(entry = "entry-fdroidserver-order.jar").latest("ai.openclaw.app")
        // assert
        assertThat(release?.versionCode).isEqualTo(2026120601)
    }

    @Test
    fun `an app with one APK per processor gives each phone its own`() {
        // arrange
        val signer = "259066909DF2B18ADE1BB8496BA5DEB7085725C9A79DB9F6DBB43B547911ACF2"
        // act
        val releases = listOf("arm64-v8a", "x86_64", "riscv64").map { abi ->
            repo("entry-abis.jar", fixture("index-abis.json"), signer, listOf(abi)).latest("org.example.chat")
        }
        // assert
        assertThat(releases.map { it?.versionCode }).containsExactly(12L, 14L, null)
        assertThat(releases.first()?.name).isEqualTo("Example Chat")
        assertThat(releases.first()?.minSdk).isEqualTo(31)
    }

    @Test
    fun `package not in the repo has no release`() {
        // act + assert
        assertThat(repo().latest("org.example.missing")).isNull()
    }

    @Test
    fun `entry signed by another key is rejected`() {
        // act + assert
        assertThatThrownBy { repo(entry = "entry-other-signer.jar").latest("ai.openclaw.app") }
            .isInstanceOf(SecurityException::class.java)
    }

    @Test
    fun `unsigned entry is rejected`() {
        // act + assert
        assertThatThrownBy { repo(entry = "entry-unsigned.jar").latest("ai.openclaw.app") }
            .isInstanceOf(SecurityException::class.java)
    }

    @Test
    fun `index that doesn't match the signed hash counts as a dropped connection`() {
        // arrange
        val tampered = fixture("index-v2.json").decodeToString().replace("1111", "4444").toByteArray()
        // act + assert
        assertThatThrownBy { repo(index = tampered).latest("ai.openclaw.app") }
            .isInstanceOf(IOException::class.java)
    }

    @Test
    fun `a forgotten index is read again`() {
        // arrange
        val fetched = mutableListOf<String>()
        val repo = FdroidRepo("https://repo.example.org/repo", fingerprint, dir.root, listOf("arm64-v8a")) { url, file ->
            fetched += url.substringAfterLast('/')
            file.writeBytes(fixture(fetched.last()))
        }
        // act
        repeat(2) { repo.latest("ai.openclaw.app") }
        repo.forget()
        repo.latest("ai.openclaw.app")
        // assert
        assertThat(fetched).containsExactly("entry.jar", "index-v2.json", "entry.jar", "index-v2.json")
    }
}
