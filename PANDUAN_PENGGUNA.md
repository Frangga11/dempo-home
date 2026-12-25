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

Dempo Home adalah layar utama (launcher) pengganti untuk Android TV. Ia menggantikan layar bawaan yang penuh
iklan dan rekomendasi dengan satu halaman yang tenang: aplikasi Anda, jam, lokasi, cuaca, kualitas udara,
jadwal salat, dan ayat pilihan, di atas foto Pagar Alam dan Gunung Dempo.

- Tidak memakai akun dan tidak mengumpulkan data.
- Tidak ada layanan yang terus berjalan di belakang; azan memakai alarm sistem.
- Semua bisa dijangkau dengan tombol arah dan OK di remote.
- Memasangnya tidak me-root TV dan bisa dikembalikan kapan saja (lihat [bagian 14](#14-kembali-ke-layar-bawaan-tv)).

## 2. Apakah TV saya bisa

Yang menentukan adalah sistem operasinya, bukan mereknya. Buka **Pengaturan → Preferensi Perangkat → Tentang**
di TV.

| Sistem di TV | Dempo Home |
|---|---|
| Android TV atau Google TV, Android 8 atau lebih baru | Bisa, sebagai layar utama |
| Android TV 5, 6, atau 7 | Tidak bisa (perlu Android 8) |
| Samsung (Tizen), LG (webOS), VIDAA, Roku, Fire TV | Tidak bisa |

TV yang tidak bisa tetap bisa memakai Dempo Home lewat **box atau stick Android TV** di port HDMI-nya, misalnya
Xiaomi TV Stick 4K. Begitulah Dempo Home dipakai sehari-hari oleh pembuatnya: Xiaomi TV Stick 4K (MiTV-AYFR0) di TV LG.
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

Atau minta bantuan asisten AI dengan [PROMPT.md](PROMPT.md): asisten akan mencadangkan, membersihkan aplikasi
bawaan, memasang, dan memeriksa hasilnya.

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

Saat pertama dibuka di TV yang baru dipasang, Dempo Home menampilkan **Panduan awal**. Layar pertama mengenalkan
Dempo Home secara singkat, lalu Anda memilih cara memulai: **Mulai**, **Pulihkan dari cadangan** (salin pengaturan TV
lain lewat QR), atau **Lewati**. Setelah itu ada enam langkah, satu hal per layar, dengan bilah kemajuan di kiri:

1. **Bahasa**: Indonesia atau English.
2. **Internet dan Bluetooth**: menunjukkan sambungan TV sekarang. Tekan OK untuk membuka halaman Wi-Fi TV; kabel LAN
   dikenali sendiri. Bluetooth (remote, speaker, headset, gamepad) opsional. Tanpa internet pun bisa lanjut.
3. **Lokasi TV**: ketik desa atau kelurahan, lalu pilih dari daftar. Jadwal salat mengikuti jadwal resmi
   Kemenag untuk kab/kota tempat desa itu berada, dan namanya ditampilkan. Kalau zona jam TV berbeda dengan
   zona daerah (WIB, WITA, WIT), ada tombol ke pengaturan Tanggal & waktu.
4. **Salat**: azan, ayat harian, dan Mode Ramadan.
5. **Aktifkan Dempo Home**: launcher utama dan tombol Home di remote. Yang opsional: **Izin akses notifikasi** (judul
   lagu tampil di Beranda) dan tombol Input untuk pilih HDMI (hanya di TV yang punya HDMI). Bila debugging TV menyala,
   cukup satu tombol, **Aktifkan semua**; TV bertanya sekali "Izinkan debugging USB?" (centang *Selalu izinkan*). Bila
   belum menyala, panduan menunjukkan **Cara cepat** (di halaman Tentang tekan *Build* 7 kali, lalu nyalakan *Debugging
   USB*), atau tiap bagian satu per satu di halaman Android. Launcher bawaan TV tidak dimatikan. **Uji tombol Home**:
   tekan OK lalu Home di remote; barisnya hilang setelah berhasil. **Lewati** melompati yang belum diatur;
   **Lanjut** mengingatkan dulu bila tombol Home belum aktif.
6. **Kenali remote**: gambar remote dan fungsi tombolnya. Tekan tombol arah atau tahan OK, gambarnya ikut menyala.

Selama panduan tampil, hanya tombol arah, OK, Kembali, volume, dan daya yang bekerja. Sebelum tombol Home aktif, menekan
Home bisa menutup panduan, tetapi panduan terbuka lagi di langkah yang sama begitu Dempo Home tampil.

Layar terakhir merangkum keadaan TV, dengan satu tombol besar **Masuk ke Beranda**. TV yang hanya memperbarui
Dempo Home tidak melihat panduan ini. Panduan bisa dibuka lagi kapan saja di Pengaturan › Umum › Panduan awal.

### 3.7 Memperbarui ke versi baru

Pembaruan dipasang manual dengan berkas APK versi baru, memakai cara yang sama dengan 3.3 atau 3.4
(`adb install -r`). Pengaturan, profil, dan foto tetap tersimpan, asalkan APK lama dan baru ditandatangani kunci
yang sama. APK uji (dari build CI) dan APK rilis memakai kunci berbeda: untuk berpindah dari APK uji ke APK
rilis, Dempo Home harus dicopot sekali dulu, dan pengaturannya di TV itu ikut hilang.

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

- **Panel jadwal salat** hari ini, dengan salat berikutnya ditandai.
- **Ayat dan doa harian** di dalam panel jadwal salat. Tekan untuk membaca utuh dengan terjemahannya.
- **Judul wallpaper**: nama tempat dan keterangan foto yang sedang tampil. Saat musik atau video diputar, kartu
  Now Playing mengambil tempatnya.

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
| **Layar Siaga** | Layar Siaga otomatis, bentuk dan posisi widget, foto keluarga, pengaturan screensaver dan layar mati Android |
| **Perangkat TV** | Launcher utama, layanan tombol Home, layanan tombol Input, akses notifikasi (judul musik), suara launcher dan volumenya, matikan dan mulai ulang TV, bersihkan cache |
| **Umum** | Lokasi TV, sumber jadwal salat, koreksi tanggal Hijriah, bahasa, pembaruan, Spesifikasi TV, tips remote, pengaturan Android |

**Efek kaca** (tab Tampilan): saat dimatikan, kapsul dan Dock di layar utama menjadi **kaca gelap**: tembus
pandang yang lebih pekat, dengan tepi tipis dan tanpa blur, sehingga tulisan lebih kontras dan TV lebih
ringan. Popup (Profil, Pengaturan, Wi-Fi, Ayat pilihan, Waktu salat) dan kartu pengingat juga memakai kaca
gelap, sedikit lebih pekat karena isinya lebih banyak. Berguna untuk mata yang sudah kurang awas.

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
- **5 menit sebelum azan** (di halaman yang sama, menyala bawaan): kartu kecil muncul di pojok kanan atas,
  tepat di atas kapsul Wi-Fi dan mic tanpa menutupinya, misalnya "Azan Maghrib 5 menit lagi, pukul 18.24", lalu hilang sendiri setelah 10 detik. Kartu ini tidak mengambil remote, jadi
  tontonan tidak terganggu. Kalau peringatan batas waktu menonton muncul bersamaan, kartu yang lebih dulu
  bergeser ke kiri. **Posisi pengingat** menampilkan contohnya dan menanyakan
  apakah tulisannya terlihat utuh. Kalau TV memotong tepi layar, pilih **Tidak, tepinya terpotong**: pengingat turun
  sejajar kapsul Wi-Fi.
- **Tampil di atas aplikasi lain**: kapsul pengingat dan ucapan ulang tahun tampil di atas YouTube, Netflix, dan lainnya
  begitu [layanan tombol Home](#13-layanan-tombol-home) aktif, tanpa izin tambahan. Bila layanan itu mati, bisa juga
  lewat baris **Izin tampil di atas aplikasi** di halaman Azan dan pengingat. Tanpa keduanya, kapsul hanya tampil di layar utama, dan
  peringatan batas waktu memakai kartu lamanya.
- **Ayat dan doa harian**: berganti setiap hari, dengan terjemahan. Ayat tampil di dalam panel jadwal salat,
  jadi panel itu harus aktif.
- **Mode Ramadan** (tab Layar Utama → Layar & Dock → Salat, menyala bawaan): selama Ramadan sebuah kapsul
  muncul di bawah kapsul cuaca. Malam sampai imsak ia menghitung mundur ke imsak (10 menit sebelum Subuh),
  siang hari ke berbuka, dan saat Maghrib menampilkan "Selamat berbuka". Tekan OK untuk kartu lengkap: hari ke
  berapa, hitung mundur dengan kemajuan puasa hari ini, jam Imsak, Subuh dan Maghrib, imsak besok, dan tanggal
  Hijriah hari ini. Tekan OK pada baris **Sesuaikan** bila tanggalnya berbeda dengan sidang isbat. Susunan jadwal salat tidak berubah.
- **Doa berbuka puasa** (halaman Azan dan pengingat, menyala bawaan): selama Ramadan, tepat saat Maghrib muncul kartu
  doa berbuka: riwayatnya, teks Arab, cara membaca, dan artinya. Doanya dibacakan sekali. Setelah itu kartu azan muncul di atasnya, dan kartu doa
  tetap tampil, juga setelah azan selesai, sampai ditutup dengan remote. OK atau Kembali menutup azan dulu;
  tekan sekali lagi untuk menutup kartu doa.
  Kalau azan Maghrib dimatikan, hanya kartu doa yang muncul. **Coba doa berbuka, lalu azan** menampilkannya kapan saja.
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

**Anggota keluarga dan ulang tahun** (tab Profil → Daftar profil → subtab **Anggota keluarga**): terpisah dari
profil TV. Tekan **Tambah anggota keluarga** lalu pindai kode QR dengan HP di Wi-Fi yang sama, dan isi nama, sebutan dalam
keluarga (misalnya Ayah, Anak ke-1, atau Kakek; ditulis bebas), kelompoknya, laki-laki atau perempuan, tempat lahir,
tanggal lahir, dan pesan ucapan. Kelompoknya terpilih sendiri dari sebutan, dan bisa diganti: **Keluarga inti** (ayah,
ibu, anak) atau **Keluarga besar** (kakek, nenek, om, bibi). Subtab Keluarga besar baru muncul setelah ada anggotanya.
Daftarnya selalu urut dari yang paling tua, siapa pun yang diisi lebih dulu. Pada hari ulang tahunnya, sekali setiap kali TV
dinyalakan, kartu ucapan langsung muncul di tengah layar, di atas apa pun yang tampil pertama (layar utama atau
aplikasi), dengan ikon laki-laki atau perempuan, umur, dan pesan Anda, diiringi melodi pendek (bisa dimatikan).
Tekan OK sekali atau Kembali untuk menutup; kartu dan melodinya memudar bersama. Bila dua orang berulang tahun
di hari yang sama, OK menampilkan orang berikutnya. Melodi hanya berbunyi selama kartu tampil, dan berhenti
bila TV dimatikan. Yang lahir 29 Februari diberi ucapan pada 28 Februari
di tahun biasa. Data keluarga **hanya disimpan di TV ini**: tidak ikut cadangan pengaturan dan tidak dikirim ke
mana pun. **Pratinjau** menampilkan kartu seseorang kapan saja.

## 11. Layar Siaga

Bila **Layar Siaga otomatis** aktif, jam dan jadwal salat muncul setelah layar utama diam 15 menit. Tekan
tombol apa pun untuk kembali.

- **Bentuk widget**: Linear, Kolom, Bentang, atau Ringkas, berisi jam, tanggal Masehi dan Hijriah, cuaca, dan
  hitung mundur ke salat berikutnya, dengan kaca bening yang menyatu dengan foto.
- **Posisi widget**: geser langsung di layar dengan tombol arah, lalu simpan.
- **Foto keluarga**: unggah dari HP dengan memindai kode QR, sampai 100 foto (maksimal 60 MB per foto, total
  512 MB). Foto berganti setiap 20 detik di belakang jam. Wallpaper layar utama tidak berubah.
- **Lihat sekarang**: membuka Layar Siaga dengan pengaturan saat ini.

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
