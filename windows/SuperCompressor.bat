@echo off
setlocal enabledelayedexpansion
TITLE Windows Super Compressor

:: --- 1. CONFIG & INI DEFAULTS (MATCHES ANDROID DEFAULTS) ---
set "INI_FILE=%~dp0SuperCompressor.ini"
set "EXIFTOOL_EXE="
if exist "%~dp0exiftool.exe" set "EXIFTOOL_EXE=%~dp0exiftool.exe"
if not defined EXIFTOOL_EXE (
    for /f "delims=" %%E in ('where exiftool.exe 2^>nul') do if not defined EXIFTOOL_EXE set "EXIFTOOL_EXE=%%E"
)
set "FFMPEG_EXE="
set "FFPROBE_EXE="

:: Default Preset: Balanced (Default)
set "cfg_preset_name=Balanced (Default)"
set "cfg_v_codec=hevc"
set "cfg_v_bitrate=3000"
set "cfg_v_maxres=0"
set "cfg_a_mode=copy"
set "cfg_i_fmt=webp_jpg"
set "cfg_i_quality=84"
set "cfg_i_maxres=0"
set "cfg_replace_orig=1"
set "cfg_preserve_meta=1"
set "cfg_open_folder=1"

call :LoadIni

:: --- 2. AUTO-DETECT FFMPEG (PATH -> INI -> PROMPT) ---
for /f "delims=" %%F in ('where ffmpeg 2^>nul') do (
    if not defined FFMPEG_EXE set "FFMPEG_EXE=%%~fF"
)

if not defined FFMPEG_EXE if defined cfg_ffmpeg_path (
    if exist "!cfg_ffmpeg_path!\ffmpeg.exe" (
        set "FFMPEG_EXE=!cfg_ffmpeg_path!\ffmpeg.exe"
    ) else if exist "!cfg_ffmpeg_path!" (
        if not exist "!cfg_ffmpeg_path!\" set "FFMPEG_EXE=!cfg_ffmpeg_path!"
    )
)

if not defined FFMPEG_EXE (
    echo.
    echo ========================================================
    echo [FFmpeg Not Found]
    echo ========================================================
    echo FFmpeg was not found in your system PATH.
    echo.
    echo How to download FFmpeg:
    echo   https://github.com/FFmpeg-Builds/FFmpeg-Builds/releases
    echo   - Download latest release build ^(NOT master^)
    echo   - Extract ffmpeg.exe ^(and ffprobe.exe / dll files^)
    echo ========================================================
    echo.
:PromptFFmpegPath
    set "USER_FFMPEG="
    set /p "USER_FFMPEG=Enter path of ffmpeg (folder or ffmpeg.exe): "
    if not defined USER_FFMPEG goto :PromptFFmpegPath
    set "USER_FFMPEG=!USER_FFMPEG:"=!"
    if "!USER_FFMPEG:~-1!"=="\" set "USER_FFMPEG=!USER_FFMPEG:~0,-1!"
    if exist "!USER_FFMPEG!\ffmpeg.exe" (
        set "FFMPEG_EXE=!USER_FFMPEG!\ffmpeg.exe"
    ) else if exist "!USER_FFMPEG!" (
        if not exist "!USER_FFMPEG!\" (
            for %%N in ("!USER_FFMPEG!") do (
                if /I "%%~nxN"=="ffmpeg.exe" set "FFMPEG_EXE=!USER_FFMPEG!"
            )
        )
    )
    if not defined FFMPEG_EXE (
        echo [ERROR] ffmpeg.exe was not found at "!USER_FFMPEG!". Please try again.
        echo.
        goto :PromptFFmpegPath
    )
    set "cfg_ffmpeg_path=!FFMPEG_EXE!"
    call :SaveIni
    echo Saved FFmpeg path to "%INI_FILE%".
    echo.
)
set "cfg_ffmpeg_path=!FFMPEG_EXE!"

for %%D in ("!FFMPEG_EXE!") do (
    if exist "%%~dpDffprobe.exe" set "FFPROBE_EXE=%%~dpDffprobe.exe"
)
if not defined FFPROBE_EXE (
    for /f "delims=" %%P in ('where ffprobe 2^>nul') do (
        if not defined FFPROBE_EXE set "FFPROBE_EXE=%%~fP"
    )
)

:: --- 3. HARDWARE GPU DETECTION ---
set "has_nv=0"
set "has_amd=0"
set "has_intel=0"
echo Detecting hardware...
for /f "usebackq delims=" %%A in (`powershell -NoProfile -Command "Get-CimInstance Win32_VideoController | Select-Object -ExpandProperty Name" 2^>nul`) do (
    set "gpu=%%A"
    echo !gpu! | find /i "NVIDIA" >nul && set "has_nv=1"
    echo !gpu! | find /i "AMD" >nul && set "has_amd=1"
    echo !gpu! | find /i "Radeon" >nul && set "has_amd=1"
    echo !gpu! | find /i "Intel" >nul && set "has_intel=1"
)
call :ResolveVideoEngine

:: --- 4. COLLECT INPUT FILES / FOLDERS ---
set "QUEUE_FILE=%TEMP%\sc_queue_%RANDOM%_%RANDOM%.txt"
if exist "%QUEUE_FILE%" del /f /q "%QUEUE_FILE%" >nul 2>&1
set "TOTAL_FILES=0"
set "VIDEO_COUNT=0"
set "IMAGE_COUNT=0"
set "HAS_INPUTS=0"

if not "%~1"=="" (
    set "HAS_INPUTS=1"
    echo Scanning selected files and folders...
    call :ScanArgs %*
)

if "!HAS_INPUTS!"=="0" (
    goto :OptionsMenu
)

if !TOTAL_FILES! EQU 0 (
    echo.
    echo No supported photo, video, or .ts files found.
    if exist "%QUEUE_FILE%" del /f /q "%QUEUE_FILE%" >nul 2>&1
    pause
    exit /b 0
)

