from __future__ import annotations

import logging
import re
import threading
import time
from pathlib import Path
from typing import Callable, List, Optional

import httpx

from windows.core.config import ConfigStore, default_cache_dir, default_music_download_dir, resolve_mvsep_token
from windows.core.models import MvsepModelOption, SeparationJobResult, Song, StemResult
from windows.services.downloader import sanitize_filename
from windows.services.youtube_service import YouTubeService

logger = logging.getLogger("kiffly.mvsep")

MVSEP_BASE_URL = "https://mvsep.com/api"
MVSEP_TOKEN_HELP_URL = "https://mvsep.com/user-api"

CAT_MUSIC_VOCALS = "1. Music and vocals"
CAT_KEEP_BACKING = "2. Keep backing vocals"
CAT_EXTRACT_BACKING = "3. Extract backing vocals"
CAT_BASS = "4. Bass"
CAT_DRUMS = "5. Drums"
CAT_GUITAR = "6. Guitar"
CAT_SAXOPHONE = "7. Saxophone"
CAT_SPLITTER = "8. Splitter (Multi-stem)"
CAT_DEECHO = "9. De-echo / De-reverb"
CAT_DECROWD = "10. De-crowd"
CAT_RESTORATION = "11. Restoration (Denoise & Enhance)"
CAT_OTHER_MF = "12. Other (Male / Female Vocals)"

CATEGORIES: List[str] = [
    CAT_MUSIC_VOCALS,
    CAT_KEEP_BACKING,
    CAT_EXTRACT_BACKING,
    CAT_BASS,
    CAT_DRUMS,
    CAT_GUITAR,
    CAT_SAXOPHONE,
    CAT_SPLITTER,
    CAT_DEECHO,
    CAT_DECROWD,
    CAT_RESTORATION,
    CAT_OTHER_MF,
]

