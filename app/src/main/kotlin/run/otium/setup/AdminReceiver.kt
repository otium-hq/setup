package run.otium.setup

import android.app.admin.DeviceAdminReceiver

/** Device-owner anchor: `adb shell dpm set-device-owner run.otium.setup/.AdminReceiver` makes setup the phone manager. */
class AdminReceiver : DeviceAdminReceiver()