:: --- 5. CONFIRM SCREEN ---
:ConfirmScreen
call :ResolveVideoEngine
call :FormatSummaryStrings
cls
echo ========================================================
echo  Windows Super Compressor
echo ========================================================
echo  Ready: !TOTAL_FILES! file^(s^)  ^(!VIDEO_COUNT! video, !IMAGE_COUNT! image^)
echo  Engine: !video_engine!
echo  Preset: !cfg_preset_name!
echo    Video: !SUM_VIDEO!
echo    Image: !SUM_IMAGE!
echo  Mode: !SUM_MODE!
echo  Dates ^& Tags: !SUM_META!
echo  Open Folder: !SUM_OPEN!
echo ========================================================
echo.
set "CONFIRM_KEY="
set /p "CONFIRM_KEY=[ENTER] Start   [O] Options (Basic/Advanced)   [Q] Cancel: "
if /I "!CONFIRM_KEY!"=="O" goto :OptionsMenu
if /I "!CONFIRM_KEY!"=="Q" goto :CleanupAndExit
if not "!CONFIRM_KEY!"=="" goto :ConfirmScreen
goto :StartCompression

:: --- 6. OPTIONS SCREEN (BASIC PRESETS + BEHAVIOR + SAVE TO INI) ---
:OptionsMenu
call :ResolveVideoEngine
call :FormatSummaryStrings
cls
echo ========================================================
echo  Options - Basic Presets ^& Defaults
echo ========================================================
echo  Active: !cfg_preset_name!
echo    Video: !SUM_VIDEO!
echo    Image: !SUM_IMAGE!
echo  Mode: !SUM_MODE!
echo  Dates ^& Tags: !SUM_META!
echo  Open Folder: !SUM_OPEN!
echo ========================================================
echo  [1] Balanced ^(Default^)   - HEVC 3M, Orig res, Copy, _webp.jpg Q84
echo  [2] Smallest Size        - HEVC 1.5M, 720p, AAC, _webp.jpg Q75 1280px
echo  [3] High Quality         - HEVC 5M, Orig res, Copy, _webp.jpg Q92
echo  [4] Old Device Compat    - H.264 3M, 1080p, AAC, .jpg Q84
echo  [5] Image Format         - Current: !SUM_IMG_FMT!
echo  [A] Advanced Settings    - Codec, bitrate, res, audio, quality
echo  [R] Toggle Replace / Subfolder
echo  [T] Toggle Keep Original Dates ^& Tags
echo  [F] Toggle Open Folder When Done
echo  [S] Save as Default ^(SuperCompressor.ini^)
echo  [D] Reset Defaults ^(like Android^)
if "!HAS_INPUTS!"=="1" (
    echo  [ENTER] Start Compression    [Q] Cancel
) else (
    echo  [Q] Exit ^(drag ^& drop or Send To files to compress^)
)
echo ========================================================
set "OPT_KEY="
set /p "OPT_KEY=Select option: "

if "!OPT_KEY!"=="" (
    if "!HAS_INPUTS!"=="1" goto :StartCompression
    goto :OptionsMenu
)
if "!OPT_KEY!"=="1" (
    set "cfg_preset_name=Balanced (Default)"
    set "cfg_v_codec=hevc"
    set "cfg_v_bitrate=3000"
    set "cfg_v_maxres=0"
    set "cfg_a_mode=copy"
    set "cfg_i_fmt=webp_jpg"
    set "cfg_i_quality=84"
    set "cfg_i_maxres=0"
    goto :OptionsMenu
)
if "!OPT_KEY!"=="2" (
    set "cfg_preset_name=Smallest Size"
    set "cfg_v_codec=hevc"
    set "cfg_v_bitrate=1500"
    set "cfg_v_maxres=720"
    set "cfg_a_mode=aac_128"
    set "cfg_i_fmt=webp_jpg"
    set "cfg_i_quality=75"
    set "cfg_i_maxres=1280"
    goto :OptionsMenu
)
if "!OPT_KEY!"=="3" (
    set "cfg_preset_name=High Quality"
    set "cfg_v_codec=hevc"
    set "cfg_v_bitrate=5000"
    set "cfg_v_maxres=0"
    set "cfg_a_mode=copy"
    set "cfg_i_fmt=webp_jpg"
    set "cfg_i_quality=92"
    set "cfg_i_maxres=0"
    goto :OptionsMenu
)
if "!OPT_KEY!"=="4" (
    set "cfg_preset_name=Old Device Compat"
    set "cfg_v_codec=h264"
    set "cfg_v_bitrate=3000"
    set "cfg_v_maxres=1080"
    set "cfg_a_mode=aac_128"
    set "cfg_i_fmt=jpg"
    set "cfg_i_quality=84"
    set "cfg_i_maxres=0"
    goto :OptionsMenu
)
if "!OPT_KEY!"=="5" (
    call :PickImageFormat
    goto :OptionsMenu
)
if /I "!OPT_KEY!"=="A" goto :AdvancedMenu
if /I "!OPT_KEY!"=="R" (
    if "!cfg_replace_orig!"=="1" (set "cfg_replace_orig=0") else (set "cfg_replace_orig=1")
    goto :OptionsMenu
)
if /I "!OPT_KEY!"=="T" (
    if "!cfg_preserve_meta!"=="1" (set "cfg_preserve_meta=0") else (set "cfg_preserve_meta=1")
    goto :OptionsMenu
)
if /I "!OPT_KEY!"=="F" (
    if "!cfg_open_folder!"=="1" (set "cfg_open_folder=0") else (set "cfg_open_folder=1")
    goto :OptionsMenu
)
if /I "!OPT_KEY!"=="S" (
    call :SaveIni
    echo.
    echo Saved defaults to "%INI_FILE%".
    timeout /t 2 >nul
    goto :OptionsMenu
)
if /I "!OPT_KEY!"=="D" (
    set "cfg_preset_name=Balanced (Default)"
    set "cfg_v_codec=hevc"
    set "cfg_v_bitrate=3000"
    set "cfg_v_maxres=0"
    set "cfg_a_mode=copy"
    set "cfg_i_fmt=webp_jpg"
    set "cfg_i_quality=84"
    set "cfg_i_maxres=0"
    set "cfg_replace_orig=1"
    set "cfg_preserve_meta=1"
    set "cfg_open_folder=1"
    call :SaveIni
    echo.
    echo Defaults reset and saved to "%INI_FILE%".
    timeout /t 2 >nul
    goto :OptionsMenu
)
if /I "!OPT_KEY!"=="Q" goto :CleanupAndExit
goto :OptionsMenu

