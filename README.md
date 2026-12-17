# Super Compressor

Lightweight media compressor for **Android** and **Windows** using FFmpeg.

## Features

- **All Media & `.ts` Support:** Compresses videos (`.ts`, `.m2ts`, `.mts`, `.mp4`, `.mkv`, `.mov`, `.avi`, `.webm`, `.m4v`, `.flv`, `.3gp`, `.wmv`, `.rmvb`) and photos (`.jpg`, `.jpeg`, `.png`, `.webp`, `.bmp`, `.heic`, `.heif`, `.tif`, `.tiff`).
- **HEVC Video + Don't-Grow-Bigger Guard:** Encodes videos using hardware HEVC acceleration (Android `hevc_mediacodec`, Windows `hevc_nvenc` / `hevc_amf` / `hevc_qsv` / `libx265`) and prevents saving outputs larger than the original file.
- **High-Efficiency WebP Photos:** Compresses images with `libwebp` (`-q:v 84 -compression_level 6`) and renames outputs to `<originalName>_webp.jpg`.
- **Organized & Collision-Safe:** Preserves `<ParentFolder>` structure inside the output folder and auto-renames duplicates (`_1`, `_2`, ...) instead of overwriting.

---

## Android App

### Releases & Obtainium Updates
- Signed `arm64-v8a` release APKs (`app-arm64-v8a-release.apk`) are published automatically under **Releases** (`Android APK v1.0.x`).
- Windows script releases use a separate tag (`windows-v1.0.x`) with **Latest** reserved strictly for Android APK releases so **Obtainium** updates cleanly without version conflicts.

### Usage
- **Share Sheet:** Share 1 or more photos, videos, or `.ts` files to **Super Compressor** for a 1-tap **Compress** confirmation (with options to **Change Preset**, **Change Save**, or enable **Auto-start on Share**).
- **Launcher Menu:** Open **Super Compressor** directly to:
  - **Pick Files (Multi-Select)**
  - **Pick Folder(s) (Multi-Select)** (in-app folder browser with checkboxes; scans subfolders recursively while skipping output folders)
  - **Pick 1 Folder (System Picker)** (native Android folder picker)
  - **Open Save Folder**
  - **Presets (Basic / Advanced)** — switch between HEVC / H.264, bitrates, resolution caps, audio options, and image formats (`_webp.jpg`, `.webp`, `.jpg`, `.png`), plus Save Preset, Save as Default, and Reset to Default
  - **Change Save Location** — defaults to `/storage/emulated/0/DCIM/Compressed/` (internal storage writes directly at full speed; external SD/SAF folders are slower due to cache copying)
  - **Compression History** — view saved MB/% per batch and tap to open the output folder
  - **Backup / Restore Settings** — export/import all presets and preferences as JSON

---

## Windows Script (`windows/SuperCompressor.bat`)

### FFmpeg Setup
1. **SuperCompressor.bat** uses `ffmpeg` from your default Windows `PATH` automatically.
2. If `ffmpeg` is not in `PATH`, it reads `SuperCompressor.ini` next to the `.bat` file, or prompts you for the path and saves it to `SuperCompressor.ini`.
3. Download FFmpeg here if needed:
   - **URL:** https://github.com/FFmpeg-Builds/FFmpeg-Builds/releases
   - Download the **latest release version** (not `master`)
   - Pick the **smallest** Windows zip build
   - Extract and copy the `.exe` and `.dll` files (or add their folder to your Windows `PATH`)

### Usage
- Drag and drop files or folders onto `windows/SuperCompressor.bat`, or add a shortcut to `shell:sendto` to compress via right-click **Send to**.
- Outputs are saved into `compressed-bat\<ParentFolder>\` and opened automatically in File Explorer when finished.
