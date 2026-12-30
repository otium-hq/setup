package run.otium.setup

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

const val FDROID = "org.fdroid.fdroid"

/** Installs APKs through PackageInstaller; as device owner there is no user prompt. Blocking: call off the main thread. */
class Installer(private val context: Context) {
    /** Returns the PackageInstaller status (STATUS_SUCCESS on success). */
    fun install(packageName: String, apk: File): Int {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(packageName)
            setSize(apk.length())
            // Reason: only the installer on record may update an app without asking, and that's F-Droid's job from here on.
            // Naming another app takes this permission, which only a ROM can grant; without it setup is the installer itself
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                context.checkSelfPermission(Manifest.permission.INSTALL_PACKAGES) == PackageManager.PERMISSION_GRANTED
            ) {
                setInstallerPackageName(FDROID)
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            return status(sessionId, session::commit)
        }
    }

    /** Takes an app off the phone, with its data and accounts. Returns the PackageInstaller status. */
    fun uninstall(packageName: String): Int = status(packageName.hashCode()) { context.packageManager.packageInstaller.uninstall(packageName, it) }

    /** What Android answers to `request`, which gets where to send the answer. */
    private fun status(id: Int, request: (IntentSender) -> Unit): Int {
        val action = "${context.packageName}.INSTALL_RESULT.$id"
        val result = CompletableFuture<Int>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                result.complete(intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE))
            }
        }
        context.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        try {
            // Reason: the result comes back as a broadcast to this app only, so the intent must be explicit and mutable
            val callback = PendingIntent.getBroadcast(
                context,
                id,
                Intent(action).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            request(callback.intentSender)
            return result.get(2, TimeUnit.MINUTES)
        } finally {
            context.unregisterReceiver(receiver)
        }
    }
}
