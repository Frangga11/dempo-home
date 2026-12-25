<p align="center">
  <img src="docs/dempo/sampul.jpg" alt="Kabut pagi di kaki Gunung Dempo, Pagar Alam" width="100%">
</p>

<p align="center">
  <img src="docs/dempo/logo/dempo-home-logo.png" alt="Logo Dempo Home" width="140">
</p>

<h1 align="center">Dempo Home</h1>

<p align="center">
  <b>Layar utama untuk Android TV yang ringan, jernih, dan dekat dengan keseharian keluarga.</b><br>
  Aplikasi, waktu salat, azan, cuaca, dan kualitas udara dalam satu tampilan kaca.<br>
  Dibuat di Pagar Alam, di kaki Gunung Dempo.
</p>

<p align="center">
  <code>id.dempo.home</code> · versi 1.0.2 · Android 8.0 atau lebih baru
</p>

---

## Kenapa Dempo Home

Layar utama bawaan Android TV penuh iklan dan baris konten yang berat. Dempo Home
menggantinya dengan satu halaman yang rapi: aplikasi Anda, informasi yang benar-benar dipakai setiap hari,
dan pemandangan yang menenangkan di belakangnya.

- **Satu tampilan, semua yang penting.** Jam, lokasi, cuaca, kualitas udara, jadwal salat, dan ayat pilihan
  ada di layar utama, tanpa membuka aplikasi lain.
- **Untuk seluruh keluarga.** Profil terpisah, foto profil sendiri, pengawasan orang tua dengan PIN, dan batas
  waktu menonton untuk anak.
- **Dibuat untuk remote.** Semua bisa dijangkau dengan tombol arah dan OK; kursor selalu tahu ke mana harus
  kembali.
- **Ringan dan bebas iklan.** Tanpa iklan yang mengganggu, hemat memori, dan responsif. Azan memakai alarm sistem, dan
  launcher diam saat aplikasi lain dipakai. Yang tetap siaga hanya layanan yang Anda aktifkan sendiri: tombol Home,
  tombol Input, dan judul lagu.

## Tampilan

<table>
  <tr>
    <td width="50%"><img src="docs/dempo/layar-utama.jpg" alt="Layar utama"><br><sub><b>Layar utama.</b> Jam,
    kapsul lokasi dan cuaca, ayat pilihan, jadwal salat, dan dock aplikasi.</sub></td>
    <td width="50%"><img src="docs/dempo/cuaca.jpg" alt="Cuaca dan kualitas udara"><br><sub><b>Cuaca dan
    kualitas udara.</b> Kartu kaca di atas langit yang bergerak sesuai cuaca, siang dan malam.</sub></td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/dempo/pengaturan.jpg" alt="Pengaturan"><br><sub><b>Pengaturan.</b> Enam
    tab yang jelas, dengan pencarian.</sub></td>
    <td width="50%"><img src="docs/dempo/layar-siaga.jpg" alt="Layar siaga"><br><sub><b>Layar siaga.</b> Jam,
    tanggal Masehi dan Hijriah, serta hitung mundur ke salat berikutnya.</sub></td>
  </tr>
</table>

<sub>Tangkapan layar diambil dari pengujian otomatis, dengan data contoh.</sub>

## Fitur

### Layar utama
- Dock aplikasi 4, 5, atau 6 kolom, mendatar atau tegak; tahan OK pada aplikasi untuk memindahkannya.
- Kapsul atas: lokasi dan ketinggian (mdpl), cuaca dan indeks kualitas udara.
- Wallpaper bawaan berisi lima foto Pagar Alam dan Gunung Dempo, lengkap dengan lokasi, judul, dan
  deskripsinya. Bisa diganti dengan koleksi daring atau foto sendiri.
- Efek kaca bisa dimatikan untuk tampilan yang lebih polos dan kontras.

### Salat dan ibadah
- Jadwal salat lima waktu plus terbit, dihitung di TV dengan metode **Kemenag RI**, tanpa internet. Untuk Kota
  Pagar Alam sudah diuji terhadap jadwal resmi Kemenag 2026, setiap hari: selisih paling banyak 1 menit.
- Azan pada setiap waktu salat, bisa dinyalakan atau dimatikan per waktu, dengan tes azan.
- Ayat pilihan dan doa yang berganti, lengkap dengan terjemahan; tekan untuk membaca utuh.
- Tanggal Hijriah di layar utama dan layar siaga.

### Cuaca dan kualitas udara
- Suhu, terasa seperti, tertinggi dan terendah, kelembapan, angin dengan arahnya, hembusan, titik embun,
  tekanan, dan indeks UV.
- Indeks kualitas udara beserta NO₂, O₃, SO₂, CO, PM2.5, dan PM10.
- Prakiraan tiga jam ke depan dan tujuh hari, jam terbit dan terbenam matahari.
- Semuanya dalam satu layar tanpa menggulir, di atas latar langit yang bergerak.

### Keluarga
- Beberapa profil, masing-masing dengan nama dan avatar; foto profil dikirim dari HP dengan memindai QR.
- Pengawasan orang tua dengan PIN.
- Batas waktu menonton. Saat waktu habis, TV tidak dimatikan paksa: muncul pilihan untuk lanjut menonton
  dengan PIN atau mematikan TV.

### Layar siaga
- Empat bentuk widget: Linear, Kolom, Bentang, dan Ringkas, dengan kaca bening yang menyatu dengan foto.
- Foto keluarga dikirim dari HP lewat QR; posisi widget bisa digeser dengan remote.

