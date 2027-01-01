# Setup 🧭

![](https://img.shields.io/gitlab/pipeline-status/otium-hq/setup?branch=main&logo=gitlab)
![](https://gitlab.com/otium-hq/setup/badges/main/coverage.svg)

> The phone's first-boot wizard: with no taps, it signs the phone up with its home, installs and signs in every app, and gives OpenClaw and the owner root.

## Diagrams

### First boot

```mermaid
sequenceDiagram
    participant rom
    participant setup
    participant home_server
    participant repos
    participant apps
    participant kernelsu

    rom ->> setup: first boot (privileged system app, device owner)
    alt the phone shipped with the server
        setup ->> setup: read the pairing flashed at order (domain, one-time token)
    else a new phone
        setup ->> setup: the owner picks a language, on a ROM that lets setup set it
        setup ->> setup: the owner picks a Wi-Fi, if the phone isn't on one
        setup ->> home_server: http://otium.local:8788/code, up for 10 minutes after a press of the power button
        home_server -->> setup: domain, one-time code, whether an old phone gets signed out
        setup ->> setup: the owner says yes
    end
    setup ->> home_server: enrol (token)
    home_server -->> setup: each app's sign-in, OpenClaw's gateway setup code, ntfy URL
    opt a new phone without a PIN
        setup ->> setup: the owner picks a PIN and fingerprint on Android's own screens
    end
    setup ->> repos: signed indexes (pinned fingerprints)
    repos -->> setup: each listed APK, sha256 checked, installed with no prompt
    setup ->> apps: write each app's sign-in into its data (root)
    setup ->> apps: notifications on, ntfy's default_base_url = https://ntfy.DOMAIN, opened once
    setup ->> apps: OpenClaw: joins the gateway
    setup ->> kernelsu: App Profile: root for the chosen agent (OpenClaw by default)
    setup ->> setup: hand the owner the KernelSU manager for their own root
    setup ->> home_server: done
    alt a new phone
        setup ->> apps: sign in to Element X, DAVx5, Paperless and Bitwarden on their own login screens, behind a cover that shows the same list of apps
        setup ->> setup: Bitwarden fills in passwords and passkeys from now on
        setup ->> home_server: sign Mercury in to chat, hand Mercury's app the token
        setup ->> home_server: wait up to 3 minutes for Mercury's hello
        setup ->> apps: open Mercury's chat in Element X
        note over setup: anything left over: a Ready page says what
        note over setup: from here on the owner uses the phone
        repos -->> setup: on Wi-Fi, the big apps: the browser, then Immich
        setup ->> setup: a silent notice, every day until it's done: tap to sign in to Photos
    else started from a laptop
        setup ->> setup: list the logins, each with a copy button, and a "Sign me in" button
    end
```

> repos: OTIUM's F-Droid repo and f-droid.org · apps: everything in `cfg.yml`'s app lists, Bitwarden only if the home has a vault, Immich only if it has photos

### After the first boot

```mermaid
sequenceDiagram
    participant owner
    participant setup
    participant home_server
    participant repos

    note over setup: every day, and after each restart and each update of setup, on Wi-Fi only
    setup ->> home_server: enrol (the phone's key)
    alt the home can't be reached
        setup ->> setup: ask again sooner
    else
        home_server -->> setup: sign-ins for the services it got since
        setup ->> repos: apps that are new on the list or couldn't be had before, never one the owner removed
        repos -->> setup: installed with no prompt
        setup ->> owner: one silent notice for all the apps that wait for a sign-in, once for each, but every day for Photos
        owner ->> setup: Sign me in
    end
```

### Photos

```mermaid
sequenceDiagram
    participant setup
    participant folders as Camera, Screenshots, Download
    participant immich
    participant home_server

    setup ->> folders: a picture in each, as Immich offers no empty folder
    setup ->> immich: sign in, pick the three folders
    setup ->> folders: delete its pictures
    setup ->> immich: turn on the upload, check the switch and the folders
    immich ->> home_server: every new picture and video, by itself
```

Two apps can show a picture, and setup decides which one does, so Android never asks:

```mermaid
flowchart LR
    camera -- its preview --> signed{signed in to Immich?}
    signed -- yes --> immich[Immich]
    signed -- not yet --> gallery[Fossify Gallery]
    messages -- a picture --> gallery
    files -- a picture --> gallery
```

> What's deleted in Immich goes into the home's trash too. What's deleted in the gallery stays in the home, so neither the camera nor the home screen leads there.

## Trust

- Installs only what a repo's signed index lists: `entry.jar` signed by the pinned fingerprint, `index-v2.json` matching `entry.json`'s hash, each APK matching its hash in the index.
- The enrol token is the only thing that lets a phone sign up. It works for one phone, from any network, so until it's used, whoever holds it can sign up.
- A new phone finds its home over plain http on the Wi-Fi, where anything can answer to otium.local. So setup shows the home's domain and waits for a yes. Plain http works for that one name only.
- The home forgets the logins once sign-up is done, so setup keeps them in its private storage, never in a backup. Its screen shows them only after the owner's fingerprint or PIN; on a phone without a PIN, not at all. That locks the page, not the files: root can read them. Copies are hidden in Android's preview and cleared after a few minutes.
- When the owner picks another assistant, setup moves the root grant to it.
- Repo URLs, fingerprints and app lists are product constants in `cfg.yml`.

## Limits

- Below Android 17 setup can't restart an app that hangs while it's being signed in. If DAVx5 does, the Ready page says it isn't signed in.
- DAVx5 lets no other app remove its account, so a new code on the same phone installs DAVx5 anew. If it holds changes the home doesn't have yet, setup has it send them first. What can't be sent stays, and the owner decides on the Ready page.

- Android shows a notice of its own for every app setup installs ("Installed by your admin"). An app can't turn that off, not even a device owner.

## Dev phone

A stock Lineage phone, from a laptop over adb (no root, so the sign-ins and root grant are skipped):

```sh
adb install setup.apk
adb shell dpm set-device-owner run.otium.setup/.AdminReceiver
adb shell pm grant run.otium.setup android.permission.WRITE_SECURE_SETTINGS
adb shell "content call --uri content://run.otium.setup.owner --method configure \
  --extra domain:s:example.org --extra enrolToken:s:<token> --extra pairingToken:s:<OpenClaw setup code>"
adb shell am start --activity-clear-task -a run.otium.setup.PROVISION -n run.otium.setup/.MainActivity
adb shell cmd deviceidle whitelist +run.otium.ntfy   # once ntfy is installed; OTIUM's ROM does this itself
```

`--activity-clear-task`, or a setup that's already open only comes to the front and never starts. Rooted debugging must be off: setup takes a code from adb's normal user only.

Without the last line, Android can stop ntfy from starting in the background, and pushes don't arrive.

On the tower there's no power button to press. Over SSH, `sudo otium-phone new-code` makes a code, valid for 10 minutes, and prints the `content call` line with the domain and code filled in. Run that and the `PROVISION` line.

## In a ROM

As a privileged system app on Android 14 or newer, setup names F-Droid as the installer of every app it installs. F-Droid then updates them in the background without asking. The ROM needs:

- **setup's APK from our F-Droid repo in `priv-app`, with its own signature.** Re-signed with the platform key, it could never take an update from the repo.
- **a privileged permission allowlist** for `run.otium.setup`: `INSTALL_PACKAGES`, `CHANGE_CONFIGURATION` (the phone's language, and an app in English while setup signs it in), and `WRITE_SECURE_SETTINGS`, which a laptop grants otherwise.
- **setup allowed to draw over other apps**: `appops set run.otium.setup SYSTEM_ALERT_WINDOW allow`, as root. Without it the owner watches setup fill in each app's login screen. The cover gets out of the way of calls, emergency screens and anything else that comes to the front.
- **F-Droid 2 on the phone before setup runs.** Android records no installer at all if the named one isn't there.
- **F-Droid allowed to install apps**: `appops set org.fdroid.fdroid REQUEST_INSTALL_PACKAGES allow`, as root. Otherwise its background updates do nothing, and its first manual one sends the owner to Settings. Setup can't do it: a privileged app may not change app-ops.
- **Immich exempt from battery saving and allowed to manage media**: `cmd appops set app.alextran.immich MANAGE_MEDIA allow`, as root. Otherwise new photos can take half an hour to leave the phone, and Android asks at every delete.
- **our repo in F-Droid's `additional_repos.json`**, or our own apps, Bitwarden and the browser get no updates.

## Device tests

On an emulator only, API 34 or newer. Name it, or Gradle runs the tests on every phone adb can see:

```sh
export ANDROID_SERIAL=emulator-5554
adb install run.otium.ntfy.apk   # from ../ntfy-android/build/out
./gradlew installLocalDebug && adb shell dpm set-device-owner run.otium.setup/.AdminReceiver
./test-home.sh &                 # a sign-up service and ntfy on this laptop, fresh each time
./gradlew connectedLocalDebugAndroidTest
```

`SignInTest`, `PaperlessTest` and `DavTest` sign the real apps in through their own login screens, and `MercuryAppTest` signs Mercury in. They also need, on the emulator, Element X, Paperless and DAVx5 from f-droid.org, Mercury from `../mercury` and platform's test plug-in, and on the laptop:

```sh
./test-apps.sh &                                              # Matrix and Paperless at a real home's versions; wait for "ready"
../platform/e2e/plugin/app/build.sh plugin.apk && adb install plugin.apk
python3 ../platform/e2e/plugin/web.py 8020 ada web-pass &
```

`LanguageTest` runs only where setup ships in the ROM, and is skipped anywhere else.
