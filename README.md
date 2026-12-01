# KIFFLY MUSIC – Modern Android Music Player & Downloader

**KIFFLY MUSIC** adalah aplikasi pemutar musik Android modern yang terintegrasi langsung dengan YouTube dan backend downloader berbasis **yt-dlp** serta **FFmpeg**.

---

## 📱 Ringkasan Fitur Aplikasi

1. **Pencarian Lagu YouTube**: Pencarian lagu secara live dengan data dinamis (judul, artis/channel, thumbnail berkualitas tinggi, durasi).
2. **Pemutar YouTube Resmi**: Memutar konten musik YouTube langsung di dalam aplikasi menggunakan mekanisme YouTube IFrame Player API yang diizinkan dan didukung resmi.
3. **Queue Manager yang Stabil**:
   - Sistem Queue terpisah dari UI.
   - Tombol **Next** selalu berpindah ke lagu berikutnya dengan benar.
   - Tombol **Previous** kembali ke lagu sebelumnya atau me-restart lagu jika sudah berjalan lebih dari 3 detik.
   - Lagu otomatis berganti ke lagu berikutnya ketika lagu selesai diputar (*auto-continuation*).
   - Pencegahan pemutaran ganda (*no double playback*) dan isolasi event listener.
   - Dukungan mode **Shuffle** dan **Repeat** (OFF, ALL, ONE).
4. **Download Audio (MP3)**:
   - Format MP3 192 kbps (kualitas audio terbaik).
   - Ekstraksi dan konversi audio otomatis menggunakan **FFmpeg**.
   - Penyimpanan metadata (judul lagu, nama artis) dan thumbnail cover art.
5. **Download Video (MP4)**:
   - Format MP4 dengan pilihan resolusi dinamis (360p, 480p, 720p, 1080p).
   - Penggabungan video dan audio otomatis menggunakan FFmpeg.
6. **Download Manager Real-time**:
   - Memantau proses download secara langsung (persentase progress, kecepatan unduh KB/s atau MB/s, estimasi waktu selesai / ETA).
   - Tombol pembatalan download (*cancel task*).
   - Penanganan error komprehensif.
7. **Offline Player (Android Media3 / ExoPlayer)**:
   - Semua file yang selesai diunduh otomatis tersimpan di database lokal (Room) dan muncul di halaman Downloads.
   - Pemutaran lagu lokal offline tanpa memerlukan koneksi internet.
   - Dukungan background playback melalui **MediaSessionService** (notifikasi sistem dan kontrol lock screen).
   - Fitur hapus file, ganti nama file (*rename*), dan bagikan file (*share*) via Android FileProvider.
8. **Playlist & History**:
   - Manajemen playlist (buat playlist, tambah lagu ke playlist, hapus lagu, putar seluruh playlist).
   - Riwayat pemutaran (*Playback History*) otomatis dengan opsi pembersihan.
9. **Desain UI Modern & Elegan**:
   - Dark mode tema utama (warna hitam `#0B0B0E`, aksen ungu elektrik `#7C4DFF` dan cyan `#00E5FF`).
   - 10 Layar Lengkap: Splash Screen, Home, Search, Now Playing, Playlist, Playlist Detail, Downloads, Download Manager, History, Settings.
   - Mini Player bar mengambang yang persisten.
10. **Ukuran APK Sangat Ringan**:
   - **Ukuran Release APK: ~3.49 MB** (jauh lebih ramping dari target 10–20 MB berkat optimasi R8, tree-shaking, dan pemisahan binary downloader ke backend).

---

## 📂 Struktur Folder Project

