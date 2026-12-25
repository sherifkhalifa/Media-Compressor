# Super Compressor — Complete Manual & Index

> **Repository:** https://github.com/sherifkhalifa/Media-Compressor/  
> **Quick links:** [README](README.md) • [Changelog](CHANGELOG.md) • [Post Templates](PROMOTION_TEMPLATES.md)

---

## Table of Contents

1. [Overview](#1-overview)
2. [Supported Formats](#2-supported-formats)
3. [Android App Guide](#3-android-app-guide)
4. [Windows Script Guide](#4-windows-script-guide)
5. [Encoding Engines & Speed Pipeline](#5-encoding-engines--speed-pipeline)
6. [3× 2s Pre-Flight Check & Post-Encode Verification](#6-3-2s-pre-flight-check--post-encode-verification)
7. [Size Caps, SSIM Quality Floor & Instant Remux](#7-size-caps-ssim-quality-floor--instant-remux)
8. [Skipping Already-Converted & Good Files](#8-skipping-already-converted--good-files)
9. [Recycle Bin, Dates & Metadata](#9-recycle-bin-dates--metadata)
10. [In-App Changelog Popup & Auto-Updates](#10-in-app-changelog-popup--auto-updates)
11. [Troubleshooting & FAQ](#11-troubleshooting--faq)

---

## 1. Overview

**Super Compressor** is an offline batch media compressor for **Android** and **Windows**. It keeps your original files safe, avoids making files larger or lower quality, and minimizes encoding time with hardware acceleration and smart pre-checks.

- Runs **one task at a time** (no parallel encodes) to prevent overheating and system slowdowns.
- **No cloud uploads, no ads, no accounts, no telemetry.**

---

## 2. Supported Formats

- **Videos:** `.mp4`, `.mov`, `.m4v`, `.mkv`, `.ts`, `.m2ts`, `.mts`, `.avi`, `.webm`, `.flv`, `.3gp`, `.wmv`, `.rmvb`
- **Photos:** `.jpg`, `.jpeg`, `.png`, `.webp`, `.bmp`, `.heic`, `.heif`, `.tif`, `.tiff`

---

## 3. Android App Guide

### Install & Update
- **Obtainium (Recommended):** Use the **Add to Obtainium** badge in `README.md` on GitHub.
  - Repo URL: `https://github.com/sherifkhalifa/Media-Compressor`
  - Android release tags (`Android APK v1.0.x`) are marked **Latest**, while Windows releases use separate tags (`windows-v1.0.x`) so Obtainium never conflicts.
- **Manual APK:** Download `app-arm64-v8a-release.apk` from [Releases](https://github.com/sherifkhalifa/Media-Compressor/releases/latest).

### Main Launcher Buttons
- **Pick Files (Multi-Select):** Pick individual photos or videos.
- **Pick Folder(s) (Multi-Select):** In-app folder browser with checkboxes; scans subfolders recursively while skipping output folders.
- **Pick 1 Folder (System Picker):** Native Android folder picker (uses SAF when needed).
- **Open Save Folder:** Opens `/storage/emulated/0/DCIM/Compressed/` (or your custom save path).
- **Compression History:** View saved MB/%, browse converted outputs vs. originals, and manage the **30-Day Recycle Bin** (auto-strips `bin_` / `.trashed-` prefixes when sharing).
- **Settings:** Presets (Basic / Advanced), Save Location, Dates & Metadata, Auto-delete to Bin, Pre-check, and JSON Backup/Restore.
- **What's New / Changelog:** Check version changes (`Previous → New`) anytime.

### Share Sheet
Share 1 or more photos, videos, or `.ts` files to **Super Compressor** for a 1-tap **Compress** confirmation window (with **Change Preset**, **Change Save**, and **Auto-start on Share**).

### Live Progress Controls
- **Live engine & speed readout:** Shows active method and real-time speed (for example `Media3 GPU • 2.4x`, `FFmpeg HW HEVC • 1.9x`, `FFmpeg CPU dec HEVC • 1.2x`, `FFmpeg SW mpeg4 • 0.6x`).
- **Pause** (blue), **Resume** (green), and **Stop** (dark slate).
- Runs via foreground service with wake lock so screen-off batches keep running reliably.

---

## 4. Windows Script Guide

### Setup
1. Place `windows/SuperCompressor.bat` anywhere on your PC.
2. It automatically finds `ffmpeg` / `ffprobe` on your Windows `PATH`, or reads/saves the path in `SuperCompressor.ini` beside the script.
3. If FFmpeg is missing, download the latest release zip from https://github.com/FFmpeg-Builds/FFmpeg-Builds/releases (smallest Windows build, not `master`).

### Usage
- Drag and drop files or folders onto `SuperCompressor.bat`, or use **`[M]` Add to Send To** for right-click **Send to → Media Compressor**. For hundreds of files, send the **folder** instead of selecting all files at once so Explorer never hits its shell command limit.
- Outputs go to `compressed-bat\<ParentFolder>\` and open automatically in File Explorer when done.
- Pure ASCII + CRLF batch script with GPU detection (`NVIDIA NVENC`, `Intel QSV`, `AMD AMF`) and automatic CPU fallback (`libx265` / `libx264`).

---

## 5. Encoding Engines & Speed Pipeline

### Android (Sequential — One Task at a Time)
1. **Instant Remux (`-c:v copy`):** Non-MP4 videos already under `15 MB/min` copy straight into `.mp4` in seconds.
2. **Primary Engine — AndroidX Media3 Transformer (`1.11.1`):** Zero-copy hardware decode → GPU resize (skipped if already small enough) → hardware encode. Keeps CPU cool and avoids copying thousands of frames through RAM.
3. **Fallback Engine — FFmpegKit (`8.1.9`):**
   - **Pass 1:** `-hwaccel mediacodec` (hardware decode + hardware encode), skips `-vf scale` when already `<= maxRes`, uses `fast_bilinear` when shrinking.
   - **Pass 1b:** CPU software decode with hardware encode if hardware decode rejects the file.
   - **Passes 2–7:** Compatible audio (`aac 128k`), simpler tag copy, strict CBR cap, backup hardware codec (`HEVC <-> H.264`), constrained software `mpeg4` fallback.

### Windows (`windows/SuperCompressor.bat`)
1. **Instant Remux (`-c:v copy`):** Non-MP4 videos already under `15 MB/min`.
2. **Pass 1 (Zero-Copy GPU):** `scale_cuda` (`nvenc`) or `scale_qsv` (`qsv`) when supported; skips scaling completely when already small enough.
3. **Pass 1b:** `-hwaccel auto` + fast CPU `fast_bilinear` scaling.
4. **Pass 2+:** Software decode, compatible audio, simpler tags, strict bitrate cap, and CPU fallback (`libx265` / `libx264`).
5. **Safe Speedups & Send To:** Skips re-encoding small AAC audio (`<= 192 kbps`), uses `-hwaccel auto` (CPU fallback) + `fps=5` on SSIM/pre-flight checks, prints per-file & batch summaries with encode/total time, speed (`x`), and fallback notes, and offers `[M] Add to Send To` (`Media Compressor` shortcut using `windows/media-compressor.ico`, skipped if already added).

---

## 6. 3× 2s Pre-Flight Check & Post-Encode Verification

- For videos **45 seconds or longer**, both Android and Windows sample **3 stratified-random 2-second clips** (`10–35%`, `40–65%`, `70–90%`).
- Measures projected total **MB/min** (including audio budget) and average **SSIM** to pick the best resolution, bitrate, and encoder **before** encoding once.
- On Windows, the pre-check keeps the fast **GPU encoder first** (including trying NVIDIA `p2` if `p1` SSIM is low) before ever dropping to CPU.
- **Pre-check is never blindly trusted:** every completed encode still runs full post-encode verification (duration, `< 15.0 MB/min`, `< originalSize`, and sampled SSIM).

---

## 7. Size Caps, SSIM Quality Floor & Instant Remux

- **Videos:**
  - `OK`: `< 15.0 MB/min` (safe encode target `14.0 MB/min`)
  - `MINIHOG`: `15.0 – 29.9 MB/min`
  - `HOG`: `>= 30.0 MB/min`
  - **SSIM target:** `0.85` (triggers 720p rescue if below `0.85`)
  - **SSIM fallback floor:** `0.80` (accepts `0.80–0.849` after rescue with log note; rejects `< 0.80` as `LOW QUALITY` so original stays untouched)
- **Images:**
  - `OK`: `< 0.5 MB/MP` (PNG `< 8 MB`, BMP/TIF `< 2 MB`)
  - Android retry floor keeps quality at `Q55 / 1600px` minimum.
- **Audio budget:** Forces `AAC 128k` when audio bitrate is unknown or `> 192 kbps`.
- **Smart Downscaling:** Prevents pixel starvation (4K → 1080p under `4.5 Mbps`, `> 720p` → 720p under `1.6 Mbps` or `50+ fps` under `1.95 Mbps`, `< 750 kbps` → 480p).

---

## 8. Skipping Already-Converted & Good Files

- Detects previous conversions using metadata tag (`sc_converted=1`), history index, and scanning the output folder on disk (re-checks file size/hog status so a previously bad output is re-compressed instead of skipped).
- When **Check before convert** is ON:
  - `.mp4` videos already under `15 MB/min` are skipped immediately.
  - Non-MP4 videos already under `15 MB/min` get an **instant container remux** to `.mp4`.

---

## 9. Recycle Bin, Dates & Metadata

- Original creation/modified timestamps and metadata tags are preserved when **Keep Dates & Metadata** is enabled (default ON).
- Auto-delete moves originals to the **30-day Recycle Bin** safely (and skips deletion whenever an output fails duration, size, or quality checks).
- Sharing files out of the Recycle Bin automatically strips `.trashed-`, `bin_<ts>_<id>_`, and `bin_` prefixes from the filename.

---

## 10. In-App Changelog Popup & Auto-Updates

- Android automatically tracks `last_seen_version_code`, `last_seen_version_name`, and `last_seen_changelog_rev`.
- Whenever you install a newer release, a **What's New** popup appears automatically showing **`Previous Version → New Version`** and all missed updates across skipped versions, with a **"Don't show automatically after updates"** checkbox (also available under **Settings → About** alongside a **What's New / Changelog** button), plus **Add to Obtainium** and **GitHub** buttons.
- Dependencies (`dev.ffmpegkit-maintained:*` and `androidx.media3:*`) are auto-updated via GitHub **Dependabot** + auto-merge (`semver-major` jumps stay blocked; every PR test-builds on GitHub before merging to publish a new Obtainium release).

---

## 11. Troubleshooting & FAQ

- **Why did a video run on FFmpeg instead of Media3?** Check the app's error log — it records `Media3 skipped/fallback: <reason>` (for example legacy container, unsupported 10-bit/HDR codec, or output exceeding `15 MB/min`).
- **Why is my phone slower than my PC on 4K?** Phones run at ~5–8W without fans and throttle after 1–2 minutes; Media3 reduces heat and frame-copy overhead, giving the biggest jump on **1080p** clips.
- **Does the repo need a web dev server?** No — this is a native Android Java/Gradle app plus a standalone Windows `.bat` script.
- **Are screenshots/attachments stored in the repo?** No — only source code, docs, and the clean vector header banner (`docs/hero-banner.svg`).
