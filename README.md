<div align="center">

# Mario Strikers Charged untuk Android

**Port tidak resmi Mario Strikers Charged (Wii) ke Android lewat dekompilasi.**
Dibangun dengan Recharged, Aurora, Vulkan, dan SDL3.

![Dilihat](https://komarev.com/ghpvc/?username=Gaaprdn-MSCharged-Android&label=Dilihat&color=blue&style=for-the-badge)
![Unduh](https://img.shields.io/github/downloads/Gaaprdn/MSCharged-Android/total?label=Unduh&style=for-the-badge&color=brightgreen&v=3)
![Rilis](https://img.shields.io/github/v/release/Gaaprdn/MSCharged-Android?label=Rilis&style=for-the-badge&color=orange&v=3)

[![Unduh APK](https://img.shields.io/badge/UNDUH-APK-2ea44f?style=for-the-badge&logo=android&logoColor=white)](https://github.com/Gaaprdn/MSCharged-Android/releases) [![Lapor Bug](https://img.shields.io/badge/LAPOR-BUG-d73a4a?style=for-the-badge&logo=github&logoColor=white)](https://github.com/Gaaprdn/MSCharged-Android/issues)

</div>

---

## ❤️ Support Pengembang

<div align="center">

Proyek ini dikerjakan secara mandiri dan gratis. Kalau kamu terhibur dan ingin mendukung pengembangan selanjutnya, traktir pengembang lewat tautan di bawah ini. Dukungan sekecil apa pun sangat berarti.

[![Support Sociabuzz](https://img.shields.io/badge/Support-Sociabuzz-ff6b35?style=for-the-badge)](https://sociabuzz.com/prdnid)

Dukungan lain yang tidak kalah membantu: beri ⭐ pada repo ini, laporkan bug, dan bagikan hasil tes HP kamu.
</div>

---

## 📖 Tentang Proyek

Proyek ini membawa **Mario Strikers Charged** versi Wii ke Android. Ini **bukan emulator**: kode game hasil **dekompilasi** ([mscharged-decomp](https://github.com/yannicksuter/mscharged-decomp)) dikompilasi langsung ke kode native lewat [Recharged](https://github.com/previouslevelgames/recharged). Grafis memakai **Aurora** dan **Vulkan**, sedangkan input, audio, dan windowing memakai **SDL3**.

> ⚠️ Ini proyek **tidak resmi** dan tidak berafiliasi dengan Nintendo, Next Level Games, atau pihak lain mana pun.

---

## 📋 Minimum Requirement

> Angka di bawah adalah panduan umum. Sesuaikan dengan hasil pengujian terbaru.

| Komponen | Minimum | Disarankan |
| :--- | :---: | :---: |
| Android | 8.0&nbsp;(API&nbsp;26) | 13&nbsp;atau&nbsp;baru |
| Arsitektur | ARM64 | ARM64 |
| Grafis | Vulkan&nbsp;1.1 | Vulkan&nbsp;1.3 |
| RAM | 6&nbsp;GB | 8&nbsp;GB+ |
| Penyimpanan&nbsp;kosong | 5&nbsp;GB | 8&nbsp;GB |
| Kontrol | Layar&nbsp;sentuh | Gamepad&nbsp;BT&nbsp;/&nbsp;USB |

**Yang kamu butuhkan sendiri:**

- Disc **Mario Strikers Charged untuk Wii (original)** resmi milik pribadi
- **Region disc: PAL/EUR** (`R4QP01`, revisi 1 atau 2)
- Format `.rvz`, `.iso`, atau `.wbfs`, ditaruh di folder `PrdnID/Strikers/`

| Region | Kode | Didukung |
| :--- | :--- | :---: |
| PAL&nbsp;(Eropa) | R4QP01 | ✅&nbsp;Ya |
| NTSC-U&nbsp;(AS) | R4QE01 | ❌&nbsp;Belum |
| NTSC-J&nbsp;(Jepang) | R4QJ01 | ❌&nbsp;Belum |
| NTSC-K&nbsp;(Korea) | R4QK01 | ❌&nbsp;Belum |

---

## 📱 Hasil Test HP

Kirim hasil tes HP kamu lewat tombol di bawah. Hasil yang sudah ditinjau pengembang akan dimasukkan ke tabel.

[![Kirim Tes Performa](https://img.shields.io/badge/Kirim%20Tes-Performa-2ea44f?style=for-the-badge)](https://github.com/Gaaprdn/MSCharged-Android/issues/new)

**Keterangan warna FPS:**

| Badge | Arti |
| :---: | :--- |
| ![55-60 FPS](https://img.shields.io/badge/55--60%20FPS-brightgreen?style=flat-square) | Lancar |
| ![45-54 FPS](https://img.shields.io/badge/45--54%20FPS-yellowgreen?style=flat-square) | Cukup&nbsp;lancar |
| ![30-44 FPS](https://img.shields.io/badge/30--44%20FPS-yellow?style=flat-square) | Bisa&nbsp;dimainkan |
| ![20-29 FPS](https://img.shields.io/badge/20--29%20FPS-orange?style=flat-square) | Berat |
| ![Di bawah 20 FPS](https://img.shields.io/badge/%3C20%20FPS-red?style=flat-square) | Tidak&nbsp;layak&nbsp;main |
| ![Tidak jalan](https://img.shields.io/badge/TIDAK%20JALAN-lightgrey?style=flat-square) | Tidak&nbsp;berjalan |

<!-- TEST-HP:START -->

| Perangkat | Chipset | RAM | Android | Versi | Setelan | FPS | Catatan |
| :--- | :--- | :---: | :---: | :---: | :--- | :---: | :--- |
| Google&nbsp;Pixel&nbsp;7a | Google&nbsp;Tensor&nbsp;G2 | 8&nbsp;GB | 17 | Pra-0.1.1 | FHD+ | ![55-60 FPS](https://img.shields.io/badge/55--60%20FPS-brightgreen?style=flat-square) | Saat permainan; cutscene masih bisa turun |

<!-- TEST-HP:END -->

---

## 🐞 Melapor Bug

Saat membuka issue, sertakan:

- Model perangkat, chipset, RAM, dan versi Android
- Versi aplikasi
- Langkah untuk mengulang masalah
- Log atau rekaman layar bila ada

---

## ⚖️ Legal

- Kode sumber build Android ini tersedia di [Gaaprdn/MSCharged-Android](https://github.com/Gaaprdn/MSCharged-Android).
- Berbasis [Recharged](https://github.com/previouslevelgames/recharged) yang dirilis dengan lisensi **CC0 1.0**. Komponen pihak ketiga mengikuti lisensinya masing-masing (lihat `recharged/LICENSES/`).
- Repo ini **tidak berisi** file game atau disc image, dan aplikasi tidak menyertakannya.
- Kamu wajib memiliki **disc resmi** dan membuat dump sendiri secara sah.
- Tidak ada dukungan untuk pembajakan, dan permintaan berkas game tidak akan dilayani.
- Mario Strikers adalah merek dagang pemiliknya masing-masing.

---

<div align="center">

Dibuat dengan ❤️ oleh [PrdnID](https://github.com/PrdnID)

[![Facebook](https://img.shields.io/badge/Facebook-N%20Yoga%20P-1877F2?style=for-the-badge&logo=facebook&logoColor=white)](https://www.facebook.com/nandayogapradana.pradana)
[![Telegram](https://img.shields.io/badge/Telegram-PRDN%20ID-26A5E4?style=for-the-badge&logo=telegram&logoColor=white)](https://t.me/PrdnID)
[![Gmail](https://img.shields.io/badge/Gmail-Prdn%20Studios-EA4335?style=for-the-badge&logo=gmail&logoColor=white)](mailto:Prdn.Studios@gmail.com)
</div>
