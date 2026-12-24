# Ready-to-Post Templates — Super Compressor

Copy and paste these templates when sharing **Super Compressor** (`https://github.com/sherifkhalifa/Media-Compressor/`). Remember **not** to upload personal chat screenshots — use `docs/hero-banner.svg` (or take fresh clean screenshots with sample videos before posting).

---

## 1. Reddit — `r/androidapps`

**Title:**
`[DEV] Super Compressor – Offline batch video & photo compressor (Media3 GPU + FFmpeg, <15 MB/min guard, SSIM check, Obtainium)`

**Body:**
```text
Hey r/androidapps,

I built Super Compressor because most mobile compressor apps either run slow, ruin video quality, or silently make already-compressed files bigger.

One-line summary: Super Compressor shrinks videos and photos offline on Android and Windows for anyone tired of bloated phone storage — faster and safer than basic converters with a 3-clip pre-check, zero-copy GPU encoding, strict <15 MB/min size guard, and SSIM quality protection.

Key features:
- Zero-copy Media3 GPU encoding on Android with automatic FFmpeg fallback (HW decode first -> CPU decode if needed)
- 3x 2s random clip pre-flight check (videos >= 45s) to pick the right resolution/bitrate before encoding once
- Instant container remux (-c:v copy) for non-MP4 videos already under 15 MB/min
- Strict safety checks: duration verification, <15 MB/min video cap, <0.5 MB/MP image cap, never saves bigger outputs, SSIM 0.85 target / 0.80 fallback floor
- Live engine & speed readout (e.g. Media3 GPU • 2.4x)
- 100% offline, no ads, no cloud uploads, keeps dates & tags, 30-day Recycle Bin, Pause/Resume/Stop
- Companion Windows .bat script with CUDA/QSV GPU scaling + CPU fallback

Install / Update:
- GitHub Releases: https://github.com/sherifkhalifa/Media-Compressor/releases/latest
- Add to Obtainium: obtainium://add/https://github.com/sherifkhalifa/Media-Compressor

Manual & Changelog:
- Manual: https://github.com/sherifkhalifa/Media-Compressor/blob/main/MANUAL.md
- Changelog: https://github.com/sherifkhalifa/Media-Compressor/blob/main/CHANGELOG.md

Feedback and bug reports are welcome — especially phone chipset speeds (Media3 vs FFmpeg fallback)!
```

---

## 2. XDA Forums (`Android Apps and Games`)

**Thread Title:**
`[APP][8.0+][OFFLINE] Super Compressor – Media3 GPU + FFmpeg Batch Video/Photo Compressor (Obtainium + Windows)`

**Body:**
```text
[CENTER]
[B][SIZE="5"]Super Compressor[/SIZE][/B]
[I]Shrink videos and photos offline on Android and Windows — faster and safer than basic converters with a 3-clip pre-check, zero-copy GPU encoding, strict <15 MB/min size guard, and SSIM quality protection.[/I]
[/CENTER]

[B]Highlights[/B]
• [B]Android Engine:[/B] Media3 Transformer (zero-copy hardware pipeline) with automatic fallback to FFmpegKit (-hwaccel mediacodec -> CPU decode -> fallback codecs)
• [B]Smart Pre-Flight:[/B] Samples 3 random 2-second clips on videos >= 45s before the full encode to avoid double-encoding
• [B]Instant Remux:[/B] Non-MP4 videos already under 15 MB/min are remuxed to MP4 in seconds with zero quality loss
• [B]Live Readout:[/B] Displays active engine and speed in x (e.g., Media3 GPU • 2.4x) + exact fallback reason in logs
• [B]Privacy & Safety:[/B] 100% offline, no ads, preserves dates & tags, 30-day Recycle Bin, Share Sheet support
• [B]Windows Companion:[/B] Pure FFmpeg batch script with CUDA/QSV zero-copy GPU scaling and CPU fallback

[B]Download & Auto-Update[/B]
• GitHub: https://github.com/sherifkhalifa/Media-Compressor/releases/latest
• Obtainium: obtainium://add/https://github.com/sherifkhalifa/Media-Compressor
• Manual: https://github.com/sherifkhalifa/Media-Compressor/blob/main/MANUAL.md
• Changelog: https://github.com/sherifkhalifa/Media-Compressor/blob/main/CHANGELOG.md

[B]Notes[/B]
• Release APKs are signed arm64-v8a builds tagged Android APK v1.0.x (Latest).
• Windows script releases use separate windows-v1.0.x tags so Obtainium updates cleanly.
```

