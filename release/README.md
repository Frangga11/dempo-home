# Rilis Dempo Home

APK Dempo Home **tidak disimpan di folder ini**. Setiap versi dibangun dan ditandatangani dengan kunci rilis
oleh GitHub Actions, lalu dilampirkan ke halaman
[Releases](https://github.com/Frangga11/dempo-home/releases) sebagai file `.apk` yang bisa langsung diunduh.

- Versi 1.0.0: `https://github.com/Frangga11/dempo-home/releases/download/v1.0.0/Dempo-Home-1.0.0.apk`
  (link ini aktif setelah tag `v1.0.0` dibuat dan workflow rilis selesai).
- Paket: `id.dempo.home`, Android 8.0 atau lebih baru.
- Cara memasang ada di [README](../README.md#pemasangan); cara membuat rilis ada di
  [docs/RELEASE.md](../docs/RELEASE.md).

## version.json

`version.json` dibaca oleh pemeriksa pembaruan di dalam aplikasi (`AppUpdateManager`), yang saat ini masih
**dimatikan**. Sebelum menyalakannya, naikkan `versionCode` di sini dan di `launcher/app/build.gradle`
secara bersamaan, dan pastikan `apkUrl` menunjuk ke APK rilis di repositori ini.
