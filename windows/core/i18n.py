from __future__ import annotations

from typing import Dict

SUPPORTED_LANGUAGES = ("id", "en", "ms")

LANGUAGE_LABELS: Dict[str, str] = {
    "id": "Bahasa &Indonesia",
    "en": "&English",
    "ms": "Bahasa &Melayu (Malaysia)",
}

_TRANSLATIONS: Dict[str, Dict[str, str]] = {
    "id": {
        "app_title": "Aksesibel Music Player",
        "app_subtitle": "Pemutar Audio & Video YouTube Aksesibel",
        "window_title": "Aksesibel Music Player (Windows)",
        "greet_morning": "Selamat Pagi",
        "greet_noon": "Selamat Siang",
        "greet_afternoon": "Selamat Sore",
        "greet_night": "Selamat Malam",
        # Menu bar
        "menu_settings": "&Pengaturan",
        "menu_tools": "&Unduh dan Vokal",
        "menu_help": "&Bantuan",
        "mi_settings": "&Pengaturan...\tCtrl+O",
        "mi_settings_help": "Buka pengaturan jalur unduhan, cache, dan aksesibilitas",
        "mi_language": "&Ubah Bahasa",
        "mi_exit": "&Keluar\tAlt+F4",
        "mi_download": "&Unduh Lagu...\tCtrl+D",
        "mi_vocal": "Pisahkan &Vokal AI...\tAlt+V",
        "mi_open_local": "&Buka File dari Komputer...\tCtrl+B",
        "mi_check_update": "&Cek Pembaruan Windows...",
        "mi_user_guide": "&Petunjuk Penggunaan...\tF1",
        "mi_user_guide_help": "Buka panduan lengkap penggunaan dan pintasan keyboard",
        "mi_about": "&Tentang Aksesibel Music Player...",
        # Status badges
        "badge_ready": "SIAP",
        "badge_playing": "DIPUTAR",
        "badge_paused": "DIJEDA",
        "badge_video": "VIDEO",
        # Search & Home
        "search_open_name": "Telusuri (Ctrl+F)",
        "search_open_desc": "Buka kotak pencarian lagu",
        "search_close_name": "Tutup kotak pencarian (Ctrl+F)",
        "search_close_desc": "Sembunyikan kotak pencarian lagu",
        "search_hint": "Ketik judul lagu atau artis, lalu tekan Enter",
        "filter_acc": "Menu filter pencarian",
        "filter_relevance": "Filter: Semua (Relevan)",
        "filter_newest": "Filter: Terbaru (Upload)",
        "filter_views": "Filter: Terpopuler",
        "filter_channel": "Filter: Fokus Satu Channel",
        "channel_lbl": "Channel:",
        "channel_hint": "Nama, @handle, atau ID channel YouTube",
        "btn_pick_channel": "Ambil dari Lagu",
        "btn_focus_channel": "Fokus Channel Ini",
        "btn_search": "Cari",
        "btn_voice": "Suara",
        "btn_clear_text": "Hapus Teks",
        "btn_play_audio": "Putar Audio",
        "btn_play_video": "Putar Video",
        "btn_play_all": "Putar Semua",
        "btn_download": "Unduh",
        "btn_vocal": "Pisahkan Vokal",
        "btn_close_search": "Kosongkan Hasil",
        "results_hdr": 'Hasil "{query}" ({count})',
        "home_list_acc": "Hasil penelusuran musik. Tekan Enter untuk audio saja, atau Alt+Enter untuk video.",
        # Transport buttons (acc names + tiny sub-labels)
        "no_song": "Belum ada lagu diputar",
        "tr_prev_acc": "Lagu sebelumnya (Ctrl+Panah Kiri)",
        "tr_prev_mini": "Sblm",
        "tr_rew_acc": "Mundur 10 detik (Alt+Panah Kiri)",
        "tr_rew_mini": "-10d",
        "tr_play_acc": "Putar (Ctrl+P)",
        "tr_pause_acc": "Jeda (Ctrl+P)",
        "tr_play_mini": "Putar",
        "tr_pause_mini": "Jeda",
        "tr_fwd_acc": "Maju 10 detik (Alt+Panah Kanan)",
        "tr_fwd_mini": "+10d",
        "tr_next_acc": "Lagu berikutnya (Ctrl+Panah Kanan)",
        "tr_next_mini": "Brkt",
        "tr_shuffle_on": "Acak: Aktif",
        "tr_shuffle_off": "Acak: Mati",
        "tr_shuffle_mini": "Acak",
        "tr_repeat_off": "Ulang: Mati",
        "tr_repeat_all": "Ulang: Semua",
        "tr_repeat_one": "Ulang: Satu Lagu",
        "tr_repeat_mini": "Ulang",
        "tr_pos_acc": "Cek posisi lagu (Ctrl+T)",
        "tr_pos_mini": "Posisi",
        # Video & DSP
        "btn_close_video": "Tutup Video & Berhenti (Esc)",
        "btn_fullscreen": "Layar Penuh (Alt+F)",
        "btn_exit_fullscreen": "Perkecil Layar (Alt+F)",
        "lbl_volume": "Volume:",
        "lbl_pitch": "Nada:",
        "btn_reset_audio": "Reset Audio",
        "status_ready": "Ctrl+F: Cari | Alt+K: Kosongkan | Ctrl+O: Pengaturan | Enter: Audio | Alt+Enter: Video | Alt+F: Layar Penuh | F1: Petunjuk",
        "lang_changed": "Bahasa diubah ke Bahasa Indonesia.",
        # Settings dialog
        "dlg_settings_title": "Pengaturan - Aksesibel Music Player",
        "btn_choose_dl": "&Pilih Jalur Unduhan",
        "btn_reset_dl": "Reset &Default",
        "lbl_dl_format": "&Format Unduhan:",
        "dl_prog_title": "Proses Unduhan",
        "dl_prog_preparing": "Menyiapkan unduhan...",
        "btn_clear_cache": "&Bersihkan Cache",
        "pref_box": "Pemutaran & Aksesibilitas",
        "lbl_audio_quality": "&Kualitas Pemutaran Audio:",
        "audio_q_auto": "Otomatis (Standar Stabil)",
        "audio_q_high": "Tinggi (Kualitas Terbaik / HD)",
        "audio_q_medium": "Sedang (~128 kbps - Lancar)",
        "audio_q_low": "Hemat Data (~48-80 kbps)",
        "chk_audio_only": "Default Mode Hanya Audio (Enter = Audio Saja, Alt+Enter = Putar Video)",
        "chk_auto_next": "Putar Otomatis Lagu Berikutnya dalam Antrean",
        "chk_announce": "Umumkan Status & Aksi ke Pembaca Layar (NVDA/JAWS)",
        "assoc_box": "Open With & Pemutar Bawaan Windows",
        "btn_register_open_with": "&Daftarkan ke Open With",
        "btn_default_apps": "&Jadikan Pemutar Bawaan Windows...",
        "btn_close": "&Tutup",
        # User Guide & About
        "guide_title": "Petunjuk Penggunaan - Aksesibel Music Player",
        "guide_intro": "Panduan lengkap navigasi keyboard, pemutaran audio/video, unduhan, dan Pemisah Vokal AI (ramah NVDA/JAWS):",
        "guide_body": (
            "1. PENCARIAN LAGU, FILTER & KOSONGKAN HASIL\n"
            "- Tekan Ctrl+F atau tombol kaca pembesar di pojok kanan atas untuk membuka/menutup bar pencarian di atas.\n"
            "- Ketik judul lagu atau nama artis lalu tekan Enter (atau tombol Cari) untuk mencari.\n"
            "- Tekan tombol Suara untuk mencari lagu lewat mikrofon Windows (ucap judul/penyanyi).\n"
            "- Tekan tombol Hapus Teks untuk mengosongkan kolom ketik pencarian.\n"
            "- Pilih Menu Filter Pencarian di samping kotak pencarian:\n"
            "  * Semua (Relevan): menampilkan hasil paling sesuai.\n"
            "  * Terbaru (Upload): mengurutkan video/lagu terbaru yang diunggah.\n"
            "  * Terpopuler: mengurutkan berdasarkan jumlah tontonan terbanyak.\n"
            "  * Fokus Satu Channel: mencari/memuat video hanya dari satu channel. Ketik nama channel / @handle / ID (UC...), klik Ambil dari Lagu, atau klik Fokus Channel Ini di daftar hasil.\n"
            "- Kosongkan Hasil Pencarian: tekan Alt+K atau tombol Kosongkan Hasil untuk mengosongkan daftar hasil.\n\n"
            "2. MEMUTAR AUDIO, VIDEO TERTANAM & LAYAR PENUH\n"
            "- Di daftar hasil, gunakan Panah Atas/Bawah untuk memilih lagu.\n"
            "- Enter: Putar Audio saja (hemat kuota & langsung mendukung kontrol Volume dan Pitch).\n"
            "- Alt+Enter: Putar langsung dengan Video tertanam di dalam aplikasi.\n"
            "- Putar Semua: Memutar seluruh daftar hasil pencarian secara berurutan.\n"
            "- Alt+F (atau tombol Layar Penuh): Masuk/keluar mode Layar Penuh Video.\n"
            "- Escape (atau Tutup Video & Berhenti): Menutup tampilan video dan langsung menghentikan pemutaran.\n\n"
            "3. KONTROL PEMUTARAN, ANTREAN, VOLUME (0%-200%) & NADA (PITCH)\n"
            "- Ctrl+P atau Spasi (saat fokus di luar kotak ketik/tombol/pilihan): Putar / Jeda.\n"
            "- Alt+Panah Kiri / Alt+Panah Kanan: Mundur / Maju 10 detik.\n"
            "- Ctrl+Panah Kiri / Ctrl+Panah Kanan: Lagu Sebelumnya / Berikutnya.\n"
            "- Tombol Acak & Ulang di panel bawah: Aktifkan acak antrean dan mode ulang (Mati / Semua / Satu Lagu).\n"
            "- Ctrl+T (atau tombol Posisi): Membacakan posisi waktu dan durasi lagu saat ini.\n"
            "- Ctrl+Panah Atas / Ctrl+Panah Bawah (atau -10% / +10% / slider Volume): Mengatur Volume Aplikasi independen (0% sampai 200%, 0% = bisu) tanpa mengubah volume sistem Windows.\n"
            "- Ctrl+Shift+Panah Atas / Ctrl+Shift+Panah Bawah (atau -0.5 / +0.5 / slider Nada): Mengatur Nada / Pitch (-6.0 sampai +6.0 semitone).\n"
            "- Tombol Reset Audio: Mengembalikan Volume ke 100% dan Nada ke +0.0 st.\n\n"
            "4. UNDUH LAGU (MP3 / M4A / MP4)\n"
            "- Atur terlebih dahulu jenis format unduhan (MP3 128/192/320 kbps, M4A, atau Video MP4) di menu Pengaturan (Ctrl+O).\n"
            "- Tekan Ctrl+D, tombol Unduh di hasil pencarian, atau Menu Unduh dan Vokal -> Unduh Lagu untuk langsung mengunduh tanpa konfirmasi.\n"
            "- Jendela progres persentase unduhan akan tampil saat mengunduh dan otomatis tertutup ketika selesai.\n\n"
            "5. PEMISAH VOKAL AI MVSEP (37 MODEL)\n"
            "- Tekan Alt+V, tombol Pisahkan Vokal, atau buka Menu Unduh dan Vokal -> Pisahkan Vokal AI.\n"
            "- Pilih salah satu dari 12 Kategori AI, 37 Model AI, dan Format Hasil (MP3 320 kbps atau WAV Lossless).\n"
            "- Tekan Alt+M / Ctrl+Enter (Mulai Pemisahan), Alt+B (Batalkan Proses), atau Ctrl+I / Ctrl+T (Cek Status).\n"
            "- Di daftar Hasil Stem, gunakan Tab/Shift+Tab antar kontrol, Panah Atas/Bawah untuk memilih stem:\n"
            "  * Enter: Putar pratinjau stem (Vokal/Instrumental/dll.) langsung di jendela Pemisah Vokal.\n"
            "  * Ctrl+P atau Spasi: Putar / Jeda pratinjau | Alt+Panah Kiri/Kanan: Mundur/Maju 10 detik.\n"
            "  * Ctrl+S: Simpan file stem terpilih ke folder unduhan.\n"
            "  * Escape: Tutup jendela Pemisah Vokal.\n\n"
            "6. FILE KOMPUTER (OPEN WITH & PEMUTAR BAWAAN WINDOWS)\n"
            "- Tekan Ctrl+B (atau Menu Unduh dan Vokal -> Buka File dari Komputer) atau seret (drag & drop) file audio/video (MP3, WAV, FLAC, M4A, OGG, OPUS, AAC, WMA, MP4, MKV, WEBM, MOV, AVI) ke jendela aplikasi.\n"
            "- Klik kanan file musik/video di Windows Explorer -> Open with (Buka dengan) -> pilih Aksesibel Music Player.\n"
            "- Untuk menjadikan pemutar bawaan: buka Pengaturan (Ctrl+O), klik Daftarkan ke Open With lalu Jadikan Pemutar Bawaan Windows untuk memilih Aksesibel Music Player di Default Apps.\n\n"
            "7. PENGATURAN, KUALITAS AUDIO, UBAH BAHASA & PEMBARUAN APLIKASI\n"
            "- Ctrl+O (atau Menu Pengaturan -> Pengaturan...): Pilih Jalur Unduhan, pilih Format Unduhan (MP3/M4A/MP4), atur Kualitas Pemutaran Audio (Otomatis / Tinggi HD / Sedang ~128 kbps / Hemat Data), Reset ke default, Bersihkan Cache audio, atur mode default hanya audio, putar otomatis lagu berikutnya, dan pembaca layar.\n"
            "- Menu Pengaturan -> Ubah Bahasa: Ubah bahasa antarmuka secara langsung antara Bahasa Indonesia, English, dan Bahasa Melayu (Malaysia).\n"
            "- Menu Bantuan: Buka Petunjuk Penggunaan (F1), Cek Pembaruan Windows..., dan Tentang Aksesibel Music Player."
        ),
        "about_title": "Tentang Aksesibel Music Player",
    },
    "en": {
        "app_title": "Accessible Music Player",
        "app_subtitle": "Accessible YouTube Audio & Video Player",
        "window_title": "Accessible Music Player (Windows)",
        "greet_morning": "Good Morning",
        "greet_noon": "Good Afternoon",
        "greet_afternoon": "Good Afternoon",
        "greet_night": "Good Evening",
        "menu_settings": "&Settings",
        "menu_tools": "&Download & Vocals",
        "menu_help": "&Help",
        "mi_settings": "&Settings...\tCtrl+O",
        "mi_settings_help": "Open download path, cache, and accessibility settings",
        "mi_language": "Change &Language",
        "mi_exit": "E&xit\tAlt+F4",
        "mi_download": "&Download Song...\tCtrl+D",
        "mi_vocal": "AI &Vocal Remover...\tAlt+V",
        "mi_open_local": "&Open Computer File...\tCtrl+B",
        "mi_check_update": "Check Windows &Updates...",
        "mi_user_guide": "&User Guide...\tF1",
        "mi_user_guide_help": "Open full user guide and keyboard shortcuts",
        "mi_about": "&About Accessible Music Player...",
        "badge_ready": "READY",
        "badge_playing": "PLAYING",
        "badge_paused": "PAUSED",
        "badge_video": "VIDEO",
        "search_open_name": "Search (Ctrl+F)",
        "search_open_desc": "Open song search box",
        "search_close_name": "Close search box (Ctrl+F)",
        "search_close_desc": "Hide song search box",
        "search_hint": "Type a song title or artist, then press Enter",
        "filter_acc": "Search filter menu",
        "filter_relevance": "Filter: Relevance (All)",
        "filter_newest": "Filter: Newest Uploads",
        "filter_views": "Filter: Most Popular",
        "filter_channel": "Filter: Single Channel Only",
        "channel_lbl": "Channel:",
        "channel_hint": "YouTube channel name, @handle, or ID",
        "btn_pick_channel": "From Selected Song",
        "btn_focus_channel": "Focus This Channel",
        "btn_search": "Search",
        "btn_voice": "Voice",
        "btn_clear_text": "Clear Text",
        "btn_play_audio": "Play Audio",
        "btn_play_video": "Play Video",
        "btn_play_all": "Play All",
        "btn_download": "Download",
        "btn_vocal": "Vocal Remover",
        "btn_close_search": "Clear Results",
        "results_hdr": 'Results "{query}" ({count})',
        "home_list_acc": "Music search results. Press Enter for audio only, or Alt+Enter for video.",
        "no_song": "No song playing",
        "tr_prev_acc": "Previous track (Ctrl+Left Arrow)",
        "tr_prev_mini": "Prev",
        "tr_rew_acc": "Rewind 10 seconds (Alt+Left Arrow)",
        "tr_rew_mini": "-10s",
        "tr_play_acc": "Play (Ctrl+P)",
        "tr_pause_acc": "Pause (Ctrl+P)",
        "tr_play_mini": "Play",
        "tr_pause_mini": "Pause",
        "tr_fwd_acc": "Forward 10 seconds (Alt+Right Arrow)",
        "tr_fwd_mini": "+10s",
        "tr_next_acc": "Next track (Ctrl+Right Arrow)",
        "tr_next_mini": "Next",
        "tr_shuffle_on": "Shuffle: On",
        "tr_shuffle_off": "Shuffle: Off",
        "tr_shuffle_mini": "Shuf",
        "tr_repeat_off": "Repeat: Off",
        "tr_repeat_all": "Repeat: All",
        "tr_repeat_one": "Repeat: One",
        "tr_repeat_mini": "Rpt",
        "tr_pos_acc": "Check playback position (Ctrl+T)",
        "tr_pos_mini": "Pos",
        "btn_close_video": "Close Video & Stop (Esc)",
        "btn_fullscreen": "Fullscreen (Alt+F)",
        "btn_exit_fullscreen": "Exit Fullscreen (Alt+F)",
        "lbl_volume": "Volume:",
        "lbl_pitch": "Pitch:",
        "btn_reset_audio": "Reset Audio",
        "status_ready": "Ctrl+F: Search | Alt+K: Clear Results | Ctrl+O: Settings | Enter: Audio | Alt+Enter: Video | Alt+F: Fullscreen | F1: Guide",
        "lang_changed": "Language changed to English.",
        "dlg_settings_title": "Settings - Accessible Music Player",
        "btn_choose_dl": "&Choose Download Path",
        "btn_reset_dl": "Reset &Default",
        "lbl_dl_format": "&Download Format:",
        "dl_prog_title": "Downloading Song",
        "dl_prog_preparing": "Preparing download...",
        "btn_clear_cache": "&Clear Cache",
        "pref_box": "Playback & Accessibility",
        "lbl_audio_quality": "Playback Audio &Quality:",
        "audio_q_auto": "Auto (Balanced Stable)",
        "audio_q_high": "High (Best Quality / HD)",
        "audio_q_medium": "Medium (~128 kbps - Smooth)",
        "audio_q_low": "Data Saver (~48-80 kbps)",
        "chk_audio_only": "Default Audio Only Mode (Enter = Audio Only, Alt+Enter = Play Video)",
        "chk_auto_next": "Auto-play Next Track in Queue",
        "chk_announce": "Announce Status & Actions to Screen Reader (NVDA/JAWS)",
        "assoc_box": "Windows Open With & Default Media Player",
        "btn_register_open_with": "&Register for Open With",
        "btn_default_apps": "Set as Windows &Default Player...",
        "btn_close": "&Close",
        "guide_title": "User Guide - Accessible Music Player",
        "guide_intro": "Complete guide to keyboard navigation, audio/video playback, downloads, and AI Vocal Remover (NVDA/JAWS friendly):",
        "guide_body": (
            "1. SEARCHING, FILTERS & CLEARING RESULTS\n"
            "- Press Ctrl+F or the top-right magnifying-glass button to open/close the top search bar.\n"
            "- Type a song title or artist and press Enter (or Search) to find tracks.\n"
            "- Click Voice for Windows microphone speech search, or Clear Text to empty the search box.\n"
            "- Choose a Search Filter next to the search box:\n"
            "  * Relevance (All): best matching results.\n"
            "  * Newest Uploads: newest YouTube uploads first.\n"
            "  * Most Popular: sorted by view count.\n"
            "  * Single Channel Only: search/list videos from one channel only. Enter channel name / @handle / ID (UC...), click From Selected Song, or click Focus This Channel on a search result.\n"
            "- Clear Search Results: press Alt+K or Clear Results to empty the results list.\n\n"
            "2. AUDIO, EMBEDDED VIDEO & FULLSCREEN PLAYBACK\n"
            "- In the results list, use Up/Down Arrows to select a song.\n"
            "- Enter: Play Audio only.\n"
            "- Alt+Enter: Play Video embedded inside the app.\n"
            "- Play All: Queue and play every search result sequentially.\n"
            "- Alt+F (or Fullscreen button): Toggle Video Fullscreen.\n"
            "- Escape (or Close Video & Stop): Close video panel and stop playback.\n\n"
            "3. PLAYBACK, QUEUE, APP VOLUME (0%-200%) & PITCH\n"
            "- Ctrl+P or Space (outside text boxes/buttons/choices): Play / Pause.\n"
            "- Alt+Left / Right Arrow: Seek -10s / +10s.\n"
            "- Ctrl+Left / Right Arrow: Previous / Next track.\n"
            "- Shuffle & Repeat buttons: Toggle shuffle and repeat mode (Off / All / One).\n"
            "- Ctrl+T (or Position button): Announce current time and total duration.\n"
            "- Ctrl+Up / Down Arrow (or -10% / +10% / Volume slider): Independent app volume (0% to 200%, 0% = mute) without changing Windows system volume.\n"
            "- Ctrl+Shift+Up / Down Arrow (or -0.5 / +0.5 / Pitch slider): Adjust Pitch (-6.0 to +6.0 semitones); Reset Audio resets volume to 100% and pitch to 0.0 st.\n\n"
            "4. DOWNLOADING SONGS (MP3 / M4A / MP4)\n"
            "- Choose your preferred download format (MP3 128/192/320 kbps, M4A, or MP4 Video) in Settings (Ctrl+O).\n"
            "- Press Ctrl+D, click Download, or open Download & Vocals -> Download Song to download immediately with no prompt.\n"
            "- A live download percentage progress window will appear and close automatically once finished.\n\n"
            "5. AI VOCAL REMOVER MVSEP (37 MODELS)\n"
            "- Press Alt+V, click Vocal Remover, or open Download & Vocals -> AI Vocal Remover.\n"
            "- Pick from 12 Categories, 37 AI Models, and Output Format (MP3 320 kbps or WAV Lossless).\n"
            "- Shortcuts inside dialog: Alt+M / Ctrl+Enter (Start), Alt+B (Cancel), Ctrl+I / Ctrl+T (Status), Enter on stem (Preview here), Ctrl+P / Space (Play/Pause preview), Alt+Left/Right (Seek), Ctrl+S (Save stem), Escape (Close).\n\n"
            "6. COMPUTER FILES (OPEN WITH & DEFAULT PLAYER)\n"
            "- Press Ctrl+B (or Download & Vocals -> Open Computer File) or drag & drop local audio/video files (MP3, WAV, FLAC, M4A, OGG, OPUS, AAC, WMA, MP4, MKV, WEBM, MOV, AVI).\n"
            "- Right-click any media file in Windows Explorer -> Open with -> choose Accessible Music Player.\n"
            "- Open Settings (Ctrl+O) -> click Register for Open With and Set as Windows Default Player to assign default extensions in Windows Settings.\n\n"
            "7. SETTINGS, AUDIO QUALITY, LANGUAGE & UPDATES\n"
            "- Ctrl+O (Settings): Pick download folder, choose default download format (MP3/M4A/MP4), choose Playback Audio Quality (Auto / High HD / Medium ~128 kbps / Data Saver), reset default path, clear audio cache, toggle audio-only default, auto-next, and screen reader speech.\n"
            "- Settings -> Change Language: Switch between Indonesian, English, and Malay.\n"
            "- Help menu: User Guide (F1), Check Windows Updates..., and About."
        ),
        "about_title": "About Accessible Music Player",
    },
    "ms": {
        "app_title": "Pemain Muzik Aksesibel",
        "app_subtitle": "Pemain Audio & Video YouTube Mesra Pengguna",
        "window_title": "Pemain Muzik Aksesibel (Windows)",
        "greet_morning": "Selamat Pagi",
        "greet_noon": "Selamat Tengah Hari",
        "greet_afternoon": "Selamat Petang",
        "greet_night": "Selamat Malam",
        "menu_settings": "&Tetapan",
        "menu_tools": "&Muat Turun & Vokal",
        "menu_help": "&Bantuan",
        "mi_settings": "&Tetapan...\tCtrl+O",
        "mi_settings_help": "Buka tetapan laluan muat turun, cache, dan kebolehcapaian",
        "mi_language": "Tukar &Bahasa",
        "mi_exit": "&Keluar\tAlt+F4",
        "mi_download": "&Muat Turun Lagu...\tCtrl+D",
        "mi_vocal": "Asingkan &Vokal AI...\tAlt+V",
        "mi_open_local": "&Buka Fail Komputer...\tCtrl+B",
        "mi_check_update": "Semak &Kemas Kini Windows...",
        "mi_user_guide": "&Panduan Penggunaan...\tF1",
        "mi_user_guide_help": "Buka panduan penuh penggunaan dan pintasan papan kekunci",
        "mi_about": "&Perihal Pemain Muzik Aksesibel...",
        "badge_ready": "SEDIA",
        "badge_playing": "DIMAINKAN",
        "badge_paused": "DIJEDA",
        "badge_video": "VIDEO",
        "search_open_name": "Carian (Ctrl+F)",
        "search_open_desc": "Buka kotak carian lagu",
        "search_close_name": "Tutup kotak carian (Ctrl+F)",
        "search_close_desc": "Sembunyikan kotak carian lagu",
        "search_hint": "Taip tajuk lagu atau artis, kemudian tekan Enter",
        "filter_acc": "Menu penapis carian",
        "filter_relevance": "Penapis: Relevan (Semua)",
        "filter_newest": "Penapis: Terbaharu (Muat Naik)",
        "filter_views": "Penapis: Paling Popular",
        "filter_channel": "Penapis: Fokus Satu Saluran",
        "channel_lbl": "Saluran:",
        "channel_hint": "Nama, @handle, atau ID saluran YouTube",
        "btn_pick_channel": "Ambil dari Lagu",
        "btn_focus_channel": "Fokus Saluran Ini",
        "btn_search": "Cari",
        "btn_voice": "Suara",
        "btn_clear_text": "Padam Teks",
        "btn_play_audio": "Main Audio",
        "btn_play_video": "Main Video",
        "btn_play_all": "Main Semua",
        "btn_download": "Muat Turun",
        "btn_vocal": "Asingkan Vokal",
        "btn_close_search": "Kosongkan Keputusan",
        "results_hdr": 'Keputusan "{query}" ({count})',
        "home_list_acc": "Keputusan carian muzik. Tekan Enter untuk audio sahaja, atau Alt+Enter untuk video.",
        "no_song": "Tiada lagu dimainkan",
        "tr_prev_acc": "Lagu sebelumnya (Ctrl+Anak Panah Kiri)",
        "tr_prev_mini": "Sblm",
        "tr_rew_acc": "Undur 10 saat (Alt+Anak Panah Kiri)",
        "tr_rew_mini": "-10s",
        "tr_play_acc": "Main (Ctrl+P)",
        "tr_pause_acc": "Jeda (Ctrl+P)",
        "tr_play_mini": "Main",
        "tr_pause_mini": "Jeda",
        "tr_fwd_acc": "Maju 10 saat (Alt+Anak Panah Kanan)",
        "tr_fwd_mini": "+10s",
        "tr_next_acc": "Lagu seterusnya (Ctrl+Anak Panah Kanan)",
        "tr_next_mini": "Strs",
        "tr_shuffle_on": "Rawak: Aktif",
        "tr_shuffle_off": "Rawak: Mati",
        "tr_shuffle_mini": "Rawak",
        "tr_repeat_off": "Ulang: Mati",
        "tr_repeat_all": "Ulang: Semua",
        "tr_repeat_one": "Ulang: Satu Lagu",
        "tr_repeat_mini": "Ulang",
        "tr_pos_acc": "Semak kedudukan lagu (Ctrl+T)",
        "tr_pos_mini": "Masa",
        "btn_close_video": "Tutup Video & Henti (Esc)",
        "btn_fullscreen": "Skrin Penuh (Alt+F)",
        "btn_exit_fullscreen": "Kecilkan Skrin (Alt+F)",
        "lbl_volume": "Kelantangan:",
        "lbl_pitch": "Nada:",
        "btn_reset_audio": "Tetap Semula Audio",
        "status_ready": "Ctrl+F: Cari | Alt+K: Kosongkan | Ctrl+O: Tetapan | Enter: Audio | Alt+Enter: Video | Alt+F: Skrin Penuh | F1: Panduan",
        "lang_changed": "Bahasa ditukar ke Bahasa Melayu (Malaysia).",
        "dlg_settings_title": "Tetapan - Pemain Muzik Aksesibel",
        "btn_choose_dl": "&Pilih Laluan Muat Turun",
        "btn_reset_dl": "Tetap Semula &Asal",
        "lbl_dl_format": "&Format Muat Turun:",
        "dl_prog_title": "Proses Muat Turun",
        "dl_prog_preparing": "Menyediakan muat turun...",
        "btn_clear_cache": "&Kosongkan Cache",
        "pref_box": "Main Balik & Kebolehcapaian",
        "lbl_audio_quality": "&Kualiti Main Balik Audio:",
        "audio_q_auto": "Automatik (Seimbang Stabil)",
        "audio_q_high": "Tinggi (Kualiti Terbaik / HD)",
        "audio_q_medium": "Sederhana (~128 kbps - Lancar)",
        "audio_q_low": "Jimat Data (~48-80 kbps)",
        "chk_audio_only": "Mod Audio Sahaja Lalai (Enter = Audio Sahaja, Alt+Enter = Main Video)",
        "chk_auto_next": "Main Automatik Lagu Seterusnya dalam Giliran",
        "chk_announce": "Umumkan Status & Tindakan kepada Pembaca Skrin (NVDA/JAWS)",
        "assoc_box": "Open With & Pemain Lalai Windows",
        "btn_register_open_with": "&Daftar ke Open With",
        "btn_default_apps": "&Jadikan Pemain Lalai Windows...",
        "btn_close": "&Tutup",
        "guide_title": "Panduan Penggunaan - Pemain Muzik Aksesibel",
        "guide_intro": "Panduan lengkap navigasi papan kekunci, main balik audio/video, muat turun, dan Pengasing Vokal AI (mesra NVDA/JAWS):",
        "guide_body": (
            "1. CARIAN LAGU, PENAPIS & KOSONGKAN KEPUTUSAN\n"
            "- Tekan Ctrl+F atau butang kanta pembesar di penjuru kanan atas untuk membuka/menutup bar carian di atas.\n"
            "- Taip tajuk lagu atau artis lalu tekan Enter (atau butang Cari) untuk mencari.\n"
            "- Gunakan butang Suara untuk carian suara mikrofon, atau Padam Teks untuk mengosongkan kotak carian.\n"
            "- Pilih Penapis Carian di sebelah kotak carian: Relevan (Semua), Terbaharu (Muat Naik), Paling Popular, atau Fokus Satu Saluran (isi nama/@handle/ID saluran, klik Ambil dari Lagu, atau klik Fokus Saluran Ini pada keputusan).\n"
            "- Kosongkan Keputusan Carian: tekan Alt+K atau butang Kosongkan Keputusan.\n\n"
            "2. MEMAINKAN AUDIO, VIDEO TERBENAM & SKRIN PENUH\n"
            "- Di senarai keputusan, gunakan Anak Panah Atas/Bawah untuk memilih lagu.\n"
            "- Enter: Mainkan Audio sahaja.\n"
            "- Alt+Enter: Mainkan bersama Video di dalam aplikasi.\n"
            "- Main Semua: Memainkan keseluruhan senarai keputusan secara berturutan.\n"
            "- Alt+F (atau butang Skrin Penuh): Aktifkan atau kecilkan Skrin Penuh Video.\n"
            "- Escape (atau Tutup Video & Henti): Menutup paparan video dan menghentikan main balik.\n\n"
            "3. KAWALAN MAIN BALIK, KELANTANGAN (0%-200%) & NADA\n"
            "- Ctrl+P atau Space (di luar kotak teks/butang/pilihan): Main / Jeda.\n"
            "- Alt+Anak Panah Kiri / Kanan: Undur / Maju 10 saat.\n"
            "- Ctrl+Anak Panah Kiri / Kanan: Lagu Sebelumnya / Seterusnya.\n"
            "- Butang Rawak & Ulang: Tetapkan main rawak dan mod ulang (Mati / Semua / Satu Lagu).\n"
            "- Ctrl+T (atau butang Masa): Umumkan kedudukan masa semasa.\n"
            "- Ctrl+Anak Panah Atas / Bawah: Kelantangan Aplikasi kendiri (0% - 200%, 0% = senyap).\n"
            "- Ctrl+Shift+Anak Panah Atas / Bawah: Laras Nada / Pitch (-6.0 hingga +6.0 semiton); Tetap Semula Audio mengembalikan ke 100% dan +0.0 st.\n\n"
            "4. MUAT TURUN & PENGASING VOKAL AI MVSEP (37 MODEL)\n"
            "- Pilih format muat turun (MP3 128/192/320 kbps, M4A, atau MP4) di Tetapan (Ctrl+O).\n"
            "- Tekan Ctrl+D atau Muat Turun Lagu untuk memuat turun terus tanpa pengesahan; tetingkap peratusan muat turun akan dipaparkan dan ditutup automatik selepas selesai.\n"
            "- Alt+V (Muat Turun & Vokal -> Asingkan Vokal AI): Pilih 12 Kategori, 37 Model AI, dan Format Hasil (MP3/WAV). Alt+M / Ctrl+Enter untuk mula, Alt+B batal, Ctrl+I semak status, Enter pada stem untuk pratonton di dalam tetingkap, Ctrl+P main/jeda, Ctrl+S simpan stem, Escape tutup.\n\n"
            "5. FAIL KOMPUTER (OPEN WITH & PEMAIN LALAI)\n"
            "- Tekan Ctrl+B atau seret fail audio/video komputer ke aplikasi, atau klik kanan fail di Windows Explorer -> Open with -> Pemain Muzik Aksesibel.\n"
            "- Buka Tetapan (Ctrl+O) -> klik Daftar ke Open With dan Jadikan Pemain Lalai Windows.\n\n"
            "6. TETAPAN, KUALITI AUDIO, BAHASA & KEMAS KINI\n"
            "- Ctrl+O (Tetapan): Tukar laluan muat turun, pilih format muat turun, pilih Kualiti Main Balik Audio (Automatik / Tinggi HD / Sederhana ~128 kbps / Jimat Data), tetap semula asal, kosongkan cache, dan pilihan kebolehcapaian.\n"
            "- Tetapan -> Tukar Bahasa: Bahasa Indonesia, English, atau Bahasa Melayu.\n"
            "- Bantuan: Panduan Penggunaan (F1), Semak Kemas Kini Windows..., dan Perihal."
        ),
        "about_title": "Perihal Pemain Muzik Aksesibel",
    },
}


def normalize_language(lang: str) -> str:
    code = (lang or "id").strip().lower()
    if code in SUPPORTED_LANGUAGES:
        return code
    return "id"


def tr(lang: str, key: str, **kwargs) -> str:
    code = normalize_language(lang)
    text = _TRANSLATIONS.get(code, {}).get(key) or _TRANSLATIONS["id"].get(key, key)
    if kwargs:
        try:
            return text.format(**kwargs)
        except Exception:
            return text
    return text