:: --- 7. ADVANCED OPTIONS MENU ---
:AdvancedMenu
call :ResolveVideoEngine
call :FormatSummaryStrings
cls
echo ========================================================
echo  Advanced Settings
echo ========================================================
echo  Preset Name: !cfg_preset_name!
echo  [1] Video Codec          : !cfg_v_codec! ^(Engine: !video_engine!^)
echo  [2] Video Bitrate        : !cfg_v_bitrate! kbps
echo  [3] Video Max Resolution : !SUM_VRES!
echo  [4] Audio Mode           : !SUM_AUDIO!
echo  [5] Image Output Format  : !SUM_IMG_FMT!
echo  [6] Image Quality ^(1-99^): !cfg_i_quality!
echo  [7] Image Max Resolution : !SUM_IRES!
echo  [8] Output Mode          : !SUM_MODE!
echo  [9] Keep Dates ^& Tags    : !SUM_META!
echo  [F] Open Folder When Done: !SUM_OPEN!
echo  [S] Save as Default ^(SuperCompressor.ini^)
echo  [B] Back to Options
echo ========================================================
set "ADV_KEY="
set /p "ADV_KEY=Select setting: "

if /I "!ADV_KEY!"=="B" goto :OptionsMenu
if "!ADV_KEY!"=="" goto :OptionsMenu
if "!ADV_KEY!"=="1" (
    if /I "!cfg_v_codec!"=="hevc" (set "cfg_v_codec=h264") else (set "cfg_v_codec=hevc")
    set "cfg_preset_name=Custom"
    goto :AdvancedMenu
)
if "!ADV_KEY!"=="2" (
    echo.
    set "NEW_BR="
    set /p "NEW_BR=Enter video bitrate in kbps (e.g. 1500, 3000, 5000): "
    call :ValidatePositiveInt "!NEW_BR!" 350 50000
    if "!VAL_OK!"=="1" (
        set "cfg_v_bitrate=!NEW_BR!"
        set "cfg_preset_name=Custom"
    ) else (
        echo Invalid value. Enter a number between 350 and 50000.
        timeout /t 2 >nul
    )
    goto :AdvancedMenu
)
if "!ADV_KEY!"=="3" (
    echo.
    echo  [0] Original    [1] 1080p    [2] 720p    [3] 480p
    set "RES_K="
    set /p "RES_K=Choose video max height: "
    if "!RES_K!"=="0" (set "cfg_v_maxres=0" & set "cfg_preset_name=Custom")
    if "!RES_K!"=="1" (set "cfg_v_maxres=1080" & set "cfg_preset_name=Custom")
    if "!RES_K!"=="2" (set "cfg_v_maxres=720" & set "cfg_preset_name=Custom")
    if "!RES_K!"=="3" (set "cfg_v_maxres=480" & set "cfg_preset_name=Custom")
    goto :AdvancedMenu
)
if "!ADV_KEY!"=="4" (
    if /I "!cfg_a_mode!"=="copy" (set "cfg_a_mode=aac_128") else (set "cfg_a_mode=copy")
    set "cfg_preset_name=Custom"
    goto :AdvancedMenu
)
if "!ADV_KEY!"=="5" (
    call :PickImageFormat
    goto :AdvancedMenu
)
if "!ADV_KEY!"=="6" (
    echo.
    set "NEW_Q="
    set /p "NEW_Q=Enter image quality (1-99, recommended 75-92): "
    call :ValidatePositiveInt "!NEW_Q!" 1 99
    if "!VAL_OK!"=="1" (
        set "cfg_i_quality=!NEW_Q!"
        set "cfg_preset_name=Custom"
    ) else (
        echo Invalid value. Enter a number between 1 and 99.
        timeout /t 2 >nul
    )
    goto :AdvancedMenu
)
if "!ADV_KEY!"=="7" (
    echo.
    echo  [0] Original  [1] 2560px  [2] 1920px  [3] 1280px  [4] 1024px
    set "IRES_K="
    set /p "IRES_K=Choose image max side: "
    if "!IRES_K!"=="0" (set "cfg_i_maxres=0" & set "cfg_preset_name=Custom")
    if "!IRES_K!"=="1" (set "cfg_i_maxres=2560" & set "cfg_preset_name=Custom")
    if "!IRES_K!"=="2" (set "cfg_i_maxres=1920" & set "cfg_preset_name=Custom")
    if "!IRES_K!"=="3" (set "cfg_i_maxres=1280" & set "cfg_preset_name=Custom")
    if "!IRES_K!"=="4" (set "cfg_i_maxres=1024" & set "cfg_preset_name=Custom")
    goto :AdvancedMenu
)
if "!ADV_KEY!"=="8" (
    if "!cfg_replace_orig!"=="1" (set "cfg_replace_orig=0") else (set "cfg_replace_orig=1")
    goto :AdvancedMenu
)
if "!ADV_KEY!"=="9" (
    if "!cfg_preserve_meta!"=="1" (set "cfg_preserve_meta=0") else (set "cfg_preserve_meta=1")
    goto :AdvancedMenu
)
if /I "!ADV_KEY!"=="F" (
    if "!cfg_open_folder!"=="1" (set "cfg_open_folder=0") else (set "cfg_open_folder=1")
    goto :AdvancedMenu
)
if /I "!ADV_KEY!"=="S" (
    call :SaveIni
    echo.
    echo Saved defaults to "%INI_FILE%".
    timeout /t 2 >nul
    goto :AdvancedMenu
)
goto :AdvancedMenu

