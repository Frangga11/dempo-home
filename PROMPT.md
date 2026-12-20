> **Catatan:** panduan ini ditulis untuk Glass TV Home, aplikasi asal Dempo Home. Tautan unduhan dan perintahnya
> berlaku untuk aplikasi itu, bukan untuk Dempo Home (`id.dempo.home`). Lihat [README](README.md).

# The Prompt / Arahan AI (v4.0)

> 💡 **PENTING / CRITICAL**:
> Jangan pasang atau benarkan pengguna memuat turun APK secara sideload biasa tanpa persediaan! Pada Android TV / Google TV, pemasangan biasa menyebabkan sistem menganggap Glass TV sebagai aplikasi biasa—apabila pengguna menekan butang **HOME** pada remote, skrin tetap akan kembali ke pelancar asal pengeluar.
> 
> Gunakan arahan khusus di bawah supaya AI mengkaji TV secara mendalam (OS, 1080p vs 4K, DPI, IP Wi-Fi, & Pelancar Asal) dan mengunci butang Home secara rasmi.

---

### ⚡ 1-Line Quick Prompt (Paling Ringkas)
Users can simply paste this single prompt into any AI coding agent (Google Antigravity, Claude Code, Cursor):

```text
install ni dekat tv rumah saya: https://github.com/aqmangge/glass-tv-home
```
*(English alias: `install this on my home tv: https://github.com/aqmangge/glass-tv-home`)*

When an AI assistant receives this prompt, it **MUST** perform the following 4-Phase Protocol:
1. **Fasa 1: Kaji TV Terperinci (Pre-Install Environment Audit)**:
   - Siasat OS Android & API: `adb shell getprop ro.build.version.release` & `ro.build.version.sdk`.
   - Siasat Resolusi & DPI: `adb shell dumpsys display | grep -E "mBaseDisplayInfo|mode"` & `adb shell wm size` & `adb shell wm density` (Kaji sama ada panel adalah 1080p atau fizikal 4K UHD).
   - Siasat Rangkaian LAN/Wi-Fi: `adb shell ip -f inet addr show wlan0` (Sahkan IP dalam subnet sama untuk muat naik wallpaper telefon QR tanpa masalah).
   - Kenal pasti Pelancar Asal: `adb shell cmd package resolve-activity -c android.intent.category.HOME -a android.intent.action.MAIN`.
2. **Fasa 2: Penyesuaian Kendiri APK (Self-Adapting Capabilities)**:
   - APK v4.0 menyesuaikan diri secara automatik: dp-scaling bebas herotan pada 720p/1080p/4K, downsampling memori selamat (inSampleSize & RGB_565) untuk foto 48MP/8K, failover port HTTP automatik (8080 -> 8888 -> dynamic port 0), serta fon moden Inter di seluruh UI.
3. **Fasa 3: Pemasangan & Kunci Butang Home**:
   - Sandarkan pakej: `adb shell pm list packages -f > backup_packages.txt`.
   - Pasang APK: `adb install -r release/glass-tv-home.apk`.
   - Kunci butang Home remote: `adb shell cmd package set-home-activity com.gathin.tvhome/.MainActivity`.
   - Jika pelancar asal masih memintas butang Home: `adb shell pm disable-user --user 0 <stock_launcher_pkg>`.
   - Tetapkan lokasi Malaysia (JAS IPU & JAKIM solat): `adb shell am broadcast -a com.gathin.tvhome.SET_LOCATION -p com.gathin.tvhome --es query "<LOCATION>"`.
4. **Fasa 4: Pengesahan Skrin TV (Visual Verification)**:
   - Ambil screenshot (`adb shell screencap -p /sdcard/tv.png && adb pull /sdcard/tv.png`).
   - Sahkan fon Inter aktif, ikon avatar pengguna bulat terpapar di bar atas, dan butang Home remote berfungsi 100%.

---

