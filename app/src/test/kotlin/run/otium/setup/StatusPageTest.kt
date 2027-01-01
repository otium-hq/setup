package run.otium.setup

import android.Manifest
import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.assertj.core.api.Assertions.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

@RunWith(RobolectricTestRunner::class)
class StatusPageTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val paperless = Login(LoginApp.PAPERLESS, "https://paperless.example.org", null, "token")

    @Before
    fun aPhoneWithAHome() {
        val admin = ComponentName(context, AdminReceiver::class.java)
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        shadowOf(dpm).setDeviceOwner(admin)
        dpm.setApplicationRestrictions(admin, Push.NTFY, Bundle().apply { putString("default_base_url", "https://ntfy.example.org") })
        Logins.save(context, "code", listOf(paperless))
        Joining.logins = listOf(paperless)
        chat("!mercury:example.org")
    }

    @After
    fun nothingIsLeft() {
        Joining.logins = emptyList()
        arrived(emptyList())
        SignIn.back()
        SecondTry.ownKey = false
        Missing.update(context, Missing.apps.map { Outcome(it, Outcome.State.INSTALLED) })
        chat(null)
    }

    /** The first thing after the installs. Servers and sign-ins would make a finished phone look like work. */
    @Test
    fun `a finished phone says so and shows the way to Mercury, no more`() {
        // arrange
        Joining.logins += Login(LoginApp.DAVX5, "https://dav.example.org", "ada", "secret")
        Logins.addSignedIn(context, Joining.logins.map { it.app }.toSet())
        // act
        show()
        // assert
        val (_, details, mercury) = listOf("Ready", "Details", "Go to Mercury").map { compose.onNodeWithText(it).assertIsDisplayed().getUnclippedBoundsInRoot() }
        // where the main button is on the first pages
        assertThat(mercury.top).isGreaterThan(details.bottom)
        val behind = listOf("Server: example.org", "Documents: signed in", "Calendar and contacts: signed in", "Set a PIN for this phone to see your login.", "Connect to my home again", "About & licenses")
        behind.forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        // act
        compose.onNodeWithText("Details").performClick()
        // assert
        behind.forEach { compose.onNodeWithText(it).assertExists() }
    }

    /** As after an update that brought photos. */
    @Test
    fun `an app the owner is signed in to isn't named a second time as installed`() {
        // arrange
        val photos = Login(LoginApp.IMMICH, "https://immich.example.org", "ada@example.org", "secret")
        Joining.logins += photos
        Logins.addSignedIn(context, setOf(LoginApp.IMMICH))
        arrived(listOf(Outcome(LoginApp.IMMICH.packageName, Outcome.State.INSTALLED)))
        show()
        // act
        compose.onNodeWithText("Details").performClick()
        // assert
        compose.onNodeWithText("Photos: signed in").assertExists()
        compose.onNodeWithText("Photos: installed").assertDoesNotExist()
    }

    /** Behind Details nobody would find it, and the phone would stay unfinished. */
    @Test
    @Config(qualifiers = "es")
    fun `what the owner still has to do is on the page itself`() {
        // arrange
        Missing.update(context, listOf(Outcome("app.comaps.fdroid", Outcome.State.FAILED)))
        // act
        show()
        // assert
        listOf("Casi listo", "Sin instalar: Mapas", "Intentar de nuevo", "Documentos: falta iniciar sesión. Toca Ver mis datos de acceso para ver qué escribir.", "Pon un PIN en este teléfono para ver tus datos de acceso.").forEach { compose.onNodeWithText(it).assertExists() }
    }

    /** It waits for Wi-Fi, maybe for hours. */
    @Test
    fun `nobody has to sign in to photos that aren't on the phone yet`() {
        // arrange
        val photos = Login(LoginApp.IMMICH, "https://immich.example.org", "ada@example.org", "secret")
        Logins.save(context, "code", listOf(photos))
        Joining.logins += photos
        // act
        show()
        // assert
        compose.onNodeWithText("Documents: not signed in yet", substring = true).assertExists()
        compose.onNodeWithText("Photos: not signed in yet", substring = true).assertDoesNotExist()
    }

    /** Setup stays open behind Mercury's chat. The notice about the photos leads here. */
    @Test
    fun `a page that was open before photos came offers to sign in to them`() {
        // arrange
        shadowOf(context).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS)
        Joining.logins = listOf(Login(LoginApp.IMMICH, "https://immich.example.org", "ada@example.org", "secret"))
        show()
        compose.onNodeWithText("Sign me in").assertDoesNotExist()
        // act
        launchable(LoginApp.IMMICH.packageName)
        arrived(listOf(Outcome(LoginApp.IMMICH.packageName, Outcome.State.INSTALLED)))
        // assert
        compose.onNodeWithText("Sign me in").assertExists()
    }

    /** Another try would empty the app they signed in to. */
    @Test
    fun `an owner who signed in themself can say so`() {
        // arrange
        Logins.addStarted(context, LoginApp.PAPERLESS)
        show()
        // act
        compose.onNodeWithText("I've signed in").performClick()
        // assert
        compose.onNodeWithText("Ready").assertIsDisplayed()
        assertThat(Logins.left(context)).isEmpty()
    }

    /** Setup can't tell whether they signed in to it since. */
    @Test
    fun `an app setup tried before is emptied only if the owner says so`() {
        // arrange
        shadowOf(context).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS)
        launchable(LoginApp.PAPERLESS.packageName)
        Logins.addStarted(context, LoginApp.PAPERLESS)
        // act
        show()
        // assert
        compose.onNodeWithText("Empty it and try again").assertExists()
        compose.onNodeWithText("Sign me in").assertDoesNotExist()
    }

    /** Setup must not reset the keys, that deletes the chats. So it's the owner's turn. */
    @Test
    @Config(qualifiers = "es")
    fun `chats locked with the owner's own key say how to open them`() {
        // arrange
        val element = Login(LoginApp.ELEMENT, "https://matrix.example.org", "ada", "secret")
        Logins.save(context, "code", listOf(element))
        Logins.addSignedIn(context, setOf(LoginApp.PAPERLESS))
        Joining.logins = listOf(element)
        SecondTry.ownKey = true
        // act
        show()
        // assert
        listOf("Tus chats están protegidos con una clave que creaste tú. Abre Chat y escríbela.", "Abrir app", "Ya he iniciado sesión").forEach { compose.onNodeWithText(it).assertExists() }
    }

    private fun show() = compose.setContent { StatusPage("example.org", deviceOwner = true, pushAtRisk = false) {} }

    private fun launchable(packageName: String) {
        val screen = ComponentName(packageName, "Main")
        shadowOf(context.packageManager).addActivityIfNotPresent(screen)
        shadowOf(context.packageManager).addIntentFilterForActivity(screen, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    private fun arrived(apps: List<Outcome>) = ReflectionHelpers.callInstanceMethod<Unit>(Joining, "setApps", ClassParameter.from(List::class.java, apps))

    private fun chat(room: String?) = ReflectionHelpers.callInstanceMethod<Unit>(MercuryApp, "setChat", ClassParameter.from(String::class.java, room))
}
