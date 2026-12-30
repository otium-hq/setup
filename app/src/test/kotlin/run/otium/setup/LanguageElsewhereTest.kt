package run.otium.setup

import android.Manifest
import android.app.AppOpsManager
import android.app.LocaleManager
import android.os.LocaleList
import android.os.Process
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@RunWith(RobolectricTestRunner::class)
class LanguageElsewhereTest {
    /** Without the permissions only our ROM gives, asking would crash setup on the owner's first tap. */
    @Test
    fun aPhoneWithoutOurRomIsNotAskedAndStillSignsIn() {
        // arrange
        val context = RuntimeEnvironment.getApplication()
        // act
        val due = Language.due(context)
        val signedIn = Language.inEnglish(context, "io.element.android.x") { true }
        // assert
        assertThat(due).isFalse()
        assertThat(signedIn).isTrue()
    }

    /** Android hides these calls from apps: a phone that refuses them must still get through its first boot. */
    @Test
    @Config(shadows = [RefusingLocaleManager::class])
    fun aLanguageThePhoneRefusesDoesNotStopSetup() {
        // arrange
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context).grantPermissions(Manifest.permission.CHANGE_CONFIGURATION)
        shadowOf(context.getSystemService(AppOpsManager::class.java)).setMode(AppOpsManager.OPSTR_WRITE_SETTINGS, Process.myUid(), context.packageName, AppOpsManager.MODE_ALLOWED)
        val asked = Language.due(context)
        // act
        Language.choose(context, "es-US")
        // assert
        assertThat(asked).isTrue()
        assertThat(Language.due(context)).isFalse()
    }
}

@Implements(LocaleManager::class)
class RefusingLocaleManager {
    @Implementation
    fun setSystemLocales(locales: LocaleList): Unit = throw SecurityException("not for apps: $locales")
}
