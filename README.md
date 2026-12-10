# Asisten Teks

Aplikasi Android Kotlin + Jetpack Compose untuk perpustakaan teks pribadi tiga bahasa (Arab, Indonesia, Inggris).

## Fitur pada kode saat ini
- Rak dokumen lokal dengan judul, label, folder sederhana, tanggal perubahan, hapus, pencarian teks, serta filter folder.
- Editor Unicode campuran dengan arah paragraf berdasar skrip dominan dan BiDi untuk campuran arah Arab/Latin.
- Impor TXT, DOCX (teks paragraf) dan PDF (lapisan teks) menggunakan pemilih dokumen Android.
- Ekspor TXT, DOCX dan PDF ke lokasi pilihan pengguna; bagikan TXT melalui lembar berbagi Android.
- Metadata rentang bahasa perkiraan disimpan; rentang Latin memakai daftar kata kecil untuk membedakan Indonesia/Inggris dan mengembalikan label tak-pasti (`und`) bila tak ada petunjuk kuat.
- Dikte frasa dengan dua pilihan: `SpeechRecognizer` Android sebagai fallback, atau whisper.cpp JNI pada perangkat. Source native whisper.cpp (MIT) disertakan dan dihubungkan lewat CMake/NDK.
- Unduhan model small (sekitar 466 MB) dan medium (sekitar 1,5 GB) opsional disimpan pada ruang privat app; unduhan mendukung lanjut dari file parsial jika koneksi terputus dan server mendukung HTTP Range (jika server mengabaikan Range, unduhan dimulai ulang). Ketuk tombol model yang sama untuk mencoba lagi; transkripsi lokal model yang sudah dimuat tidak memakai API berbayar atau jaringan.
- Whisper merekam mono 16 kHz dan memisahkan frasa dengan jeda hening, auto-detect bahasa per frasa, atau kunci AR/ID/EN; hasil disisipkan pada posisi kursor. Android recognizer tetap tersedia sebagai fallback.
- TTS lokal memilih suara per segmen bahasa yang disimpan atau hasil heuristik; ketersediaan suara bergantung perangkat.

## Batas dan status
- Whisper.cpp native dan alur unduh/muat model ditambahkan, tetapi belum dibuild dengan Android NDK/Gradle dan belum diuji di perangkat. Model berukuran besar dan kinerja/memori tergantung perangkat. Jangan anggap engine offline siap digunakan sampai build dan uji perangkat sukses.
- Android SpeechRecognizer fallback bisa memakai koneksi/provider pihak ketiga; pilih Whisper untuk jalur offline setelah model terpasang.
- DOCX diratakan menjadi paragraf teks polos; format kaya tidak dipertahankan. PDF pindai tanpa lapisan teks mungkin tidak terekstrak. Layout PDF Arab belum diuji.
- TTS Bahasa Inggris/Indonesia memakai petunjuk kata sederhana bila metadata tidak ada; hasil deteksi dapat salah dan voice belum diuji.
- Tidak ada akun/cloud atau sinkronisasi; dokumen disimpan lokal.

## Menjalankan
Buka proyek di Android Studio dengan JDK 17, Android SDK 35, Android NDK, CMake 3.22.1 dan Gradle yang kompatibel dengan AGP 8.7.3. Jalankan konfigurasi `app`, build native, jalankan unit tests, lalu uji download/model loading, perekaman, bahasa, TTS dan ekspor di perangkat. Build Android, tes unit dan runtime belum dilakukan karena toolchain Android tidak tersedia di lingkungan pembuat.
