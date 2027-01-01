package run.otium.setup

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Intent
import android.net.NetworkCapabilities
import android.os.UserManager
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** The ROM opens setup only once, so after a restart nobody else brings it back. */
@RunWith(RobolectricTestRunner::class)
class BootReceiverTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val halfway = OwnerConfig("example.org", "t", pairingToken = null, signedUp = true, guided = true)

    private fun opensAfterARestart(owner: OwnerConfig?): Boolean {
        shadowOf(context.getSystemService(DevicePolicyManager::class.java)).setDeviceOwner(ComponentName(context, AdminReceiver::class.java))
        if (owner == null) OwnerConfig.clear(context) else OwnerConfig.save(context, owner)
        BootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        return shadowOf(context).nextStartedActivity?.component?.className == MainActivity::class.java.name
    }

    @Test
    fun `setup comes back until the first boot is finished`() {
        assertThat(opensAfterARestart(null)).isTrue()
        assertThat(opensAfterARestart(halfway)).isTrue()
    }

    @Test
    fun `a phone that's set up isn't bothered`() {
        assertThat(opensAfterARestart(halfway.copy(greeted = true, finished = true))).isFalse()
        assertThat(opensAfterARestart(halfway.copy(guided = false))).isFalse()
    }

    private fun jobAfter(action: String, owner: OwnerConfig): JobInfo? {
        val jobs = context.getSystemService(JobScheduler::class.java)
        jobs.cancelAll()
        shadowOf(context.getSystemService(DevicePolicyManager::class.java)).setDeviceOwner(ComponentName(context, AdminReceiver::class.java))
        OwnerConfig.save(context, owner)
        BootReceiver().onReceive(context, Intent(action))
        return jobs.allPendingJobs.singleOrNull()
    }

    /** A home gets new services, and a newer setup brings new apps. Not over mobile data. */
    @Test
    fun `a finished phone looks for late apps after a restart and after setup's own update`() {
        // arrange
        val finished = halfway.copy(greeted = true, finished = true)
        // act + assert
        listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED).forEach {
            assertThat(jobAfter(it, finished)?.requiredNetwork?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)).describedAs(it).isTrue()
            assertThat(jobAfter(it, halfway)).describedAs(it).isNull()
        }
    }

    /** A home that had to be restored has its photos back days later. */
    @Test
    fun `a finished phone asks its home every day`() {
        assertThat(jobAfter(Intent.ACTION_BOOT_COMPLETED, halfway.copy(greeted = true, finished = true))?.intervalMillis).isEqualTo(24 * 60 * 60_000L)
    }

    /** The update ends setup, and its notice with it: without a new one the owner has no way back. A page out of nowhere would startle them. */
    @Test
    fun `an update in the middle of a first boot brings the notice back, not the page`() {
        // act
        jobAfter(Intent.ACTION_MY_PACKAGE_REPLACED, halfway)
        // assert
        assertThat(shadowOf(context).nextStartedActivity).isNull()
        assertThat(shadowOf(context).nextStartedService?.component?.className).isEqualTo(Unfinished::class.java.name)
    }

    /** Android brings the page back by itself. */
    @Test
    fun `an owner who is in setup during the update gets no notice`() {
        // arrange
        Unfinished.ownerHere = true
        // act
        jobAfter(Intent.ACTION_MY_PACKAGE_REPLACED, halfway)
        Unfinished.ownerHere = false
        // assert
        assertThat(shadowOf(context).nextStartedService).isNull()
    }

    /** Nobody opens setup on a phone that's finished, and Android would go on closing hanging apps without a word. */
    @Test
    fun `a sign-in the restart cut short leaves nothing behind`() {
        // arrange
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        shadowOf(dpm).setDeviceOwner(ComponentName(context, AdminReceiver::class.java))
        Grants.hideErrorWindows(context, true)
        // act
        opensAfterARestart(halfway.copy(greeted = true, finished = true))
        // assert
        assertThat(context.getSystemService(UserManager::class.java).hasUserRestriction(UserManager.DISALLOW_SYSTEM_ERROR_DIALOGS)).isFalse()
    }
}
