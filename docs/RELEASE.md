# Releasing Dempo Home

Test builds from CI are signed with a throwaway test key kept between CI runs. A public release is signed with
the **owner's release key**: the key that every future update must also be signed with, for as long as the app
exists. Android only installs an update over an app signed with the same key.

The release key is made by the owner, on the owner's own device. It never goes into the repository, a log or a
chat, and neither do its passwords. The repository only holds the instructions (this file), the build settings
that read the key from the environment (`launcher/app/build.gradle`) and the workflow that uses it
(`.github/workflows/release-signed.yml`).

## 1. Make the key (once, on your own device)

On an Android phone, use **Termux** from F-Droid (the Play Store build is out of date). On a computer, any
terminal with JDK 17 works the same way.

```sh
pkg update
pkg install openjdk-17 gh
keytool -genkeypair -v -keystore dempo-release.p12 -storetype PKCS12 \
  -alias dempo -keyalg RSA -keysize 4096 -validity 10950 \
  -dname "CN=Frangga11, O=Dempo Home, C=ID"
```

`keytool` asks for a password twice. Choose a long one and keep it in a password manager. In a PKCS12 file the
key password is the same as the file's password.

Write down the certificate fingerprint; it is public and lets anyone check that an APK is really yours:

```sh
keytool -list -v -keystore dempo-release.p12 | grep SHA256
```

## 2. Keep two copies, then give it to GitHub

1. **Back it up before anything else.** Copy `dempo-release.p12` to two places only you can reach (for example a
   USB stick and a private cloud folder), and keep the password apart from the file. If the key or its password
   is lost, no update can ever install over the released app again.
2. Sign in to GitHub from Termux: `gh auth login`.
3. Store the key and its details as **Actions secrets** of the repository. Each `gh secret set` without a value
   asks for it, hidden:

```sh
base64 -w0 dempo-release.p12 | gh secret set DEMPO_RELEASE_KEYSTORE_BASE64 -R Frangga11/dempo-home
gh secret set DEMPO_RELEASE_STORE_PASSWORD -R Frangga11/dempo-home
gh secret set DEMPO_RELEASE_KEY_PASSWORD -R Frangga11/dempo-home
gh secret set DEMPO_RELEASE_KEY_ALIAS -R Frangga11/dempo-home --body dempo
```

The two passwords are the same password. Check: `gh secret list -R Frangga11/dempo-home` shows the four
names (never their values).

## 3. Publish a release

The simplest way, from a phone: on the repository's **Releases** page choose **Draft a new release**, type the new
tag (`v1.0.0`, `v1.1.0`, ...: a lowercase `v`, no spaces) as **Create new tag on publish**, target `main`, write the
title and notes, and press **Publish release**. The new tag runs **Signed release APK**: it runs the unit tests,
builds, signs with the release key, refuses an APK signed with the test key, and attaches `Dempo-Home-<version>.apk`
(and its SHA-256) to that release within about ten minutes. Until then the release is public without its APK.
The download link is then `https://github.com/Frangga11/dempo-home/releases/download/v<version>/Dempo-Home-<version>.apk`.

Pushing the tag yourself (`git tag v1.1.0 && git push origin v1.1.0`) instead makes the workflow create a **draft**
release with the APK already attached; publish it from the Releases page when you are ready.

Releases are public: anyone with the link can download the APK. That includes the console sound packs, which
Dempo Home has no licence to distribute (see THIRD_PARTY_NOTICES.md); the owner chose to publish anyway, and a
copyright claim could take the release, or the whole repository, offline.

Raise `versionCode` (by one) and `versionName` in `launcher/app/build.gradle` before each release, and in the
same pull request set `release/version.json` to the same `versionCode` and `versionName`, its `apkUrl` to
`https://github.com/Frangga11/dempo-home/releases/download/v<version>/Dempo-Home-<version>.apk` and a short
Indonesian `changelog`. TVs read that file: each checks quietly at most once a day, mentions a new version once,
and installs it only when someone presses Update. Publish the release soon after merging, so the file never
points at an APK that is not there yet.

`version.json` may also carry `sha256`, the released APK's SHA-256 (the `.sha256` file beside it on the release). A TV
then installs only that very file. Leave the previous version's value out when you raise the version, add the new one
once the APK is on the release, and change it again if the APK is ever replaced: a value that does not match stops the
update. With or without it, the TV refuses a file that is not Dempo Home or not the announced `versionCode`.

### Prayer times

No prayer timetable is bundled or downloaded: the TV works the times out by the Kemenag RI method
(`KemenagHisab.java`) for the point Kemenag uses for its kab/kota (`assets/kemenag-kabkota.tsv`, 517 kab/kota, built
and checked against every day of their 2026 schedules by `tools/kemenag`). `KemenagHisabTest` checks them against every day of Kemenag's published 2026 schedule for
Kota Pagar Alam (`launcher/app/src/test/resources/kemenag/`): never more than one minute apart. When Kemenag
publishes a new year, its months can be added there the same way to keep checking.

## Test builds for a TV that already runs the release

The test APK that CI makes for every push has the test key, so Android refuses to install it over a release. For a
TV in daily use, make the test APK with the release key instead: **Actions → Signed release APK → Run workflow**,
and choose the branch to test. After about fifteen minutes the APK is on the draft release **Uji ...** on the
Releases page, which only the owner sees while signed in. Do not publish that draft.

- It installs over the release: settings, profiles, permissions and the Home role stay as they are.
- Its version reads `1.0.2-uji.7`, so the TV always shows which build it runs.
- Keep `versionCode` at the last release's while testing and raise it only in the release's own pull request. The
  test APK then installs over the release, the release installs back over the test APK, and the next release
  still reaches the TV through the app's own update.

## Moving a TV from a CI test build to the release

A TV with a CI test build (the test key) installed cannot update to the release: the keys differ. Dempo Home has to be uninstalled
once (its settings, profiles and pictures on that TV go with it) and the release installed. Before uninstalling,
make sure the TV still has another home screen enabled, or the Home button has nowhere to go: re-enable the
stock launcher first (`pm enable <its package>`), and disable it again once the release is set as Home.