:: --- 8. RUN COMPRESSION ---
:StartCompression
call :ResolveVideoEngine
call :FormatSummaryStrings
cls
echo ========================================================
echo  Compressing !TOTAL_FILES! file^(s^) - !cfg_preset_name!
echo  Engine: !video_engine!  ^|  !SUM_VIDEO!
echo  Mode: !SUM_MODE!
echo  Dates ^& Tags: !SUM_META!
echo ========================================================
echo.

set "PROCESSED_COUNT=0"
set "KEPT_COUNT=0"
set "FAILED_COUNT=0"
set "CUR_INDEX=0"
set "UNIQUE_OUT_COUNT=0"
set "LAST_OUTDIR="
set "FIRST_OUTDIR="
set "BATCH_ORIG_BYTES=0"
set "BATCH_NEW_BYTES=0"

:: Compute batch start epoch seconds and total bytes safely via PowerShell
set "START_EPOCH=0"
for /f "usebackq delims=" %%T in (`powershell -NoProfile -Command "[int64][DateTimeOffset]::UtcNow.ToUnixTimeSeconds()" 2^>nul`) do set "START_EPOCH=%%T"

set "TOTAL_BYTES=0"
set "DONE_BYTES=0"
set "PS_QUEUE=%QUEUE_FILE%"
for /f "usebackq delims=" %%B in (`powershell -NoProfile -Command "$sum=[int64]0; Get-Content -LiteralPath $env:PS_QUEUE | ForEach-Object { $p=$_.Split([char]124)[0]; if (Test-Path -LiteralPath $p) { $sum += (Get-Item -LiteralPath $p).Length } }; $sum" 2^>nul`) do set "TOTAL_BYTES=%%B"

for /f "usebackq tokens=1,2 delims=|" %%L in ("%QUEUE_FILE%") do (
    call :ProcessQueuedFile "%%~L" "%%~M"
)

echo.
echo ========================================================
echo  Finished! Compressed: !PROCESSED_COUNT!  ^|  Kept Original: !KEPT_COUNT!  ^|  Failed: !FAILED_COUNT!
set "PS_O=!BATCH_ORIG_BYTES!"
set "PS_N=!BATCH_NEW_BYTES!"
if not defined BATCH_ORIG_BYTES set "PS_O=0"
if not defined BATCH_NEW_BYTES set "PS_N=0"
for /f "usebackq delims=" %%S in (`powershell -NoProfile -Command "$o=[double]$env:PS_O; $n=[double]$env:PS_N; if($o -gt 0){ $pct=[math]::Round((($o-$n)*100.0)/$o,1); '{0:N2} MB to {1:N2} MB ({2}%% saved)' -f ($o/1MB), ($n/1MB), $pct } else { 'No size change' }" 2^>nul`) do echo  Size: %%S
echo ========================================================
TITLE Windows Super Compressor - Done

if "!cfg_open_folder!"=="1" (
    set "TARGET_OPEN_DIR=!LAST_OUTDIR!"
    if !UNIQUE_OUT_COUNT! GTR 1 if defined FIRST_OUTDIR set "TARGET_OPEN_DIR=!FIRST_OUTDIR!"
    if defined TARGET_OPEN_DIR if exist "!TARGET_OPEN_DIR!\" (
        start "" explorer "!TARGET_OPEN_DIR!"
    )
)

echo.
pause
goto :CleanupAndExit

:CleanupAndExit
if exist "%QUEUE_FILE%" del /f /q "%QUEUE_FILE%" >nul 2>&1
exit /b 0

:: =======================================================================
:: HELPERS
:: =======================================================================

:PickImageFormat
echo.
echo  [1] _webp.jpg  ^(Default - small size, gallery friendly^)
echo  [2] .webp      ^(Native WebP format^)
echo  [3] .jpg       ^(Universal JPEG compatibility^)
echo  [4] .png       ^(Lossless PNG^)
set "FK="
set /p "FK=Choose image format: "
if "!FK!"=="1" (set "cfg_i_fmt=webp_jpg" & set "cfg_preset_name=Custom")
if "!FK!"=="2" (set "cfg_i_fmt=webp" & set "cfg_preset_name=Custom")
if "!FK!"=="3" (set "cfg_i_fmt=jpg" & set "cfg_preset_name=Custom")
if "!FK!"=="4" (set "cfg_i_fmt=png" & set "cfg_preset_name=Custom")
exit /b 0

:ValidatePositiveInt
set "VAL_OK=0"
set "vCheck=%~1"
set "vMin=%~2"
set "vMax=%~3"
if not defined vCheck exit /b 0
for /f "delims=0123456789" %%Z in ("!vCheck!") do exit /b 0
set /a "vNum=vCheck" 2>nul
if !vNum! GEQ !vMin! if !vNum! LEQ !vMax! set "VAL_OK=1"
exit /b 0