# Complete 12 categories & 37 SOTA models matching Android MvsepClient
MODELS: List[MvsepModelOption] = [
    # 1: Music and vocals (4)
    MvsepModelOption("mel_roformer_deux", CAT_MUSIC_VOCALS, "Mel-Roformer deux (becruily)", 48, 11, 2, "Model terbaik untuk memisahkan vokal dan musik"),
    MvsepModelOption("bs_roformer_hyperace", CAT_MUSIC_VOCALS, "BS-Roformer HyperACE (unwa)", 40, 142, 2, "Lebih jernih dan minim keruh (Less muddy)"),
    MvsepModelOption("mdx23c", CAT_MUSIC_VOCALS, "MDX23C", 25, None, None, "Pemisahan cepat dan seimbang"),
    MvsepModelOption("bs_polarformer", CAT_MUSIC_VOCALS, "BS PolarFormer", 123, None, None, "Arsitektur baru untuk audio panjang"),

    # 2: Keep backing vocals (3)
    MvsepModelOption("bs_kar_anvuew", CAT_KEEP_BACKING, "BS-RoFormer Kar (anvuew)", 49, 7, 0, "Mempertahankan vokal latar dengan bersih"),
    MvsepModelOption("bs_kar_frazer", CAT_KEEP_BACKING, "BS-RoFormer Kar (frazer & becruily)", 49, 5, 0, "Pemisahan vokal karaoke profesional"),
    MvsepModelOption("mel_kar_becruily", CAT_KEEP_BACKING, "Mel-RoFormer Kar by becruily", 49, 1, 0, "Menjaga harmoni dan vokal latar"),

    # 3: Extract backing vocals (2)
    MvsepModelOption("mel_lead_back", CAT_EXTRACT_BACKING, "Mel-RoFormer Lead/Back", 49, 0, 1, "Memisahkan vokal utama, vokal latar, dan musik"),
    MvsepModelOption("phantom_center", CAT_EXTRACT_BACKING, "Phantom Center (BS-RoFormer)", 55, 1, None, "Pemisahan vokal tengah dan stereo samping"),

    # 4: Bass (1)
    MvsepModelOption("bs_bass", CAT_BASS, "BS-RoFormer", 41, 0, 0, "Isolasi nada bass instrumen"),

    # 5: Drums (1)
    MvsepModelOption("mel_drums", CAT_DRUMS, "Mel-RoFormer", 44, 1, 0, "Isolasi seluruh perangkat drum dan perkusi"),

    # 6: Guitar (8)
    MvsepModelOption("guitar_bs_sw", CAT_GUITAR, "BS Roformer SW", 31, 7, None, "Kualitas separasi gitar terbaik"),
    MvsepModelOption("guitar_mel_2024", CAT_GUITAR, "Mel-RoFormer (2024.06)", 31, 3, None, "Model gitar akustik dan elektrik"),
    MvsepModelOption("guitar_ensemble", CAT_GUITAR, "Ensemble (BS + Mel Roformer)", 31, 6, None, "Kombinasi seimbang untuk semua genre"),
    MvsepModelOption("guitar_bs_viperx", CAT_GUITAR, "BS-Roformer (viperx)", 31, 5, None, "Isolasi gitar (edisi viperx)"),
    MvsepModelOption("guitar_mel_acoustic", CAT_GUITAR, "Mel-RoFormer (Acoustic)", 66, None, 0, "Gitar akustik langsung dari musik"),
    MvsepModelOption("guitar_electric", CAT_GUITAR, "Electric Guitar (Mel-Roformer)", 81, None, 0, "Isolasi gitar elektrik"),
    MvsepModelOption("guitar_lead_rhythm", CAT_GUITAR, "Lead & Rhythm Guitar (Two-stage)", 101, 0, None, "Memecah lead dan rhythm gitar"),
    MvsepModelOption("guitar_pedal_steel", CAT_GUITAR, "Pedal Steel Guitar", 124, None, None, "Isolasi pedal steel dan slide gitar"),

    # 7: Saxophone (2)
    MvsepModelOption("sax_bs", CAT_SAXOPHONE, "BS-RoFormer", 61, 3, None, "Isolasi saksofon akurasi tinggi"),
    MvsepModelOption("sax_melband", CAT_SAXOPHONE, "MelBand Roformer", 61, 1, None, "Model saksofon alternatif"),

    # 8: Splitter (3)
    MvsepModelOption("split_demucs4", CAT_SPLITTER, "Demucs4 HT (4 stems)", 20, 0, None, "4 trek: vokal, drum, bass, lainnya"),
    MvsepModelOption("split_bs_sw_6", CAT_SPLITTER, "BS-Roformer SW (6 stems)", 63, None, None, "6 trek: vokal, bass, drum, gitar, piano, lainnya"),
    MvsepModelOption("split_drumsep", CAT_SPLITTER, "DrumSep (6 stems)", 37, 7, 0, "6 bagian drum: kick, snare, cymbal, tom, hihat, crash"),

    # 9: De-echo / De-reverb (3)
    MvsepModelOption("dereverb_stereo", CAT_DEECHO, "DeReverb stereo (BS-Roformer)", 22, 7, 1, "Menghilangkan reverb dan gema stereo"),
    MvsepModelOption("dereverb_room", CAT_DEECHO, "DeReverb room (BS-Roformer)", 22, 6, 1, "Menghilangkan pantulan ruangan (dry vocal)"),
    MvsepModelOption("dereverb_mel", CAT_DEECHO, "Reverb removal (Mel-Roformer)", 22, 5, 1, "Pembersih reverb vokal halus"),

    # 10: De-crowd (2)
    MvsepModelOption("decrowd_bs", CAT_DECROWD, "BS-Roformer", 34, 2, None, "Menghilangkan suara penonton dan kerumunan"),
    MvsepModelOption("decrowd_mel", CAT_DECROWD, "Mel-Roformer", 34, 0, None, "Pembersih suara penonton live alternatif"),

    # 11: Restoration (3)
    MvsepModelOption("restore_denoise", CAT_RESTORATION, "DeNoise (aufr33 & gabox)", 47, 0, None, "Membersihkan desis kaset dan derau latar"),
    MvsepModelOption("restore_apollo", CAT_RESTORATION, "Apollo Audio Enhancer", 51, 3, 0, "Penjernih frekuensi MP3 dan bitrate rendah"),
    MvsepModelOption("restore_audiosr", CAT_RESTORATION, "AudioSR (Super Resolution)", 59, 0, None, "Meningkatkan resolusi audio ke 48 kHz"),

    # 12: Other Male / Female Vocals (5)
    MvsepModelOption("mf_mel_2025", CAT_OTHER_MF, "Mel-RoFormer (2025.01) (Beta Version)", 57, 2, 1, "Model terbaik pemisah vokal pria dan wanita (Beta)"),
    MvsepModelOption("mf_mel_acapella", CAT_OTHER_MF, "Mel-RoFormer (2025.01) (Acapella only) (Beta)", 57, 2, 0, "Pemisahan langsung untuk trek acapella (tanpa musik)"),
    MvsepModelOption("mf_scnet_xl", CAT_OTHER_MF, "SCNet XL (Beta Version)", 57, 1, 1, "Model SCNet XL untuk pemisahan vokal pria dan wanita"),
    MvsepModelOption("mf_bs_aufr33", CAT_OTHER_MF, "BS-RoFormer by aufr33 (Beta Version)", 57, 3, 1, "Model BS-Roformer racikan aufr33 (Beta)"),
    MvsepModelOption("mf_bs_sucial", CAT_OTHER_MF, "BS-RoFormer by Sucial (Beta Version)", 57, 0, 1, "Model BS-Roformer racikan Sucial (Beta)"),
]


