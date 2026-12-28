# Dempo Home User Guide

This guide is for anyone using Dempo Home at home: how to install it, how to use it with the remote, and what
each setting does. Indonesian version: [PANDUAN_PENGGUNA.md](PANDUAN_PENGGUNA.md). The app follows the TV's
language (Indonesian or English) unless another is chosen in its settings; setting names below are given as
they appear in Indonesian, with English in brackets.

Dempo Home 1.0.2 · package `id.dempo.home` · Android TV or Google TV, Android 8.0 or newer.

## Contents

1. [What Dempo Home is](#1-what-dempo-home-is)
2. [Will it run on my TV](#2-will-it-run-on-my-tv)
3. [Installing](#3-installing)
4. [The home screen](#4-the-home-screen)
5. [Using the remote](#5-using-the-remote)
6. [Quick Settings](#6-quick-settings)
7. [Full settings](#7-full-settings)
8. [Prayer times, azan and the daily verse](#8-prayer-times-azan-and-the-daily-verse)
9. [Weather and air quality](#9-weather-and-air-quality)
10. [Family: profiles, Kids Mode and watch time limits](#10-family-profiles-kids-mode-and-watch-time-limits)
11. [Standby screen](#11-standby-screen)
12. [Wallpapers and photos from a phone](#12-wallpapers-and-photos-from-a-phone)
13. [The Home button service](#13-the-home-button-service)
14. [Going back to the TV's own home screen](#14-going-back-to-the-tvs-own-home-screen)
15. [Common problems](#15-common-problems)

---

## 1. What Dempo Home is

Dempo Home is a replacement home screen (launcher) for Android TV. It replaces the stock home screen, full of
ads and recommendations, with one calm page: your apps, the clock, location, weather, air quality, prayer
times and a chosen verse, over photos of Pagar Alam and Mount Dempo.

- No account, and no data collected.
- Quiet while you watch. The azan uses the system alarm, and only the services you turn on yourself stay ready: the Home
  button, the Input button and song titles.
- Everything is reachable with the arrow keys and OK.
- Installing it does not root the TV and can be undone at any time (see [section 14](#14-going-back-to-the-tvs-own-home-screen)).

## 2. Will it run on my TV

What matters is the operating system, not the brand. Open **Settings → Device Preferences → About** on the TV.

| The TV runs | Dempo Home |
|---|---|
| Android TV or Google TV, Android 8 or newer | Yes, as the home screen |
| Android TV 5, 6 or 7 | No (needs Android 8) |
| Samsung (Tizen), LG (webOS), VIDAA, Roku, Fire TV | No |

A TV that cannot run it can still get Dempo Home through an **Android TV stick or box** in its HDMI port. Its maker
uses it that way every day: a Xiaomi TV Stick 4K (MiTV-AYFR0) on an LG TV. Tested
devices are listed in [docs/DEVICES.md](docs/DEVICES.md).

Dempo Home adapts itself to 720p, 1080p and 4K screens.

## 3. Installing

Dempo Home is installed over ADB, from an Android phone or a computer, in three steps: turn on debugging on the
TV, install the APK, make it the home screen.

### 3.1 Get the APK

Download `Dempo-Home-1.0.2.apk` from the [Releases](https://github.com/Frangga11/dempo-home/releases) page, or
ask Dempo Home's maker for the file.

### 3.2 Turn on debugging on the TV

1. Open **Settings → Device Preferences → About**.
2. Press OK on **Build** seven times, until the TV says you are a developer.
3. Go back, open **Developer options**, and turn on **USB debugging**, plus **Network debugging** if shown.
4. Note the TV's IP address under **Settings → Network & Internet**, on the connected Wi-Fi network.

These menus differ between brands. Notes per model are in [examples/](examples/).

### 3.3 Option A: from an Android phone (no computer)

1. Install an ADB app on the phone (Bugjaeger or another) and make sure the phone is on the TV's Wi-Fi.
2. Connect the app to the TV's IP address, port 5555.
3. When the TV shows **Allow USB debugging?**, tick **Always allow** and press OK.
4. Install `Dempo-Home-1.0.2.apk` from the app.
5. Run this in the app's shell, so the Home button opens Dempo Home:

   ```
   cmd package set-home-activity id.dempo.home/com.gathin.tvhome.MainActivity
   ```

### 3.4 Option B: from a computer

```
adb connect <TV-IP>:5555
adb install Dempo-Home-1.0.2.apk
adb shell cmd package set-home-activity id.dempo.home/com.gathin.tvhome.MainActivity
```

Or let an AI assistant do it with [PROMPT.md](PROMPT.md): it backs up, cleans out the preloaded apps, installs
and checks the result.

### 3.5 If the Home button still opens the stock home screen

Some TVs keep going back to their own launcher. Disable it (not uninstall; it can be turned back on):

```
adb shell pm disable-user --user 0 com.google.android.tvlauncher
```

The stock launcher's package differs by brand; on Google TV it is usually `com.google.android.apps.tv.launcherx`,
and the setup wizard `com.google.android.tungsten.setupwraith` can take the Home button too. To avoid disabling
anything, turn on the [Home button service](#13-the-home-button-service) instead.

### 3.6 First start

On a newly installed TV, Dempo Home first shows a **Guided setup**. The first screen says briefly what Dempo Home is;
then you choose how to begin: **Start**, **Restore from a backup** (copy another TV's settings by QR) or **Skip**.
Six steps follow, one thing per screen, with a progress bar on the left:

1. **Language**: Indonesian or English.
2. **Internet and Bluetooth**: shows how the TV is connected now. OK opens the TV's Wi-Fi page; a network cable is
   noticed by itself. Bluetooth (remote, speaker, headset, gamepad) is optional. You can go on without internet.
3. **TV location**: type the village or kelurahan and pick it. Prayer times are worked out
   for the kab/kota (regency or city) that village is in, and its name is shown. If the TV clock is on another zone than the area
   (WIB, WITA, WIT), a button opens Date & time.
4. **Prayer**: azan, the daily verse and Ramadan mode.
5. **Turn on Dempo Home**: makes it the main launcher, and the remote's Home button open it.
   - Debugging already on? Press **Aktifkan semua** (Turn everything on). The TV asks once "Allow USB debugging?"; tick
     *Always allow* and press OK. It also sets the TV's rest times: 15 minutes standby screen, 30 minutes screensaver,
     60 minutes asleep. All of it can be changed or put back ([section 11](#11-standby-screen)).
   - Not on yet? Follow the quick way on screen: press *Build* 7 times on the About page, then turn on *USB debugging*. You
     can also turn things on one by one.
   - Optional: **Izin akses notifikasi** (Notification access), so song titles show on Home, and the Input button for HDMI
     (only on a TV with HDMI).
   - **Uji tombol Home** (Test the Home button): press OK, then Home on the remote. The row goes once it works.
   - **Skip** passes over the rest. **Next** reminds you first when the Home button is not on yet. The TV's own launcher is
     not turned off.
6. **Know your remote**: a picture of a remote and what its keys do. Press an arrow or hold OK and the picture lights up.

While the setup shows, only the arrows, OK, Back, volume and power work. Before the Home button is on, pressing Home can
close the setup, but it opens again on the same step as soon as Dempo Home shows.

The last screen sums up where the TV stands, with one large **Go to Home** button. A TV that only updates Dempo Home
never sees the setup. Settings › General › Guided setup opens it again at any time.

### 3.7 Updating to a new version

**From the TV (1.0.1 and newer).** Dempo Home mentions a new version once. Open **Settings → General**, pick the update and
press **Perbarui Sekarang** (Update now). The first time, Android asks you to allow Dempo Home to install apps. Nothing is
installed until you agree.

**With the APK.** Install the new version straight over the old one, the same way as 3.3 or 3.4 (`adb install -r`). This is
also the way for 1.0.0, which cannot update itself yet.

Settings, profiles and photos stay. The one exception is a test APK from CI, which has a different key: Dempo Home has to be
uninstalled before a release APK goes on, and its settings on that TV go with it.

### 3.8 Removing ads and preloaded apps (optional)

A safe debloat guide per TV model is in [docs/CLEANYOURTV-README.md](docs/CLEANYOURTV-README.md). Everything uses
`pm disable-user`, so it can be undone.

## 4. The home screen

**Top**

- **Clock and date**, with the Hijri date.
- **Location and altitude capsule** (for example Pagar Alam, in metres above sea level). Press it to change the location.
- **Weather and air quality capsule**. Press it for the full weather screen.
- **Ramadan capsule**, during Ramadan only, under the weather capsule: a countdown to imsak or iftar. Press it
  for its full card (see section 8).
- **Navigation capsule**: **Beranda** (Home), **Profil** (Profile: switch user and Kids Mode) and **Pengaturan**
  (Settings: opens Quick Settings).
- **Wi-Fi and microphone capsule**: Wi-Fi shows the connected network; the microphone opens Google Assistant.

**Middle**

- **Today's prayer times**, with the next prayer marked.
- **Daily verse and prayer** above the prayer times. Press it to read it in full with its translation.
- **Wallpaper title**: the name and description of the photo on screen. While music or a video plays, its title
  takes that place.

**Bottom**

- **Dock**: the main row of apps, 4, 5 or 6 columns.
- **More apps** below the Dock, shown when you press Down.

## 5. Using the remote

| Key | What it does |
|---|---|
| Arrows | Move the selection. Up from the Dock goes to the capsules at the top; Down from the Dock opens more apps. |
| OK | Opens the selected app or button. |
| OK, held on an app | Moves the app. Carry it with the arrows, press OK to put it down. |
| OK, held on the Settings capsule | Opens the Android TV settings. |
| OK, held on the Wi-Fi capsule | Opens the Android Wi-Fi settings. |
| Home, once | Back to Dempo Home from any app. |
| Home, held | Opens Settings, when the [Home button service](#13-the-home-button-service) is on. |
| Back | Closes a popup, or goes up one level. |

Inside Settings: OK or Right opens a page, Left or Back leaves it.

## 6. Quick Settings

Pick the **Pengaturan** (Settings) capsule on the home screen. It holds:

- **Wi-Fi**: network status, nearby networks and a shortcut to the Wi-Fi settings.
- **Input**: switch to HDMI or another source.
- **Bahasa** (Language).
- **Restart TV**: closes running apps and starts the TV again.
- **Matikan TV** (Turn off TV) or **Tidurkan** (Sleep): sleep turns the screen off and the remote
  wakes it; turning off shuts the TV down. Where the TV's own power menu has no Power off (many TV sticks), this needs USB
  debugging, and the stick may start again only after its power cable is unplugged and plugged back in.
- **Clear cache**: removes temporary files. Accounts and app data stay safe.
- **Wallpaper**: show the next photo, set how often it changes, or manage photos.
- **Pengaturan Launcher TV** (Launcher settings): opens Dempo Home's full settings ([section 7](#7-full-settings)).
- **Pengaturan Android TV** (Android TV settings): opens the system settings.

## 7. Full settings

Open them from **Quick Settings → Pengaturan Launcher TV**. There are six tabs on the left, with a search box
above them.

| Tab | What is in it |
|---|---|
| **Profil** (Profile) | Profile name and avatar, avatar photo from a phone, profile list, Kids Mode, locking and hiding apps, parent PIN, watch time limit, family members (birthdays) |
| **Layar Utama** (Home screen) | Dock (horizontal or vertical, 4/5/6 apps), app order, hiding apps from Home, removing apps, top capsules, prayer times panel, daily verse, Ramadan mode, azan and reminders |
| **Tampilan** (Appearance) | Wallpaper collection, automatic change, own photos, glass effect, icon animation and glow, weather animation |
| **Layar Siaga** (Standby) | Automatic standby screen, widget shape and position, family photos, and when the Android screensaver starts and the TV sleeps |
| **Perangkat TV** (TV device) | Default launcher, Home button service, Input button service, notification access (music titles), launcher sounds and their volume, turning off and restarting the TV, clearing cache |
| **Umum** (General) | TV location, prayer times source, Hijri date correction, language, updates, settings backup, TV specifications, remote tips, Android settings |

**Glass effect** (Appearance tab): when off, the capsules, Dock, popups and reminders turn into **dark glass**. The
wallpaper still shows through, but text stands out far more and the TV does less work. It suits older people and anyone
whose eyes are not as sharp as they were.

**Launcher sounds** (TV device tab): three navigation sound packs, PS5 (soft and short, the default), Switch (a
firm click) and PS2 (a deep PS2-menu chime), or no sound, with their own volume.

**TV specifications** (General tab): RAM, processor, screen and HDR, the video and audio formats decoded in
hardware, storage, network and uptime, read from the TV when opened.

## 8. Prayer times, azan and the daily verse

- **Prayer times**: the five prayers plus sunrise, worked out on the TV by the **Kemenag RI** method (Indonesian
  Ministry of Religious Affairs: Fajr 20°, Isha 18°, Kemenag's safety margin and rounding) from the TV's location,
  with no internet needed. For Kota Pagar Alam they are checked against Kemenag's official 2026 schedule for every
  day: at most 1 minute apart. Other places use the same method; the place's altitude counts when it is known.
- **Sumber jadwal salat** (Prayer times source, General tab): shows **Kemenag RI method**; press it for a short
  explanation.
- **Azan and reminders** (Home screen tab → Azan dan pengingat): the azan card shows over any app and closes
  with OK or Back. Pick its sound: Masjidil Haram (Makkah), Masjid Nabawi (Madinah), a short tone,
  or silent. Each prayer can be switched on or off on its own, and a button plays
  the azan to try it.
- **5 minutes before the azan** (same page, on from the start): one sentence shows in the top-right corner, for example
  "Azan Maghrib 5 menit lagi, pukul 18.24", and goes by itself after 10 seconds. The remote stays with what you are
  watching. If the watch time warning shows at the same time, the earlier one slides to the left.
- **Posisi pengingat** (Reminder position): shows an example and asks whether you see it whole. If the TV cuts off the edge
  of the picture, choose **Tidak, tepinya terpotong** (No, its edge is cut off), and reminders move down level with the
  Wi-Fi capsule.
- **Show over other apps**: with the [Home button service](#13-the-home-button-service) on, reminders and birthday greetings
  also show over YouTube, Netflix and other apps. With it off, give the permission through **Izin tampil di atas aplikasi**
  on the azan page. Without either, reminders show only on the home screen.
- **Daily verse and prayer**: changes every day, with a translation. It shows inside the prayer times panel,
  so that panel has to be on.
- **Mode Ramadan** (Ramadan mode; Home screen tab → Layar & Dock → Salat, on by default): during Ramadan a
  capsule appears under the weather capsule. At night it counts down to imsak (10 minutes before Fajr), by day to
  iftar, and at Maghrib it says it is time to break the fast. Press OK for the full card: the day of Ramadan, the
  countdown, the times of Imsak, Subuh and Maghrib, and the Hijri date. If the date differs from the official one, press
  OK on **Sesuaikan** (Adjust).
- **Doa berbuka puasa** (prayer for breaking the fast; same page, on from the start): during Ramadan, right at Maghrib, a
  card shows the prayer in Arabic, how to read it, what it means and its source. It is read aloud once, then the azan
  follows above it. OK or Back closes the azan; press again to close the prayer. With the Maghrib azan off, only the prayer
  shows. **Coba doa berbuka, lalu azan** (Try the prayer, then the azan) shows it at any time.
- **Koreksi tanggal Hijriah** (Hijri date correction; General tab → Lokasi TV, also on the Ramadan card): moves
  the Hijri date a day either way to match the official moon sighting (sidang isbat). It also moves the Hijri
  date in the prayer heading and decides the first day of Ramadan.

## 9. Weather and air quality

Press the weather capsule on the home screen. On one screen, with no scrolling:

- Temperature, feels like, high and low, humidity, wind and its direction, maximum gusts, dew point, pressure,
  UV index, sunrise and sunset.
- The air quality index with NO₂, O₃, SO₂, CO, PM2.5 and PM10.
- The forecast for the next three hours and for seven days.

Weather and air data come from Open-Meteo. Use **Perbarui cuaca** (Refresh weather) to reload.

## 10. Family: profiles, Kids Mode and watch time limits

**Profiles**: pick the **Profil** capsule on the home screen to switch users. Each profile has its own name and
avatar. An avatar photo can be sent from a phone by scanning a QR code.

**Parent PIN**: the default PIN is `0000`. Change it straight away in the **Profil** tab; Dempo Home does not
accept `0000` as a new PIN.

**Kids Mode**: applies the lists of **apps locked with the PIN** and **hidden apps** that you choose. Turning it
on or off needs the PIN. A profile marked as a child profile restricts apps, and leaving it needs the PIN.

**Watch time limit** (Profil tab):

- **One-off timer**: the time's-up screen shows after the chosen time; it can be extended or stopped.
- **Daily limit**: counted only while the TV is on, starting again at midnight.
- **Bedtime**: between two times you choose, watch time is up, also if the TV is turned on again.
- **Warning**: a small card in the top-right corner 5 minutes before time runs out; it goes by itself after 10
  seconds and does not take the remote.
- **When time is up**, the TV is not switched off by force. It offers **Lanjutkan menonton** (Keep watching: with
  the PIN, then choose how much longer, or carry on without a timer until the TV is turned off) or **Matikan TV**
  (Turn off TV). The Turn off button can be set to standby (like the remote's power button) or a full power-off.
- **If nobody chooses**: the screen keeps waiting, or goes to standby after a time you set.

For the time's-up screen to show over other apps, turn on the [Home button service](#13-the-home-button-service).

**Family members and birthdays** (Profil tab → Daftar profil → **Anggota keluarga**): this list is separate from the TV
profiles.

- **Adding someone**: press **Tambah anggota keluarga** (Add a family member), scan the QR code with a phone on the same
  Wi-Fi, and fill in the name, what they are called at home (such as Father, 1st child or Grandpa), man or woman, place and
  date of birth, and a message.
- **Two groups**: **Keluarga inti** (household) and **Keluarga besar** (extended family). The group is picked from what you
  write and can be changed. The extended family shows once someone is in it. The list always runs from the oldest.
- **On their birthday**, a greeting shows once each time the TV is turned on, with their age, your message and a short melody
  that can be turned off. OK or Back closes it. When two people share the day, OK shows the next. Someone born on 29 February
  is greeted on 28 February in ordinary years.
- **Pratinjau** (Preview) shows someone's card at any time.

Family data **stays on this TV only**. It is not in the settings backup and is not sent anywhere.

**Backup and restore** (Umum tab → Cadangan & pulihkan): scan the QR code with a phone to save the TV's settings as one small
file, or to restore them on the same TV or another one. It holds the app order, appearance, location, azan, standby screen,
profiles and watch rules. The PIN and photos are not included.

## 11. Standby screen

With **Layar Siaga otomatis** (Automatic standby) on, the clock and prayer times appear after the home screen
has been idle for 15 minutes. Press any key to go back.

- **Widget shape**: Linear, Kolom (Column), Bentang (Wide) or Ringkas (Compact), holding the clock, Gregorian and
  Hijri dates, weather and a countdown to the next prayer, in clear glass that blends with the photo.
- **Widget position**: move it on screen with the arrows, then save.
- **Family photos**: upload from a phone by scanning a QR code, up to 100 photos (60 MB each at most, 512 MB in
  all). They change every 20 seconds behind the clock. The home screen wallpaper does not change.
- **Lihat sekarang** (See it now): opens the standby screen with the current settings.
- **Android**: what follows the standby screen. Press **Pakai waktu yang disarankan** (Use the suggested times) for this
  order, counted from the last press on the remote: 15 minutes standby screen, 30 minutes Android screensaver, 60 minutes
  asleep. Each time and the screensaver itself can be chosen, and **Kembalikan setelan lama TV** (Put the TV's old
  settings back) undoes it all. This part needs the TV's debugging; the steps are on screen. Without it the standby
  screen still works. Some brands have an automatic power-off timer of their own, changed only in that TV's settings.

## 12. Wallpapers and photos from a phone

- **Built in**: five photos of Pagar Alam and Mount Dempo, each with a title and description, no internet needed.
- **Online collections**: Nature, City, Ocean, Space and Dark minimal (suits OLED). Pictures download the first
  time a collection is chosen.
- **Own photos**: choose **Unggah foto** (Upload photo), scan the QR code with a phone on the TV's Wi-Fi, and pick
  photos (JPG, PNG or WEBP). A photo can be pinned as the wallpaper, shown in turn with the others, or deleted
  from the TV; the photos on the phone are not affected.
- **Automatic change**: how often the wallpaper changes, in random or fixed order, or by hand.

Photos sent from a phone go straight to the TV over the home network and never leave the house.

## 13. The Home button service

Some TVs lock the Home button to their own launcher. The **Home button service** (TV device tab) makes the Home
button follow your choice, and is also needed for holding Home, the power menu, and the time's-up screen over
other apps.

- **Aktifkan otomatis** (Turn on automatically): through the TV's network debugging. When the TV asks, choose
  **Allow**.
- **By hand**: open Android's Accessibility settings, choose **Tombol Home** (Home button) and turn it on.
- **Home button actions**: what pressing Home once, twice or holding it does (launcher settings, recent apps or
  nothing), and whether Dempo Home replaces the stock launcher when it appears by itself. A double press starts as
  **Nothing**; choose another action if you want one.

## 14. Going back to the TV's own home screen

Turn the stock launcher back on **first**, so the Home button always has somewhere to go, then uninstall Dempo
Home:

```
adb shell pm enable com.google.android.tvlauncher
adb uninstall id.dempo.home
```

Use your TV's stock launcher package. If preloaded apps were disabled while debloating, `tools/restore.sh`
turns them all back on.

## 15. Common problems

| Problem | What to try |
|---|---|
| Home opens the stock home screen | See [section 3.5](#35-if-the-home-button-still-opens-the-stock-home-screen) or turn on the [Home button service](#13-the-home-button-service). |
| Prayer times or weather are for the wrong place | Press the location capsule and pick the TV's location again. |
| No weather | Check the internet, then **Perbarui cuaca** on the weather screen. |
| The phone cannot upload photos | Make sure the phone and TV are on the same Wi-Fi, then scan the QR code again. |
| The time's-up screen does not show over apps | Turn on the Home button service. |
| An Android 10 TV has no internet right after the first install | Restart the TV once. |

More technical help is in [docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md).

---

Dempo Home · made in Pagar Alam, at the foot of Mount Dempo. Origins and credits: see the [README](README.md#asal-dan-kredit).
