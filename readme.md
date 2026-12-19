# Setup 🧭

![](https://img.shields.io/gitlab/pipeline-status/otium-hq/setup?branch=main&logo=gitlab)
![](https://gitlab.com/otium-hq/setup/badges/main/coverage.svg)

## 📖 About

OTIUM's setup app. At stage C it is made the phone's device owner over adb, then installs the apps from OTIUM's and f-droid.org's repos without prompts and signs each one in. It also gives the chosen agent (OpenClaw by default) root through a KernelSU App Profile, and moves that grant when the owner picks another assistant. In the OTIUM ROM the same app is the first-boot wizard. See [research/otium-os.md](../research/otium-os.md) and the [system](../otium/readme.md).

## 🚀 Provisioning

From the owner's laptop, on a freshly reset phone with no accounts:

```sh
adb install setup.apk
adb shell dpm set-device-owner run.otium.setup/.AdminReceiver
# Lets setup switch on OpenClaw's accessibility service (UI control) after installing it.
adb shell pm grant run.otium.setup android.permission.WRITE_SECURE_SETTINGS
# Values go over binder, not as intent extras, so the token stays out of logcat and dumpsys.
# `content` splits on ':', so escape colons inside values as '\:'.
adb shell "content call --uri content://run.otium.setup.owner --method configure \
  --extra domain:s:example.org --extra 'gatewayUrl:s:wss\://claw.example.org' --extra pairingToken:s:<token>"
adb shell am start -a run.otium.setup.PROVISION -n run.otium.setup/.MainActivity
```

Only `adb shell` (uid 2000) may call `configure`. `pairingToken` is OpenClaw's mobile setup code (`openclaw qr` on the gateway). OpenClaw has no pairing intent, so after the installs setup puts the code on the clipboard, marked sensitive so previews hide it, and opens OpenClaw. Tap **Enter setup code** and paste. Setup clears the clipboard two minutes later.

### 🔔 Push

After the installs, setup makes ntfy the phone's only UnifiedPush distributor, with no taps:

1. It grants notifications to every installed app that asks for them.
2. It sets ntfy's managed configuration, `default_base_url`, to `https://ntfy.<domain>`. OTIUM's ntfy build reads it; see the ntfy-android repo.
3. It opens ntfy once, because Android delivers no UnifiedPush registration to an app that has never been launched.

The ROM's power-save allowlist keeps ntfy's connection alive in Doze.

## 🔒 Trust

Setup installs only what a repo's signed index lists:

- `entry.jar` must be signed by the repo's pinned fingerprint;
- `index-v2.json` must match the hash in `entry.json`;
- each APK must match its hash in the index.

WRITE_SECURE_SETTINGS is granted only by adb at provisioning. Setup uses it for one thing: adding OpenClaw's own accessibility service (`ai.openclaw.app/ai.openclaw.app.accessibility.OpenClawAccessibilityService`) to the enabled list, so the owner's agent can observe and drive apps.

Both repos' URLs and pinned fingerprints, and both app lists, are product constants in `cfg.yml`.