def models_for_category(category: str) -> List[MvsepModelOption]:
    matched = [m for m in MODELS if m.category == category]
    return matched if matched else list(MODELS)


def map_clean_stem_label(raw_type: str, model: MvsepModelOption) -> str:
    s = (raw_type or "").lower().strip()
    cat = model.category.lower()
    if "noreverb" in s or "no-reverb" in s:
        return "De-reverbed (Dry)"
    if "reverb" in s and "no" not in s:
        return "Reverb only"
    if "crowd" in s:
        return "Crowd Noise"
    if any(k in s for k in ("dry", "restored", "clean")):
        return "Restored"
    if "noise" in s:
        return "Noise removed"
    if "center" in s:
        return "Center (Phantom)"
    if "wide" in s or "sides" in s:
        return "Sides (Stereo)"
    for key, label in [
        ("kick", "Kick"),
        ("snare", "Snare"),
        ("cymbal", "Cymbals"),
        ("tom", "Toms"),
        ("hi-hat", "Hi-Hat"),
        ("hh", "Hi-Hat"),
        ("ride", "Ride"),
        ("crash", "Crash"),
    ]:
        if key in s:
            return label
    if "acoustic" in s and "guitar" in s:
        return "Acoustic Guitar"
    if "electric" in s and "guitar" in s:
        return "Electric Guitar"
    if ("pedal" in s or "steel" in s) and "guitar" in s:
        return "Pedal Steel Guitar"
    if "lead" in s and "guitar" in s:
        return "Lead Guitar"
    if "rhythm" in s and "guitar" in s:
        return "Rhythm Guitar"
    if "all" in s and "guitar" in s:
        return "All Guitar"
    if "no" in s and "guitar" in s:
        return "Instrumental (no Guitar)"
    if "guitar" in s:
        return "Guitar"
    if "piano" in s:
        return "Piano"
    if "string" in s:
        return "Strings"
    if "sax" in s:
        return "Saxophone"
    if "bass" in s:
        return "Bass"
    if "drum" in s:
        return "Drums"
    if "female" in s:
        return "Vokal Wanita (Female)"
    if "male" in s:
        return "Vokal Pria (Male)"
    if "back" in s and any(k in s for k in ("instrum", "music", "+", "track")):
        return "Musik + Backing Vocal"
    if "lead" in s:
        return "Vokal Utama (Lead)"
    if "back" in s:
        return "Vokal Latar (Backing)"
    if "only" in s and "instrum" in s:
        return "Instrumental only"
    if "vocal" in s:
        return "Vokal Saja (Acapella)"
    if any(k in s for k in ("other", "instrum", "music")):
        if "keep backing" in cat:
            return "Musik + Backing Vocal"
        if "extract backing" in cat:
            return "Instrumental only"
        if "bass" in cat:
            return "Instrumental (no Bass)"
        if "drum" in cat:
            return "Instrumental (no Drums)"
        if "guitar" in cat:
            return "Instrumental (no Guitar)"
        if "sax" in cat:
            return "Instrumental (no Saxophone)"
        if "de-crowd" in cat:
            return "Clean (no Crowd)"
        return "Musik Saja (Instrumental)"
    return raw_type if raw_type.strip() else "Hasil Audio"


def parse_size_bytes(raw_size: object) -> int:
    """Parses MVSEP size values such as `2048000`, `'9.84 MB'`, `'512 KB'`, or `'1.2 GB'` into bytes."""
    if raw_size is None:
        return 0
    if isinstance(raw_size, (int, float)):
        return max(0, int(raw_size))
    text = str(raw_size).strip()
    if not text:
        return 0
    if text.isdigit():
        return int(text)
    m = re.match(r"^([0-9]+(?:[.,][0-9]+)?)\s*([a-zA-Z]*)$", text)
    if not m:
        return 0
    try:
        num = float(m.group(1).replace(",", "."))
    except ValueError:
        return 0
    unit = (m.group(2) or "").upper()
    multipliers = {
        "": 1,
        "B": 1,
        "KB": 1024,
        "K": 1024,
        "MB": 1024 * 1024,
        "M": 1024 * 1024,
        "GB": 1024 * 1024 * 1024,
        "G": 1024 * 1024 * 1024,
    }
    mult = multipliers.get(unit, 1)
    return max(0, int(num * mult))


