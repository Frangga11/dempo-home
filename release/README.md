# Rilis Dempo Home

APK Dempo Home **tidak disimpan di folder ini**. Setiap versi dibangun dan ditandatangani dengan kunci rilis
oleh GitHub Actions, lalu dilampirkan ke halaman
[Releases](https://github.com/Frangga11/dempo-home/releases) sebagai file `.apk` yang bisa langsung diunduh.

- Versi 1.0.2: `https://github.com/Frangga11/dempo-home/releases/download/v1.0.2/Dempo-Home-1.0.2.apk`
  (link ini aktif setelah rilis `v1.0.2` diterbitkan dan workflow rilis selesai).
- Versi 1.0.0: `https://github.com/Frangga11/dempo-home/releases/download/v1.0.0/Dempo-Home-1.0.0.apk`.
  Versi ini belum bisa memperbarui dirinya sendiri, jadi TV yang memakainya perlu memasang 1.0.1 sekali secara
  manual; sesudah itu pembaruan berikutnya bisa dicek dari aplikasi.
- Paket: `id.dempo.home`, Android 8.0 atau lebih baru.
- Cara memasang ada di [README](../README.md#pemasangan); cara membuat rilis ada di
  [docs/RELEASE.md](../docs/RELEASE.md).

## version.json

`version.json` tells TVs that a new version exists. Dempo Home checks it quietly at most once a day, mentions
a new version once, and downloads and installs it only when someone presses **Perbarui** in Pengaturan → Umum.
For each release, set `versionCode`, `versionName`, `apkUrl` and `changelog` here in the same pull request that
raises them in `launcher/app/build.gradle` (see [docs/RELEASE.md](../docs/RELEASE.md)).

An update installs over Dempo Home only when both are signed with the same release key. A TV still running a
test build has to uninstall it once first.
