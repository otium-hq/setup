package run.otium.setup

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith

/** Integration (network): the product's own repo verifies against the pinned URL and fingerprint. */
@RunWith(AndroidJUnit4::class)
class OtiumRepoTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun everyOtiumAppHasAVerifiedRelease() {
        // arrange
        val apps = (BuildConfig.OTIUM_APPS + BuildConfig.OTIUM_APPS_LAST).toList()
        // Reason: what the owner's phone gets. Kromite has no build for the emulator's processor
        val source = Phone.source(context, "otium", BuildConfig.OTIUM_REPO_URL, BuildConfig.OTIUM_REPO_FINGERPRINT, apps, abis = listOf("arm64-v8a"))
        // act
        val releases = source.apps.map(source.latest)
        // assert
        assertThat(releases).doesNotContainNull()
    }
}