---

## 3. F-Droid Submission Notes (RFP — if open source)

**Summary (max ~80 chars):**
`Offline batch video/photo compressor with Media3 GPU, FFmpeg, and SSIM guard`

**Description:**
```text
Super Compressor shrinks videos and photos completely offline on Android.
It uses AndroidX Media3 Transformer for zero-copy hardware encoding with
automatic FFmpeg fallback, samples 3 short clips before encoding long videos,
remuxes non-MP4 clips already under 15 MB/min, and verifies output duration,
file size, and SSIM quality before keeping results.

No ads, no trackers, no cloud uploads. Includes metadata/date preservation,
a 30-day Recycle Bin, Share Sheet support, and an in-app What's New changelog.
```

**Checklist before submitting to F-Droid:**
- Confirm an OSI-approved license file (`LICENSE`, e.g., GPL-3.0 or MIT matching FFmpegKit LGPL requirements) is committed to the repo.
- Ensure reproducible Gradle build instructions work cleanly with no secret keystore required for unsigned debug/F-Droid builds.

---

## 4. Product Hunt (Launch Once — Prepare Before Publishing!)

**Name:** `Super Compressor`  
**Tagline (<= 60 chars):** `Fast offline video & photo compressor with quality guard`  
**Topics:** `Android`, `Windows`, `Open Source`, `Productivity`, `Video`

**Description:**
```text
Super Compressor shrinks bloated videos and photos offline on Android and Windows — without ruining quality or making files bigger.

Instead of encoding a 14-minute video twice, it tests 3 random 2-second clips first to pick the winning settings, runs zero-copy GPU encoding (Media3 on Android, CUDA/QSV on Windows) with automatic FFmpeg fallback, instant-remuxes already-small non-MP4 clips, and always verifies duration, <15 MB/min size, and SSIM quality before finishing.
```

**Maker Comment:**
```text
Hi Product Hunt! I built Super Compressor because existing phone/PC compressors kept doing one of three annoying things: running super slow on CPU, outputting blurry video, or taking 7 minutes only to save a file bigger than the original.

So I built a single-task, 100% offline tool for Android + Windows with:
- 3x 2s pre-flight check before encoding long videos
- Zero-copy Media3 GPU (Android) and CUDA/QSV (Windows) with automatic FFmpeg fallback
- Instant remux for non-MP4 clips already under 15 MB/min
- Strict <15 MB/min & SSIM quality verification on every finished file
- Easy updates via GitHub Releases and Obtainium

Repo: https://github.com/sherifkhalifa/Media-Compressor/
Would love to hear how fast it runs on your phone or PC!
```

**Pre-Launch Checklist (do before posting once):**
- [ ] Add GitHub Topics in repo Settings (`android`, `ffmpeg`, `media3`, `video-compressor`, `image-compressor`, `hevc`, `webp`, `batch-processing`, `windows`, `obtainium`, `offline`, `privacy-first`).
- [ ] Confirm latest `Android APK v1.0.x` release works cleanly via Obtainium.
- [ ] Add 1–3 fresh demo screenshots/GIF using sample/public-domain media (no private photos/chat attachments).
- [ ] Pin `MANUAL.md` and `CHANGELOG.md` links in the repo description/About sidebar.
