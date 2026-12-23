package run.otium.setup

import android.content.Context

private const val CONNECT_TIMEOUT_MS = 10_000L

/** Signs the owner in to their apps through the apps' own login screens. Needs WRITE_SECURE_SETTINGS. */
object SignIn {
    @Volatile
    var running = false
        private set

    /** Runs each of `scripts`, one after the other on the screen. Blocking. Returns the packages that are signed in. */
    fun run(context: Context, scripts: List<SignInScript>): List<String> {
        running = true
        try {
            Accessibility.enable(context, "${context.packageName}/${SignInService::class.java.name}")
            val service = connect() ?: return emptyList()
            return scripts.filter(service::signIn).map { it.packageName }
        } finally {
            running = false
            SignInService.connected?.disableSelf()
        }
    }

    private fun connect(): SignInService? {
        val deadline = System.currentTimeMillis() + CONNECT_TIMEOUT_MS
        while (SignInService.connected == null && System.currentTimeMillis() < deadline) Thread.sleep(100)
        return SignInService.connected
    }
}
