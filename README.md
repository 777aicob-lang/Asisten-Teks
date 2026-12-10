# Asisten Teks

Aplikasi Android Kotlin + Jetpack Compose untuk perpustakaan teks pribadi tiga bahasa (Arab, Indonesia, Inggris).

## Fitur
- Rak dokumen lokal dengan judul, label, folder sederhana, tanggal perubahan, hapus, pencarian teks, serta filter folder.
- Editor Unicode campuran dengan arah paragraf berdasar skrip dominan dan BiDi.
- Impor TXT, DOCX (teks paragraf) dan PDF (lapisan teks); ekspor TXT, DOCX dan PDF.
- Bagikan TXT melalui lembar berbagi Android.
- Dikte melalui Android SpeechRecognizer atau whisper.cpp lokal; model small/medium dapat diunduh ke penyimpanan privat aplikasi.
- Pengunduh mendukung HTTP Range resume: ketuk lagi tombol model sama setelah unduhan gagal; jika server tidak mendukung resume, unduhan dimulai ulang.
- TTS lokal memilih suara per segmen bahasa bila metadata tersedia.

## Status validasi
Source repository is being assembled. Android Gradle/NDK build and device testing have not yet been completed. Do not treat this repository as a release-ready APK until CI build and Android device validation pass.

## Menjalankan
Buka proyek di Android Studio dengan JDK 17, Android SDK 35, Android NDK dan CMake 3.22.1.
