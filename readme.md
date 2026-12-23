# Setup 🧭

![](https://img.shields.io/gitlab/pipeline-status/otium-hq/setup?branch=main&logo=gitlab)
![](https://gitlab.com/otium-hq/setup/badges/main/coverage.svg)

> The phone's first-boot wizard: with no taps, it signs the phone up with its home, installs and signs in every app, and gives OpenClaw and the owner root.

## Diagrams

### First boot

```plantuml
participant rom
participant setup
participant home_server
participant repos
participant apps
participant kernelsu

rom -> setup: first boot (privileged system app, device owner)
setup -> setup: read the pairing flashed at order (domain, one-time token)
setup -> home_server: enrol (token)
home_server --> setup: each app's sign-in, OpenClaw's gateway setup code, ntfy URL
setup -> repos: signed indexes (pinned fingerprints)
repos --> setup: each listed APK, sha256 checked, installed with no prompt
setup -> apps: write each app's sign-in into its data (root)
setup -> apps: notifications on; ntfy's default_base_url = https://ntfy.<domain>, opened once
setup -> apps: OpenClaw: accessibility on, joins the gateway
setup -> kernelsu: App Profile: root for the chosen agent (OpenClaw by default)
setup -> setup: hand the owner the KernelSU manager for their own root
setup -> home_server: done
```

> repos: OTIUM's F-Droid repo and f-droid.org · apps: everything in `cfg.yml`'s app lists

## Trust

- Installs only what a repo's signed index lists: `entry.jar` signed by the pinned fingerprint, `index-v2.json` matching `entry.json`'s hash, each APK matching its hash in the index.
- The enrol token is the only thing that lets a phone sign up. It works for one phone, from any network, so until it's used, whoever holds it can sign up.
- When the owner picks another assistant, setup moves the root grant to it.
- Repo URLs, fingerprints and app lists are product constants in `cfg.yml`.

## Dev phone

A stock Lineage phone, from a laptop over adb (no root, so the sign-ins and root grant are skipped):

```sh
adb install setup.apk
adb shell dpm set-device-owner run.otium.setup/.AdminReceiver
adb shell pm grant run.otium.setup android.permission.WRITE_SECURE_SETTINGS
adb shell "content call --uri content://run.otium.setup.owner --method configure \
  --extra domain:s:example.org --extra 'gatewayUrl:s:wss\://claw.example.org' --extra pairingToken:s:<token>"
adb shell am start -a run.otium.setup.PROVISION -n run.otium.setup/.MainActivity
```
