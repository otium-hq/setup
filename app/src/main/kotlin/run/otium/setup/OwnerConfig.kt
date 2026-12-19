package run.otium.setup

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process

/** The owner's server, handed over from their laptop at provisioning. pairingToken is a secret. */
data class OwnerConfig(val domain: String, val gatewayUrl: String, val pairingToken: String) {
    companion object {
        private const val PREFS = "owner"

        fun load(context: Context): OwnerConfig? {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return OwnerConfig(
                prefs.getString("domain", null) ?: return null,
                prefs.getString("gatewayUrl", null) ?: return null,
                prefs.getString("pairingToken", null) ?: return null,
            )
        }

        fun saveNodePairCode(context: Context, code: String) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("nodePairCode", code).commit()
        }

        /** Returns the pending node pair code and forgets it. */
        fun takeNodePairCode(context: Context): String? {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val code = prefs.getString("nodePairCode", null) ?: return null
            prefs.edit().remove("nodePairCode").commit()
            return code
        }

        fun save(context: Context, config: OwnerConfig) {
            // Reason: commit, not apply: adb may kill the app right after the call returns
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("domain", config.domain)
                .putString("gatewayUrl", config.gatewayUrl)
                .putString("pairingToken", config.pairingToken)
                .commit()
        }
    }
}

/**
 * `adb shell content call --uri content://run.otium.setup.owner --method configure --extra domain:s:… …`.
 * Reason: unlike `am start` extras, call() arguments aren't logged by ActivityManager or kept in dumpsys.
 */
class OwnerConfigProvider : ContentProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = when (method) {
        "configure" -> configure(extras)
        "takeNodePairCode" -> takeNodePairCode()
        else -> throw IllegalArgumentException("unknown method $method")
    }

    private fun configure(extras: Bundle?): Bundle {
        if (Binder.getCallingUid() != Process.SHELL_UID) throw SecurityException("only adb shell may configure setup")
        val args = requireNotNull(extras) { "configure needs extras" }
        OwnerConfig.save(requireContext(), OwnerConfig(args.need("domain"), args.need("gatewayUrl"), args.need("pairingToken")))
        args.getString("nodePairCode")?.let { OwnerConfig.saveNodePairCode(requireContext(), it) }
        return Bundle.EMPTY
    }

    /** Reason: only the root node-host service (uid 0) may pair "phone sudo"; the code is single-use, so it goes once. */
    private fun takeNodePairCode(): Bundle {
        if (Binder.getCallingUid() != Process.ROOT_UID) throw SecurityException("only the root node host may take the pair code")
        val code = OwnerConfig.takeNodePairCode(requireContext()) ?: return Bundle.EMPTY
        return Bundle().apply { putString("code", code) }
    }

    private fun Bundle.need(key: String): String = requireNotNull(getString(key)) { "missing extra $key" }

    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}
