<p align="center">
  <a href="#readme">
    <img src="docs/app-icon.png" alt="Super Compressor Icon" width="96" height="96" />
  </a>
</p>

<h1 align="center">Super Compressor</h1>

<p align="center">
  <strong>Offline batch video &amp; photo compressor for Android and Windows — 3-clip pre-check, zero-copy GPU encoding, strict <code>&lt; 15 MB/min</code> size guard, and SSIM quality protection.</strong>
</p>

<p align="center">
  <a href="#readme">
    <img src="docs/hero-banner.svg" alt="Super Compressor Preview" width="100%" />
  </a>
</p>

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/sherifkhalifa/Media-Compressor">
    <img src="https://img.shields.io/badge/ADD_TO-OBTAINIUM-6A1B9A?style=for-the-badge&logo=android&logoColor=white" alt="Add to Obtainium" height="52" />
  </a>
  &nbsp;&nbsp;
  <a href="https://github.com/sherifkhalifa/Media-Compressor/releases/latest">
    <img src="https://img.shields.io/badge/DOWNLOAD_ON-GITHUB-181717?style=for-the-badge&logo=github&logoColor=white" alt="Download on GitHub" height="52" />
  </a>
  &nbsp;&nbsp;
  <a href="https://github.com/sponsors/sherifkhalifa">
    <img src="https://img.shields.io/badge/SPONSOR-GITHUB-EA4AAA?style=for-the-badge&logo=githubsponsors&logoColor=white" alt="Sponsor on GitHub" height="52" />
  </a>
</p>

<p align="center">
  <sub>Obtainium URL: <code>https://github.com/sherifkhalifa/Media-Compressor</code></sub>
</p>

<p align="center">
  <a href="MANUAL.md"><strong>Full Manual &amp; Index</strong></a> &nbsp;•&nbsp;
  <a href="CHANGELOG.md"><strong>Changelog</strong></a> &nbsp;•&nbsp;
  <a href="PROMOTION_TEMPLATES.md"><strong>Post Templates</strong></a> &nbsp;•&nbsp;
  <a href="https://github.com/sherifkhalifa/Media-Compressor/releases"><strong>All Releases</strong></a>
</p>

---

## One-Line Install

- **Android (Obtainium / APK):** Tap **ADD TO OBTAINIUM** above, or install `app-arm64-v8a-release.apk` from [GitHub Releases](https://github.com/sherifkhalifa/Media-Compressor/releases/latest).
- **Windows:** Download `SuperCompressor.bat` from the latest Windows release (`windows-v1.0.x`) and make sure `ffmpeg` is in `PATH` (or let the script save its path in `SuperCompressor.ini`).

## First Run (3 Lines)

1. **Android:** Open **Super Compressor**, tap **Pick Files** or **Pick Folder(s)** (or share directly from Gallery).
2. Leave **Check before convert** ON to skip already-small files and instant-remux non-MP4 clips under `15 MB/min`.
3. Tap **Start** — watch live engine & speed (`Media3 GPU • 2.6x`), with outputs saved safely in `DCIM/Compressed/`.

*(Windows: drag & drop files or folders onto `SuperCompressor.bat` — outputs go to `compressed-bat\` and open automatically when done.)*

---

## What Makes It Better

- **Smart 3× 2s Pre-Flight Check (Android & Windows):** On videos `>= 45s`, tests 3 stratified random 2-second clips *before* the full encode to pick the winning resolution, bitrate, and encoder — avoiding slow full-length re-encodes.
- **Zero-Copy Hardware Speed:** Android uses **Media3 Transformer** (zero-copy GPU pipeline) with automatic fallback to **FFmpeg** (`-hwaccel mediacodec` → CPU decode → software fallback); Windows uses **`scale_cuda` / `scale_qsv`** zero-copy GPU scaling with automatic fallback.
- **Instant Container Remux:** Non-MP4 videos (`.mkv`, `.mov`, `.ts`, `.avi`, `.m4v`, `.webm`, etc.) already under `15 MB/min` are copied into `.mp4` in seconds with zero quality loss.
- **Strict Quality & Size Guards:** Always verifies duration (never truncates), `< 15.0 MB/min` for videos, `< 0.5 MB/MP` for photos, smaller-than-original output, and sampled **SSIM** (`0.85` target / `0.80` fallback floor).
- **Clear Feedback & Controls:** Persistent fallback notice stays visible if Media3 switches to FFmpeg, full post-conversion summary shows method, time, speed (`x`), old → new size, and saved space, with **yellow Pause**, **green Resume**, and **red Stop** buttons.
- **Safe & Private:** 100% offline, zero ads, zero telemetry, preserves dates/tags, supports a **30-day Recycle Bin**, **Pause/Resume/Stop**, and **What's New** in-app changelog popup on updates.

---

## Documentation Index

| Document | Contents |
|---|---|
| [MANUAL.md](MANUAL.md) | Complete index and user manual for Android & Windows, engines, limits, Recycle Bin, Share Sheet, troubleshooting, and FAQ |
| [CHANGELOG.md](CHANGELOG.md) | Numbered version history (`v1.0.x`) mirrored inside the app's **What's New** popup |
| [PROMOTION_TEMPLATES.md](PROMOTION_TEMPLATES.md) | Ready-to-post templates for **r/androidapps**, **XDA**, **F-Droid**, and **Product Hunt** |

---

## GitHub Search Topics (Recommended)

Add these in **GitHub Repo → Settings / About → Topics** so users find the project easily in search:

`android` `ffmpeg` `media3` `video-compressor` `image-compressor` `hevc` `webp` `batch-processing` `windows` `obtainium` `offline` `privacy-first`

---

## Repository Hygiene

- Only source code, documentation, and repo branding (`docs/app-icon.svg`, `docs/app-icon.png`, `docs/hero-banner.svg`, `docs/social-preview.png`) are stored in this repository.
- To show the custom preview card when sharing the repo link on GitHub, upload `docs/social-preview.png` under **Repo Settings → General → Social preview**.
- Personal screenshots and chat attachments are **never** uploaded or committed here.
- Signed Android releases use `Android APK v3.0.x` (**Latest**, reserved for Obtainium); Windows releases use `windows-v1.0.x`.
