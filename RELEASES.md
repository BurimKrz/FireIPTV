# FireIPTV release history

The stable app is at 1.0.10 (2026-12-30), the Beta app at 1.1.0-beta.9 (2026-12-26), which runs the code of 1.0.8.

- **FireIPTV** (stable): 16 releases, from 0.2.0 on 2026-11-06 to 1.0.10. The first build (0.1, 2026-10-23) was never tagged.
- **FireIPTV Beta**: a second app installed next to stable, with its own updates and backup. Changes are tried there first and go to stable once they work on the TV.

## Stable releases

| Date | Version | What changed |
| --- | --- | --- |
| 2026-12-30 | 1.0.10 | Control from phone shows only the QR code and the steps to scan it; the TV's address is no longer written on the screen. |
| 2026-12-30 | 1.0.9 | The home buttons keep their place during a refresh or when an update is available. A picture that gets stuck again later in a long session reopens the channel again. Settings → Log records pauses that end by themselves. |
| 2026-12-26 | 1.0.8 | Without a playlist the app opens on home with a welcome: Add with phone, Add with remote or Restore from backup. Use my phone on the add and edit screens. The phone page edits playlists and picks the one on home. |
| 2026-12-13 | 1.0.7 | A playlist refresh is read into memory on a low-priority thread and saved in one transaction, so the app opens faster on slower TVs. A list that comes back unchanged isn't written again. |
| 2026-12-05 | 1.0.6 | Control from phone keeps working on every screen until the app goes to the background, and the TV shows a notice for each change made on the phone. The refresh on app open only reloads the playlist on home. |
| 2026-12-05 | 1.0.5 | Settings → Playlist refresh (every day, 3 days or week). Settings → Control from phone: a QR code opens a page on the phone to add playlists, hide groups and order favourites. |
| 2026-11-29 | 1.0.4 | Hide channel no longer crashes on a list's last channel. Hide group in the group menu. The password shows as you type. Channel menus close after a change. Weekly playlist refresh. |
| 2026-11-28 | 1.0.3 | Settings → Match frame rate (off by default). Steadier TS channels (the beta.7 fix). Hold OK in the player's side list. Backup keeps Match frame rate. No channel numbers. |
| 2026-11-20 | 1.0.2 | Home navigation: entering a group lands on its first channel, and Back goes up one step at a time. |
| 2026-11-19 | 1.0.1 | Hotfix: editing playlists, and no playlist name on home. |
| 2026-11-19 | 1.0.0 | A failed channel lists its other versions (HD/FHD/SD). A clear error when the account's connections are full. Hide single channels. Move up/down in Favourites and categories. Backup and restore as a PNG in Pictures/. Several playlists. Xtream login first when adding a playlist. New icon. |
| 2026-11-14 | 0.4.0 | Uses less data: "Still watching?", sleep timer, data counter and stream info. The player recovers when a stream stops or the picture freezes (0.3.1 was skipped; its freeze fix is in this release). |
| 2026-11-06 | 0.3.0 | Your own categories and pinned categories. A side channel list in the player. Settings → Log. "Refreshed N days ago" on home. Press Back twice to exit. |
| 2026-11-06 | 0.2.1 | Settings shows when updates were last checked. |
| 2026-11-06 | 0.2.0 | Updates from GitHub releases. MP2 audio through FFmpeg. The player catches stalls after playback starts. |
| 2026-10-23 | 0.1 (untagged) | First build: live TV player, favourites, recents, search, channel logos, hidden groups, account details, offline recovery. |

## Beta releases

Movies (beta.1–beta.4) and a built-in VLC player (beta.3–beta.4) were tried and dropped; beta.5 started over without them. That code is kept at tag `v1.1.0-beta.4`.

