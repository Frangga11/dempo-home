# Panduan Pengguna Dempo Home

Panduan ini untuk siapa saja yang memakai Dempo Home di rumah: cara memasang, cara memakai dengan remote, dan
penjelasan setiap pengaturan. Versi bahasa Inggris: [USER_GUIDE.md](USER_GUIDE.md).

Dempo Home versi 1.0.2 · paket `id.dempo.home` · Android TV atau Google TV, Android 8.0 atau lebih baru.

## Daftar isi

1. [Apa itu Dempo Home](#1-apa-itu-dempo-home)
2. [Apakah TV saya bisa](#2-apakah-tv-saya-bisa)
3. [Memasang](#3-memasang)
4. [Mengenal layar utama](#4-mengenal-layar-utama)
5. [Memakai remote](#5-memakai-remote)
6. [Pengaturan Cepat](#6-pengaturan-cepat)
7. [Pengaturan lengkap](#7-pengaturan-lengkap)
8. [Salat, azan, dan ayat harian](#8-salat-azan-dan-ayat-harian)
9. [Cuaca dan kualitas udara](#9-cuaca-dan-kualitas-udara)
10. [Keluarga: profil, Mode Anak, dan batas waktu menonton](#10-keluarga-profil-mode-anak-dan-batas-waktu-menonton)
11. [Layar Siaga](#11-layar-siaga)
12. [Wallpaper dan foto dari HP](#12-wallpaper-dan-foto-dari-hp)
13. [Layanan tombol Home](#13-layanan-tombol-home)
14. [Kembali ke layar bawaan TV](#14-kembali-ke-layar-bawaan-tv)
15. [Masalah yang sering terjadi](#15-masalah-yang-sering-terjadi)

---

## 1. Apa itu Dempo Home

Dempo Home adalah layar utama (launcher) untuk Android TV. Layar bawaan yang penuh iklan dan rekomendasi diganti
dengan satu halaman yang tenang: aplikasi Anda, jam, cuaca, kualitas udara, jadwal salat, dan ayat pilihan, dengan
foto Pagar Alam dan Gunung Dempo di belakangnya.

- Tidak memakai akun dan tidak mengumpulkan data.
- Diam saat Anda menonton. Azan memakai alarm sistem, dan yang tetap siaga hanya layanan yang Anda nyalakan sendiri:
  tombol Home, tombol Input, dan judul lagu.
- Semua bisa dijangkau dengan tombol arah dan OK di remote.
- TV tidak perlu di-root, dan layar bawaan bisa dikembalikan kapan saja (lihat [bagian 14](#14-kembali-ke-layar-bawaan-tv)).

## 2. Apakah TV saya bisa

Yang menentukan adalah sistem operasinya, bukan mereknya. Buka **Pengaturan → Preferensi Perangkat → Tentang**
di TV.

| Sistem di TV | Dempo Home |
|---|---|
| Android TV atau Google TV, Android 8 atau lebih baru | Bisa, sebagai layar utama |
| Android TV 5, 6, atau 7 | Tidak bisa (perlu Android 8) |
| Samsung (Tizen), LG (webOS), VIDAA, Roku, Fire TV | Tidak bisa |

TV yang tidak mendukung tetap bisa memakai Dempo Home lewat **stick atau box Android TV** di port HDMI-nya. Pembuatnya
pun memakainya begitu setiap hari: Xiaomi TV Stick 4K (MiTV-AYFR0) di TV LG.
Daftar perangkat yang sudah diuji ada di [docs/DEVICES.md](docs/DEVICES.md).

Dempo Home menyesuaikan diri dengan layar 720p, 1080p, dan 4K.

## 3. Memasang

Dempo Home dipasang lewat ADB, dari HP Android atau dari komputer. Ada tiga langkah: nyalakan debugging di TV,
pasang APK, lalu jadikan layar utama.

### 3.1 Siapkan APK

Unduh `Dempo-Home-1.0.2.apk` dari halaman
[Releases](https://github.com/Frangga11/dempo-home/releases), atau minta berkasnya dari pembuat Dempo Home.

### 3.2 Nyalakan debugging di TV

1. Buka **Pengaturan → Preferensi Perangkat → Tentang**.
2. Tekan OK pada **Build** tujuh kali sampai muncul tulisan bahwa Anda sudah menjadi pengembang.
3. Kembali, buka **Opsi Pengembang**, lalu nyalakan **USB debugging**, dan **Network debugging** bila ada.
4. Catat alamat IP TV di **Pengaturan → Jaringan & Internet**, pada jaringan Wi-Fi yang tersambung.

Letak menu ini bisa berbeda pada tiap merek. Catatan per model ada di folder [examples/](examples/).

### 3.3 Cara A: dari HP Android (tanpa komputer)

1. Pasang aplikasi ADB di HP (misalnya Bugjaeger atau aplikasi ADB lain) dan pastikan HP satu Wi-Fi dengan TV.
2. Sambungkan aplikasi ke alamat IP TV, port 5555.
3. Saat TV menampilkan **Allow USB debugging?**, centang **Always allow** lalu tekan OK.
4. Pasang berkas `Dempo-Home-1.0.2.apk` dari aplikasi itu.
5. Jalankan perintah berikut di menu shell aplikasi, agar tombol Home membuka Dempo Home:

   ```
   cmd package set-home-activity id.dempo.home/com.gathin.tvhome.MainActivity
   ```

### 3.4 Cara B: dari komputer

```
adb connect <IP-TV>:5555
adb install Dempo-Home-1.0.2.apk
adb shell cmd package set-home-activity id.dempo.home/com.gathin.tvhome.MainActivity
```

Bisa juga dibantu asisten AI dengan [PROMPT.md](PROMPT.md). Asisten akan mencadangkan pengaturan, merapikan aplikasi
bawaan, memasang Dempo Home, lalu memeriksa hasilnya.

### 3.5 Kalau tombol Home masih membuka layar bawaan

Beberapa TV terus kembali ke launcher bawaannya. Nonaktifkan launcher bawaan (tidak dihapus, dan bisa
dinyalakan lagi):

```
adb shell pm disable-user --user 0 com.google.android.tvlauncher
```

Nama paket launcher bawaan berbeda per merek; pada Google TV namanya biasanya `com.google.android.apps.tv.launcherx`,
dan pemandu penyiapan `com.google.android.tungsten.setupwraith` kadang ikut merebut tombol Home. Sebagai
alternatif tanpa menonaktifkan apa pun, nyalakan [layanan tombol Home](#13-layanan-tombol-home).

### 3.6 Pertama kali dibuka

Saat pertama kali dibuka di TV baru, Dempo Home menampilkan **Panduan awal**. Layar pertama mengenalkan
Dempo Home secara singkat, lalu Anda memilih cara memulai: **Mulai**, **Pulihkan dari cadangan** (salin pengaturan TV
lain lewat QR), atau **Lewati**. Setelah itu ada enam langkah, masing-masing satu layar:

1. **Bahasa**: Indonesia atau English.
2. **Internet dan Bluetooth**: menunjukkan sambungan TV sekarang. Tekan OK untuk membuka halaman Wi-Fi TV; kabel LAN
   dikenali sendiri. Bluetooth (remote, speaker, headset, gamepad) opsional. Tanpa internet pun bisa lanjut.
3. **Lokasi TV**: ketik desa atau kelurahan, lalu pilih dari daftar. Jadwal salat dihitung untuk kabupaten atau kota
   tempat desa itu berada, dan namanya ditampilkan. Kalau zona waktu TV berbeda dengan daerahnya (WIB, WITA, WIT), ada
   tombol menuju pengaturan Tanggal & waktu.
4. **Salat**: azan, ayat harian, dan Mode Ramadan.
5. **Aktifkan Dempo Home**: menjadikannya launcher utama dan membuat tombol Home di remote membukanya.
   - Debugging TV sudah menyala? Cukup tekan **Aktifkan semua**. TV bertanya sekali "Izinkan debugging USB?"; centang
     *Selalu izinkan*, lalu OK. Waktu istirahat TV ikut diatur: 15 menit Layar Siaga, 30 menit screensaver, 60 menit
     TV tidur. Semuanya bisa diganti atau dikembalikan ([bagian 11](#11-layar-siaga)).
   - Belum menyala? Ikuti **Cara cepat** di layar: tekan *Build* 7 kali di halaman Tentang, lalu nyalakan *Debugging
     USB*. Bisa juga mengaktifkannya satu per satu.
   - Yang opsional: **Izin akses notifikasi**, supaya judul lagu tampil di Beranda, dan tombol Input untuk memilih HDMI
     (hanya di TV yang punya HDMI).
   - **Uji tombol Home**: tekan OK, lalu Home di remote. Barisnya hilang setelah berhasil.
   - **Lewati** melompati yang belum diatur. **Lanjut** mengingatkan dulu bila tombol Home belum aktif. Launcher bawaan TV
     tidak dimatikan.
6. **Kenali remote**: gambar remote dan fungsi tombolnya. Tekan tombol arah atau tahan OK, gambarnya ikut menyala.

Selama panduan tampil, hanya tombol arah, OK, Kembali, volume, dan daya yang bekerja. Sebelum tombol Home aktif, menekan
Home bisa menutup panduan, tetapi panduan terbuka lagi di langkah yang sama begitu Dempo Home tampil.

Layar terakhir merangkum keadaan TV, dengan satu tombol besar **Masuk ke Beranda**. TV yang hanya memperbarui
Dempo Home tidak melihat panduan ini. Panduan bisa dibuka lagi kapan saja di Pengaturan › Umum › Panduan awal.

### 3.7 Memperbarui ke versi baru

**Dari TV (versi 1.0.1 ke atas).** Dempo Home memberi tahu sekali saat ada versi baru. Buka **Pengaturan → Umum**, pilih
pembaruannya, lalu tekan **Perbarui Sekarang**. Saat pertama kali, Android meminta izin memasang aplikasi dari Dempo
Home. Tidak ada yang dipasang sebelum Anda menyetujuinya.

**Dengan berkas APK.** Pasang versi baru langsung di atas yang lama, dengan cara yang sama seperti 3.3 atau 3.4
(`adb install -r`). Ini juga cara untuk versi 1.0.0, yang belum bisa memperbarui dirinya sendiri.

Pengaturan, profil, dan foto tetap tersimpan. Pengecualiannya hanya APK uji dari CI, yang memakai kunci berbeda: Dempo Home
harus dicopot dulu sebelum memasang APK rilis, dan pengaturannya di TV itu ikut hilang.

### 3.8 Membersihkan iklan dan aplikasi bawaan (opsional)

Panduan debloat yang aman per model TV ada di [docs/CLEANYOURTV-README.md](docs/CLEANYOURTV-README.md). Semuanya
memakai `pm disable-user`, jadi bisa dikembalikan.

## 4. Mengenal layar utama

**Bagian atas**

- **Jam dan tanggal**, dengan tanggal Hijriah.
- **Kapsul lokasi dan ketinggian** (misalnya Pagar Alam, dalam mdpl). Tekan untuk mengganti lokasi.
- **Kapsul cuaca dan kualitas udara**. Tekan untuk membuka layar cuaca lengkap.
- **Kapsul Ramadan**, hanya selama Ramadan, di bawah kapsul cuaca: hitung mundur ke imsak atau berbuka. Tekan
  untuk kartu lengkapnya (lihat bagian 8).
- **Kapsul navigasi**: **Beranda**, **Profil** (ganti pengguna dan Mode Anak), dan **Pengaturan** (membuka
  Pengaturan Cepat).
- **Kapsul Wi-Fi dan mikrofon**: Wi-Fi menampilkan jaringan yang tersambung; mikrofon membuka Google Assistant.

**Bagian tengah**

- **Jadwal salat** hari ini, dengan waktu berikutnya ditandai.
- **Ayat dan doa harian** di atas jadwal salat. Tekan untuk membacanya utuh dengan terjemahan.
- **Judul wallpaper**: nama tempat dan keterangan foto yang sedang tampil. Saat musik atau video diputar, tempatnya dipakai
  untuk judul yang sedang berjalan.

**Bagian bawah**

- **Dock**: baris aplikasi utama, 4, 5, atau 6 kolom.
- **Daftar aplikasi lainnya** di bawah Dock, muncul saat Anda menekan Bawah.

## 5. Memakai remote

| Tombol | Fungsinya |
|---|---|
| Arah | Memindahkan kursor. Atas dari Dock menuju kapsul di atas; Bawah dari Dock membuka daftar aplikasi lainnya. |
| OK | Membuka aplikasi atau tombol yang dipilih. |
| OK, tahan pada aplikasi | Memindahkan aplikasi. Geser dengan tombol arah, tekan OK untuk meletakkan. |
| OK, tahan pada kapsul Pengaturan | Membuka pengaturan Android TV. |
| OK, tahan pada kapsul Wi-Fi | Membuka pengaturan Wi-Fi Android. |
| Home, sekali | Kembali ke Dempo Home dari aplikasi mana pun. |
| Home, tahan | Membuka Pengaturan, bila [layanan tombol Home](#13-layanan-tombol-home) aktif. |
| Kembali | Menutup popup, atau keluar satu tingkat. |

Di dalam Pengaturan: OK atau Kanan untuk masuk ke halaman, Kiri atau Kembali untuk keluar.

## 6. Pengaturan Cepat

Pilih kapsul **Pengaturan** di layar utama. Isinya:

- **Wi-Fi**: status jaringan, daftar jaringan di sekitar, dan jalan pintas ke pengaturan Wi-Fi.
- **Input**: pindah ke HDMI atau sumber lain.
- **Bahasa**.
- **Restart TV**: menutup aplikasi yang berjalan lalu menyalakan TV lagi.
- **Matikan TV** atau **Tidurkan**: tidur mematikan layar dan bisa dinyalakan lagi dengan remote.
- **Bersihkan cache**: menghapus berkas sementara. Akun dan data aplikasi tetap aman.
- **Wallpaper**: tampilkan foto berikutnya, atur jeda pergantian, atau kelola foto.
- **Pengaturan Launcher TV**: membuka pengaturan lengkap Dempo Home ([bagian 7](#7-pengaturan-lengkap)).
- **Pengaturan Android TV**: membuka pengaturan sistem.

## 7. Pengaturan lengkap

Buka dari **Pengaturan Cepat → Pengaturan Launcher TV**. Ada enam tab di kiri dan kolom pencarian di atasnya.

| Tab | Isinya |
|---|---|
| **Profil** | Nama dan avatar profil, foto avatar dari HP, daftar profil, Mode Anak, kunci dan sembunyikan aplikasi, PIN orang tua, batas waktu menonton, anggota keluarga (ulang tahun) |
| **Layar Utama** | Dock (horizontal atau vertikal, 4/5/6 aplikasi), urutan aplikasi, sembunyikan aplikasi dari beranda, hapus aplikasi, kapsul atas, panel jadwal salat, ayat harian, Mode Ramadan, azan dan pengingat |
| **Tampilan** | Koleksi wallpaper, ganti otomatis, foto sendiri, efek kaca, animasi dan cahaya ikon, animasi cuaca |
| **Layar Siaga** | Layar Siaga otomatis, bentuk dan posisi widget, foto keluarga, serta kapan screensaver Android muncul dan TV tidur |
| **Perangkat TV** | Launcher utama, layanan tombol Home, layanan tombol Input, akses notifikasi (judul musik), suara launcher dan volumenya, matikan dan mulai ulang TV, bersihkan cache |
| **Umum** | Lokasi TV, sumber jadwal salat, koreksi tanggal Hijriah, bahasa, pembaruan, cadangan pengaturan, Spesifikasi TV, tips remote, pengaturan Android |

**Efek kaca** (tab Tampilan): saat dimatikan, kapsul, Dock, popup, dan kartu pengingat berganti menjadi **kaca gelap**.
Wallpaper masih terlihat di baliknya, tetapi tulisan jauh lebih kontras dan kerja TV lebih ringan. Cocok untuk orang tua
atau siapa pun yang penglihatannya mulai berkurang.

**Suara launcher** (tab Perangkat TV): tiga paket suara navigasi, yaitu PS5 (lembut dan pendek, pilihan
bawaan), Switch (klik yang tegas), dan PS2 (dentang ala menu PS2), atau tanpa suara, dengan volume sendiri.

**Spesifikasi TV** (tab Umum): RAM, prosesor, layar dan HDR, format video dan audio yang didukung perangkat
keras, penyimpanan, jaringan, dan lama TV menyala, dibaca langsung dari TV saat dibuka.

## 8. Salat, azan, dan ayat harian

- **Jadwal salat**: lima waktu ditambah terbit, dihitung di TV dengan metode **Kemenag RI** (Subuh 20°, Isya
  18°, ihtiyat dan pembulatan Kemenag) dari koordinat lokasi TV, tanpa internet. Untuk Kota Pagar Alam hasilnya
  sudah dicocokkan dengan jadwal resmi Kemenag 2026 setiap hari: selisih paling banyak 1 menit. Untuk daerah
  lain dipakai cara yang sama; ketinggian tempat ikut dihitung bila diketahui.
- **Sumber jadwal salat** (tab Umum): menunjukkan **Hisab Kemenag RI**; tekan untuk penjelasan singkatnya.
- **Azan dan pengingat** (tab Layar Utama → Azan dan pengingat): kartu azan muncul di atas aplikasi apa pun dan
  ditutup dengan OK atau Kembali. Pilih suaranya: Masjidil Haram (Makkah), Masjid Nabawi (Madinah), nada
  pendek, atau tanpa suara. Setiap waktu salat bisa dinyalakan atau dimatikan sendiri,
  dan ada tombol untuk mencoba azannya.
- **5 menit sebelum azan** (di halaman yang sama, sudah menyala dari awal): satu kalimat muncul di pojok kanan atas,
  misalnya "Azan Maghrib 5 menit lagi, pukul 18.24", lalu hilang sendiri setelah 10 detik. Remote tetap untuk tontonan
  Anda. Kalau peringatan batas waktu menonton muncul bersamaan, yang lebih dulu bergeser ke kiri.
- **Posisi pengingat**: menampilkan contoh dan menanyakan apakah tulisannya terlihat utuh. Kalau TV memotong tepi layar,
  pilih **Tidak, tepinya terpotong**, dan pengingat turun sejajar kapsul Wi-Fi.
- **Tampil di atas aplikasi lain**: dengan [layanan tombol Home](#13-layanan-tombol-home) menyala, pengingat dan ucapan
  ulang tahun juga muncul di atas YouTube, Netflix, dan aplikasi lain. Kalau layanan itu mati, berikan izinnya lewat
  **Izin tampil di atas aplikasi** di halaman Azan dan pengingat. Tanpa keduanya, pengingat hanya muncul di layar utama.
- **Ayat dan doa harian**: berganti setiap hari, dengan terjemahan. Ayat menyatu dengan panel jadwal salat, jadi panel itu
  harus menyala.
- **Mode Ramadan** (tab Layar Utama → Layar & Dock → Salat, sudah menyala dari awal): selama Ramadan, sebuah kapsul
  muncul di bawah kapsul cuaca. Malam hari isinya hitung mundur ke imsak (10 menit sebelum Subuh), siang hari ke waktu
  berbuka, dan saat Maghrib menampilkan "Selamat berbuka". Tekan OK untuk kartu lengkapnya: hari puasa ke berapa, hitung
  mundur, jam Imsak, Subuh, dan Maghrib, serta tanggal Hijriah. Kalau tanggalnya berbeda dengan hasil sidang isbat, tekan
  OK pada **Sesuaikan**.
- **Doa berbuka puasa** (halaman Azan dan pengingat, sudah menyala dari awal): selama Ramadan, tepat saat Maghrib muncul
  kartu doa berbuka dengan teks Arab, cara membaca, arti, dan riwayatnya. Doanya dibacakan sekali, lalu azan menyusul di
  atasnya. Tekan OK atau Kembali untuk menutup azan, sekali lagi untuk menutup doa. Kalau azan Maghrib dimatikan, hanya
  kartu doa yang muncul. **Coba doa berbuka, lalu azan** menampilkannya kapan saja.
- **Koreksi tanggal Hijriah** (tab Umum → Lokasi TV, juga di kartu Ramadan): geser tanggal Hijriah satu hari
  agar sama dengan hasil sidang isbat. Koreksi ini juga mengubah tanggal Hijriah di judul jadwal salat dan
  menentukan hari pertama Ramadan.

## 9. Cuaca dan kualitas udara

Tekan kapsul cuaca di layar utama. Dalam satu layar tanpa menggulir:

- Suhu, terasa seperti, tertinggi dan terendah, kelembapan, angin dan arahnya, hembusan maksimum, titik
  embun, tekanan, indeks UV, serta jam terbit dan terbenam matahari.
- Indeks kualitas udara beserta NO₂, O₃, SO₂, CO, PM2.5, dan PM10.
- Prakiraan tiga jam ke depan dan tujuh hari.

Data cuaca dan udara berasal dari Open-Meteo. Gunakan **Perbarui cuaca** untuk memuat ulang.

## 10. Keluarga: profil, Mode Anak, dan batas waktu menonton

**Profil**: pilih kapsul **Profil** di layar utama untuk berganti pengguna. Setiap profil punya nama dan avatar
sendiri. Foto avatar bisa dikirim dari HP dengan memindai kode QR.

**PIN orang tua**: PIN bawaan adalah `0000`. Ganti segera di tab **Profil**; Dempo Home tidak menerima `0000`
sebagai PIN baru.

**Mode Anak**: menerapkan daftar **kunci aplikasi dengan PIN** dan **sembunyikan aplikasi** yang Anda pilih.
Menyalakan dan mematikannya perlu PIN. Profil yang ditandai sebagai profil anak membatasi aplikasi, dan
keluar dari profil itu perlu PIN.

**Batas waktu menonton** (tab Profil):

- **Timer sekali**: layar waktu habis muncul setelah waktu yang dipilih; bisa diperpanjang atau dihentikan.
- **Batas harian**: dihitung hanya saat TV menyala, mulai lagi setiap pukul 00.00.
- **Jam tidur**: di antara dua jam yang Anda tentukan, waktu menonton habis, juga bila TV dinyalakan lagi.
- **Peringatan**: kartu kecil di pojok kanan atas 5 menit sebelum waktu habis, hilang sendiri setelah 10 detik
  dan tidak mengambil remote.
- **Saat waktu habis**, TV tidak dimatikan paksa. Muncul pilihan **Lanjutkan menonton** (dengan PIN, lalu pilih
  berapa lama lagi, atau lanjut tanpa timer sampai TV dimatikan) atau **Matikan TV**. Tombol Matikan TV bisa
  diatur menjadi siaga (seperti tombol daya di remote) atau mati total.
- **Jika tidak ada pilihan**: layar menunggu, atau masuk siaga setelah waktu yang Anda tentukan.

Agar layar waktu habis tampil di atas aplikasi lain, nyalakan [layanan tombol Home](#13-layanan-tombol-home).

**Anggota keluarga dan ulang tahun** (tab Profil → Daftar profil → **Anggota keluarga**): daftar ini terpisah dari profil
TV.

- **Mengisi data**: tekan **Tambah anggota keluarga**, pindai kode QR dengan HP di Wi-Fi yang sama, lalu isi nama, sebutan
  (misalnya Ayah, Anak ke-1, atau Kakek), jenis kelamin, tempat dan tanggal lahir, dan pesan ucapan.
- **Dua kelompok**: **Keluarga inti** (ayah, ibu, anak) dan **Keluarga besar** (kakek, nenek, om, bibi). Kelompoknya terpilih
  otomatis dari sebutan dan bisa diganti. Keluarga besar baru tampil setelah ada anggotanya. Urutannya selalu dari yang
  tertua.
- **Pada hari ulang tahunnya**, kartu ucapan muncul sekali setiap kali TV dinyalakan, lengkap dengan umur, pesan Anda, dan
  melodi pendek yang bisa dimatikan. Tekan OK atau Kembali untuk menutupnya. Kalau ada dua orang yang berulang tahun, OK
  menampilkan kartu berikutnya. Yang lahir 29 Februari diberi ucapan pada 28 Februari di tahun biasa.
- **Pratinjau** menampilkan kartu seseorang kapan saja.

Data keluarga **hanya disimpan di TV ini**. Data itu tidak ikut cadangan pengaturan dan tidak dikirim ke mana pun.

**Cadangkan dan pulihkan** (tab Umum → Cadangan & pulihkan): pindai kode QR dengan HP untuk menyimpan pengaturan TV sebagai
satu berkas kecil, atau memulihkannya di TV yang sama maupun TV lain. Isinya urutan aplikasi, tampilan, lokasi, azan, Layar
Siaga, profil, dan aturan menonton. PIN dan foto tidak ikut.

## 11. Layar Siaga

Bila **Layar Siaga otomatis** aktif, jam dan jadwal salat muncul setelah layar utama diam 15 menit. Tekan
tombol apa pun untuk kembali.

- **Bentuk widget**: Linear, Kolom, Bentang, atau Ringkas, berisi jam, tanggal Masehi dan Hijriah, cuaca, dan
  hitung mundur ke salat berikutnya, dengan kaca bening yang menyatu dengan foto.
- **Posisi widget**: geser langsung di layar dengan tombol arah, lalu simpan.
- **Foto keluarga**: unggah dari HP dengan memindai kode QR, sampai 100 foto (maksimal 60 MB per foto, total
  512 MB). Foto berganti setiap 20 detik di belakang jam. Wallpaper layar utama tidak berubah.
- **Lihat sekarang**: membuka Layar Siaga dengan pengaturan saat ini.
- **Android**: apa yang terjadi setelah Layar Siaga. Tekan **Pakai waktu yang disarankan** untuk urutan ini, dihitung
  sejak remote terakhir ditekan: 15 menit Layar Siaga, 30 menit screensaver Android, 60 menit TV tidur. Tiap waktu
  dan tampilan screensavernya bisa dipilih sendiri, dan **Kembalikan setelan lama TV** membatalkan semuanya. Bagian
  ini memerlukan debugging TV; langkahnya muncul di layar. Tanpa debugging, Layar Siaga tetap bekerja. Sebagian merek
  punya timer mati otomatis sendiri, yang hanya bisa diubah di pengaturan TV itu.

## 12. Wallpaper dan foto dari HP

- **Bawaan**: lima foto Pagar Alam dan Gunung Dempo, lengkap dengan judul dan keterangannya, tanpa internet.
- **Koleksi daring**: Alam, Kota, Laut, Luar angkasa, dan Minimalis gelap (cocok untuk OLED). Gambar diunduh
  saat koleksi pertama kali dipilih.
- **Foto sendiri**: pilih **Unggah foto**, pindai kode QR dengan HP yang satu Wi-Fi dengan TV, lalu pilih foto
  (JPG, PNG, atau WEBP). Foto bisa dijadikan wallpaper tetap, ditampilkan bergantian, atau dihapus dari TV;
  foto di HP tidak terpengaruh.
- **Ganti otomatis**: jeda pergantian wallpaper, urutan acak atau berurutan, atau manual.

Foto yang dikirim dari HP berjalan langsung ke TV lewat jaringan rumah dan tidak keluar dari rumah.

## 13. Layanan tombol Home

Beberapa TV mengunci tombol Home ke launcher bawaannya. **Layanan tombol Home** (tab Perangkat TV) membuat tombol
Home mengikuti pilihan Anda, dan juga diperlukan untuk menahan Home, menu daya, serta layar waktu habis di atas
aplikasi lain.

Bila layanan ini mati atau TV tidak punya menu daya, **Tidurkan** dan **Mulai ulang TV** tetap bekerja lewat debugging
TV, asalkan Debugging USB menyala. Di TV tanpa menu daya, **Matikan TV** menidurkan TV, supaya selalu bisa dinyalakan
lagi dari remote.

- **Aktifkan otomatis**: lewat debugging jaringan TV. Saat TV bertanya, pilih **Izinkan**.
- **Manual**: buka pengaturan Aksesibilitas Android, pilih **Tombol Home**, lalu aktifkan.
- **Aksi tombol Home**: atur apa yang terjadi saat Home ditekan sekali, dua kali, atau ditahan (pengaturan
  launcher, aplikasi terakhir, atau tidak ada), dan apakah Dempo Home menggantikan launcher bawaan yang muncul
  sendiri. Tekan dua kali awalnya **Tidak ada**; pilih sendiri bila ingin aksi lain.

## 14. Kembali ke layar bawaan TV

Nyalakan lagi launcher bawaan **lebih dulu**, supaya tombol Home tidak kehilangan tujuan, baru copot Dempo Home:

```
adb shell pm enable com.google.android.tvlauncher
adb uninstall id.dempo.home
```

Ganti nama paket launcher bawaan sesuai TV Anda. Bila aplikasi bawaan sempat dinonaktifkan saat debloat,
`tools/restore.sh` menyalakan semuanya kembali.

## 15. Masalah yang sering terjadi

| Masalah | Yang bisa dicoba |
|---|---|
| Tombol Home membuka layar bawaan | Lihat [bagian 3.5](#35-kalau-tombol-home-masih-membuka-layar-bawaan) atau nyalakan [layanan tombol Home](#13-layanan-tombol-home). |
| Jadwal salat atau cuaca tidak sesuai daerah | Tekan kapsul lokasi dan pilih ulang lokasi TV. |
| Cuaca tidak muncul | Periksa internet, lalu **Perbarui cuaca** di layar cuaca. |
| HP tidak bisa mengunggah foto | Pastikan HP dan TV satu jaringan Wi-Fi, lalu pindai ulang kode QR. |
| Layar waktu habis tidak muncul di atas aplikasi | Nyalakan layanan tombol Home. |
| TV dengan Android 10 tidak bisa mengakses internet setelah pertama dipasang | Mulai ulang TV sekali. |

Panduan teknis yang lebih lengkap ada di [docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md).

---

Dempo Home · dibuat di Pagar Alam, di kaki Gunung Dempo. Asal dan kredit: lihat [README](README.md#asal-dan-kredit).
