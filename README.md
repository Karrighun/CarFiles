<div align="center">

<img src="assets/icon.png" width="128" alt="CarFiles icon">

# CarFiles 🚗

> A full-screen media centre for Android Auto: phone videos, music, photos, USB drives, YouTube, Rutube, VK Video, online cinemas, a web browser and a voice assistant — right on the car screen.

[![Release](https://img.shields.io/github/v/release/Karrighun/CarFiles?color=blue&style=flat-square)](https://github.com/Karrighun/CarFiles/releases/latest)
[![Android](https://img.shields.io/badge/Android-11%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#-requirements)
[![Android Auto](https://img.shields.io/badge/Android%20Auto-supported-4285F4?style=flat-square&logo=androidauto&logoColor=white)](#-installation)
[![License](https://img.shields.io/badge/License-Proprietary-lightgrey?style=flat-square)](#-license)

[Download](#-download) • [Features](#-features) • [Screenshots](#-screenshots) • [Install](#-installation) • [Activation](#-activation) • [FAQ](#-faq) • [Changelog](CHANGELOG.md)

</div>

* * *

**CarFiles** turns the Android Auto screen into a real media player. On its own, Android Auto lets apps show only lists and buttons and play music; video, photos, web sites and online cinemas are not available in the car. CarFiles brings them to the car screen — **while parked and while driving**, with the phone locked in a pocket. No root, no changes to the head unit.

> [!NOTE]
> This repository is the public home of CarFiles: downloads, changelog and help. The source code is closed.

## 📦 Download

| File | What it is |
| --- | --- |
| **CarFiles-Setup.apk** | **Installer — start here.** Installs CarFiles so Android Auto shows it, and updates it in one tap. |
| CarFiles-x.y.z.apk | The app itself. Opened by hand, it may stay hidden from Android Auto: use the installer. |

**➡ [Latest release](https://github.com/Karrighun/CarFiles/releases/latest)**

News, keys and support: <img src="assets/telegram.png" width="16"> **[Telegram](https://t.me/CarFilesBot)** · <img src="assets/max.png" width="16"> **[MAX](https://max.ru/id860407986387_bot)**

## 🌟 Features

- 🎬 **Phone video** — folders with thumbnails, full-screen player, controls always on screen, true fullscreen on tap. MKV, MP4, MOV, WebM, AVI, DivX, WMV, FLV, TS, M2TS, MPG, VOB and more, including 10-bit H.264 / H.265 and MPEG-2, films with AC3 / DTS sound.
- 🎵 **Music** — folders, queue, cover art, steering-wheel buttons; keeps playing with the phone locked.
- 🖼 **Photos** — gallery folders and a full-screen viewer.
- 💾 **USB drives** connected to the phone (USB-C / OTG).
- 📺 **YouTube, Rutube, VK Video** and online cinemas **Kinopoisk, ivi, Okko, Start, Premier, Wink, KION** — sign in with your phone number like in the phone apps.
- 🌐 **Browser** with tabs.
- 🎤 **Voice assistant (Russian, offline)** — tap 🎤 or say **«Привет, плеер»**: «включи медиа, перейди в папку видео, открой видео отпуск», «включи видео из папки отпуск», «открой вторую папку», «листай вниз», «пауза», «громче». On YouTube, Rutube and in the browser say «найди …» to search the site. Uses the car microphone, or the phone microphone if the car has none.
- 📡 **Phone screen mirroring** to the car.
- 🧭 **Works next to navigation** on wide screens.
- 🔄 **Updates in one tap** from inside the app or with CarFiles Setup.

## 📸 Screenshots

| Car home screen | Car player |
| --- | --- |
| <img src="assets/car-home.png" alt="Car home"> | <img src="assets/car-player.png" alt="Player"> |
| **Folders** | **Phone app** |
| <img src="assets/car-folders.png" alt="Folders"> | <img src="assets/phone-top.png" alt="Phone app"> |

## 📥 Installation

1. Update **Android Auto** in Google Play.
2. Download **CarFiles-Setup.apk** from the [latest release](https://github.com/Karrighun/CarFiles/releases/latest) and open it. Allow installing apps from this source if Android asks.
3. Press **Install** and confirm in the Android window. Do not remove an older CarFiles. Then press **Done**, not *Open*.
4. Look at CarFiles Setup:
   - green **CarFiles is installed ✓** — ready, go to step 5;
   - **Step 1 of 3** — your phone hides CarFiles from Android Auto. Follow the three steps below.
5. Open CarFiles on the phone → **Allow media access** → *Allow all*.
6. Connect the phone to the car and open **CarFiles** in the Android Auto launcher (if it is missing: Android Auto settings → *Customise launcher*).

### If Setup shows "Step 1 of 3"

Common on Android 14 and newer. Any Wi-Fi network is enough; the code is needed only once.

1. **Developer mode.** *About phone* → tap *Build number* 7 times (Xiaomi, Redmi, POCO: *OS version*; Samsung: *Software information* → *Build number*).
2. **Wireless debugging.** Return to Setup, press the button and turn on *Wireless debugging*.
3. **Code.** Press the button in Setup, open *Wireless debugging* → *Pair device with pairing code*. Leave the window with 6 digits open, pull down the notifications, expand the CarFiles one and type the digits. Then press **Update** and **Done**.

Wireless debugging turns itself off afterwards.

**Updating:** when a new version is out, CarFiles shows **Update** on the phone, or open CarFiles Setup and press **Update**. Settings, signed-in sites and your key are kept. If you went through the three steps, keep CarFiles Setup: it installs the updates.

## 🔑 Activation

- **Free demo:** without a key, phone videos, music, photos and USB work on the car screen for **30 minutes a day**.
- **Full version:** buy a key for **1, 3 or 12 months** in the [Telegram](https://t.me/CarFilesBot) or [MAX](https://max.ru/id860407986387_bot) bot. The key arrives with an **Activate** button — tap it and CarFiles activates by itself.
- A key is made for your phone (your **CarFiles ID** is shown in the app). On a new phone, press **My key** in the bot.

## 🔐 Safety

- Releases are signed with the CarFiles key; CarFiles Setup installs and updates only genuine CarFiles builds.
- A modified APK refuses to activate.
- Nothing from the phone is reachable from other devices on the same Wi-Fi.
- Web pages never get the camera or microphone.

## 📋 Requirements

- Phone: Android 11 or newer with Google Play and Android Auto.
- Car: any head unit with Android Auto, wired or wireless.

There is no exact model list: the same model is sold with different firmware. CarFiles Setup checks the phone and says so if it does not fit.

| Phone | Works? |
| --- | --- |
| Samsung | Yes, checked in a car |
| Pixel, Motorola, Nothing, Sony, Nokia and other phones close to stock Android | Expected to work; on Android 14+ through the three steps |
| Xiaomi, Redmi, POCO, OnePlus, Oppo, Realme with global firmware | Expected to work; may need the extra setting below |
| Honor, Vivo, Tecno, Infinix with Google Play | Not checked yet |
| Android 10 and older, Android Go, iPhone | **No** |
| Huawei without Google services (almost all since 2019) | **No** |
| Chinese-market firmware without the Google package installer, custom ROMs without Google services | **No** |

| Setting that gets in the way | What to do |
| --- | --- |
| Samsung *Auto Blocker* | Turn it off while installing |
| Google *Advanced Protection* | Pause it: it blocks apps and updates from outside Google Play |
| Work phone or child account | The administrator or parent must allow the installation |
| Xiaomi, Redmi, POCO: the install window does not open | Developer options → turn on *USB debugging (Security settings)* |
| OnePlus, Oppo, Realme: the install window does not open | Developer options → turn off *Permission monitoring* |

## ❓ FAQ

<details>
<summary><b>CarFiles is not in the Android Auto launcher</b></summary>

Open the latest **CarFiles Setup** and do what it says; CarFiles does not need to be removed. When it shows the green **CarFiles is installed ✓**, check Android Auto settings → *Customise launcher* and reconnect the phone.
</details>

<details>
<summary><b>Can I use a USB drive plugged into the car?</b></summary>

No. A drive in the car's USB port is read by the head unit; Android Auto gives phone apps no access to it. Connect the drive to the phone (USB-C / OTG).
</details>

<details>
<summary><b>Something does not work</b></summary>

On the phone open *Diagnostics and error log* → **Send log** and send the file to support in Telegram or MAX. The log has no key, passwords or media.
</details>

## 📝 Changelog

See **[CHANGELOG.md](CHANGELOG.md)** and **[Releases](https://github.com/Karrighun/CarFiles/releases)**.

## 📄 License

**Proprietary.** All rights reserved. CarFiles builds and activation keys may not be copied, redistributed or resold. Service names and logos belong to their owners.

* * *

<div align="center">
© 2026 CarFiles
</div>