### 📋 Full Detailed Prompt (Detailed Alternative)
Paste this into Claude Code (or another coding assistant with shell access) on a computer that is
on the same Wi-Fi as the TV. Works on Android TV / Google TV sets (Xiaomi, TCL, Hisense, Sony,
OnePlus, Realme, Nvidia Shield and most others). It will not work on Samsung Tizen, LG webOS or
Fire TV. If you cloned this repo, mention that: the assistant can reuse `tools/` and `launcher/`
instead of writing them from scratch, and only needs to edit `launcher/.../values/config.xml`.

Before you start, on the TV: Settings → Device Preferences → About → press OK on "Build" 7 times,
then go back → Developer options → turn on USB debugging (and Network/ADB debugging if your TV
shows it). Keep the TV on. Some boxes cut power to their USB port while USB debugging is on, so a
USB speaker or drive plugged into it goes dead until you switch debugging off again.

---

I want to debloat my Android TV and replace its launcher with a clean Apple TV style home screen (Glass TV v4.0).
My TV model is: <MODEL NAME HERE>. Work on the real device, step by step, and verify everything you
do with screenshots pulled from the TV. Ask me before anything that depends on my preferences.

Check the model first & Audit Environment
- Before connecting or downloading anything, check my model: does it run Android TV or Google TV, Android 8
  or newer? If it runs Samsung Tizen, LG webOS, Hisense VIDAA, Roku, Vizio, Fire OS or anything else that
  isn't Android TV, tell me first, plainly, that the launcher can't be installed on it (Fire TV: debloat
  only), suggest a Google TV stick in its HDMI port instead, and stop until I decide.
- Look up where developer settings are on my exact model before telling me what to press.
- Audit display resolution (1080p vs 4K display modes with `dumpsys display` and `wm size`) and verify local LAN IP.
- Identify the active stock launcher package (`cmd package resolve-activity -c android.intent.category.HOME -a android.intent.action.MAIN`).

Connect
- Find the TV on my network (hostname, ARP table, or ask me for the IP) and connect over ADB on port 5555.
- If the stock adb binary fails with "No route to host" on macOS even though the port is open, that is
  macOS Local Network privacy blocking adb. Don't debug it: use the Python `adb-shell` package in a venv
  as the ADB client instead. If its file push hangs on larger files, transfer files as base64 chunks
  through the shell and verify the md5.
- Tell me when the "Allow USB debugging?" prompt will appear on the TV so I can accept it.
- If `adb install` hangs on Android 14 it is waiting for an on-screen confirmation; push the APK and run
  `pm install -r` over the shell instead.

Back up first
- Save the full package list, disabled-package list, getprop output and all settings to a backup folder
  before changing anything, and write a restore script that re-enables everything you disable.
- Ask me what is plugged into the TV's USB ports. Some devices cut their power while USB debugging
  is on, so warn me, and remind me to switch debugging off once you're done.

Debloat
- List installed packages and sort them into: manufacturer telemetry/analytics, manufacturer content
  and ad services (PatchWall, recommendation rows, content providers), background services I probably
  don't need (share/cast duplicates, cleaners), preloaded apps, and streaming apps.
- Disable the first categories with `pm disable-user --user 0`, never uninstall system packages.
- Never disable what the TV needs to work: the TV app and input services that play HDMI and the
  tuner, the input/source menu, remote control and Bluetooth pairing services, the on-screen
  keyboard, Google Play Store and Play Services. Manufacturer package names often don't say what a
  package does: check its activities and services with `dumpsys package` first, and ask me if it's
  still unclear.
- Before touching streaming apps, voice assistant, Chromecast, Miracast or the update service, ask me
  which ones I use with a checklist question and disable only what I don't tick.
- Run `pm` commands one per shell call, chained commands may silently stop after the first.
- Disable in small batches and screenshot between them: a batch can take something load-bearing with
  it and you cannot tell which.