:LoadIni
if not exist "%INI_FILE%" exit /b 0
for /f "usebackq tokens=1,* delims==" %%K in ("%INI_FILE%") do (
    set "k=%%~K"
    set "v=%%~L"
    if /I "!k!"=="ffmpeg_path" set "cfg_ffmpeg_path=!v!"
    if /I "!k!"=="preset_name" set "cfg_preset_name=!v!"
    if /I "!k!"=="video_codec" set "cfg_v_codec=!v!"
    if /I "!k!"=="video_bitrate_kbps" set "cfg_v_bitrate=!v!"
    if /I "!k!"=="video_max_res" set "cfg_v_maxres=!v!"
    if /I "!k!"=="audio_mode" set "cfg_a_mode=!v!"
    if /I "!k!"=="image_format" set "cfg_i_fmt=!v!"
    if /I "!k!"=="image_quality" set "cfg_i_quality=!v!"
    if /I "!k!"=="image_max_res" set "cfg_i_maxres=!v!"
    if /I "!k!"=="replace_original" set "cfg_replace_orig=!v!"
    if /I "!k!"=="preserve_metadata" set "cfg_preserve_meta=!v!"
    if /I "!k!"=="open_folder" set "cfg_open_folder=!v!"
)
exit /b 0

:SaveIni
(
    echo [Settings]
    echo ffmpeg_path=!cfg_ffmpeg_path!
    echo preset_name=!cfg_preset_name!
    echo video_codec=!cfg_v_codec!
    echo video_bitrate_kbps=!cfg_v_bitrate!
    echo video_max_res=!cfg_v_maxres!
    echo audio_mode=!cfg_a_mode!
    echo image_format=!cfg_i_fmt!
    echo image_quality=!cfg_i_quality!
    echo image_max_res=!cfg_i_maxres!
    echo replace_original=!cfg_replace_orig!
    echo preserve_metadata=!cfg_preserve_meta!
    echo open_folder=!cfg_open_folder!
) > "%INI_FILE%"
exit /b 0

:ResolveVideoEngine
if /I "!cfg_v_codec!"=="h264" (
    set "video_engine=libx264"
    if "!has_intel!"=="1" set "video_engine=h264_qsv"
    if "!has_amd!"=="1" set "video_engine=h264_amf"
    if "!has_nv!"=="1" set "video_engine=h264_nvenc"
) else (
    set "cfg_v_codec=hevc"
    set "video_engine=libx265"
    if "!has_intel!"=="1" set "video_engine=hevc_qsv"
    if "!has_amd!"=="1" set "video_engine=hevc_amf"
    if "!has_nv!"=="1" set "video_engine=hevc_nvenc"
)
exit /b 0

:FormatSummaryStrings
if /I "!cfg_v_codec!"=="h264" (set "SUM_CODEC=H.264") else (set "SUM_CODEC=HEVC")
if "!cfg_v_maxres!"=="0" (set "SUM_VRES=Original res") else (set "SUM_VRES=!cfg_v_maxres!p max")
if /I "!cfg_a_mode!"=="aac_128" (set "SUM_AUDIO=AAC 128k") else (set "SUM_AUDIO=Copy audio")

set "SUM_IMG_FMT=_webp.jpg"
if /I "!cfg_i_fmt!"=="webp" set "SUM_IMG_FMT=.webp"
if /I "!cfg_i_fmt!"=="jpg" set "SUM_IMG_FMT=.jpg"
if /I "!cfg_i_fmt!"=="png" set "SUM_IMG_FMT=.png"

if "!cfg_i_maxres!"=="0" (set "SUM_IRES=Original res") else (set "SUM_IRES=!cfg_i_maxres!px max")

set "SUM_VIDEO=!SUM_CODEC! !cfg_v_bitrate!k ^| !SUM_VRES! ^| !SUM_AUDIO!"
set "SUM_IMAGE=!SUM_IMG_FMT! ^| Q!cfg_i_quality! ^| !SUM_IRES!"

if "!cfg_replace_orig!"=="1" (
    set "SUM_MODE=Replace original ^(move old to Recycle Bin^)"
) else (
    set "SUM_MODE=Keep original ^(save in compressed-bat folder^)"
)
if "!cfg_preserve_meta!"=="1" (
    set "SUM_META=Keep original ^(Created + Modified + Tags^)"
) else (
    set "SUM_META=OFF ^(new dates, strip metadata^)"
)
if "!cfg_open_folder!"=="1" (set "SUM_OPEN=YES") else (set "SUM_OPEN=NO")
exit /b 0

:ScanArgs
for %%A in (%*) do (
    if exist "%%~A\" (
        echo "%%~fA\" | find /i "\compressed-bat\" >nul
        if errorlevel 1 (
            set "CUR_BASE_OUT=%%~fA\compressed-bat"
            for /R "%%~A" %%F in (*.*) do call :QueueIfSupported "%%~F" "!CUR_BASE_OUT!"
        )
    ) else (
        if exist "%%~A" call :QueueIfSupported "%%~fA" ""
    )
)
exit /b 0

:QueueIfSupported
set "qFile=%~1"
set "qBaseOut=%~2"
set "qExt=%~x1"
set "qDir=%~dp1"
echo "!qDir!" | find /i "\compressed-bat\" >nul && exit /b 0

set "isVideo=0"
set "isImage=0"
for %%X in (.ts .m2ts .mts .mp4 .mov .avi .mkv .rmvb .wmv .webm .m4v .flv .3gp) do (
    if /I "!qExt!"=="%%X" set "isVideo=1"
)
for %%X in (.jpg .jpeg .png .bmp .webp .heic .heif .tif .tiff) do (
    if /I "!qExt!"=="%%X" set "isImage=1"
)
if !isVideo!==0 if !isImage!==0 exit /b 0

if "!isVideo!"=="1" set /a VIDEO_COUNT+=1
if "!isImage!"=="1" set /a IMAGE_COUNT+=1
set /a TOTAL_FILES+=1
>> "%QUEUE_FILE%" echo !qFile!^|!qBaseOut!
exit /b 0

:ProcessQueuedFile
set "file=%~1"
set "baseOutOverride=%~2"
if not exist "!file!" exit /b 0

