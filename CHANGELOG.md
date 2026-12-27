# Changelog

All notable changes to **Super Compressor** (Android & Windows) are documented here. Android release tags use `Android APK v3.0.x` (**Latest** for Obtainium) and Windows releases use `windows-v1.0.x`.

## Unreleased / Latest Build (Media3 + Pre-Flight Speed Update)

### Android
- **Added GitHub Sponsors support:** added a top-right heart button on the Home screen, a **Sponsor on GitHub** button at the bottom of **Settings**, a **Sponsor** badge in `README.md`, and `.github/FUNDING.yml` for the repo header Sponsor button.
- **Removed unused permissions:** dropped `READ_MEDIA_VIDEO` and `READ_MEDIA_IMAGES` (unused) and capped `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` to `maxSdkVersion="29"`.
- **Disabled What's New auto-popup by default:** uncheck the setting under **Settings → About** if you want the popup shown automatically after updates.
- **Simplified completion notes:** stopped listing already-OK skipped files inside the amber **Engine Fallback / Notes** box (and kept any real fallback notes brief with a tap-to-expand toggle when there are more than 3).
- **Cleaned up Settings screen:** replaced long inline helper paragraphs with small tappable `?` icons that open a brief description dialog.
- **Fixed completion notification progress bar:** prevented queued progress updates from restarting the service at 100% after finishing, explicitly removed the notification progress bar and ongoing flag if progress reaches 100%, and canceled the notification cleanly in both `stop()` and `onDestroy()`.
- **Updated non-hog (already OK) file handling:** files that pass the hog check are now copied to the selected target folder; when **Delete originals** is ON, the file is moved to the target folder and a restorable copy is placed in the 30-day Recycle Bin (with `.nomedia` always ensured at startup as well as on access).
- **Removed What's New button from the Home screen** (still available under **Settings → About**).
- **Fixed Recents reopen & Back button navigation:** tapping **Done** clears the share intent and switches to the Home screen before returning (so reopening from Recents always opens Home); pressing Back steps back or returns to Home, and exiting from Home requires pressing Back again after the `"Press back again to exit"` toast.
- **Audited & fixed custom and built-in presets:** mapped `1080p`/`720p`/`480p` video caps to true long-edge dimensions (`1920`/`1280`/`854`) instead of shrinking landscape videos to `608p`/`404p`/`270p`, rounded both Media3 resize dimensions to even pixels (`createForWidthAndHeight`), added `Preset.sanitize()` on load/save/apply/backup import (with duplicate-name dedupe), persisted presets chosen inside **Settings**, added `480p` and `2560`/`1920`/`1024px` options in Advanced mode, pre-filled custom preset names when saving, added **Delete Selected Custom Preset**, blocked overwriting built-in preset names, synced the Basic screen H.264/HEVC switch, added `-pix_fmt yuvj420p` fallback for custom `.jpg` presets on RGBA PNG/10-bit HEIC inputs, preserved dropped-metadata and autorotate safety across image retries, capped image retry size to the preset's max side, guarded silent Media3 videos from AAC forcing, added a `sc_converted=1` fallback for Media3 tag splicing, and kept `480p` on software video fallback.
- **Hardened Media3 GPU bitrate control & retry:** strict CBR uses `enableFallback=false` so chipsets fail fast instead of silently dropping the bitrate cap, explicitly sets peak bitrate alongside average bitrate, adds a fast tighter Media3 GPU retry (`720p`/`480p`) before ever falling back to FFmpeg, and logs the encoder attempt (`CBR`/`VBR`/`Native` + requested `kbps`).
- **Removed Add to Obtainium and GitHub Releases buttons from inside the app** (both remain prominently in `README.md` on GitHub).
- **Upgraded AndroidX Media3 Transformer to `1.11.1`** with `compileSdk 36` (keeping `targetSdk 34` so the button layout stays unchanged) and AGP `8.10.1` / Gradle `8.11.1`.
- **Unlocked GitHub Dependabot auto-updates** for the latest minor/patch FFmpegKit and Media3 releases by removing the `< 8.2.0` and `< 1.5.0` caps (`semver-major` jumps stay blocked; every PR still test-builds before auto-merging to trigger a new Obtainium release).
- **Applied 4 safe video speedups:** reused Media3's finished video probe instead of probing twice, skipped audio re-encoding on Media3 when the source is already small AAC (`<= 192 kbps`), sped up the final SSIM check with `-hwaccel mediacodec` (CPU fallback) + `fps=5` sampling (keeping the same `0.85`/`0.80` guards), and added `-hwaccel mediacodec` (CPU fallback) + `fps=5` SSIM to the FFmpeg fallback pre-check.
- **Skipped pre-flight clip test before Media3 GPU** so eligible videos encode straight away (pre-flight runs only on the FFmpeg fallback path); all mandatory post-encode duration, `< 15.0 MB/min`, and SSIM checks still run afterward.
- **Separated encode time & speed (`x`) from total time (with checks)** in both the top completion summary and per-file **Conversion Details** card.
- **Simplified pre-test live status text** to `"Testing..."` while converting.
- **Fixed Media3 HEVC `CodecException` fallback** caused by H.264 source codec tags (`avc1.*`) leaking into `video/hevc` encoder config; added a `SanitizingEncoderFactory` (clears mismatched `codecs` tags, rounds odd fractional FPS), added a second Media3 retry using standard SDR BT.709 color & native bitrate mode, and shortened fallback errors to show the real cause first.
- **Kept Media3 fallback/error reasons visible** in a persistent amber banner during conversion (no longer overwritten by progress updates) and repeated them in the post-conversion summary.
- **Expanded post-conversion summary** with method used, total elapsed time, speed in `x`, old → new file size, saved space, and a per-file **Conversion Details** card.
- **Updated progress controls:** **Pause** is now **yellow** (with high-contrast dark text), **Resume** remains **green**, and **Stop** is now **red**.
- **Added Media3 Transformer (`1.4.1`)** as the primary zero-copy hardware video engine (one task at a time, GPU resize only when needed, Pause/Stop polling, automatic metadata tag splice).
- **Added automatic FFmpeg fallback** with Option 1 speedups: `-hwaccel mediacodec` hardware decode first, skip CPU scaling when already within target resolution, `fast_bilinear` scaling when shrinking, plus CPU decode / CBR / backup codec / software `mpeg4` fallbacks.
- **Added live engine & speed readout** during every encode (`Media3 GPU • 2.4x`, `FFmpeg HW HEVC • 1.9x`, `FFmpeg CPU dec`, `FFmpeg SW mpeg4`) plus error-log reason when Media3 falls back.
- **Added instant container remux (`-c:v copy`)** for non-MP4 videos already under `15.0 MB/min`.
- **Added 3× 2s stratified-random pre-flight check** (`>= 45s` videos) to pick the winning resolution/bitrate/codec before encoding once; mandatory post-encode checks always run afterward.
- **Upgraded What's New changelog popup** to compare previous vs. new updates and show all missed changes when skipping 2+ versions, added a **"Don't show automatically after updates"** checkbox, and added a **What's New / Changelog** button and matching checkbox under **Settings → About**.
- **Added Dependabot auto-update** for `dev.ffmpegkit-maintained:*` and `androidx.media3:*` (major jumps blocked in `dependabot-auto-merge.yml`).