- Offer me ad-blocking DNS as an optional extra: on Android 9 and newer, Private DNS set to an
  ad-blocking resolver (`settings put global private_dns_specifier dns.adguard-dns.com`, then
  `settings put global private_dns_mode hostname`). Tell me it doesn't block YouTube ads, check an app
  still plays afterwards, and note the undo (`private_dns_mode opportunistic`) in the README.

Launcher
- Check that the TV accepts APKs before building anything. Some China-market sets answer every
  sideload with `INSTALL_FAILED_VERIFICATION_FAILURE` — `adb install`, `pm install`, a hand-started
  installer and even the manufacturer's own APKs all fail — and others refuse any package that
  declares `android.intent.category.HOME` unless it carries the manufacturer's signature. If you
  hit either, do the debloat half, say plainly that the launcher half is impossible here, and stop
  retrying installs. The matching `examples/` header says which case your TV is.
- Don't install a third-party launcher that charges for basics like wallpapers. Build a small native
  Android TV launcher instead (Java, AndroidX RecyclerView, minSdk matching the TV, debug build is fine),
  install it over ADB, set it as the default home and disable the stock launcher. If several apps claim
  the HOME intent, list them with `cmd package query-activities -a android.intent.action.MAIN -c
  android.intent.category.HOME` and set the default with `cmd package set-home-activity`.
- Before disabling the stock launcher, check which other apps claim HOME: on Google TV the setup wizard
  (`com.google.android.tungsten.setupwraith`) takes over even after the stock launcher is disabled, and
  the matching `examples/` header says what to do.
- On Android 11 and newer the launcher must declare `<queries>` for `android.intent.category.LEANBACK_LAUNCHER`,
  or package visibility silently hides every app and the grid comes up empty; target a recent SDK, some
  Google TV 14 sets refuse older targets at install.
- Design, Apple TV 4K style: pitch black background; a dock row at the bottom of the screen inside a
  slightly lighter rounded band holding the four apps I pick (ask me which, and the order); the rest of
  the apps in a 4-column grid below that scrolls up when I press Down; one translucent "glass" highlight
  that springs from tile to tile instead of per-tile borders; the focused tile scales up slightly and
  shows its name underneath; above the dock, the focused dock app's name in large light type with an
  ambient glow in a colour sampled from its banner; frosted pill buttons top right for Inputs, Wi-Fi
  (showing the network name) and Settings; a greeting, a large thin clock and the date top left in a
  downloaded open-licence typeface such as Outfit. Inputs opens a compact glass dropdown under the pill
  listing the HDMI ports, AV and Live TV, switching via the TV input framework.
- Make D-pad navigation deterministic: Up/Down move exactly one row, Up from the dock goes to the top
  bar, the ends of the top bar don't fall through to tiles. Remember the last focused tile.
- Ask for user location: Ask me where in Malaysia I am located (e.g. Putrajaya, Cheras, Shah Alam, Melaka, JB, Penang, Kuantan, Kuching, KK) so you can configure my local Department of Environment (JAS) haze / IPU monitoring station and JAKIM prayer times zone automatically using:
  `adb shell am broadcast -a com.gathin.tvhome.SET_LOCATION -p com.gathin.tvhome --es query "<LOCATION>"`
- Keep it light: the TV has about 1 GB of RAM. No blur, no video, no network polling.

Verify
- After each change, inject remote key presses over ADB, take a screenshot from the TV and look at it.
  Fix what you see before moving on.
- If a remote button relies on an accessibility helper, check that the service is enabled and bound
  for the current user, then ask me to press the real button; an injected key is not proof (see
  `docs/TROUBLESHOOTING.md`).
- When done, give me a restore script, a build-and-install script, and a README that explains how to
  re-enable any app and how to change the dock order or the wallpaper.

---

Expect to answer three or four checklist questions (which apps you use, which four go in the dock,
whether to keep the voice assistant, Chromecast and firmware updates). Everything is reversible.