set "ext=%~x1"
set "nameOnly=%~n1"
set "fileName=%~nx1"
set "dirWithSlash=%~dp1"
set "origSize=%~z1"

set "isVideo=0"
for %%X in (.ts .m2ts .mts .mp4 .mov .avi .mkv .rmvb .wmv .webm .m4v .flv .3gp) do (
    if /I "!ext!"=="%%X" set "isVideo=1"
)

set /a CUR_INDEX+=1
call :PrintProgress "!fileName!"

if "!cfg_replace_orig!"=="1" (
    set "outdir=!dirWithSlash!"
    if "!outdir:~-1!"=="\" if not "!outdir:~-2!"==":\" set "outdir=!outdir:~0,-1!"
) else (
    set "dirNoSlash=!dirWithSlash:~0,-1!"
    set "parentName="
    if not "!dirNoSlash:~-1!"==":" (
        for %%P in ("!dirNoSlash!") do set "parentName=%%~nxP"
    )
    if not "!baseOutOverride!"=="" (
        set "baseCompressed=!baseOutOverride!"
    ) else (
        set "baseCompressed=!dirWithSlash!compressed-bat"
    )
    if not "!parentName!"=="" (
        set "outdir=!baseCompressed!\!parentName!"
    ) else (
        set "outdir=!baseCompressed!"
    )
    if not exist "!outdir!\" mkdir "!outdir!"
)

if not defined FIRST_OUTDIR set "FIRST_OUTDIR=!outdir!"
if /I not "!outdir!"=="!LAST_OUTDIR!" (
    set /a UNIQUE_OUT_COUNT+=1
    set "LAST_OUTDIR=!outdir!"
)

:: Save original timestamps and attributes via PowerShell BEFORE compressing/moving
set "ORIG_CT_TICKS="
set "ORIG_MT_TICKS="
set "ORIG_AT_TICKS="
set "ORIG_ATTRS="
if "!cfg_preserve_meta!"=="1" (
    set "PS_IN=!file!"
    for /f "usebackq tokens=1,2,3,4 delims=|" %%C in (`powershell -NoProfile -Command "$it=Get-Item -LiteralPath $env:PS_IN; '' + $it.CreationTimeUtc.Ticks + [char]124 + $it.LastWriteTimeUtc.Ticks + [char]124 + $it.LastAccessTimeUtc.Ticks + [char]124 + [int]$it.Attributes" 2^>nul`) do (
        set "ORIG_CT_TICKS=%%C"
        set "ORIG_MT_TICKS=%%D"
        set "ORIG_AT_TICKS=%%E"
        set "ORIG_ATTRS=%%F"
    )
)

set "OUT_SIZE=!origSize!"
if "!isVideo!"=="1" (
    call :CompressVideo "!file!" "!outdir!" "!nameOnly!" "!ext!" "!origSize!"
) else (
    call :CompressImage "!file!" "!outdir!" "!nameOnly!" "!ext!" "!origSize!"
)

:: Update batch progress counters (64-bit safe via PowerShell)
set "PS_DONE=!DONE_BYTES!"
set "PS_ADD=!origSize!"
set "PS_BO=!BATCH_ORIG_BYTES!"
set "PS_BN=!BATCH_NEW_BYTES!"
set "PS_OUT=!OUT_SIZE!"
if not defined PS_BO set "PS_BO=0"
if not defined PS_BN set "PS_BN=0"
for /f "usebackq tokens=1,2,3 delims=|" %%M in (`powershell -NoProfile -Command "'' + ([int64]$env:PS_DONE + [int64]$env:PS_ADD) + [char]124 + ([int64]$env:PS_BO + [int64]$env:PS_ADD) + [char]124 + ([int64]$env:PS_BN + [int64]$env:PS_OUT)" 2^>nul`) do (
    set "DONE_BYTES=%%M"
    set "BATCH_ORIG_BYTES=%%N"
    set "BATCH_NEW_BYTES=%%O"
)
exit /b 0

:PrintProgress
set "pName=%~1"
set "PS_DONE=!DONE_BYTES!"
set "PS_TOT=!TOTAL_BYTES!"
set "PS_START=!START_EPOCH!"
for /f "usebackq delims=" %%P in (`powershell -NoProfile -Command "$d=[double]$env:PS_DONE; $t=[double]$env:PS_TOT; $now=[int64][DateTimeOffset]::UtcNow.ToUnixTimeSeconds(); $el=[math]::Max(0, $now - [int64]$env:PS_START); $pct=0; if($t -gt 0){ $pct=[math]::Min(99,[math]::Round(($d*100.0)/$t)) }; $eta='estimating...'; if($d -gt 0 -and $el -ge 2){ $rem=[int64]($el * (($t-$d)/$d)); $eta=('~{0}m {1:00}s' -f [int][math]::Floor($rem/60), ($rem%%60)) }; ('{0}%% - Elapsed {1}m {2:00}s - ETA {3}' -f $pct, [int][math]::Floor($el/60), ($el%%60), $eta)" 2^>nul`) do (
    set "PROG_STR=%%P"
)
TITLE [!CUR_INDEX!/!TOTAL_FILES!] !PROG_STR! - !pName!
echo.
echo [!CUR_INDEX!/!TOTAL_FILES!] !PROG_STR!
echo   Processing: "!pName!"
exit /b 0

:CompressVideo
set "inFile=%~1"
set "outDir=%~2"
set "baseName=%~3"
set "origExt=%~4"
set "origSize=%~5"
set "tmpFile=!outDir!\.tmp_vid_!RANDOM!_!RANDOM!.mp4"

