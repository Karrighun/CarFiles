# Changelog

All notable changes to CarFiles. Downloads are on the [Releases](https://github.com/Karrighun/CarFiles/releases) page.

## [0.24.2] — 2026-12-27 · Updates survive a bad connection

**Fixed**

- An update could fail at 99% when the connection dropped. The download now waits for the network and continues from the same place.
- What is already downloaded is kept, so the next tap continues it.

**Changed**

- Every downloaded file is checked before installation.
- **CarFiles Setup 1.8** has the same fix. If the update button in an older version keeps failing, download Setup once and update with it.

## [0.24.1] — 2026-12-25 · Android Auto sees CarFiles on more phones

**Fixed**

- On many phones with Android 14 and newer CarFiles was installed but missing in Android Auto. **CarFiles Setup 1.7** checks the phone and fixes it in three guided steps. No other apps are needed.
- Updates on such phones go through CarFiles Setup, so CarFiles stays visible in the car.

**Changed**

- If Android Auto does not see CarFiles, the app says so at the top of its screen, with a **Fix** button.
- A shorter install guide, with the phones and settings that do not work.

## [0.24.0] — 2026-12-25 · Plays almost any file

**Fixed**

- MKV films that did not play now do: 10-bit H.264 / H.265, MPEG-2 and DivX 3.
- Films with AC3 / DTS sound are no longer silent in the phone viewer.
- A photo that cannot be opened says so.

**Added**

- Many more formats. Video: WMV, FLV, M2TS, MPG, VOB, OGV, RealVideo, ProRes. Music: WMA, AIFF, APE, WavPack, TTA, CAF, DTS. Photos: HEIC, AVIF, BMP, DNG.
- A video without a thumbnail shows its name.

The app is larger now (29 MB). The new formats need a 64-bit phone.

## [0.23.1] — 2026-12-25 · Voice package and install check

**Fixed**

- The voice package downloads again.
- CarFiles and CarFiles Setup now check whether Android Auto will really show the app; if not, they give steps for your phone model.

**Added**

- App version on the main phone screen, voice package version in the voice assistant card.
- CarFiles Setup 1.6.

## [0.23.0] — 2026-12-25 · Fits every car screen

**Changed**

- Next to a navigator CarFiles now uses its whole half of the car screen instead of a narrow strip.
- Buttons, tiles and text adapt to the screen, from small head units to large and portrait ones.
- The app starts faster.

**Fixed**

- Online cinema pages fit into half of the screen, nothing is cut off on the right.
- Page buttons no longer disappear past the edge of a narrow screen.
- A long scroll gesture no longer stops halfway.

## [0.22.0] — 2026-12-22 · Required update

**Changed**

- Earlier versions no longer work: CarFiles asks to update to 0.22.0. Settings and signed-in sites are kept.
- Keys of the old format (CF01, CF03, CF12) are no longer accepted.
- The installation guide in the app now leads to CarFiles Setup, which does everything itself.
- The Telegram and MAX buttons now say «новости и поддержка».

**Fixed**

- Diagnostics no longer says «последняя версия» when there is no connection to the server.

## [0.21.1] — 2026-12-22 · Voice navigation inside sections, new logo

**Added**

- The voice assistant opens folders and files inside the open section: «включи видео из папки отпуск», «открой вторую папку», «включи второе видео». It looks at what is on the screen first, then at the phone, the selected folder and USB drives.
- «Листай вниз / вверх»; on YouTube, Rutube and in the browser «найди …» searches the site, and links and buttons on a page open by their name.
- «Дальше / предыдущее» in the photo viewer; pause and rewind for a video on a web page.

**Changed**

- New CarFiles logo in the app, on the car screen and in CarFiles Setup.

**Fixed**

- The beginning of a phrase is no longer cut off, and a pause in the middle of a phrase no longer ends it.
- A poorly heard short word no longer starts a random song.
- CarFiles Setup 1.5: without a connection the installer no longer calls the installed version the latest; it says there is no connection and offers to retry.

## [0.20.3] — 2026-12-21 · The installer removes itself

**Changed**

- CarFiles Setup 1.3: after installing or updating, one button opens CarFiles and asks Android to remove the installer — it is no longer needed, CarFiles installs its own updates.
- CarFiles shows «Удалить установщик» while the installer is still on the phone.

## [0.20.2] — 2026-12-21 · Official Telegram and MAX logos

**Changed**

- Official Telegram and MAX logos on the bot buttons in CarFiles and in CarFiles Setup 1.2.

## [0.20.1] — 2026-12-21 · More accurate voice commands

**Changed**

- Second, vocabulary-restricted recognition pass (command words + phone file/folder names), used only for an explicit command whose object wasn't understood.
- A phrase must start with a command word; ordinary speech is never executed.

## [0.20.0] — 2026-12-21 · Voice assistant

**Added**

- **Offline Russian voice assistant**: 🎤 on the car screen or the wake phrase «Привет, плеер»; sections, services, files by name or number, folders, player, volume, fullscreen, several commands in one sentence.
- **Car microphone by default**, phone microphone as fallback; choice in the phone app.
- Offline voice pack downloaded once on demand and verified; the APK stays ~6.5 MB.

## [0.19.0] — 2026-12-21 · Keys made for your phone

**Added**

- **Per-phone keys from the bot**: a key is bound to your CarFiles ID and end date and is checked offline in the app. Keys made for another phone are refused.

**Changed**

- Pool keys (`CF01/03/12`) already handed out keep working; bots stop issuing them.

## [0.18.0] — 2026-12-21 · Client ID and one-tap activation from the bot

**Added**

- Per-install **client ID** (`CF-XXXX-XXXX`) in the activation card and the error log.
- **Telegram / MAX** buttons open the bot with the ID attached; bot links come from `latest.json`.
- **One-tap activation**: the bot's *Activate* link (`https://…/a/<key>`) opens CarFiles and activates the key.
- **CarFiles Setup 1.1**: shows the installed version, offers *Update*, Telegram / MAX buttons.

## [0.17.0] — 2026-12-20 · Update in two taps

**Added**

- **Update from inside CarFiles**: download, verify (package, version, signing key) and open Android's installer with the *installed from Google Play* mark, like KingInstaller. One-time "allow installs from CarFiles".
- Fallbacks: manual download, one-tap hand-off to KingInstaller, a hint when an update did not install; the event log records the installer of each version.

**Known limits**

- Google Play Protect may refuse a Play-marked install of an app it has not seen (same as KingInstaller).

## [0.16.1] — 2026-12-20 · Access date fix

**Fixed**

- Corrected an internal access date by one day. Use 0.16.1 instead of 0.16.0.

## [0.16.0] — 2026-12-20 · Update notices

**Added**

- **Update notices** on the phone (what's new, *Download update*, *How to update*, *Later*) and a badge on the car screen.
- **Required updates**: after a grace period (30 days by default) an outdated version stops working until the new one is installed; works offline from the last saved answer, never blocks when the server is unreachable.

## [0.15.0] — 2026-12-17 · Error log you can send to support

**Added**

- **Error log**: *Send log* / *Save to Downloads* in Diagnostics. One text file with versions, access state (no key), car connection timeline, event log, crashes with stack traces, Android exit reasons (including ANR traces) and the app's logcat.

**Changed**

- Demo time is shown as *“N min left of 30”*.

## [0.14.1] — 2026-12-17 · Shorter demo texts, install guide

**Added**

- **Install guide screen** on the phone: official download sources for each part and step-by-step setup.

**Changed**

- Shorter activation card: status line, full-version features as chips, where to get a key.
- *Demo is over for today* on the car screen is highlighted in amber.

## [0.14.0] — 2026-12-17 · Free demo mode (30 minutes a day)

**Added**

- **Free demo mode** — without a key, phone videos, music, photos, USB drives and folders work on the car screen for **30 minutes a day** (resets at midnight, phone time). The car screen shows the time left; when it runs out, playback stops and the car screen explains where to get a key.
- **Paid sections stay visible in the demo** — online cinemas, YouTube, Rutube, VK Video, the browser and screen mirroring show a 🔒 badge and open a *Full version* page.

**Changed**

- An expired key falls back to the demo instead of locking the car screen.
- Screen mirroring and the phone YouTube player require an active key.

## [0.13.0] — 2026-12-17 · Security hardening, new private signing key, new design

**Added**

- **New app icon and design** — blue glass theme on the phone and the car screen, own glossy icons for Video, Music, Photo, USB, Folder, Browser and Cast, drawn icons for the player controls.
- **Tamper protection** — the app checks its own signing certificate; a modified or re-signed copy shows *“This copy of CarFiles has been modified”* and cannot be activated.

**Changed**

- **New release signing key.** 0.13.0 installs over 0.12.x as a normal update and the activation is kept; builds signed with the old key can no longer be installed over it.
- **Car connection allow-list** — only Android Auto and Android Automotive (Google-signed hosts) may connect to the car service. Before, any app on the phone could bind to it.
- **Screen-mirroring frame server** is reachable only from the phone itself. The phone screen is no longer reachable from other devices on the same Wi-Fi network.

## [0.12.0] — 2026-12-17 · Online-cinema sign-in, tabbed browser, YouTube 1080p

**Added**

- **Tabbed browser** — up to 8 tabs, address bar with `.ru` / `.com` / `/` / `:` keys, tab list with switch / close / new tab; tabs are restored after restart.
- **Sign-in pop-ups** (Sber ID, VK ID, MTS ID and similar `window.open` flows) open on top of the page; *Back* closes them.
- **YouTube quality** — the best available quality up to 1080p is selected automatically (YouTube used to pick 360p in the small car window).

**Fixed**

- **ivi sign-in** — the on-screen *Enter* key submitted the form directly and ivi reloaded the page, losing the sign-in dialog. *Enter* now presses the site’s own *Continue / Sign in / Get code* button.
- **On-screen keyboard covered the input field** on short car screens. The keyboard now sits below the page, the focused field scrolls into view and its current text is shown above the keys.

**Changed**

- Numeric layout is a single row; letter layouts no longer include a digit row (use **123**).

## [0.11.0] — 2026-12-16 · Activation keys

**Added**

- **Activation keys** for 1, 3 and 12 months (`CF01-…`, `CF03-…`, `CF12-…`). Without a valid key the phone shows only the key card and the car screen shows *“Activation key required”*.
- A new key entered before expiry extends the current term. Lower-case input, dashes, spaces and look-alike Cyrillic letters are accepted.
- When the term ends the car screen closes the player within 5 seconds and shows *“Your key has expired”*.

**Changed**

- Diagnostics screen shows the key expiry date.

## [0.10.0] — 2026-12-16 · Pinned player controls, true fullscreen, next-to-navigator mode, FFmpeg audio

**Added**

- **Next-to-navigator mode** (Weather category): CarFiles no longer takes the navigation slot, so Yandex Navigator / Google Maps keep guiding and Android Auto shows their card next to CarFiles on wide screens.
- **FFmpeg audio decoder** — AC3, E-AC3, DTS, TrueHD, FLAC, ALAC and others; MKV films with AC3/DTS sound are no longer silent.
- **VK Video** tile with logo.

**Fixed**

- Unsupported files show a clear message and the player skips to the next file after 2 seconds.

**Changed**

- **Player controls are always visible** (top: Back, Fullscreen; bottom: ⏮ −15 ⏯ +15 ⏭ and time); in fullscreen everything is hidden and the video fills the whole app area.
- The web-map half-screen mode was removed.
- USB section opens without any permission prompts.

## [0.9.0] — 2026-12-15 · Online cinemas, on-page keyboard, service logos

**Added**

- **Online cinemas** on the home screen: Kinopoisk, ivi, Okko, Start, Premier, Wink, KION — full sites with sign-in by phone number and SMS code.
- **On-page keyboard** (digits, Russian, English) that types straight into the selected field of the site.
- **Widevine DRM** enabled for cinema sites only; desktop / mobile site toggle per service.
- Official service logos and Material Symbols section icons; Widevine level in Diagnostics.

## [0.8.0] — 2026-12-15 · Fullscreen, USB drives, smaller app

**Added**

- **USB drives** connected to the phone (USB-C / OTG): video, photo and music sections, live attach / detach.
- Fullscreen toggle for the player.

**Changed**

- **APK size 14.8 MB → 2.3 MB**
- 60 Hz virtual display request, lazy folder lists, pressed-state feedback on buttons.

## [0.7.2] — 2026-12-15 · Single full-screen build for KingInstaller

**Added**

- Step-by-step KingInstaller guide on the phone, install-source check in Diagnostics.

**Changed**

- The audio-catalog fallback from 0.7.1 was removed — one build, installed with KingInstaller so Android Auto treats it as installed from Google Play.

## [0.7.1] — 2026-12-14 · Audio catalog fallback

**Added**

- Audio catalog (media category) as a fallback entry so CarFiles is always visible in Android Auto.

**Fixed**

- Root cause found for 0.7.0 not appearing in Android Auto: the *Unknown sources* switch covers only media apps; such apps must be recorded as installed from Google Play.

## [0.7.0] — 2026-12-13 · Touch UI on the car screen, works while driving

**Added**

- **Car-screen UI**: Video, Music, Photo, Folder, YouTube, Rutube, Browser and phone-screen mirroring tiles; full-screen player with queue; photo viewer; own on-screen keyboard.
- Car-screen preview on the phone.

**Fixed**

- Picture on the car screen (0.6.0 showed only sound): Android Auto never opened the car screen.
- Stutter with a locked phone (wake lock), steering-wheel buttons after reconnect, layout on 1920×720 and 800×480 screens.

**Changed**

- The audio media browser was removed; Android Auto now opens the CarFiles screen directly.

## [0.6.0] — 2026-12-03 · Standalone player on the car screen

**Added**

- Video and music from the phone play on the car screen without screen mirroring; folder queue, steering-wheel buttons.

**Changed**

- Screen mirroring became an optional mode.

## [0.5.1] — 2026-12-03 · Car renderer crash fix, stable signing

**Added**

- Stable signing key in CI so updates install over previous versions.

**Fixed**

- Crash when the car screen was recreated (render thread interrupt).
- Unreliable fallback output removed.

## [0.5.0] — 2026-11-02 · Output through Car App Library

**Added**

- Picture output on the car screen; visible-area handling; *Car connected* notification; diagnostics log.

**Changed**

- The old `CarActivityService` path (no longer called by Android Auto) was removed.

## [0.4.0] — 2026-11-01 · Mirroring and UI rework

**Added**

- MJPEG stream with heartbeat, first-frame watchdog.

**Fixed**

- Lost last frame, busy port 8787 after quick restart, stalled clients blocking the stream.

**Changed**

- New phone UI.
