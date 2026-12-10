# Asisten Teks

An Indonesian-language Android app built with Kotlin and Jetpack Compose: a personal library for Arabic, Indonesian, and English writing.

## Features
- Local document shelf with titles, labels, folders, dates, delete, full-text search, and folder filtering.
- Mixed-script Unicode editor with BiDi paragraph direction.
- Import TXT, DOCX (paragraph text), and PDF (text layer); export TXT, DOCX, and PDF.
- Share TXT through Android's share sheet.
- Dictation through Android SpeechRecognizer or optional on-device whisper.cpp. Downloaded small/medium models are stored privately in app storage.
- Resumable model downloads when the server supports HTTP Range. After interruption, tap the same model button again; if the server does not support resume, the transfer restarts.
- Local TTS with language hints from available text-segment metadata.

## Build status
The repository includes GitHub Actions that run unit tests and build a debug APK. Check the Actions tab for the latest result and download the APK from the run's artifacts only after a successful workflow. An APK has not been validated as release-ready until the Android build and device checks succeed.

## Local setup
Open in Android Studio with JDK 17, Android SDK 35, Android NDK and CMake 3.22.1. The native build fetches pinned whisper.cpp sources during CMake configuration; network access is required for the first native build.
