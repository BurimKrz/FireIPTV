# FireIPTV

A live-TV player for Amazon Fire TV. It plays your own M3U playlist or Xtream login; it ships no channels and no TV guide, and nothing uses the internet unless you are watching or press a button.

Made for one Fire TV Stick 4K (2nd gen, Fire OS 8.1) and installed by sideloading, not through the Appstore. Version 1.0.10; what each version changed is in [RELEASES.md](RELEASES.md).

![Home: groups on the left, channels on the right](screenshots/home.png)

| | |
| --- | --- |
| ![A channel playing with the banner shown](screenshots/player.jpg) | ![The channel list at the side of the player](screenshots/side-list.jpg) |
| **Watch.** OK shows the channel, resolution, frame rate and data rate. | **Zap.** Left or Right opens the list without leaving the channel. |
| ![The menu of a channel](screenshots/menu.png) | ![Search results](screenshots/search.png) |
| **Sort.** Hold OK for favourites, your own categories and hiding. | **Search.** Every channel, as you type. |
| ![The QR code on the TV](screenshots/phone-tv.png) | ![The settings screen](screenshots/settings.png) |
| **Use your phone.** Scan a code and type there, with no app to install. | **Settings.** Each row says what it does and what is on now. |

<sub>The channels in these pictures are made up; the video is Big Buck Bunny, © Blender Foundation, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/).</sub>

