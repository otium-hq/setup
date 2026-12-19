package run.otium.setup

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith

/** Needs setup as device owner (see readme). */
@RunWith(AndroidJUnit4::class)
class PushTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val dpm = context.getSystemService(DevicePolicyManager::class.java)
    private val admin = ComponentName(context, AdminReceiver::class.java)

    @Test
    fun ntfyGetsTheHomeServerAsItsManagedDefault() {
        // arrange
        val url = Push.serverUrl("example.org")
        // act
        Push.configure(context, url)
        // assert
        assertThat(url).isEqualTo("https://ntfy.example.org")
        assertThat(dpm.getApplicationRestrictions(admin, Push.NTFY).getString("default_base_url")).isEqualTo(url)
    }
}
