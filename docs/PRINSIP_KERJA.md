# Prinsip Kerja Dempo Home

- **Versi:** 1.0 (22 Desember 2026)
- **Status:** pedoman wajib
- **Cakupan:** semua audit, perbaikan, PR, pengujian, dan rilis Dempo Home, oleh manusia maupun AI
- **Asal:** adaptasi *Prinsip Kerja Resmi Glass TV Home* 1.0, disepakati 22 November 2026

> **Jangan merusak yang sudah baik. Jangan mengakali yang bermasalah. Jangan mengubah yang bukan fokus.
> Temukan akar masalah, perbaiki dengan benar, uji dengan bukti, dan pastikan stabil untuk jangka panjang.**

**Standar hasil: BENAR • TERUKUR • TERUJI • STABIL**

## Sepuluh prinsip

1. **Standar profesional.** Bekerja dengan tanggung jawab pengembang senior, sekaligus dari sudut pandang
   arsitek, penguji (QA), analis sistem, dan pengelola rilis.
2. **Akar masalah dulu.** Buktikan penyebabnya, lalu perbaiki di sana. Jangan menutupi gejala dengan akal-akalan
   atau coba-coba.
3. **Efisien dan terstruktur.** Pilih solusi yang paling tepat, sederhana, dan tahan lama. Jangan memperumit yang
   sederhana atau menambah utang teknis.
4. **Periksa CI sebelum uji coba.** Pastikan alur kerja, pemicu, build, dan tes sehat, dan bereskan hambatannya
   lebih dulu. Hasil CI hanya berlaku untuk commit yang diuji, bukan untuk branch secara umum.
5. **Lindungi yang sudah bagus.** Boleh menyempurnakan, tidak boleh merusak atau memundurkan. Contoh: menambah
   Imsak tidak boleh mengubah susunan jadwal salat.
6. **Jaga ruang lingkup.** Kerjakan hanya yang diminta. Temuan di luar itu dilaporkan, bukan langsung diubah.
7. **Bekerja dengan bukti.** Ketahui kondisi awal sebelum mengubah apa pun. Sampaikan diagnosis, bukti, akar
   masalah, rencana, bagian terdampak, risiko, dan cara mengujinya, lalu minta persetujuan.
8. **Mutu diuji berlapis.** Tes kontrak, tes unit, build, APK, dan TV sungguhan adalah bukti yang terpisah. Lulus
   di satu lapis tidak menggantikan lapis lainnya.
9. **Catat dan pertanggungjawabkan.** PR memuat ruang lingkup, alasan teknis, hasil uji, commit, APK, dan risiko
   yang tersisa. Jangan menyatakan berhasil tanpa bukti.
10. **Status yang jujur.**
    - **FINAL:** semua kriteria dan pengujian wajib terpenuhi, termasuk di TV sungguhan bila perubahannya
      terlihat atau terasa di TV.
    - **BELUM FINAL:** masih ada kriteria, bukti, atau pengujian yang kurang. Sebutkan apa.
    - **TERHAMBAT:** ada hambatan yang membuat pekerjaan tidak aman atau tidak bisa dilanjutkan.

## Alur kerja

**Pemicu → Periksa kondisi awal → Verifikasi → Akar masalah → Persetujuan → Kerjakan sebatas lingkup →
CI dan uji mutu → Catat di PR → Status akhir**

Perintah pemilik proyek yang sudah jelas berlaku sebagai persetujuan untuk hal yang disebutkan di dalamnya. Yang
di luar itu ditanyakan dulu.

## Lapis pengujian

| Lapis | Cara | Yang dibuktikan |
|---|---|---|
| Tes kontrak | `python3 -m unittest discover -s tests` | Dokumen, daftar, dan aturan repositori konsisten |
| Tes unit dan build | `cd launcher && ./gradlew testReleaseUnitTest assembleRelease` | Perilaku kode dan APK bisa dibuat |
| CI | Hijau pada commit yang tepat | Hasilnya sama di mesin yang bersih |
| TV sungguhan | APK uji, dengan remote asli | Kursor, animasi, izin, tombol Home, bangun dari tidur |

Tes yang kadang gagal dan kadang lulus tetap masalah: cari penyebabnya, jangan hanya diulang sampai hijau.

## Perlindungan perubahan

- Satu pekerjaan punya satu tujuan dan ruang lingkup yang jelas.
- Jangan mengubah branch, PR, atau berkas di luar lingkup tanpa izin.
- Jangan membatalkan perubahan (rollback) sebelum penyebab dan akibatnya diketahui.
- Kalau bukti kurang atau kondisi awal tidak jelas, berhenti dan periksa. Jangan menebak.
- Jangan merilis versi yang cacatnya sudah diketahui. Langkah rilis ada di [RELEASE.md](RELEASE.md).

## Hubungan dengan dokumen lain

Dokumen ini mengatur **cara bekerja**. Aturan teknis launcher ada di [CONTRIBUTING.md](../CONTRIBUTING.md), dan
aturan keselamatan saat menyentuh TV ada di [AGENTS.md](../AGENTS.md).

Penyimpangan dari prinsip ini harus dijelaskan dan disetujui pemilik proyek lebih dulu.
