# Berkontribusi

Dempo Home dibuat untuk dipakai sendiri dan oleh orang-orang terdekat pembuatnya. Laporan masalah dan
perbaikan kecil tetap disambut, dengan beberapa catatan di bawah.

## Melaporkan masalah

Buka issue dengan templat **Bug**. Sebutkan model TV atau box dan versi Android-nya (`tools/tv.py --probe`
menampilkan keduanya), apa yang terjadi, dan apa yang Anda harapkan. Tangkapan layar sangat membantu.

## Menambahkan daftar debloat untuk model TV Anda

1. Buat `examples/<merek>-<model>/debloat.txt`, dengan format seperti contoh lain: satu paket per baris,
   dikelompokkan dengan komentar, dan catatan pada paket yang tidak jelas fungsinya.
2. Tulis model, versi Android, dan build firmware di bagian atas berkas.
3. Hanya cantumkan paket yang benar-benar sudah Anda nonaktifkan dan dipakai beberapa hari. Catat apa yang
   rusak dan apa yang Anda nyalakan lagi.
4. Tambahkan satu baris di `examples/README.md`, dan satu lagi di tabel `docs/CLEANYOURTV-README.md`.

Jangan pernah mencantumkan paket untuk *dihapus*. Semua di repositori ini memakai `pm disable-user`, yang bisa
dikembalikan dari pengaturan TV.

## Mengubah launcher

Launcher ada di `launcher/`: Java biasa dengan AndroidX RecyclerView dan DynamicAnimation, tanpa Kotlin atau
Compose. Aturannya:

- Ringan untuk TV dengan RAM kecil: tidak ada layanan baru yang terus berjalan di belakang, dan koneksi
  internet hanya untuk yang tercantum di tabel "Privasi dan jaringan" di README.
- Navigasi tombol arah harus pasti. Uji Atas, Bawah, Kiri, Kanan dari setiap tepi.
- Perbaikan tidak boleh merusak atau memundurkan yang sudah bagus.
- Teks baru masuk ke `values/strings.xml` dan folder `values-*` lainnya.
- Uji di TV sungguhan, bukan hanya emulator, dan lampirkan tangkapan layar.

Build: `cd launcher && ./gradlew testReleaseUnitTest assembleRelease` (JDK 17, Android SDK platform 34 dan
build-tools 34.0.0). Tes kontrak: `python3 -m unittest discover -s tests`.

## Pull request

- Ikuti [prinsip kerja](docs/PRINSIP_KERJA.md).
- Satu topik per PR. Kecil itu baik.
- Sebutkan TV tempat Anda mengujinya.
- Jangan menambah dependensi baru tanpa membahasnya dulu di issue.

Dengan berkontribusi, Anda setuju karya Anda dirilis di bawah lisensi MIT repositori ini.
