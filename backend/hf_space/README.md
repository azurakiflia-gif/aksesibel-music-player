---
title: Aksesibel Music AI Separator
emoji: 🎵
colorFrom: purple
colorTo: indigo
sdk: docker
app_port: 7860
pinned: false
---

# Aksesibel Music Player - AI Vocal & Stem Separator Backend

Server gratis untuk memisahkan Vokal, Instrumental (Karaoke), Drum, Bass, dan Instrumen Lain menggunakan **MDX-Net** (`audio-separator`) dan **Demucs** (`htdemucs`).

## Cara Deploy Gratis ke Hugging Face Spaces
1. Buat Space baru di https://huggingface.co/new-space dengan SDK **Docker** (Hardware **CPU basic · 16 GB RAM** gratis).
2. Unggah isi folder `backend/` beserta `backend/hf_space/Dockerfile` (taruh `Dockerfile` di root Space).
3. Setelah status Space menjadi **Running**, salin URL Space Anda (mis. `https://username-nama-space.hf.space/`) dan masukkan ke menu **Pengaturan → Server AI Pemisah Vokal** di aplikasi Android.