```
KFL MUSIK/
├── KIFFLY_MUSIC_v1.0.0.apk           <-- File APK Release Siap Install
├── README.md                          <-- Dokumentasi Lengkap
│
├── backend/                           <-- Backend Python FastAPI & yt-dlp
│   ├── .env                           <-- Konfigurasi Environment Variable
│   ├── .env.example                   <-- Contoh template konfigurasi
│   ├── requirements.txt               <-- Dependensi Python
│   ├── run.py                         <-- Runner script backend
│   ├── run.bat                        <-- One-click batch runner untuk Windows
│   ├── test_backend.py                <-- Skrip pengujian pencarian
│   ├── test_e2e_download.py           <-- Skrip pengujian end-to-end download & FFmpeg
│   ├── downloads/                     <-- Direktori penyimpanan file yang diunduh
│   └── app/
│       ├── __init__.py
│       ├── main.py                    <-- Inisialisasi FastAPI, CORS, Static Files
│       ├── config.py                  <-- Auto-deteksi FFmpeg & pengaturan
│       ├── services/
│       │   ├── youtube_service.py     <-- YouTube Data API v3 & yt-dlp fallback
│       │   ├── ytdlp_service.py       <-- Engine download MP3/MP4 & metadata
│       │   └── task_manager.py        <-- Background thread pool & task tracker
│       └── routers/
│           ├── search.py              <-- Endpoint /api/search & /api/recommendations
│           ├── info.py                <-- Endpoint /api/info/{video_id}
│           └── download.py            <-- Endpoint download, task status, cancel & stream
│
└── android/                           <-- Client Aplikasi Android (Kotlin + Compose)
    ├── build.gradle.kts               <-- Root Gradle build file
    ├── settings.gradle.kts            <-- Settings Gradle
    ├── gradle.properties
    ├── local.properties               <-- Konfigurasi Android SDK lokal
    ├── gradlew & gradlew.bat          <-- Gradle 8.5 wrapper executables
    └── app/
        ├── build.gradle.kts           <-- App build file (SDK 34, Compose, Media3, Room)
        ├── proguard-rules.pro         <-- Aturan optimasi R8 / ProGuard
        ├── kiffly_release.jks         <-- Keystore release untuk penandatanganan APK
        └── src/main/
            ├── AndroidManifest.xml    <-- Permissions, Services, FileProvider
            ├── res/                   <-- Vector drawables, themes, strings, XML paths
            └── java/com/kiffly/music/
                ├── KifflyMusicApp.kt  <-- Inisialisasi Singleton & Database
                ├── MainActivity.kt    <-- Entry point aktivitas utama
                ├── data/
                │   ├── model/         <-- Song, DownloadTaskInfo, Playlist, RepeatMode
                │   ├── local/         <-- Room Database, Entities, & DAOs
                │   ├── remote/        <-- Retrofit API, ApiClient, DTOs
                │   └── repository/    <-- MusicRepository & DownloadRepository
                ├── player/
                │   ├── QueueManager.kt           <-- Logika antrean lagu, Next, Previous
                │   ├── PlaybackManager.kt        <-- Media3 ExoPlayer & YouTube player
                │   └── KifflyMediaSessionService.kt <-- MediaSession background service
                └── ui/
                    ├── theme/         <-- Dark Theme palette, Type, Typography
                    ├── components/    <-- MiniPlayer, SongItemRow, Dialogs, BottomNavBar
                    ├── navigation/    <-- Screen routes & KifflyNavHost
                    ├── screens/       <-- 10 Halaman UI Lengkap
                    └── viewmodel/     <-- MusicViewModel, DownloadViewModel, SettingsViewModel
```

---

## 🚀 Panduan Menjalankan Backend

### 1. Prasyarat:
- Python 3.10+ (sudah terinstal pada sistem).
- FFmpeg (sudah terinstal dan otomatis terdeteksi).

### 2. Menjalankan Server:
Masuk ke direktori `backend/` dan jalankan:
```bash
# Opsi 1: Menggunakan double click file run.bat di Windows
run.bat

# Opsi 2: Menggunakan terminal
cd backend
python -m uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
```
Server akan berjalan di `http://0.0.0.0:8000`.
- Dokumentasi interaktif Swagger API tersedia di: `http://localhost:8000/docs`
- Health check endpoint: `http://localhost:8000/health`

### 3. Pengujian Backend:
Jalankan pengujian terautomasi:
```bash
# Uji coba integrasi pencarian
python test_backend.py

# Uji coba end-to-end download & konversi FFmpeg
python test_e2e_download.py
```

---

## 🔑 Panduan Konfigurasi API YouTube

Aplikasi ini dirancang dengan arsitektur **Zero-Friction Fallback**:
1. **Tanpa API Key (Out-of-the-Box)**:
   - Backend langsung berfungsi melakukan pencarian dinamis YouTube menggunakan yt-dlp search tanpa memerlukan konfigurasi apa pun.
2. **Dengan YouTube Data API v3 Key Resmi**:
   - Buka file `backend/.env`.
   - Masukkan API key YouTube Anda pada baris `YOUTUBE_API_KEY`:
     ```env
     YOUTUBE_API_KEY=AIzaSy...YourKeyHere...
     ```
   - Restart backend.
   - API key **tidak pernah di-hardcode di kode aplikasi Android**, menjamin keamanan kredensial sesuai standar keamanan Google.

---

## 📱 Panduan Build & Install APK

### 1. Lokasi File APK Release:
File APK release yang sudah dioptimalkan dan ditandatangani (*signed release*) tersedia langsung di:
- **`c:\Users\Zulkifli\Downloads\KFL MUSIK\KIFFLY_MUSIC_v1.0.0.apk`**
- Ukuran: **3.49 MB**

### 2. Cara Build APK Sendiri Menggunakan Gradle Wrapper:
Buka PowerShell / Command Prompt di direktori `android/`:
```powershell
cd android

# Build Release APK (dengan optimasi R8)
.\gradlew.bat assembleRelease

# Build Debug APK
.\gradlew.bat assembleDebug
```
File APK hasil kompilasi akan berada di:
- `android/app/build/outputs/apk/release/app-release.apk`
- `android/app/build/outputs/apk/debug/app-debug.apk`

### 3. Konfigurasi Alamat Backend pada Aplikasi Android:
- Jika menggunakan **Android Emulator**: backend default diatur ke `http://10.0.2.2:8000/`.
- Jika menggunakan **Perangkat Android Fisik (HP)**:
  1. Pastikan HP dan komputer terhubung ke jaringan Wi-Fi yang sama.
  2. Buka menu **Settings** di aplikasi KIFFLY MUSIC.
  3. Masukkan IP lokal komputer Anda (misal `http://192.168.1.15:8000/`).
  4. Tekan tombol **Save URL** dan **Test Connection**. Indikator hijau akan mengonfirmasi koneksi berhasil!
