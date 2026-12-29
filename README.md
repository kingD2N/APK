# APK

YouTube and YouTube Music patched with [Morphe](https://github.com/MorpheApp), built for rooted devices. No MicroG needed.

Grab the APKs from [Releases](../../releases/latest).

## What you get

- **YouTube** and **YouTube Music**, arm64-v8a only, in one release
- `MicroG support` (formerly `GmsCore support`) and `Custom branding` are left out, so the package name, icon and app name stay stock. The build fails if the package name changes anyway
- Settings entry shows up as **Morphe (Patch By kingD2N)**
- The APKs keep Google's original signature, so your account stays signed in across updates
- Play Store doesn't see them as outdated: the version code is set to the maximum, so it never offers the stock app as an update over them

## Installing

**Recommended — `MorpheMount.zip` (all-in-one, no CorePatch).** One KernelSU-Next/Magisk module that contains both patched APKs **and** the official stock APKs of the same versions, and mounts the patched ones over the stock apps. The stock apps are installed normally, so their Google signature is what the system records — login works without MicroG and **no signature or digest verification has to be disabled** (no CorePatch / Patch Inti N).

Flash `MorpheMount.zip` once in KernelSU-Next (or Magisk). Nothing to install first:

- A mount only works over the exact same stock version. If YouTube / YouTube Music is missing, another version (Play Store updates it to its newest) or a Play Store split install, the module installs the matching stock APK itself, keeping data and login, then mounts the Morphe APK over it.
- This check runs again at every boot and with the module's **Action** button, so a Play Store update is undone by itself. On Android 14+ the stock is installed with update ownership, so Play Store asks before updating it.
- The update notifier and the default settings start from the app's `Application.onCreate` as well, because a mounted APK's own manifest entries (content providers) are unknown to the system.
- Play Store doesn't see the two apps: the module bundles [zygisk-detach](https://github.com/j-hc/zygisk-detach) (j-hc, Apache-2.0, unmodified binaries) and detaches YouTube and YouTube Music, so Play Store shows no "Update available" for them and doesn't update the stock apps under the mount. Needs Zygisk: Magisk with Zygisk on, or KernelSU with a Zygisk module (ZygiskNext / ReZygisk / NeoZygisk); reboot after flashing. If zygisk-detach is already installed on its own, the module only adds the two apps to its list. Removing the module gives them back to Play Store.
- KernelSU / Magisk show a module update when a new release is out (`updateJson`). Mount log: `/data/adb/morphe/mount.log`. Removing the module unmounts and deletes `/data/adb/morphe`; the stock apps stay.

The module scripts are in [`mount/`](mount); the release job bundles the patched and stock APKs into `MorpheMount.zip`.

**Alternative — install the APK directly.** Possible, but the patched APK carries Google's signature over modified contents, so the device must have signature/digest verification off (CorePatch or similar) to accept it.

### Play Store

The Morphe patch **Disable Play Store updates** sets the version code to 2147483647. Play Store then treats the installed app as newer than anything it has, so it shows no update and auto-update leaves it alone. The app itself still reads its real version code. Builds from this repo all carry the same version code, so they install over each other normally.

Going back to the stock app needs an uninstall of the updates (or downgrade allowed in CorePatch). To build without it, untick `disable_play_store_updates` when starting the workflow by hand.

## Default settings

On the first run after a fresh install, kingD2N's exported Morphe settings are applied as the defaults — YouTube and YouTube Music each get their own set. It uses Morphe's own `Setting.importFromJSON`, which is a full replace, so it runs **only once** (a marker in a separate preferences store is set after it succeeds) and never touches settings again, keeping any changes you make later. Clearing the app's data brings the defaults back.

The patch is in [`defaults/`](defaults), mirroring the update notifier: a patch bundles the settings JSON per app (`patches/src/main/resources/defaults/`) and adds a content provider that schedules the import a few seconds after the app starts (so Morphe's settings are loaded first). The workflow builds `kingd2n-defaults.mpp` and applies it to both apps. To change the defaults, export your settings from the app (Morphe settings → copy/export), drop them into the matching JSON, and push.
- `Spoof video streams` is off by default in YouTube Music. Since December 2026 YouTube cuts the visionOS client after about a minute, and mounted over the stock app the real Google Play services make spoofing unnecessary. Installs that still use the visionOS client get it turned off once; turn it on again under Morphe > Advanced and it stays on.

## Update notifications

Both apps check this repo for new builds by themselves. A few seconds after the app is opened (and every 3 hours while it stays open) they read the latest release; when it has a newer build of that app, a dialog shows the installed and the new version:

- **Open release** opens the release page to download the APK
- **Later** leaves a notification and asks again the next day
- **Skip this version** stays quiet until the build after it

To check by hand: Morphe settings (in the app's Settings) → **Check for updates** at the top. It shows the installed build and checks the latest release right away; if there is no newer build it says so.

Only a newer app version, or the same version with newer Morphe patches, counts as an update. The texts are in Indonesian when the app language is Indonesian.

The check reads `update.json`, which every release carries (`https://github.com/kingD2N/APK/releases/latest/download/update.json`), so it doesn't touch the GitHub API rate limit.

### Source

The notifier is a Morphe patch of its own, in [`updater/`](updater):

- `patches/.../UpdateNotifierPatch.kt`: the patch "Update notifier". It adds a content provider to the manifest, so it starts with the app without hooking any app code, and writes the repo and the APK file name into the extension. Options: `repository` (default `kingD2N/APK`) and `releaseAsset`.
- `extensions/updater/.../UpdateChecker.java`: the check, the dialog and the notification. `Releases.java` reads the release and decides what is an update.

The workflow builds it (`./gradlew :patches:buildAndroid`) and patches each app with both bundles. A change in `updater/` rebuilds the APKs on the next run even if the app and patch versions stay the same.

## Builds

`.github/workflows/morphe-root.yml` grabs the latest Morphe CLI and patches (stable channel), picks the newest app version those patches support and patches it.

The stock APK is tried from APKMirror, Uptodown, archive.org, APKPure and Google Play, in that order. Only a full APK signed by Google is used. If the newest supported version isn't up anywhere yet, the build stops instead of falling back to an older one. Google Play needs the `GPLAY_EMAIL` and `GPLAY_AAS_TOKEN` secrets; without them that source is skipped.

SHA-256 checksums are listed in each release's notes and in its `update.json`.

It runs every day at 19:17 UTC with: stable patches, experimental versions included, arm64-v8a, Google's signature, Play Store updates off. If nothing changed since the last release it skips the build. You can also start it by hand from the Actions tab and choose the app, patch channel, version, or a direct APK link.

## Gboard (ingres ROM)

`.github/workflows/gboard-ingres.yml` builds the Gboard that the ingres EvoX ROM ships in place of the stock Gboard:

- [Gboard Patches](https://github.com/jasonwu1994/Gboard-patches) (all default patches except `Package Rename`, so the package stays `com.google.android.inputmethod.latin`)
- **Ingres default settings**, a patch of its own in [`gboard/`](gboard): the Gboard Patches backup in `gboard/patches/src/main/resources/gboard/ingres-defaults.json` is restored the first time Gboard starts with empty Gboard Patches settings. Settings the user already made are never overwritten; clearing Gboard's data brings the defaults back. Secrets of the original backup (FTP password and anonymous access, web clipboard tokens and pairing codes, the selected theme pack) were left out. The extra section `ingresGboardSettings` holds 21 of Gboard's own settings (theme "system auto: dark", key borders, rounded keys, toolbar, auto-correction off, glide typing off, voice key off, clipboard on, translate auto→en), taken from a Gboard data backup (`settings/default_preferences.json`); each key is written only when Gboard does not have it yet. Personal data of that backup (typing history, personal dictionary, emoji history, blocked words, custom theme image) is not included.

To change the defaults, export a backup from Gboard Patches (Backup & Restore), remove the secrets above and replace `ingres-defaults.json` (keep the `ingresGboardSettings` section, or rebuild it from the `settings/default_preferences.json` of a Gboard data backup with only real settings, no timestamps or counters). A push to `gboard/` starts a new build.

The APK goes to the fixed release tag [`gboard-ingres`](../../releases/tag/gboard-ingres) (`Gboard-ingres.apk`, its `.sha256` and `info.json`). That release is never marked as latest, so the YouTube update notifier keeps reading the YouTube releases. With `signature=original` the APK keeps Google's signature: it works as a system app in the ROM, or over the stock Gboard with CorePatch.