### Perangkat TV
- Pindah ke input HDMI, Wi-Fi, bahasa, mulai ulang, dan matikan dari Pengaturan Cepat.
- Spesifikasi TV yang lengkap.
- Pembersihan cache aplikasi TV secara berkala.
- Tiga paket suara antarmuka, dengan tingkat volume sendiri.

### Lokasi
- Cari lokasi TV dengan mengetik, sampai tingkat kelurahan; ketinggian dihitung otomatis.

## Pemasangan

Dempo Home dipasang lewat ADB, dari komputer atau dari aplikasi ADB di HP Android.

1. **Nyalakan debugging di TV.** Pengaturan → Preferensi Perangkat → Tentang → tekan OK pada **Build** tujuh
   kali, lalu buka Opsi Pengembang dan nyalakan **USB debugging** (juga **Network debugging** bila ada). Letak
   menu ini berbeda pada tiap merek; panduan per model ada di [docs/DEVICES.md](docs/DEVICES.md).
2. **Pasang APK.**
   ```
   adb install Dempo-Home-1.0.2.apk
   ```
3. **Jadikan layar utama.**
   ```
   adb shell cmd package set-home-activity id.dempo.home/com.gathin.tvhome.MainActivity
   ```
4. **Tekan Home** di remote. Dempo Home akan meminta lokasi saat pertama kali dibuka.

Kalau tombol Home masih membuka layar bawaan, launcher bawaan bisa dinonaktifkan (tidak dihapus, dan bisa
dinyalakan lagi kapan saja):

```
adb shell pm disable-user --user 0 com.google.android.tvlauncher
```

**Kembali ke layar bawaan:** nyalakan lagi launcher bawaan dengan
`adb shell pm enable com.google.android.tvlauncher`, lalu copot Dempo Home dengan
`adb uninstall id.dempo.home`. Selalu nyalakan launcher bawaan dulu, supaya tombol Home tidak kehilangan
tujuan.

> Nama paket Java di dalam kode tetap `com.gathin.tvhome`, jadi nama kelas pada perintah ADB ditulis lengkap.

### Membersihkan TV dari iklan dan aplikasi bawaan

Panduan debloat yang aman per model TV, dengan daftar paket yang sudah diuji dan skrip untuk mengembalikannya,
ada di [docs/CLEANYOURTV-README.md](docs/CLEANYOURTV-README.md).

## Perangkat yang sudah diuji

| Perangkat | Sistem | Status |
|---|---|---|
| Xiaomi TV Stick 4K (MiTV-AYFR0) pada TV LG | Android TV 11, 2 GB RAM | Dipakai sehari-hari |
| Polytron Android TV | Android TV, dengan input HDMI | Diuji |

Dempo Home menyesuaikan diri dengan layar 720p, 1080p, dan 4K. Ia tidak berjalan di TV Samsung (Tizen), LG
(webOS), atau TV dengan sistem lain selain Android TV; untuk TV seperti itu, pasang box Android TV di port
HDMI-nya.

## Privasi dan jaringan

Dempo Home tidak memakai akun, tidak mengumpulkan data, dan tidak mengirim apa pun tentang Anda. Koneksi
internet hanya dipakai untuk mengambil:

| Untuk | Dari |
|---|---|
| Cuaca dan kualitas udara | [Open-Meteo](https://open-meteo.com) |
| Pencarian lokasi | [OpenStreetMap Nominatim](https://nominatim.openstreetmap.org) |
| Ayat pilihan | [Quran.com](https://quran.com) |
| Rekaman azan | archive.org |
| Wallpaper koleksi daring | Unsplash dan Pexels |

Foto profil, foto layar siaga, dan data ulang tahun keluarga dikirim dari HP langsung ke TV melalui jaringan
rumah, dan tidak pernah keluar dari rumah. Data keluarga hanya tersimpan di TV, tidak ikut cadangan pengaturan.

## Untuk pengembang

```
python3 -m unittest discover -s tests
cd launcher && ./gradlew testReleaseUnitTest assembleRelease
```

- Setiap perubahan diperiksa oleh CI: tes kontrak, tes unit, dan build APK.
- Cara membuat rilis bertanda tangan ada di [docs/RELEASE.md](docs/RELEASE.md).
- Prinsip kerja ada di [docs/PRINSIP_KERJA.md](docs/PRINSIP_KERJA.md), dan aturan untuk AI di [AGENTS.md](AGENTS.md).

## Asal dan kredit

Dempo Home adalah kelanjutan dari [Glass TV Home](https://github.com/aqmangge/glass-tv-home) karya aqmangge
(@imsomangge), yang dibangun di atas [Clean Your TV](https://github.com/Gathin23/cleanyourtv) karya Gathin.
Sebagian tampilan dan navigasinya diadaptasi dari
[TV Home Universal](https://github.com/destradess/tv-home-universal) karya Mihir Gupta. Semuanya berlisensi
MIT; lihat [LICENSE](LICENSE) dan [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

- Huruf Inter dan Amiri Quran berlisensi SIL Open Font License (`launcher/FONT-LICENSE-OFL.txt` dan
  [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)).
- Ikon dari Material Symbols (Apache 2.0).
- Foto koleksi wallpaper daring berasal dari Unsplash dan Pexels, dan diambil langsung
  oleh TV Anda.
- Lima wallpaper bawaan Pagar Alam dan Gunung Dempo milik pembuat Dempo Home.

<p align="center"><sub>Dempo Home · Pagar Alam, Sumatera Selatan</sub></p>