def extract_mvsep_error(body: str, http_code: int) -> str:
    try:
        parsed = httpx.Response(http_code, text=body).json()
        msg = (
            (parsed.get("message") or "").strip()
            or (parsed.get("data", {}).get("message") or "").strip()
        )
        if msg:
            return msg
    except Exception:
        pass
    return f"Server MVSEP mengembalikan HTTP {http_code}"


class MvsepService:
    """Separates vocals & instruments via MVSEP API and downloads preview/saved stems."""

    def __init__(
        self,
        config_store: ConfigStore,
        youtube: YouTubeService,
        stems_cache_dir: Optional[Path] = None,
    ) -> None:
        self.config = config_store
        self.youtube = youtube
        self.stems_cache_dir = (
            Path(stems_cache_dir) if stems_cache_dir else (default_cache_dir() / "ai_stems")
        )
        self.stems_cache_dir.mkdir(parents=True, exist_ok=True)
        self._active_hash = ""
        self._lock = threading.Lock()

    def separate_song(
        self,
        song: Song,
        model: MvsepModelOption,
        output_format_code: str = "0",
        on_progress: Optional[Callable[[str, int], None]] = None,
        cancel_event: Optional[threading.Event] = None,
    ) -> SeparationJobResult:
        token = resolve_mvsep_token(self.config.settings)
        if not token:
            raise RuntimeError("Token MVSEP belum diatur di environment atau konfigurasi.")

        def report(step: str, pct: int) -> None:
            if on_progress:
                on_progress(step, max(0, min(100, int(pct))))

        report("Menyiapkan file audio...", 8)
        if song.is_local and song.local_file_path:
            audio_path = Path(song.local_file_path)
            if not audio_path.exists():
                raise FileNotFoundError("File audio lokal tidak ditemukan.")
        else:
            audio_path = self.youtube.get_cached_file(song.id)
            if audio_path is None:
                report("Mengambil audio YouTube untuk diproses...", 14)
                audio_path = self.youtube._download_cache_blocking(song.id)
            if audio_path is None or not audio_path.exists():
                raise RuntimeError("Gagal menyiapkan audio YouTube untuk MVSEP.")

        job_hash = ""
        create_err = ""
        with httpx.Client(timeout=httpx.Timeout(180.0, connect=30.0)) as client:
            for attempt in range(1, 16):
                if cancel_event and cancel_event.is_set():
                    raise InterruptedError("Dibatalkan oleh pengguna.")
                report(f"Mengunggah ke MVSEP ({model.name})...", 22)
                form_data = {
                    "api_token": token,
                    "sep_type": str(model.sep_type),
                    "output_format": output_format_code,
                    "is_demo": "0",
                }
                if model.opt1 is not None:
                    form_data["add_opt1"] = str(model.opt1)
                if model.opt2 is not None:
                    form_data["add_opt2"] = str(model.opt2)

                with audio_path.open("rb") as fp:
                    files = {"audiofile": (audio_path.name, fp, "application/octet-stream")}
                    resp = client.post(
                        f"{MVSEP_BASE_URL}/separation/create",
                        data=form_data,
                        files=files,
                        headers={"User-Agent": "Mozilla/5.0"},
                    )

                if resp.status_code >= 400:
                    if "unprocessed file in queue" in resp.text.lower() and attempt < 15:
                        report("Antrean MVSEP masih penuh, mencoba ulang...", 24)
                        time.sleep(5.0)
                        continue
                    create_err = extract_mvsep_error(resp.text, resp.status_code)
                    break

                try:
                    js = resp.json()
                except Exception:
                    js = {}
                h = (js.get("data") or {}).get("hash") or ""
                if js.get("success") and h:
                    job_hash = h
                    with self._lock:
                        self._active_hash = h
                    break
                create_err = extract_mvsep_error(resp.text, resp.status_code)
                break

            if not job_hash:
                raise RuntimeError(create_err or "Gagal membuat tugas pemisahan di MVSEP.")

            report("Unggahan selesai. Menunggu antrean GPU MVSEP...", 35)
            ext = "wav" if output_format_code == "1" else "mp3"
            safe_prefix = sanitize_filename(song.title, max_len=40).replace(" ", "_")

            try:
                for poll in range(1, 181):
                    if cancel_event and cancel_event.is_set():
                        self.cancel_job(job_hash)
                        raise InterruptedError("Dibatalkan oleh pengguna.")
                    time.sleep(4.5)
                    resp = client.get(
                        f"{MVSEP_BASE_URL}/separation/get",
                        params={"api_token": token, "hash": job_hash},
                        headers={"User-Agent": "Mozilla/5.0"},
                    )
                    try:
                        js = resp.json()
                    except Exception:
                        continue
                    status = str(js.get("status", "")).lower()
                    data = js.get("data") or {}
                    if status == "failed":
                        raise RuntimeError(data.get("message") or "Pemisahan gagal di server MVSEP.")
                    if status == "done":
                        files_arr = data.get("files") or []
                        stems: List[StemResult] = []
                        for idx, item in enumerate(files_arr):
                            url = item.get("link") or item.get("url") or ""
                            if not url:
                                continue
                            raw_type = item.get("type") or item.get("download") or ""
                            label = map_clean_stem_label(raw_type, model)
                            safe_stem = re.sub(r"[^a-zA-Z0-9_-]+", "_", label).strip("_") or "stem"
                            stems.append(
                                StemResult(
                                    id=f"{idx}_{safe_stem}",
                                    label=label,
                                    filename=f"{safe_prefix}_{safe_stem}.{ext}",
                                    size_bytes=parse_size_bytes(item.get("size")),
                                    url=url,
                                )
                            )
                        if not stems:
                            raise RuntimeError("MVSEP selesai tetapi tautan hasil tidak tersedia.")
                        report("Pemisahan audio selesai!", 100)
                        return SeparationJobResult(
                            job_id=job_hash,
                            title=song.title,
                            model_name=model.name,
                            category=model.category,
                            stems=stems,
                        )
                    if status == "waiting":
                        order = data.get("current_order")
                        order_txt = f"Antrean ke-{order}" if order is not None else "Menunggu giliran"
                        report(f"Di server MVSEP: {order_txt}...", 45)
                    elif status == "processing":
                        pct = min(88, 55 + int(poll * 0.4))
                        report("AI MVSEP sedang memisahkan audio di GPU...", pct)
                    else:
                        report(f"Tahap {status} di server MVSEP...", 90)

                raise TimeoutError("Waktu tunggu server MVSEP habis.")
            finally:
                with self._lock:
                    self._active_hash = ""

    def cancel_job(self, job_hash: Optional[str] = None) -> None:
        token = resolve_mvsep_token(self.config.settings)
        with self._lock:
            target_hash = job_hash or self._active_hash
            self._active_hash = ""
        if not token or not target_hash:
            return
        try:
            with httpx.Client(timeout=10.0) as client:
                client.post(
                    f"{MVSEP_BASE_URL}/separation/cancel",
                    data={"api_token": token, "hash": target_hash},
                    headers={"User-Agent": "Mozilla/5.0"},
                )
        except Exception:
            pass

    def download_stem(
        self,
        job_id: str,
        stem: StemResult,
        save_permanently: bool = False,
        on_progress: Optional[Callable[[int, int, int], None]] = None,
    ) -> Path:
        if save_permanently:
            base = Path(self.config.settings.download_folder or str(default_music_download_dir()))
            dest_dir = base / "Stems"
            dest_dir.mkdir(parents=True, exist_ok=True)
            target = dest_dir / stem.filename
        else:
            safe_name = f"{job_id}_{re.sub(r'[^a-zA-Z0-9._-]', '_', stem.filename)}"
            target = self.stems_cache_dir / safe_name

        if target.exists() and target.stat().st_size > 1024:
            sz = target.stat().st_size
            if on_progress:
                on_progress(100, sz, sz)
            return target

        tmp = target.with_suffix(target.suffix + ".part")
        with httpx.Client(timeout=httpx.Timeout(180.0, connect=30.0), follow_redirects=True) as client:
            with client.stream("GET", stem.url, headers={"User-Agent": "Mozilla/5.0"}) as resp:
                resp.raise_for_status()
                total = parse_size_bytes(resp.headers.get("Content-Length")) or stem.size_bytes or 0
                dl = 0
                with tmp.open("wb") as out:
                    for chunk in resp.iter_bytes(chunk_size=16_384):
                        out.write(chunk)
                        dl += len(chunk)
                        if on_progress:
                            pct = min(100, int((dl / total) * 100)) if total > 0 else -1
                            on_progress(pct, dl, total)

        if tmp.stat().st_size <= 1024:
            tmp.unlink(missing_ok=True)
            raise RuntimeError("File hasil unduhan stem kosong.")
        if target.exists():
            target.unlink()
        tmp.rename(target)
        final_sz = target.stat().st_size
        if on_progress:
            on_progress(100, final_sz, final_sz)
        return target
