package run.otium.setup

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.os.Looper
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.TimeUnit

private const val PATIENCE_MS = 20_000L
private const val POLL_MS = 50L

@RunWith(RobolectricTestRunner::class)
class JoiningTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    /** A phone the home signed out may still be busy with an app it can't download, or with a home that's gone. */
    @Test
    fun `a new code ends the run of the old one`() {
        // arrange: .invalid never answers, so this run goes on for good
        start("old.invalid", "code-1")
        assertThat(waitsFor("old.invalid")).isTrue()
        assertThat(Joining.unanswered).isTrue()
        // act
        start("new.invalid", "code-2")
        // assert
        assertThat(waitsFor("new.invalid")).isTrue()
        assertThat(OwnerConfig.load(context)?.enrolToken).isEqualTo("code-2")
    }

    /** Mercury may take too long to say hello. "Your phone isn't finished yet" must end all the same. */
    @Test
    fun `an owner who goes to Mercury by themselves is done`() {
        // arrange
        val owner = OwnerConfig("example.org", "code", pairingToken = null, signedUp = true, guided = true)
        OwnerConfig.save(context, owner)
        // act
        MercuryApp.openChat(context)
        // assert
        assertThat(Unfinished.due(OwnerConfig.load(context), going = false)).isFalse()
    }

    /** Else a restart during the browser's download would bring the progress page back, and wait for the home. */
    @Test
    fun `a phone that only lacks the browser goes on with just that`() {
        // arrange
        Phone.firstSources(context).flatMap { it.apps }.forEach { app -> shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = app }) }
        val owner = OwnerConfig("greeted.invalid", "code-3", pairingToken = null, signedUp = true, guided = true, greeted = true)
        OwnerConfig.save(context, owner)
        // act
        Joining.start(context, owner, guided = true)
        // assert
        assertThat(waitsUntil { Joining.apps.map { it.packageName } == listOf("org.askanen.kromite") }).isTrue()
        assertThat(Joining.running).isFalse()
        assertThat(Joining.outcomes.none { it.id == R.string.waiting_for_home }).isTrue()
    }

    /** The owner already uses the phone by then, and setup must not take the screen from them. */
    @Test
    fun `photos come last, and the owner says when to sign in`() {
        // arrange
        Logins.save(context, "code-6", listOf(Login(LoginApp.IMMICH, "https://immich.example.org", "ada@example.org", "p")))
        Phone.listed(context).forEach { app -> shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = app }) }
        val owner = OwnerConfig("photos.invalid", "code-6", pairingToken = null, signedUp = true, guided = true, greeted = true)
        OwnerConfig.save(context, owner)
        // act
        Joining.start(context, owner, guided = true)
        // assert
        assertThat(waitsUntil { OwnerConfig.load(context)?.finished == true && !Joining.going }).isTrue()
        assertThat(Joining.outcomes.none { it.id == R.string.waiting_for_home }).isTrue()
        val notices = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.map { "${it.extras.getCharSequence(Notification.EXTRA_TITLE)}" }
        assertThat(notices).containsExactly("Your photos aren't saved in your home yet")
        // else it would only start to look for late apps after its first restart
        assertThat(context.getSystemService(JobScheduler::class.java).allPendingJobs).hasSize(1)
    }

    /** Android ends setup when it needs the memory, and brings back only its service. The notice says it goes on by itself. */
    @Test
    fun `the browser's download goes on when Android brings setup back`() {
        // arrange
        ReflectionHelpers.setField(Joining, "ran", false)
        Phone.firstSources(context).flatMap { it.apps }.forEach { app -> shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = app }) }
        OwnerConfig.save(context, OwnerConfig("back.invalid", "code-4", pairingToken = null, signedUp = true, guided = true, greeted = true))
        // act: this is how Android starts it again
        Robolectric.buildService(Unfinished::class.java).create().get().onStartCommand(null, 0, 1)
        // assert
        assertThat(Joining.going).isTrue()
    }

    /** An empty page while setup looks for the home and reads the stores' lists seems broken. The browser isn't on it: it comes once the owner is in Mercury's chat. */
    @Test
    fun `the list is there before the home answers`() {
        // arrange
        val owner = OwnerConfig("slow.invalid", "code-5", pairingToken = null, guided = true)
        // act
        Joining.start(context, owner, guided = true)
        // assert
        assertThat(Joining.apps.map { it.packageName }).containsExactlyElementsOf(Phone.firstSources(context).flatMap { it.apps })
        assertThat(Joining.apps).allMatch { it.state == Outcome.State.WAITING }
    }

    /** An owner who took an app off the phone doesn't want it back with the one that's missing. */
    @Test
    fun `another try brings only what's missing`() {
        // arrange: the browser isn't on this phone either
        Missing.update(context, listOf(Outcome(Push.NTFY, Outcome.State.FAILED)))
        // act
        Joining.tryAgain(context)
        // assert
        assertThat(waitsUntil { Joining.apps.isNotEmpty() }).isTrue()
        assertThat(Joining.apps.map { it.packageName }).containsExactly(Push.NTFY)
        assertThat(Joining.running).isFalse()
        Missing.update(context, listOf(Outcome(Push.NTFY, Outcome.State.INSTALLED)))
    }

    /** Else the page offers no sign-in for it until setup is opened anew. */
    @Test
    fun `an app that came late can be signed in`() {
        // arrange
        val paperless = Login(LoginApp.PAPERLESS, "https://paperless.example.org", null, "token")
        Logins.save(context, "code-5", listOf(paperless))
        Joining.logins = emptyList()
        val screen = ComponentName(LoginApp.PAPERLESS.packageName, "Main")
        shadowOf(context.packageManager).addActivityIfNotPresent(screen)
        shadowOf(context.packageManager).addIntentFilterForActivity(screen, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        // act: with nothing to download, the round is over at once
        Joining.tryAgain(context)
        // assert
        assertThat(waitsUntil { !Joining.going }).isTrue()
        assertThat(Joining.logins).containsExactly(paperless)
    }

    /** Else its last word to the main thread gets lost with this test's, and the next test can't start a run. */
    @After
    fun noRunIsLeft() {
        waitsUntil {
            Thread.getAllStackTraces().keys.filter { it.name == "provision" }.forEach(Thread::interrupt)
            !Joining.going
        }
        ReflectionHelpers.callInstanceMethod<Unit>(Joining, "setApps", ReflectionHelpers.ClassParameter.from(List::class.java, emptyList<Outcome>()))
    }

    private fun start(domain: String, code: String) {
        val owner = OwnerConfig(domain, code, pairingToken = null)
        OwnerConfig.save(context, owner)
        Joining.start(context, owner, guided = false)
    }

    private fun waitsFor(domain: String) = waitsUntil { Joining.outcomes.toList().any { domain in it.detail } }

    private fun waitsUntil(done: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + PATIENCE_MS
        while (System.currentTimeMillis() < deadline) {
            // Reason: the clock has to move, or an interrupt that got lost in a network call is never repeated
            shadowOf(Looper.getMainLooper()).idleFor(POLL_MS, TimeUnit.MILLISECONDS)
            if (done()) return true
            Thread.sleep(POLL_MS)
        }
        return false
    }
}
