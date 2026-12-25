# Rilis Dempo Home

APK Dempo Home **tidak disimpan di folder ini**. Setiap versi dibangun dan ditandatangani dengan kunci rilis
oleh GitHub Actions, lalu dilampirkan ke halaman
[Releases](https://github.com/Frangga11/dempo-home/releases) sebagai berkas `.apk` yang bisa langsung diunduh.

- **1.0.2**: `https://github.com/Frangga11/dempo-home/releases/download/v1.0.2/Dempo-Home-1.0.2.apk`
- **1.0.1**: `https://github.com/Frangga11/dempo-home/releases/download/v1.0.1/Dempo-Home-1.0.1.apk`
- **1.0.0**: `https://github.com/Frangga11/dempo-home/releases/download/v1.0.0/Dempo-Home-1.0.0.apk`. Versi ini belum bisa
  memperbarui dirinya sendiri. Pasang versi terbaru sekali secara manual; sesudah itu pembaruan bisa dilakukan dari TV.
- Paket: `id.dempo.home`, Android 8.0 atau lebih baru.
- Cara memasang ada di [README](../README.md#pemasangan); cara membuat rilis ada di
  [docs/RELEASE.md](../docs/RELEASE.md).

## version.json

Berkas inilah yang memberi tahu TV bahwa ada versi baru. Dempo Home memeriksanya paling sering sekali sehari, memberi tahu
sekali untuk setiap versi, dan baru mengunduh serta memasangnya setelah seseorang menekan **Perbarui Sekarang** di
Pengaturan → Umum.

Pada setiap rilis, ubah `versionCode`, `versionName`, `apkUrl`, dan `changelog` di sini bersamaan dengan
`launcher/app/build.gradle`. Langkah lengkapnya ada di [docs/RELEASE.md](../docs/RELEASE.md).

Pembaruan hanya bisa dipasang bila versi lama dan baru ditandatangani dengan kunci rilis yang sama. TV yang masih memakai APK
uji dari CI harus mencopotnya dulu satu kali.