### Windows (`windows/SuperCompressor.bat`)
- **Audited & fixed custom and built-in presets:** mapped `1080p`/`720p`/`480p` video caps to true long-edge dimensions (`1920`/`1280`/`854`) before scaling/pre-check/GPU zero-copy resize (previously shrunk landscape videos to `608p`/`404p`/`270p`), preserved `480p` caps and accurate labels across bloat/quality retries (including Rescue Pass 2), stopped retries from re-adding dropped `-map_metadata 0`/`-map_chapters 0` flags on both video and image fallbacks, fixed leading-zero octal parsing in `:ValidatePositiveInt`, fixed non-US decimal-comma `TryParse` calls in PowerShell, guarded `aac_128` for silent videos, capped image retry to custom max side (`1280`/`1024px`), added `-pix_fmt yuvj420p` fallback for custom `.jpg` presets, and allowed `2048px` image max side in `SuperCompressor.ini`.
- **Fixed crash / flash-close on large Send To selections** by bypassing the `cmd /k "%*"` relaunch wrapper whenever files or folders are passed (avoiding Windows' 8,191-character relaunch limit), hardening the first-argument check against `!` in filenames, and adding a tip to Send To the folder for hundreds of files.
- **Added `[M]` Add to Send To option** creating a **`Media Compressor`** shortcut (skips if already added) using the matching Android icon (`windows/media-compressor.ico`, with a built-in generator fallback if the `.ico` file is missing).
- **Applied Android speedups to `.bat`:** `fps=5` + `-hwaccel auto` (CPU fallback) on both pre-flight and final SSIM checks, `-hwaccel auto` (CPU fallback) in the pre-flight clip test, skipping audio re-encoding when the source is already small AAC (`<= 192 kbps`), and simplified live pre-test text to `"Testing..."`.
- **Added clearer per-file & batch summary** showing method used, total time, encode time & speed (`x`), old → new size, saved space, and persistent fallback/method notes at the end.
- **Added instant container remux (`-c:v copy`)** for non-MP4 videos already under `15.0 MB/min`.
- **Added zero-copy GPU pipeline (`scale_cuda` / `scale_qsv`)** with automatic fallback to `-hwaccel auto` + fast CPU `fast_bilinear` scaling and then software decode.
- **Added skip-scaling** when source video already fits the target resolution.
- **Improved 3× 2s pre-flight check** to keep the fast GPU encoder first (including trying NVIDIA `p2` when `p1` SSIM is low) before ever dropping to CPU.

### Docs & Repository
- Rewrote `README.md` with single-line pitch, vector hero banner (`docs/hero-banner.svg`), large Obtainium & GitHub badges, 1-line install, 3-line first run, and GitHub search topics.
- Added dedicated `MANUAL.md`, `CHANGELOG.md`, and `PROMOTION_TEMPLATES.md`.

## Previous Milestones
- **Quality & Strict Size Guards:** Enforced `< 15.0 MB/min` video limit (`14.0 MB/min` safe target), `< 0.5 MB/MP` image limit, audio bitrate budget (`AAC 128k` when unknown or `> 192 kbps`), smart downscaling, and sampled SSIM (`0.85` target / `0.80` fallback floor).
- **Skip Already-Converted & Good Files:** Disk + history + metadata tag checks (including SAF videos), avoiding duplicate probes and re-compressing previously bloated outputs.
- **UI & Recycle Bin Polish:** Fixed ETA retry spikes, updated Pause (blue) / Stop (dark slate) / Resume (green) colors, and stripped `bin_` / `.trashed-` prefixes when sharing from Recycle Bin.
- **Core App:** Adaptive icons, Share Sheet trampoline, foreground compression service with wake lock, preserved timestamps/metadata, multi-folder browser, presets, and JSON backup/restore.
