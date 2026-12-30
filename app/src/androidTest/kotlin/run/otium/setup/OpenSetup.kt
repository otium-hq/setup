package run.otium.setup

import androidx.test.platform.app.InstrumentationRegistry

/** Puts setup in front, where an owner is when the sign-ins start: over anything else they'd wait. */
fun openSetup(shell: (String) -> String) {
    // Reason: setup would go on with a sign-up an earlier test left unfinished
    OwnerConfig.save(InstrumentationRegistry.getInstrumentation().targetContext, OwnerConfig("example.org", "t", pairingToken = null, signedUp = true))
    shell("input keyevent KEYCODE_WAKEUP")
    shell("wm dismiss-keyguard")
    shell("cmd appops set run.otium.setup SYSTEM_ALERT_WINDOW allow")
    shell("am start -W -n run.otium.setup/.MainActivity")
}