| Date | Version | What changed | In stable |
| --- | --- | --- | --- |
| 2026-12-26 | 1.1.0-beta.9 | Without a playlist the app opens on home with a welcome: Add with phone, Add with remote or Restore from backup. Use my phone on the add and edit screens. The phone page edits playlists and picks the one on home. | 1.0.8 |
| 2026-12-10 | 1.1.0-beta.8 | A playlist refresh is read into memory on a low-priority thread and saved in one transaction (home queries per refresh: 68 → 1). A list that comes back unchanged isn't written again. | 1.0.7 |
| 2026-11-26 | 1.1.0-beta.7 | TS channels give the decoder one sample per H.264 picture (header-only samples are joined to their picture). This fixed the stutter on the Sony TV. | 1.0.3 |
| 2026-11-26 | 1.1.0-beta.6 | Settings → Match frame rate (off by default) turns the 50/60 Hz switching on. | 1.0.3 |
| 2026-11-26 | 1.1.0-beta.5 | Rebuilt without movies or VLC: the screen switches to 50 Hz for 25/50 fps channels and 60 Hz for 30/60 fps. A database from the movie betas (v9) goes back to v7. | 1.0.3 |
| 2026-11-26 | 1.1.0-beta.4 | First try at 50/60 Hz screen switching. | Dropped |
| 2026-11-22 | 1.1.0-beta.3 | Settings → Channel player can play channels in a built-in VLC (libVLC, Yadif 2x deinterlacing). | Dropped |
| 2026-11-22 | 1.1.0-beta.2 | Browse movies and a movie player. Settings → Channel player can hand channels to another installed player (e.g. VLC). No channel numbers. Hold OK in the player's side list. | Partly (1.0.3) |
| 2026-11-20 | 1.1.0-beta.1 | First Beta app: a second app from a beta flavor, with its own updates and backup. | – |

## Problems and fixes

| Fixed in | Problem | Cause | Fix |
| --- | --- | --- | --- |
| 1.0.9 | During a playlist refresh with an update available, the Settings button on home was pushed to the right and squeezed. | The status texts took their full width first and the buttons got what was left. | The status texts share the room the buttons leave and are cut short; "Updating…" replaces "Refreshed…" during a refresh. |
| 1.0.9 (not confirmed on the Sony) | In long sessions on the Sony TV some channels freeze until you change channel and come back. | Not confirmed. Found so far: a stuck picture reopened the channel only once per channel change, then showed an error. | That reopen is available again after 30 s of steady playback. Pauses that end by themselves are logged, to find any other cause. |
| 1.0.7 (beta.8) | The Sony TV was slow to open the app and channels barely played (the stick was fine). | The refresh on app open saved channels in 1,000-channel batches: home recounted its groups ~68 times per refresh and the search index was rewritten ~4 times per channel. | The list is read into memory on a low-priority thread and saved in one transaction; an unchanged list isn't written. A 30k-channel refresh went from 3.0 s to 1.7 s. Confirmed on the Sony. |
| 1.0.6 | Control from phone stopped once you left its screen, and the refresh on app open could stall. | The phone server only ran while its screen was open; expired playlists kept for later were reloaded off home. | The phone server runs on every screen until the app goes to the background. The refresh on open only reloads the playlist on home. |
| 1.0.4 | Hiding the last channel in a list crashed the app and reopened it on All channels. | Focus pointed past the end of the list. | Focus moves to the channel above, or to the groups when none is left. |
| 1.0.4 | The Fire TV keyboard hid the password while typing it. | The field was a masked password field. | The password shows by default in a plain text field; Hide password masks it. |
| 1.0.3 (beta.7) | Some TS channels stuttered on the Sony TV (21 fps instead of 25), even at 50 Hz. Built-in VLC (93–101 MB) and 50/60 Hz switching (~1 s black) didn't fix it. | Media3 cut each H.264 picture into two decoder samples with the same timestamp, one of them headers only. The stick's decoder copes; the Sony's drops ~1 picture in 6. | A wrapper joins each header-only sample to its picture: one sample per picture, 40 ms apart (`LiveTsExtractors.kt`). Match frame rate stays as an option, off by default. Confirmed on the Sony. |
| 1.0.1 | Playlists couldn't be edited, and a long playlist name pushed the home buttons off screen. | No edit screen; the name sat in the home header. | Edit playlist in Settings and on home; the header shows only the wordmark. |
| 1.0.0 | A reinstalled app couldn't read its old backup. | Android 11 lets a reinstalled app read back only images. | The backup is Pictures/FireIPTV-backup.png, with the data inside the image. |
| 1.0.0 | A channel cut by the provider gave an unclear error. | The account allows 1 connection and another device was using it. | The error says another device or app is probably using the login; a failed channel also lists its other versions. |
| 0.4.0 | Channels froze on the last picture on the stick. | The provider ended the stream, or data only trickled in, while the player still said "playing". | The channel reopens when the stream ends, the picture stands still for 6 s, or data only trickles in (3 retries, then an error). |
| 0.2.0 | No sound on most Albanian channels (Klan, Top Channel). | They use MP2 audio and the Fire TV has no MP2 decoder. | An FFmpeg MP2 decoder in the app (`core/ffmpeg`), used only for audio the device can't play. |
| Not fixed (provider) | Top Channel shows one picture, then spins. | It's sent as 1080i coded in separate fields with no keyframes; it fails in Televizo too. | Nothing to fix in the app. |