:: Compute target bitrate with source-bitrate cap (uses ffprobe if available)
set "targetKbps=!cfg_v_bitrate!"
if defined FFPROBE_EXE (
    set "srcBps="
    for /f "usebackq delims=" %%B in (`"!FFPROBE_EXE!" -v error -select_streams v:0 -show_entries stream^=bit_rate -of default^=nw^=1:nk^=1 "!inFile!" 2^>nul`) do (
        if not defined srcBps set "srcBps=%%B"
    )
    if defined srcBps (
        set "PS_SB=!srcBps!"
        set "PS_TB=!targetKbps!"
        for /f "usebackq delims=" %%R in (`powershell -NoProfile -Command "$s=0; if([double]::TryParse($env:PS_SB,[ref]$s) -and $s -gt 0){ $t=[double]$env:PS_TB*1000; if($s -le $t){ $t=[math]::Max(350000,$s*0.75) }; [int][math]::Round($t/1000) } else { $env:PS_TB }" 2^>nul`) do set "targetKbps=%%R"
    )
)

set "scaleArg="
if not "!cfg_v_maxres!"=="0" (
    set "scaleArg=-vf "scale='if(gte(iw,ih),min(!cfg_v_maxres!,iw),-2)':'if(lt(iw,ih),min(!cfg_v_maxres!,ih),-2)'""
)

if /I "!cfg_a_mode!"=="aac_128" (
    set "audioArg=-c:a aac -b:a 128k"
) else (
    set "audioArg=-c:a copy"
)

set "metaArg="
if "!cfg_preserve_meta!"=="1" (
    set "metaArg=-map_metadata 0 -map_metadata:s:v? 0:s:v? -map_metadata:s:a? 0:s:a? -map_chapters 0 -movflags +use_metadata_tags"
)

"!FFMPEG_EXE!" -y -hide_banner -loglevel warning -stats -fflags +genpts -i "!inFile!" !scaleArg! !metaArg! -c:v !video_engine! -b:v !targetKbps!k !audioArg! "!tmpFile!"
if errorlevel 1 if /I "!cfg_a_mode!"=="copy" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    echo   Retrying with AAC 128k audio...
    "!FFMPEG_EXE!" -y -hide_banner -loglevel warning -stats -fflags +genpts -i "!inFile!" !scaleArg! !metaArg! -c:v !video_engine! -b:v !targetKbps!k -c:a aac -b:a 128k "!tmpFile!"
)
if errorlevel 1 if "!cfg_preserve_meta!"=="1" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    echo   Retrying without metadata flags...
    "!FFMPEG_EXE!" -y -hide_banner -loglevel warning -stats -fflags +genpts -i "!inFile!" !scaleArg! -c:v !video_engine! -b:v !targetKbps!k -c:a aac -b:a 128k "!tmpFile!"
)

if errorlevel 1 (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    echo   [ERROR] Failed to compress: "%~nx1"
    set /a FAILED_COUNT+=1
    exit /b 1
)

set "ORIG_BASE=!baseName!"
set "SKIP_SIZE_GUARD=0"
call :FinalizeOutput "!inFile!" "!tmpFile!" "!outDir!" "!baseName!" ".mp4" "!origExt!" "!origSize!"
exit /b 0

:CompressImage
set "inFile=%~1"
set "outDir=%~2"
set "baseName=%~3"
set "origExt=%~4"
set "origSize=%~5"

set "tmpExt=.webp"
set "outExt=_webp.jpg"
set "codecArgs=-c:v libwebp -q:v !cfg_i_quality! -compression_level 6"
if /I "!cfg_i_fmt!"=="webp" (
    set "tmpExt=.webp"
    set "outExt=.webp"
)
if /I "!cfg_i_fmt!"=="jpg" (
    set "tmpExt=.jpg"
    set "outExt=.jpg"
    set /a "qscale=((100 - cfg_i_quality) * 29 / 99) + 2"
    if !qscale! LSS 2 set "qscale=2"
    if !qscale! GTR 31 set "qscale=31"
    set "codecArgs=-c:v mjpeg -q:v !qscale!"
)
if /I "!cfg_i_fmt!"=="png" (
    set "tmpExt=.png"
    set "outExt=.png"
    set "codecArgs=-c:v png"
)

set "scaleArg="
if not "!cfg_i_maxres!"=="0" (
    set "scaleArg=-vf "scale='if(gte(iw,ih),min(!cfg_i_maxres!,iw),-2)':'if(lt(iw,ih),min(!cfg_i_maxres!,ih),-2)'""
)

set "metaArg="
if "!cfg_preserve_meta!"=="1" set "metaArg=-map_metadata 0"

set "tmpFile=!outDir!\.tmp_img_!RANDOM!_!RANDOM!!tmpExt!"
"!FFMPEG_EXE!" -y -hide_banner -loglevel warning -i "!inFile!" !scaleArg! !metaArg! !codecArgs! "!tmpFile!"
if errorlevel 1 if "!cfg_preserve_meta!"=="1" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    "!FFMPEG_EXE!" -y -hide_banner -loglevel warning -i "!inFile!" !scaleArg! !codecArgs! "!tmpFile!"
)

if errorlevel 1 (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    echo   [ERROR] Failed to compress: "%~nx1"
    set /a FAILED_COUNT+=1
    exit /b 1
)

set "ORIG_BASE=!baseName!"
set "cleanBase=!baseName!"
set "isFakeWebp=0"
set "checkWebpSuffix=0"
if /I "!origExt!"==".jpg" (set "checkWebpSuffix=1")
if /I "!origExt!"==".jpeg" (set "checkWebpSuffix=1")
if /I "!origExt!"==".webp" (set "checkWebpSuffix=1")
if "!checkWebpSuffix!"=="1" call :StripWebpSuffix cleanBase isFakeWebp
set "SKIP_SIZE_GUARD=0"
if "!isFakeWebp!"=="1" if /I "!cfg_i_fmt!"=="jpg" (
    if /I "!origExt!"==".jpg" set "SKIP_SIZE_GUARD=1"
    if /I "!origExt!"==".jpeg" set "SKIP_SIZE_GUARD=1"
)