**Jump to:** [Install](#install) · [First start](#first-start) · [Remote keys](#remote-keys) · [Settings](#settings) · [Control from phone](#control-from-phone) · [Data use](#data-use) · [For development](#for-development)

## Install

Once the app is on the stick, new versions come through **Settings → Updates**. The first install:

1. Install **Downloader** (by AFTVnews) from the Amazon Appstore.
2. On the stick: **Settings → My Fire TV → Developer options → Install unknown apps**, allow Downloader. (No Developer options? **Settings → My Fire TV → About**, click the device name 7 times.)
3. In Downloader, open the APK link from the [latest release](https://github.com/BurimKrz/FireIPTV/releases/latest), e.g. `https://github.com/BurimKrz/FireIPTV/releases/download/v1.0.10/FireIPTV-1.0.10.apk`, and choose **Install**.

The app appears as **FireIPTV** under **Apps**.

## First start

![The welcome screen](screenshots/welcome.png)

Without a playlist, home offers three ways to get one:

- **Add with phone** shows a QR code; you type on the phone (see [Control from phone](#control-from-phone)). The TV goes to the channels by itself.
- **Add with remote** opens the form on the TV.
- **Restore from backup**, after a reinstall, brings back the playlist, favourites, your categories, hidden groups and channels, and settings (see [Backup](#backup)).

The form asks for your provider's Xtream login: **Server** (e.g. `http://provider.com:8080`, `http://` may be left out), **Username** and **Password** (shown as you type, so a typo is easy to spot; **Hide password** masks it). The Xtream API sends live channels only, about 0.7 MB instead of the full list with movies and series. For any other playlist, **Use an M3U link instead** takes a link; a provider's `get.php` link there is read as an Xtream login too.

Typing with the remote is slow; from a PC with adb you can send the provider's `get.php` link, which fills in the login (or an M3U link, which opens the M3U form):

```bash
adb shell "am start -n com.fireiptv.player/.MainActivity --es playlist_url 'http://example.com/get.php?username=...&password=...'"
```

## Remote keys

**Home**

| Key | Does |
| --- | --- |
| Up / Down in the groups column | All channels, Favourites, Recently watched, pinned groups, your categories, the provider's groups |
| OK or Right on a group | Into its channels, on the first one |
| OK on a channel | Plays it |
| Menu (☰) on a channel | Favourite on or off (★) |
| Long-press OK on a channel | Favourites, your categories (✓), **New category…**, **Hide channel**; in Favourites or a category also **Move up** / **Move down**. Adding to or taking out of one closes the menu |
| Menu (☰) on a group or category | Pins it to the top, or unpins it |
| Long-press OK on a group or category | Pin; for a provider's group also **Hide group** (Settings → Groups shows it again); for your own categories also Rename and Delete (press twice) |
| **Playlists** (top right) | Picks which playlist home shows (✓ marks it), **Add playlist…**, or **Edit playlists…** (Settings → Playlists). Search, groups, hidden channels, Account and Backup follow the one picked; a playlist you add is shown right away |
| **Search** (top right) | Searches every channel by name as you type, hidden ones included; case and accents don't matter ("kosove" finds "KOSOVË") |
| Back | One step at a time: from the channels to their group, then to All channels at the top; there, press twice to leave the app |

**Watching**

| Key | Does |
| --- | --- |
| Up / Down, CH+ / CH- | Previous / next channel in the list you came from (hidden channels are skipped) |
| Left / Right | The list at the side; Up/Down and OK pick a channel, Back closes it |
| OK | Shows the banner (name, resolution, frame rate, data rate, the screen's Hz) |
| Menu (☰) | Favourite on or off |
| Play/Pause | Stops the stream (no data used), or starts it again |
| Fast-forward (⏩) | Sleep timer: off, 30, 60, 90 minutes |
| Back | Back to the list, on the channel you watched |

**When a channel fails**

The player retries by itself (three times) and reopens a stream that freezes or stops. If it still can't play, it says why: the channel is offline, the account expired, or all its connections are in use (another device or app is watching on the same login). If the channel has other versions (HD, SD, a [BK] backup), they are listed under the message: Up/Down to choose, OK to play. No internet? It waits and starts again when the connection is back.

After 3 hours without a key press it asks "Still watching?" and stops the stream if nobody answers, so a TV left on doesn't download all night.

## Settings

| Row | Does |
| --- | --- |
| Playlists | Refresh (by itself when the app opens, as often as Playlist refresh says, or when you press it), delete, add, **Edit** (name, Xtream login or M3U link; a new login or link reloads the channels), **Show on home** (the one shown is marked "On home") |
| Playlist refresh | Every day, every 3 days or every week (the default): how old a playlist may get before the app reloads it on opening. Nothing reloads while the app is closed |
| Account | Status, expiry date and connections, from an Xtream provider |
| Groups | Hide groups you never watch; search still finds their channels |
| Hidden channels | Channels you hid one by one; OK shows one again |
| Control from phone | A QR code for a page on your phone: add or edit a playlist, hide groups, put favourites in order. See below |
| Channel start | Fast (starts sooner) or Stable (pauses less on weak Wi-Fi) |
| Channel logos | On (each downloads once, 50 MB cache) or Off (no logo downloads) |
| Match frame rate | On: the screen switches to 50 Hz for 25/50 fps channels and 60 Hz for 30/60 fps, so motion is even (the picture goes black for about a second at each change). Off by default |
| Data used | Today and this month, counted by Fire OS |
| Back up / Restore | See below |
| Updates | Checks GitHub, downloads and installs a new version |
| Log | Crashes, failed channels and automatic retries (links hidden) |

### Backup

**Back up** saves favourites, your categories, hidden groups and channels, pinned groups, settings and the playlist login to **Pictures/FireIPTV-backup.png** on the stick. It is an image (a small card saying "FireIPTV backup") because an image is the only kind of file Fire OS lets the app read again after it was uninstalled; the data rides inside it. The file holds your playlist login, so it stays on the stick.

**Restore** adds the backup to what is there. After a reinstall, use **Restore from backup** on the first screen and allow "photos and media" when asked: the playlist is added, imported, and everything else follows.

### Control from phone

| Playlists | Groups | Favourites |
| --- | --- | --- |
| ![Playlists on the phone page](screenshots/phone-playlists.png) | ![Groups on the phone page](screenshots/phone-groups.png) | ![Favourites on the phone page](screenshots/phone-favourites.png) |

**Settings → Control from phone** shows a QR code; so do **Add with phone** on the first open and **Use my phone** where you add or edit a playlist. Scan it with the phone's camera (the phone must be on the same Wi-Fi as the stick) and a page opens in the phone's browser, with no app to install: **add a playlist** (Xtream login or M3U link) with the phone's keyboard, **edit a playlist** or pick the one on the home screen, **hide or show groups** (with a search box), and **put favourites in order** by dragging them. Every change shows on the TV at once.

The page is served by the stick itself, on your home network only, from the moment the code is shown until the app goes to the background. The link carries a key that changes each time the app is started afresh, so an old link stops working. Saved passwords and M3U links are never sent to the phone. Nothing goes over the internet.

## Data use

Measured with an Xtream provider (MPEG-TS):

| What | Data |
| --- | --- |
| Watching HD | about 1.1 GB per hour |
| Watching SD | about 0.7 GB per hour |
| Opening a channel | 2–3 MB extra at the start |
| Refreshing the playlist, when the app opens (every day, 3 days or week, as set) or when you press Refresh | about 0.7 MB |
| A channel logo, the first time | about 25 KB |
| Update check, at most once a day when the app opens | a few KB |
| Home, Settings, stopped, in the background | nothing |

Video is almost all of it: choosing a channel's SD version is the one setting that changes the total much.

## Left out on purpose

TV guide (EPG), catch-up, movies and series, parental PIN (hide groups instead), background refresh, audio track choice, picture zoom.

---

## For development

**Build.** JDK 17 and the Android SDK (platform 37.2, build-tools 37); `local.properties` with `sdk.dir=...`.

```bash
./gradlew assembleStableDebug                    # FireIPTV, debug build (~22 MB, debug key)
./gradlew assembleBetaDebug                      # FireIPTV Beta, debug build
./gradlew assembleStableRelease                  # release build (~3.7 MB, R8, release key)
./gradlew :core:parser:test lintDebug :app:lintStableDebug :app:lintBetaDebug   # JVM tests and lint, as CI runs them
./gradlew connectedDebugAndroidTest              # database, import, player tests on an emulator
emulator -avd FireOS8_API30_TV &                 # Android TV API 30 = Fire OS 8
```

Debug and release builds have different keys: switching a device between them needs an uninstall (Back up first). Public test playlist: `https://iptv-org.github.io/iptv/index.m3u`.

**Release key.** `~/.android/fireiptv-release.jks`, with its path and passwords as `fireiptv.*` lines in `~/.gradle/gradle.properties`. Keep a copy off this PC: without it, no update can install over the app on the TV.

**Two apps.** The `stable` and `beta` flavors build FireIPTV (`com.fireiptv.player`) and FireIPTV Beta (`com.fireiptv.player.beta`, BETA badge, its own data, settings and backup file). They install side by side; Beta's Restore can also read FireIPTV's backup. `AppEdition` tells the code which one is running.

**Branches and releases.** New work goes on `Beta` and ships as FireIPTV Beta first. Once it works on the TV, raise `appVersion` in `app/build.gradle.kts`, bring `main` and `dev` up to `Beta`, then `git tag v<version> && git push origin v<version>`. CI (`.github/workflows/ci.yml`) builds, lints and tests every push to `dev` and `Beta` and every pull request. `release.yml` builds the signed APK from four secrets (`FIREIPTV_KEYSTORE_BASE64`, `FIREIPTV_KEYSTORE_PASSWORD`, `FIREIPTV_KEY_ALIAS`, `FIREIPTV_KEY_PASSWORD`) and publishes `FireIPTV-<version>.apk`; the app finds it. "base64: invalid input" means the first secret was pasted wrong.

A beta release: raise `betaVersion` (`1.1.0-beta.N`) on `Beta`, then tag `v<betaVersion>`. `release.yml` builds the beta flavor and publishes `FireIPTV-Beta-<version>.apk` as a GitHub pre-release. FireIPTV only reads GitHub's "latest" release, which is never a pre-release; FireIPTV Beta reads only pre-releases.

**MP2 audio** comes from a prebuilt FFmpeg decoder in `core/ffmpeg/src/main/jniLibs`; rebuild it with `tools/build-ffmpeg.sh` only after a Media3 update (see `core/ffmpeg/README.md`).

| Module | Holds |
| --- | --- |
| `:app` | Activity, navigation, manifest, Baseline Profile |
| `:feature:browse` | Home, search, long-press menus |
| `:feature:player` | Full-screen player, zapping, banner, other versions on failure |
| `:feature:settings` | Settings screens, add playlist, backup and restore buttons |
| `:core:data` | Room database, M3U and Xtream import, repositories, backup, updates |
| `:core:parser` | Streaming M3U parser |
| `:core:player` | ExoPlayer setup, retries, stall and freeze watchdogs |
| `:core:ffmpeg` | MP2 audio decoder |
| `:core:log` | The on-device log behind Settings → Log |
| `:core:ui` | TV theme, logos, focus helpers |
