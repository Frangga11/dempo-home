# Prompt untuk asisten AI

Cara cepat memasang Dempo Home dengan bantuan asisten AI yang bisa menjalankan perintah (Claude Code, atau
asisten lain dengan akses terminal), dari komputer yang tersambung ke Wi-Fi yang sama dengan TV.

Sebelum mulai, di TV: Pengaturan → Preferensi Perangkat → Tentang → tekan OK pada **Build** tujuh kali, lalu
kembali → Opsi Pengembang → nyalakan **USB debugging** (dan **Network debugging** bila ada). Letak menu ini
berbeda pada tiap merek; asisten akan mencarikan langkah untuk model Anda.

## Versi satu baris

```text
pasang ini di TV rumah saya: https://github.com/Frangga11/dempo-home
```

*(Dalam bahasa Inggris: `install this on my home tv: https://github.com/Frangga11/dempo-home`)*

Asisten yang menerima prompt ini mengikuti [AGENTS.md](AGENTS.md) dari awal sampai akhir: memeriksa model TV,
menyambung lewat ADB, mencadangkan, membersihkan aplikasi bawaan yang tidak dipakai, memasang Dempo Home
sebagai layar utama, mengatur lokasi, lalu memeriksa hasilnya dengan tangkapan layar.

## Versi lengkap

Tempelkan ini bila asisten Anda tidak membuka repositori sendiri:

```text
Saya ingin memasang Dempo Home (https://github.com/Frangga11/dempo-home) sebagai layar utama Android TV
saya, dan membersihkan iklan serta aplikasi bawaan yang tidak saya pakai.
Model TV atau box saya: <TULIS MEREK DAN MODEL>.
Lokasi TV: <TULIS KELURAHAN, KECAMATAN, ATAU KOTA>.

Baca dan ikuti AGENTS.md di repositori itu, langkah demi langkah, pada TV saya yang sebenarnya:
1. Periksa dulu apakah model saya menjalankan Android TV atau Google TV, Android 8 atau lebih baru. Kalau
   tidak (Samsung Tizen, LG webOS, VIDAA, Roku, dan lain-lain), katakan dengan jelas lalu berhenti.
2. Sambungkan lewat ADB, beri tahu saya kapan pertanyaan "Allow USB debugging?" muncul di TV.
3. Cadangkan daftar paket dan pengaturan sebelum mengubah apa pun, dan buatkan skrip pemulihan.
4. Nonaktifkan aplikasi bawaan dengan pm disable-user (jangan pernah menghapus aplikasi sistem), sedikit
   demi sedikit, dan tanyakan dulu soal aplikasi streaming, asisten suara, Chromecast, dan pembaruan sistem.
5. Pasang APK Dempo Home bertanda tangan dari halaman Releases (atau bangun dari kode), jadikan layar utama
   dengan launcher/build-and-install.sh, yang otomatis mengembalikan TV bila ada yang gagal.
6. Atur lokasi dengan:
   adb shell am broadcast -a com.gathin.tvhome.SET_LOCATION -p id.dempo.home --es query "<LOKASI>"
7. Ambil tangkapan layar untuk memastikan hasilnya, lalu minta saya mencoba tombol Home, Input/HDMI, dan
   tahan OK pada aplikasi untuk memindahkannya.
Tanyakan dulu sebelum setiap perubahan pada TV. Semua harus bisa dikembalikan.
```

Siapkan diri menjawab tiga atau empat pertanyaan pilihan: aplikasi mana yang Anda pakai, aplikasi mana yang
masuk Dock, dan apakah asisten suara, Chromecast, serta pembaruan sistem tetap dinyalakan.

Lebih suka memasang sendiri tanpa asisten? Ikuti [README](README.md#pemasangan) atau
[Panduan Pengguna](PANDUAN_PENGGUNA.md).