if "!cfg_preserve_meta!"=="1" if defined EXIFTOOL_EXE (
    "!EXIFTOOL_EXE!" -q -q -overwrite_original -m -TagsFromFile "!inFile!" -all:all -icc_profile "-Orientation=" "!tmpFile!" >nul 2>&1
)

call :FinalizeOutput "!inFile!" "!tmpFile!" "!outDir!" "!cleanBase!" "!outExt!" "!origExt!" "!origSize!"
exit /b 0

:StripWebpSuffix
set "swVal=!%~1!"
:StripWebpLoop
if not "!swVal:~5!"=="" (
    set "swTail=!swVal:~-5!"
    if /I "!swTail!"=="_webp" (
        set "swVal=!swVal:~0,-5!"
        set "%~2=1"
        goto :StripWebpLoop
    )
    if /I "!swTail!"==".webp" (
        set "swVal=!swVal:~0,-5!"
        set "%~2=1"
        goto :StripWebpLoop
    )
)
set "%~1=!swVal!"
exit /b 0

:FinalizeOutput
set "fIn=%~1"
set "fTmp=%~2"
set "fDir=%~3"
set "fBase=%~4"
set "fOutExt=%~5"
set "fOrigExt=%~6"
set "fOrigSize=%~7"

if not exist "!fTmp!" (
    echo   [ERROR] Output missing.
    set /a FAILED_COUNT+=1
    exit /b 1
)

set "newSize=0"
for %%S in ("!fTmp!") do set "newSize=%%~zS"
if "!newSize!"=="0" (
    del /f /q "!fTmp!" >nul 2>&1
    echo   [ERROR] Empty output produced.
    set /a FAILED_COUNT+=1
    exit /b 1
)

:: 64-bit safe silent size guard (never overwrite/keep a larger file)
set "sNew=00000000000000000000!newSize!"
set "sOrig=00000000000000000000!fOrigSize!"
set "sNew=!sNew:~-20!"
set "sOrig=!sOrig:~-20!"

if "!SKIP_SIZE_GUARD!"=="0" if "!sNew!" GEQ "!sOrig!" if /I not "!fOutExt!"==".png" (
    del /f /q "!fTmp!" >nul 2>&1
    if "!cfg_replace_orig!"=="1" (
        echo   Kept original ^(already optimal^).
    ) else (
        call :GetUniqueName "!fDir!" "!ORIG_BASE!" "!fOrigExt!"
        copy /Y "!fIn!" "!fDir!\!UNIQUE_NAME!" >nul
        if "!cfg_preserve_meta!"=="1" call :ApplyTimestamps "!fDir!\!UNIQUE_NAME!"
        echo   Kept original copy in output folder.
    )
    set "OUT_SIZE=!fOrigSize!"
    set /a KEPT_COUNT+=1
    exit /b 0
)

if "!cfg_replace_orig!"=="1" (
    set "PS_TARGET=!fIn!"
    powershell -NoProfile -Command "Add-Type -AssemblyName Microsoft.VisualBasic; [Microsoft.VisualBasic.FileIO.FileSystem]::DeleteFile($env:PS_TARGET, 'OnlyErrorDialogs', 'SendToRecycleBin')" >nul 2>&1
    if exist "!fIn!" (
        echo   [WARN] Could not recycle original; saving compressed file alongside it.
    )
)

call :GetUniqueName "!fDir!" "!fBase!" "!fOutExt!"
move /Y "!fTmp!" "!fDir!\!UNIQUE_NAME!" >nul
if errorlevel 1 (
    del /f /q "!fTmp!" >nul 2>&1
    echo   [ERROR] Failed to finalize output file.
    set /a FAILED_COUNT+=1
    exit /b 1
)

if "!cfg_preserve_meta!"=="1" call :ApplyTimestamps "!fDir!\!UNIQUE_NAME!"
set "OUT_SIZE=!newSize!"
set /a PROCESSED_COUNT+=1
echo   Saved: "!UNIQUE_NAME!"
exit /b 0

:ApplyTimestamps
if not defined ORIG_CT_TICKS if not defined ORIG_MT_TICKS if not defined ORIG_AT_TICKS if not defined ORIG_ATTRS exit /b 0
set "PS_DEST=%~1"
set "PS_CT=!ORIG_CT_TICKS!"
set "PS_MT=!ORIG_MT_TICKS!"
set "PS_AT=!ORIG_AT_TICKS!"
set "PS_ATTR=!ORIG_ATTRS!"
powershell -NoProfile -Command "$it=Get-Item -LiteralPath $env:PS_DEST; try{ if($env:PS_CT){ $it.CreationTimeUtc=[DateTime]::new([int64]$env:PS_CT,'Utc') } }catch{}; try{ if($env:PS_MT){ $it.LastWriteTimeUtc=[DateTime]::new([int64]$env:PS_MT,'Utc') } }catch{}; try{ if($env:PS_AT){ $it.LastAccessTimeUtc=[DateTime]::new([int64]$env:PS_AT,'Utc') } }catch{}; try{ if($env:PS_ATTR){ $it.Attributes=[System.IO.FileAttributes]([int]$env:PS_ATTR) } }catch{}" >nul 2>&1
exit /b 0

:GetUniqueName
set "uDir=%~1"
set "uBase=%~2"
set "uSuffix=%~3"
set "UNIQUE_NAME=!uBase!!uSuffix!"
if not exist "!uDir!\!UNIQUE_NAME!" exit /b 0
set "uIdx=1"
:UniqueLoop
set "UNIQUE_NAME=!uBase!_!uIdx!!uSuffix!"
if exist "!uDir!\!UNIQUE_NAME!" (
    set /a uIdx+=1
    goto :UniqueLoop
)
exit /b 0
