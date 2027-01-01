package run.otium.setup

import android.app.Application
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class AppNamesTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    /** An app that's new on a list and has no name here would end setup in the middle of a first boot. */
    @Test
    fun `every app setup brings has a name people know`() {
        // act
        val names = (BuildConfig.OTIUM_APPS + BuildConfig.FDROID_ORG_APPS + BuildConfig.OTIUM_APPS_LAST + BuildConfig.FDROID_ORG_APPS_LAST).map { context.getString(appName(it)) }
        // assert
        assertThat(names).doesNotHaveDuplicates().contains("Browser", "Passwords", "Chat", "Documents")
    }

    /** The home screen has the same words under the icons. */
    @Test
    @Config(qualifiers = "es")
    fun `the owner reads them in their language`() {
        // act
        val names = listOf("org.askanen.kromite", LoginApp.BITWARDEN.packageName, LoginApp.IMMICH.packageName).map { context.getString(appName(it)) }
        // assert
        assertThat(names).containsExactly("Navegador", "Contraseñas", "Fotos")
    }
}
