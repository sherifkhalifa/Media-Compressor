@echo off
if not "%~1"=="" goto :SC_MAIN
if defined SC_NO_RELAUNCH goto :SC_MAIN
set "SC_NO_RELAUNCH=1"
cmd /k ""%~f0""
exit /b

:SC_MAIN
chcp 65001 >nul 2>&1
setlocal enabledelayedexpansion
TITLE Windows Super Compressor

:: --- 1. CONFIG & INI DEFAULTS (MATCHES ANDROID DEFAULTS) ---
set "SC_SELF=%~f0"
set "SCRIPT_DIR=%~dp0"
set "INI_FILE=%~dp0SuperCompressor.ini"
set "EXIFTOOL_EXE="
call :DetectExifTool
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
set "cfg_check_files=1"
set "cfg_create_parent=0"

call :LoadIni
call :SanitizeConfig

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

if defined FFMPEG_EXE goto :FFmpegReady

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
    goto :FFmpegPromptDone
)
if exist "!USER_FFMPEG!" if not exist "!USER_FFMPEG!\" (
    for %%N in ("!USER_FFMPEG!") do (
        if /I "%%~nxN"=="ffmpeg.exe" set "FFMPEG_EXE=!USER_FFMPEG!"
    )
)
if defined FFMPEG_EXE goto :FFmpegPromptDone
echo [ERROR] ffmpeg.exe was not found at "!USER_FFMPEG!". Please try again.
echo.
goto :PromptFFmpegPath

:FFmpegPromptDone
set "cfg_ffmpeg_path=!FFMPEG_EXE!"
call :SaveIni
echo Saved FFmpeg path to "%INI_FILE%".
echo.

:FFmpegReady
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
    if defined gpu (
        echo "!gpu!" | find /i "NVIDIA" >nul && set "has_nv=1"
        echo "!gpu!" | find /i "AMD" >nul && set "has_amd=1"
        echo "!gpu!" | find /i "Radeon" >nul && set "has_amd=1"
        echo "!gpu!" | find /i "Intel" >nul && set "has_intel=1"
    )
)
call :DetectEncoders
call :ResolveVideoEngine

:: --- 4. COLLECT INPUT FILES / FOLDERS (SAFE FOR !, %, &, (, ), SPACES, UNICODE) ---
set "SC_RUNID=%RANDOM%_%RANDOM%"
set "QUEUE_FILE=%TEMP%\sc_queue_%SC_RUNID%.txt"
set "FIRST_DIR_FILE=%TEMP%\sc_firstdir_%SC_RUNID%.txt"
set "LAST_DIR_FILE=%TEMP%\sc_lastdir_%SC_RUNID%.txt"
set "PROBE_FILE=%TEMP%\sc_probe_%SC_RUNID%.txt"
set "PROBE_ERR_FILE=%TEMP%\sc_probe_err_%SC_RUNID%.txt"
set "HOG_PS=%TEMP%\sc_hog_%SC_RUNID%.ps1"
set "ERR_LIST_FILE=%TEMP%\sc_errs_%SC_RUNID%.txt"
if exist "%QUEUE_FILE%" del /f /q "%QUEUE_FILE%" >nul 2>&1
if exist "%FIRST_DIR_FILE%" del /f /q "%FIRST_DIR_FILE%" >nul 2>&1
if exist "%LAST_DIR_FILE%" del /f /q "%LAST_DIR_FILE%" >nul 2>&1
if exist "%PROBE_FILE%" del /f /q "%PROBE_FILE%" >nul 2>&1
if exist "%PROBE_ERR_FILE%" del /f /q "%PROBE_ERR_FILE%" >nul 2>&1
if exist "%HOG_PS%" del /f /q "%HOG_PS%" >nul 2>&1
if exist "%ERR_LIST_FILE%" del /f /q "%ERR_LIST_FILE%" >nul 2>&1

set "TOTAL_FILES=0"
set "VIDEO_COUNT=0"
set "IMAGE_COUNT=0"
set "PRE_EXCLUDED_COUNT=0"
set "HAS_INPUTS=0"

setlocal disabledelayedexpansion
if "%~1"=="" (
    endlocal
    goto :AfterArgScan
)
endlocal
set "HAS_INPUTS=1"
echo Scanning selected files and folders...
setlocal disabledelayedexpansion
:ArgLoop
if "%~1"=="" goto :AfterArgLoop
if exist "%~1\" goto :ArgIsFolder
if not exist "%~1" goto :ArgNext
set "Q_FILE=%~f1"
set "Q_EXT=%~x1"
set "Q_NAME=%~nx1"
set "Q_DIR=%~dp1"
set "Q_MODE=FILE"
call :QueueIfSupported
goto :ArgNext
:ArgIsFolder
set "SCAN_DIR=%~f1"
call :ScanFolder
:ArgNext
shift
goto :ArgLoop
:AfterArgLoop
endlocal & set "TOTAL_FILES=%TOTAL_FILES%" & set "VIDEO_COUNT=%VIDEO_COUNT%" & set "IMAGE_COUNT=%IMAGE_COUNT%" & set "PRE_EXCLUDED_COUNT=%PRE_EXCLUDED_COUNT%"

:AfterArgScan
if "!HAS_INPUTS!"=="0" goto :OptionsMenu

if !TOTAL_FILES! EQU 0 (
    echo.
    if !PRE_EXCLUDED_COUNT! GTR 0 (
        echo All !PRE_EXCLUDED_COUNT! file^(s^) were already converted earlier. Nothing to do.
    ) else (
        echo No supported photo, video, or .ts files found.
    )
    call :CleanupTempFiles
    echo.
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
if "!cfg_replace_orig!"=="0" echo  Parent Folder: !SUM_PARENT!
echo  Dates ^& Tags: !SUM_META!
echo  Check Files First: !SUM_CHECK!
echo  Open Folder: !SUM_OPEN!
if !PRE_EXCLUDED_COUNT! GTR 0 echo  Already Excluded: !PRE_EXCLUDED_COUNT! previously converted file^(s^)
if /I "!cfg_v_codec!"=="hevc" echo  Tip: Press [O] then [V] for H.264 ^(usually 2-3x faster than HEVC^)
echo ========================================================
echo.
set "CONFIRM_KEY="
set /p "CONFIRM_KEY=[ENTER] Start   [O] Options (Basic/Advanced)   [Q] Cancel: "
if /I "!CONFIRM_KEY!"=="O" goto :OptionsMenu
if /I "!CONFIRM_KEY!"=="Q" goto :CancelAndExit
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
echo  Parent Folder: !SUM_PARENT!
echo  Dates ^& Tags: !SUM_META!
echo  Check Files First: !SUM_CHECK!
echo  Open Folder: !SUM_OPEN!
echo ========================================================
echo  [1] Balanced ^(Default^)   - HEVC 3M, Orig res, Copy, _webp.jpg Q84
echo  [2] Smallest Size        - HEVC 1.5M, 720p, AAC, _webp.jpg Q75 1280px
echo  [3] High Quality         - HEVC 5M, Orig res, Copy, _webp.jpg Q92
echo  [4] Old Device Compat    - H.264 3M, 1080p, AAC, .jpg Q84
echo  [5] Image Format         - Current: !SUM_IMG_FMT!
echo  [V] Switch Video Codec   - !SUM_CODEC! ^(H.264 is 2-3x faster^)
echo  [K] Toggle Check Files First ^(skip OK, catch broken; no size limit^)
echo  [A] Advanced Settings    - Codec, bitrate, res, audio, quality
echo  [R] Toggle Replace / Subfolder
echo  [P] Toggle Parent Folder in output ^(default OFF^)
echo  [T] Toggle Keep Original Dates ^& Tags
echo  [F] Toggle Open Folder When Done
echo  [S] Save as Default ^(SuperCompressor.ini^)
echo  [M] Add to Send To       - Shortcut: "Media Compressor" ^(skip if added^)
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
if /I "!OPT_KEY!"=="V" (
    if /I "!cfg_v_codec!"=="hevc" (set "cfg_v_codec=h264") else (set "cfg_v_codec=hevc")
    set "cfg_preset_name=Custom"
    goto :OptionsMenu
)
if /I "!OPT_KEY!"=="K" (
    if "!cfg_check_files!"=="1" (set "cfg_check_files=0") else (set "cfg_check_files=1")
    goto :OptionsMenu
)
if /I "!OPT_KEY!"=="A" goto :AdvancedMenu
if /I "!OPT_KEY!"=="R" (
    if "!cfg_replace_orig!"=="1" (set "cfg_replace_orig=0") else (set "cfg_replace_orig=1")
    goto :OptionsMenu
)
if /I "!OPT_KEY!"=="P" (
    if "!cfg_create_parent!"=="1" (set "cfg_create_parent=0") else (set "cfg_create_parent=1")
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
    timeout /t 2 >nul 2>&1
    goto :OptionsMenu
)
if /I "!OPT_KEY!"=="M" (
    call :AddToSendTo
    echo.
    timeout /t 2 >nul 2>&1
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
    set "cfg_check_files=1"
    set "cfg_create_parent=0"
    call :SaveIni
    echo.
    echo Defaults reset and saved to "%INI_FILE%".
    timeout /t 2 >nul 2>&1
    goto :OptionsMenu
)
if /I "!OPT_KEY!"=="Q" goto :CancelAndExit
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
echo  [P] Parent Folder ^(copy^) : !SUM_PARENT!
echo  [9] Keep Dates ^& Tags    : !SUM_META!
echo  [K] Check Files First    : !SUM_CHECK!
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
    set "VAL_INPUT=!NEW_BR!"
    set "VAL_MIN=350"
    set "VAL_MAX=50000"
    call :ValidatePositiveInt
    if "!VAL_OK!"=="1" (
        set "cfg_v_bitrate=!VAL_NORM!"
        set "cfg_preset_name=Custom"
    ) else (
        echo Invalid value. Enter a number between 350 and 50000.
        timeout /t 2 >nul 2>&1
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
    set "VAL_INPUT=!NEW_Q!"
    set "VAL_MIN=1"
    set "VAL_MAX=99"
    call :ValidatePositiveInt
    if "!VAL_OK!"=="1" (
        set "cfg_i_quality=!VAL_NORM!"
        set "cfg_preset_name=Custom"
    ) else (
        echo Invalid value. Enter a number between 1 and 99.
        timeout /t 2 >nul 2>&1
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
if /I "!ADV_KEY!"=="P" (
    if "!cfg_create_parent!"=="1" (set "cfg_create_parent=0") else (set "cfg_create_parent=1")
    goto :AdvancedMenu
)
if /I "!ADV_KEY!"=="K" (
    if "!cfg_check_files!"=="1" (set "cfg_check_files=0") else (set "cfg_check_files=1")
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
    timeout /t 2 >nul 2>&1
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
if "!cfg_replace_orig!"=="0" echo  Parent Folder: !SUM_PARENT!
echo  Dates ^& Tags: !SUM_META!
echo  Check Files First: !SUM_CHECK!
echo ========================================================
echo.

if "!cfg_preserve_meta!"=="0" goto :AfterExifToolCheck
if !IMAGE_COUNT! LEQ 0 goto :AfterExifToolCheck
if defined EXIFTOOL_EXE goto :AfterExifToolCheck
echo  [WARNING] ExifTool was not found on this PC.
echo  Dates and basic tags will still be kept, but some photo tags
echo  ^(EXIF, XMP, ICC profile^) may not copy to compressed images.
echo  Tip: Put exiftool.exe beside this script or in C:\exiftool\
echo.
set "ET_KEY="
set /p "ET_KEY=[ENTER] Continue anyway   [Q] Cancel: "
if /I "!ET_KEY!"=="Q" goto :CancelAndExit
echo.
:AfterExifToolCheck

set "PROCESSED_COUNT=0"
set "KEPT_COUNT=0"
set "ALREADY_COUNT=!PRE_EXCLUDED_COUNT!"
set "OK_SKIPPED_COUNT=0"
set "BROKEN_COUNT=0"
set "SUSPECT_COUNT=0"
set "TRUNCATED_COUNT=0"
set "FAILED_COUNT=0"
set "CUR_INDEX=0"
set "UNIQUE_OUT_COUNT=0"
set "BATCH_ORIG_BYTES=0"
set "BATCH_NEW_BYTES=0"
set "DONE_BYTES=0"
set "ENC_TOTAL_SEC=0"
set "ENC_ELAPSED_SEC=0"
set "HAS_LUMA_CHECK=0"
if exist "%FIRST_DIR_FILE%" del /f /q "%FIRST_DIR_FILE%" >nul 2>&1
if exist "%LAST_DIR_FILE%" del /f /q "%LAST_DIR_FILE%" >nul 2>&1
if exist "%ERR_LIST_FILE%" del /f /q "%ERR_LIST_FILE%" >nul 2>&1

:: Extract embedded PowerShell hog-check helper to temp file (no logs/history created)
if "!cfg_check_files!"=="1" (
    powershell -NoProfile -Command "$c=[IO.File]::ReadAllText($env:SC_SELF,[Text.Encoding]::ASCII); $m='#__SC_HOG_PS__'; $i=$c.LastIndexOf($m); if($i -ge 0){ [IO.File]::WriteAllText($env:HOG_PS, $c.Substring($i+$m.Length), [Text.Encoding]::ASCII) }" >nul 2>&1
    if !VIDEO_COUNT! GTR 0 (
        for /f "usebackq delims=" %%L in (`powershell -NoProfile -Command "$p=& $env:FFMPEG_EXE -v error -f lavfi -i testsrc=duration=0.2:size=64x64:rate=5 -vf fps=1,signalstats,metadata=mode=print:file=- -f null - 2>$null | Out-String; if($p -match 'YAVG='){'1'}else{'0'}" 2^>nul`) do set "HAS_LUMA_CHECK=%%L"
    )
)

:: Compute batch start epoch seconds and total bytes safely via PowerShell
set "START_EPOCH=0"
for /f "usebackq delims=" %%T in (`powershell -NoProfile -Command "[int64][DateTimeOffset]::UtcNow.ToUnixTimeSeconds()" 2^>nul`) do set "START_EPOCH=%%T"

set "TOTAL_BYTES=0"
set "PS_QUEUE=%QUEUE_FILE%"
for /f "usebackq delims=" %%B in (`powershell -NoProfile -Command "$sum=[int64]0; Get-Content -LiteralPath $env:PS_QUEUE -Encoding UTF8 | ForEach-Object { $p=$_.Split([char]124)[0]; if ($p -and (Test-Path -LiteralPath $p)) { $sum += (Get-Item -LiteralPath $p).Length } }; $sum" 2^>nul`) do set "TOTAL_BYTES=%%B"

:: Process queue with delayed expansion disabled around %%L/%%M so ! in filenames is never eaten
setlocal disabledelayedexpansion
for /f "usebackq tokens=1,2 delims=|" %%L in ("%QUEUE_FILE%") do (
    set "QF_FILE=%%L"
    set "QF_BASE=%%M"
    call :ProcessQueuedFile
)
endlocal & set "CUR_INDEX=%CUR_INDEX%" & set "PROCESSED_COUNT=%PROCESSED_COUNT%" & set "KEPT_COUNT=%KEPT_COUNT%" & set "ALREADY_COUNT=%ALREADY_COUNT%" & set "OK_SKIPPED_COUNT=%OK_SKIPPED_COUNT%" & set "BROKEN_COUNT=%BROKEN_COUNT%" & set "SUSPECT_COUNT=%SUSPECT_COUNT%" & set "TRUNCATED_COUNT=%TRUNCATED_COUNT%" & set "FAILED_COUNT=%FAILED_COUNT%" & set "UNIQUE_OUT_COUNT=%UNIQUE_OUT_COUNT%" & set "DONE_BYTES=%DONE_BYTES%" & set "BATCH_ORIG_BYTES=%BATCH_ORIG_BYTES%" & set "BATCH_NEW_BYTES=%BATCH_NEW_BYTES%" & set "ENC_TOTAL_SEC=%ENC_TOTAL_SEC%" & set "ENC_ELAPSED_SEC=%ENC_ELAPSED_SEC%"

echo.
echo ========================================================
echo  Finished! Compressed: !PROCESSED_COUNT!  ^|  Kept Original: !KEPT_COUNT!  ^|  Failed: !FAILED_COUNT!
echo  Excluded ^(already converted^): !ALREADY_COUNT!  ^|  Skipped ^(already OK^): !OK_SKIPPED_COUNT!
if !BROKEN_COUNT! GTR 0 echo  Broken / flagged files attempted: !BROKEN_COUNT!
if !SUSPECT_COUNT! GTR 0 echo  Suspect files attempted: !SUSPECT_COUNT!
if !TRUNCATED_COUNT! GTR 0 echo  Kept original ^(converted video shorter^): !TRUNCATED_COUNT!
set "PS_O=!BATCH_ORIG_BYTES!"
set "PS_N=!BATCH_NEW_BYTES!"
if not defined PS_O set "PS_O=0"
if not defined PS_N set "PS_N=0"
for /f "usebackq delims=" %%S in (`powershell -NoProfile -Command "$o=[double]$env:PS_O; $n=[double]$env:PS_N; if($o -gt 0){ $pct=[math]::Round((($o-$n)*100.0)/$o,1); '{0:N2} MB to {1:N2} MB (Saved {2:N2} MB, {3}%%)' -f ($o/1MB), ($n/1MB), (($o-$n)/1MB), $pct } else { 'No size change' }" 2^>nul`) do echo  Size: %%S
set "PS_ET_SUM=!ENC_TOTAL_SEC!"
set "PS_EE_SUM=!ENC_ELAPSED_SEC!"
if not defined PS_ET_SUM set "PS_ET_SUM=0"
if not defined PS_EE_SUM set "PS_EE_SUM=0"
for /f "usebackq delims=" %%T in (`powershell -NoProfile -Command "$d=[double]$env:PS_ET_SUM; $e=[double]$env:PS_EE_SUM; if($e -gt 0){ $fmt=''; if($e -ge 3600){ $fmt=('{0}h {1:00}m' -f [int][math]::Floor($e/3600), [int][math]::Floor(($e%%3600)/60)) } elseif($e -ge 60){ $fmt=('{0}m {1:00}s' -f [int][math]::Floor($e/60), ([int]$e%%60)) } else { $fmt=('{0}s' -f [int]$e) }; $spd=if($d -gt 0){ ' • {0:N1}x avg encode speed' -f ($d/$e) } else { '' }; 'Encode Time: ' + $fmt + $spd }" 2^>nul`) do echo  %%T
echo ========================================================
if exist "%ERR_LIST_FILE%.notes" (
    echo.
    echo --- Method Notes / Fallbacks ---
    type "%ERR_LIST_FILE%.notes"
    echo --------------------------------
)
TITLE Windows Super Compressor - Done

if exist "%ERR_LIST_FILE%" (
    echo.
    echo --- Files with errors / warnings ---
    type "%ERR_LIST_FILE%"
    echo ------------------------------------
)

if "!cfg_open_folder!"=="1" call :OpenResultFolder

call :CleanupTempFiles
if !FAILED_COUNT! GTR 0 (
    echo.
    echo [NOTICE] !FAILED_COUNT! file^(s^) failed. Review the list above.
    echo This window will stay open so you can read the details.
    echo.
    pause
    exit /b 1
)
if !BROKEN_COUNT! GTR 0 (
    echo.
    echo [NOTICE] !BROKEN_COUNT! broken or flagged file^(s^) were attempted with duration check.
)
if !TRUNCATED_COUNT! GTR 0 (
    echo.
    echo [NOTICE] !TRUNCATED_COUNT! converted video^(s^) came out shorter and were deleted; original^(s^) kept safe.
)
echo.
pause
exit 0

:CancelAndExit
call :CleanupTempFiles
exit 0

:CleanupTempFiles
if exist "%QUEUE_FILE%" del /f /q "%QUEUE_FILE%" >nul 2>&1
if exist "%FIRST_DIR_FILE%" del /f /q "%FIRST_DIR_FILE%" >nul 2>&1
if exist "%LAST_DIR_FILE%" del /f /q "%LAST_DIR_FILE%" >nul 2>&1
if exist "%PROBE_FILE%" del /f /q "%PROBE_FILE%" >nul 2>&1
if exist "%PROBE_ERR_FILE%" del /f /q "%PROBE_ERR_FILE%" >nul 2>&1
if exist "%HOG_PS%" del /f /q "%HOG_PS%" >nul 2>&1
if exist "%ERR_LIST_FILE%" del /f /q "%ERR_LIST_FILE%" >nul 2>&1
if exist "%ERR_LIST_FILE%.notes" del /f /q "%ERR_LIST_FILE%.notes" >nul 2>&1
exit /b 0

:OpenResultFolder
set "TARGET_OPEN_DIR="
if exist "%LAST_DIR_FILE%" (
    for /f "usebackq delims=" %%D in ("%LAST_DIR_FILE%") do set "TARGET_OPEN_DIR=%%D"
)
if !UNIQUE_OUT_COUNT! GTR 1 if exist "%FIRST_DIR_FILE%" (
    for /f "usebackq delims=" %%D in ("%FIRST_DIR_FILE%") do set "TARGET_OPEN_DIR=%%D"
)
if not defined TARGET_OPEN_DIR exit /b 0
if exist "!TARGET_OPEN_DIR!\" start "" explorer "!TARGET_OPEN_DIR!"
exit /b 0

:: Adds "Media Compressor" shortcut to Windows Send To if not already present, with the same icon as Android
:AddToSendTo
set "SENDTO_DIR=%APPDATA%\Microsoft\Windows\SendTo"
set "SENDTO_LNK=%SENDTO_DIR%\Media Compressor.lnk"
if exist "!SENDTO_LNK!" (
    echo.
    echo   [SKIP] "Media Compressor" is already in Windows Send To.
    exit /b 0
)
if not exist "!SENDTO_DIR!\" (
    echo.
    echo   [ERROR] Windows Send To folder not found.
    exit /b 1
)
set "ICO_FILE=!SCRIPT_DIR!media-compressor.ico"
set "PS_SELF=!SC_SELF!"
set "PS_DIR=!SCRIPT_DIR!"
set "PS_LNK=!SENDTO_LNK!"
set "PS_ICO=!ICO_FILE!"
powershell -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; $ico=$env:PS_ICO; if(-not (Test-Path -LiteralPath $ico)){ try{ Add-Type -AssemblyName System.Drawing; $sz=256; $bmp=New-Object System.Drawing.Bitmap($sz,$sz); $g=[System.Drawing.Graphics]::FromImage($bmp); $g.SmoothingMode='AntiAlias'; $g.Clear([System.Drawing.Color]::Transparent); $s=$sz/108.0; function RR($x,$y,$w,$h,$r){ $p=New-Object System.Drawing.Drawing2D.GraphicsPath; $d=$r*2; $p.AddArc($x,$y,$d,$d,180,90); $p.AddArc($x+$w-$d,$y,$d,$d,270,90); $p.AddArc($x+$w-$d,$y+$h-$d,$d,$d,0,90); $p.AddArc($x,$y+$h-$d,$d,$d,90,90); $p.CloseFigure(); return $p }; $clip=RR (2*$s) (2*$s) (104*$s) (104*$s) (22*$s); $g.SetClip($clip); $g.Clear([System.Drawing.ColorTranslator]::FromHtml('#1565C0')); $tri=[System.Drawing.PointF[]]@((New-Object System.Drawing.PointF(0,(62*$s))),(New-Object System.Drawing.PointF((108*$s),(22*$s))),(New-Object System.Drawing.PointF((108*$s),(108*$s))),(New-Object System.Drawing.PointF(0,(108*$s)))); $bDiag=New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(115,13,71,161)); $g.FillPolygon($bDiag,$tri); $fr=RR (36*$s) (38*$s) (36*$s) (32*$s) (5*$s); $g.FillPath([System.Drawing.Brushes]::White,$fr); $pl=[System.Drawing.PointF[]]@((New-Object System.Drawing.PointF((50*$s),(47.5*$s))),(New-Object System.Drawing.PointF((50*$s),(60.5*$s))),(New-Object System.Drawing.PointF((61*$s),(54*$s)))); $bBg=New-Object System.Drawing.SolidBrush([System.Drawing.ColorTranslator]::FromHtml('#1565C0')); $g.FillPolygon($bBg,$pl); $pTB=New-Object System.Drawing.Pen([System.Drawing.ColorTranslator]::FromHtml('#90CAF9'),(4.2*$s)); $pTB.StartCap='Round'; $pTB.EndCap='Round'; $pTB.LineJoin='Round'; $g.DrawLines($pTB,[System.Drawing.PointF[]]@((New-Object System.Drawing.PointF((46*$s),(24*$s))),(New-Object System.Drawing.PointF((54*$s),(32*$s))),(New-Object System.Drawing.PointF((62*$s),(24*$s))))); $g.DrawLines($pTB,[System.Drawing.PointF[]]@((New-Object System.Drawing.PointF((46*$s),(84*$s))),(New-Object System.Drawing.PointF((54*$s),(76*$s))),(New-Object System.Drawing.PointF((62*$s),(84*$s))))); $pLR=New-Object System.Drawing.Pen([System.Drawing.ColorTranslator]::FromHtml('#E3F2FD'),(4.2*$s)); $pLR.StartCap='Round'; $pLR.EndCap='Round'; $pLR.LineJoin='Round'; $g.DrawLines($pLR,[System.Drawing.PointF[]]@((New-Object System.Drawing.PointF((21*$s),(46*$s))),(New-Object System.Drawing.PointF((29*$s),(54*$s))),(New-Object System.Drawing.PointF((21*$s),(62*$s))))); $g.DrawLines($pLR,[System.Drawing.PointF[]]@((New-Object System.Drawing.PointF((87*$s),(46*$s))),(New-Object System.Drawing.PointF((79*$s),(54*$s))),(New-Object System.Drawing.PointF((87*$s),(62*$s))))); $ms=New-Object System.IO.MemoryStream; $bmp.Save($ms,[System.Drawing.Imaging.ImageFormat]::Png); $png=$ms.ToArray(); $fs=[System.IO.File]::Create($ico); $bw=New-Object System.IO.BinaryWriter($fs); $bw.Write([uint16]0); $bw.Write([uint16]1); $bw.Write([uint16]1); $bw.Write([byte]0); $bw.Write([byte]0); $bw.Write([byte]0); $bw.Write([byte]0); $bw.Write([uint16]1); $bw.Write([uint16]32); $bw.Write([uint32]$png.Length); $bw.Write([uint32]22); $bw.Write($png); $bw.Dispose(); $fs.Dispose(); $g.Dispose(); $bmp.Dispose() }catch{} }; $ws=New-Object -ComObject WScript.Shell; $sc=$ws.CreateShortcut($env:PS_LNK); $sc.TargetPath=$env:PS_SELF; $sc.WorkingDirectory=$env:PS_DIR.TrimEnd('\'); $sc.Description='Media Compressor'; if(Test-Path -LiteralPath $ico){ $sc.IconLocation=$ico+',0' }; $sc.Save()" >nul 2>&1
if exist "!SENDTO_LNK!" (
    echo.
    if exist "!ICO_FILE!" (
        echo   Added "Media Compressor" to Windows Send To ^(with Android icon^).
    ) else (
        echo   Added "Media Compressor" to Windows Send To.
        echo   ^(Place media-compressor.ico next to this .bat for the Android icon.^)
    )
    echo   Tip: For hundreds of files, Send To the folder instead of selecting all files.
) else (
    echo.
    echo   [ERROR] Could not create Windows Send To shortcut.
)
exit /b 0

:: =======================================================================
:: HELPERS
:: =======================================================================

:SanitizeConfig
if /I not "!cfg_v_codec!"=="h264" set "cfg_v_codec=hevc"
set "VAL_INPUT=!cfg_v_bitrate!"
set "VAL_MIN=350"
set "VAL_MAX=50000"
call :ValidatePositiveInt
if "!VAL_OK!"=="1" (set "cfg_v_bitrate=!VAL_NORM!") else (set "cfg_v_bitrate=3000")

set "vResOk=0"
if "!cfg_v_maxres!"=="0" set "vResOk=1"
if "!cfg_v_maxres!"=="1080" set "vResOk=1"
if "!cfg_v_maxres!"=="720" set "vResOk=1"
if "!cfg_v_maxres!"=="480" set "vResOk=1"
if "!vResOk!"=="0" set "cfg_v_maxres=0"

if /I not "!cfg_a_mode!"=="aac_128" set "cfg_a_mode=copy"

set "iFmtOk=0"
if /I "!cfg_i_fmt!"=="webp_jpg" set "iFmtOk=1"
if /I "!cfg_i_fmt!"=="webp" set "iFmtOk=1"
if /I "!cfg_i_fmt!"=="jpg" set "iFmtOk=1"
if /I "!cfg_i_fmt!"=="png" set "iFmtOk=1"
if "!iFmtOk!"=="0" set "cfg_i_fmt=webp_jpg"

set "VAL_INPUT=!cfg_i_quality!"
set "VAL_MIN=1"
set "VAL_MAX=99"
call :ValidatePositiveInt
if "!VAL_OK!"=="1" (set "cfg_i_quality=!VAL_NORM!") else (set "cfg_i_quality=84")

set "iResOk=0"
if "!cfg_i_maxres!"=="0" set "iResOk=1"
if "!cfg_i_maxres!"=="2560" set "iResOk=1"
if "!cfg_i_maxres!"=="2048" set "iResOk=1"
if "!cfg_i_maxres!"=="1920" set "iResOk=1"
if "!cfg_i_maxres!"=="1280" set "iResOk=1"
if "!cfg_i_maxres!"=="1024" set "iResOk=1"
if "!iResOk!"=="0" set "cfg_i_maxres=0"

if not "!cfg_replace_orig!"=="0" set "cfg_replace_orig=1"
if not "!cfg_preserve_meta!"=="0" set "cfg_preserve_meta=1"
if not "!cfg_open_folder!"=="0" set "cfg_open_folder=1"
if not "!cfg_check_files!"=="0" set "cfg_check_files=1"
if not "!cfg_create_parent!"=="1" set "cfg_create_parent=0"
exit /b 0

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
set "VAL_NORM="
if not defined VAL_INPUT exit /b 0
for /f "delims=0123456789" %%Z in ("!VAL_INPUT!") do exit /b 0
set "VAL_NORM=!VAL_INPUT!"
for /f "tokens=* delims=0" %%N in ("!VAL_NORM!") do set "VAL_NORM=%%N"
if not defined VAL_NORM set "VAL_NORM=0"
set "vNum=0"
set /a "vNum=VAL_NORM" 2>nul
if !vNum! GEQ !VAL_MIN! if !vNum! LEQ !VAL_MAX! set "VAL_OK=1"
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
    if /I "!k!"=="check_before_convert" set "cfg_check_files=!v!"
    if /I "!k!"=="create_parent_folder" set "cfg_create_parent=!v!"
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
    echo check_before_convert=!cfg_check_files!
    echo create_parent_folder=!cfg_create_parent!
) > "%INI_FILE%"
exit /b 0

:DetectEncoders
set "HAS_LIBX265=0"
set "HAS_LIBX264=0"
set "HAS_HEVC_QSV=0"
set "HAS_H264_QSV=0"
set "HAS_HEVC_NVENC=0"
set "HAS_H264_NVENC=0"
set "HAS_HEVC_AMF=0"
set "HAS_H264_AMF=0"
set "HAS_MPEG4=0"
set "ENC_LIST_FILE=%TEMP%\sc_enc_%RANDOM%_%RANDOM%.txt"
"!FFMPEG_EXE!" -hide_banner -encoders > "%ENC_LIST_FILE%" 2>nul
if exist "%ENC_LIST_FILE%" (
    findstr /C:" libx265 " "%ENC_LIST_FILE%" >nul 2>&1 && set "HAS_LIBX265=1"
    findstr /C:" libx264 " "%ENC_LIST_FILE%" >nul 2>&1 && set "HAS_LIBX264=1"
    findstr /C:" hevc_qsv " "%ENC_LIST_FILE%" >nul 2>&1 && set "HAS_HEVC_QSV=1"
    findstr /C:" h264_qsv " "%ENC_LIST_FILE%" >nul 2>&1 && set "HAS_H264_QSV=1"
    findstr /C:" hevc_nvenc " "%ENC_LIST_FILE%" >nul 2>&1 && set "HAS_HEVC_NVENC=1"
    findstr /C:" h264_nvenc " "%ENC_LIST_FILE%" >nul 2>&1 && set "HAS_H264_NVENC=1"
    findstr /C:" hevc_amf " "%ENC_LIST_FILE%" >nul 2>&1 && set "HAS_HEVC_AMF=1"
    findstr /C:" h264_amf " "%ENC_LIST_FILE%" >nul 2>&1 && set "HAS_H264_AMF=1"
    findstr /C:" mpeg4 " "%ENC_LIST_FILE%" >nul 2>&1 && set "HAS_MPEG4=1"
    del /f /q "%ENC_LIST_FILE%" >nul 2>&1
)
if "!HAS_LIBX265!"=="0" (
    echo   Note: This FFmpeg build does not include libx265; fallback will use an available encoder.
)
exit /b 0

:SetSafeVf
set "SAFE_PIX_FMT=yuv420p"
echo !useEngine! | find /i "_qsv" >nul
if not errorlevel 1 set "SAFE_PIX_FMT=nv12"
set "SAFE_VF=-vf scale=trunc(iw/2)*2:trunc(ih/2)*2,format=!SAFE_PIX_FMT!"
exit /b 0

:PickFallbackEncoder
:: Picks the best installed encoder for fallback/retry (optional arg 1 = encoder name to avoid)
set "FB_EXCL=%~1"
set "FB_ENC="
set "FB_SPD="
set "FB_IS_CPU=0"
if /I "!cfg_v_codec!"=="h264" (
    if "!HAS_LIBX264!"=="1" if /I not "!FB_EXCL!"=="libx264" (
        set "FB_ENC=libx264"
        set "FB_SPD=-preset superfast -threads 0"
        set "FB_IS_CPU=1"
        exit /b 0
    )
    if "!HAS_LIBX265!"=="1" if /I not "!FB_EXCL!"=="libx265" (
        set "FB_ENC=libx265"
        set "FB_SPD=-preset superfast -threads 0"
        set "FB_IS_CPU=1"
        exit /b 0
    )
) else (
    if "!HAS_LIBX265!"=="1" if /I not "!FB_EXCL!"=="libx265" (
        set "FB_ENC=libx265"
        set "FB_SPD=-preset superfast -threads 0"
        set "FB_IS_CPU=1"
        exit /b 0
    )
    if "!HAS_LIBX264!"=="1" if /I not "!FB_EXCL!"=="libx264" (
        set "FB_ENC=libx264"
        set "FB_SPD=-preset superfast -threads 0"
        set "FB_IS_CPU=1"
        exit /b 0
    )
)
if "!has_nv!"=="1" if "!HAS_H264_NVENC!"=="1" if /I not "!FB_EXCL!"=="h264_nvenc" (
    set "FB_ENC=h264_nvenc"
    set "FB_SPD=-preset p1"
    exit /b 0
)
if "!has_nv!"=="1" if "!HAS_HEVC_NVENC!"=="1" if /I not "!FB_EXCL!"=="hevc_nvenc" (
    set "FB_ENC=hevc_nvenc"
    set "FB_SPD=-preset p1"
    exit /b 0
)
if "!has_amd!"=="1" if "!HAS_H264_AMF!"=="1" if /I not "!FB_EXCL!"=="h264_amf" (
    set "FB_ENC=h264_amf"
    set "FB_SPD=-quality speed"
    exit /b 0
)
if "!has_amd!"=="1" if "!HAS_HEVC_AMF!"=="1" if /I not "!FB_EXCL!"=="hevc_amf" (
    set "FB_ENC=hevc_amf"
    set "FB_SPD=-quality speed"
    exit /b 0
)
if "!has_intel!"=="1" if "!HAS_H264_QSV!"=="1" if /I not "!FB_EXCL!"=="h264_qsv" (
    set "FB_ENC=h264_qsv"
    set "FB_SPD=-preset veryfast"
    exit /b 0
)
if "!has_intel!"=="1" if "!HAS_HEVC_QSV!"=="1" if /I not "!FB_EXCL!"=="hevc_qsv" (
    set "FB_ENC=hevc_qsv"
    set "FB_SPD=-preset veryfast"
    exit /b 0
)
if "!HAS_MPEG4!"=="1" if /I not "!FB_EXCL!"=="mpeg4" (
    set "FB_ENC=mpeg4"
    set "FB_SPD="
    exit /b 0
)
if defined FB_EXCL (
    set "FB_ENC=!FB_EXCL!"
    set "FB_SPD=!useSpeed!"
)
exit /b 0

:ResolveVideoEngine
set "video_engine="
set "engine_speed_args="
if /I "!cfg_v_codec!"=="h264" (
    if "!HAS_LIBX264!"=="1" (
        set "video_engine=libx264"
        set "engine_speed_args=-preset superfast -threads 0"
    )
    if "!has_intel!"=="1" if "!HAS_H264_QSV!"=="1" (
        set "video_engine=h264_qsv"
        set "engine_speed_args=-preset veryfast"
    )
    if "!has_amd!"=="1" if "!HAS_H264_AMF!"=="1" (
        set "video_engine=h264_amf"
        set "engine_speed_args=-quality speed"
    )
    if "!has_nv!"=="1" if "!HAS_H264_NVENC!"=="1" (
        set "video_engine=h264_nvenc"
        set "engine_speed_args=-preset p1"
    )
) else (
    set "cfg_v_codec=hevc"
    if "!HAS_LIBX265!"=="1" (
        set "video_engine=libx265"
        set "engine_speed_args=-preset superfast -threads 0"
    )
    if "!has_intel!"=="1" if "!HAS_HEVC_QSV!"=="1" (
        set "video_engine=hevc_qsv"
        set "engine_speed_args=-preset veryfast"
    )
    if "!has_amd!"=="1" if "!HAS_HEVC_AMF!"=="1" (
        set "video_engine=hevc_amf"
        set "engine_speed_args=-quality speed"
    )
    if "!has_nv!"=="1" if "!HAS_HEVC_NVENC!"=="1" (
        set "video_engine=hevc_nvenc"
        set "engine_speed_args=-preset p1"
    )
)
if not defined video_engine (
    call :PickFallbackEncoder ""
    if defined FB_ENC (
        set "video_engine=!FB_ENC!"
        set "engine_speed_args=!FB_SPD!"
    ) else (
        set "video_engine=mpeg4"
        set "engine_speed_args="
    )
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

set "SUM_VIDEO=!SUM_CODEC! !cfg_v_bitrate!k | !SUM_VRES! | !SUM_AUDIO!"
set "SUM_IMAGE=!SUM_IMG_FMT! | Q!cfg_i_quality! | !SUM_IRES!"

if "!cfg_replace_orig!"=="1" (
    set "SUM_MODE=Replace original (move old to Recycle Bin)"
) else (
    set "SUM_MODE=Keep original (save in compressed-bat folder)"
)
if "!cfg_preserve_meta!"=="1" (
    set "SUM_META=Keep original (Created + Modified + Tags)"
) else (
    set "SUM_META=OFF (new dates, strip metadata)"
)
if "!cfg_open_folder!"=="1" (set "SUM_OPEN=YES") else (set "SUM_OPEN=NO")
if "!cfg_check_files!"=="1" (set "SUM_CHECK=ON (skip OK, catch broken; no size limit)") else (set "SUM_CHECK=OFF (always-converted still skipped)")
if "!cfg_create_parent!"=="1" (set "SUM_PARENT=ON (compressed-bat\Folder\)") else (set "SUM_PARENT=OFF (directly in compressed-bat\)")
exit /b 0

:: Called with disabledelayedexpansion active
:ScanFolder
set "CUR_BASE_OUT=%SCAN_DIR%\compressed-bat"
setlocal enabledelayedexpansion
echo(!SCAN_DIR!\| find /i "\compressed-bat\" >nul
if not errorlevel 1 (
    endlocal
    exit /b 0
)
endlocal
for /R "%SCAN_DIR%" %%F in (*.*) do (
    set "Q_FILE=%%~fF"
    set "Q_EXT=%%~xF"
    set "Q_NAME=%%~nxF"
    set "Q_DIR=%%~dpF"
    set "Q_MODE=FOLDER"
    call :QueueIfSupported
)
exit /b 0

:: Called with disabledelayedexpansion active
:QueueIfSupported
set "isVideo=0"
set "isImage=0"
for %%X in (.ts .m2ts .mts .mp4 .mov .avi .mkv .rmvb .wmv .webm .m4v .flv .3gp) do (
    if /I "%Q_EXT%"=="%%X" set "isVideo=1"
)
for %%X in (.jpg .jpeg .png .bmp .webp .heic .heif .tif .tiff) do (
    if /I "%Q_EXT%"=="%%X" set "isImage=1"
)
if "%isVideo%"=="0" if "%isImage%"=="0" exit /b 0
setlocal enabledelayedexpansion
echo(!Q_DIR!| find /i "\compressed-bat\" >nul
if not errorlevel 1 (
    endlocal
    set /a PRE_EXCLUDED_COUNT+=1
    exit /b 0
)
if "!isImage!"=="1" (
    set "qTail9=!Q_NAME:~-9!"
    if /I "!qTail9!"=="_webp.jpg" (
        endlocal
        set /a PRE_EXCLUDED_COUNT+=1
        exit /b 0
    )
    if /I "!qTail9!"==".webp.jpg" (
        endlocal
        set /a PRE_EXCLUDED_COUNT+=1
        exit /b 0
    )
)
set "Q_OUT_BASE="
if "!Q_MODE!"=="FOLDER" set "Q_OUT_BASE=!CUR_BASE_OUT!"
>> "%QUEUE_FILE%" echo(!Q_FILE!^|!Q_OUT_BASE!
endlocal
if "%isVideo%"=="1" set /a VIDEO_COUNT+=1
if "%isImage%"=="1" set /a IMAGE_COUNT+=1
set /a TOTAL_FILES+=1
exit /b 0

:: Called with disabledelayedexpansion active; reads QF_FILE and QF_BASE
:ProcessQueuedFile
if not defined QF_FILE exit /b 0
if not exist "%QF_FILE%" exit /b 0

set "ext="
set "nameOnly="
set "fileName="
set "dirWithSlash="
set "origSize=0"
for %%I in ("%QF_FILE%") do (
    set "ext=%%~xI"
    set "nameOnly=%%~nI"
    set "fileName=%%~nxI"
    set "dirWithSlash=%%~dpI"
    set "origSize=%%~zI"
)

setlocal enabledelayedexpansion
set "file=!QF_FILE!"
set "baseOutOverride=!QF_BASE!"
if not defined origSize set "origSize=0"

set "isVideo=0"
for %%X in (.ts .m2ts .mts .mp4 .mov .avi .mkv .rmvb .wmv .webm .m4v .flv .3gp) do (
    if /I "!ext!"=="%%X" set "isVideo=1"
)

set /a CUR_INDEX+=1
call :PrintProgress

set "OUT_SIZE=!origSize!"

:: Exclude previously converted files ONLY when they actually pass the non-hog/non-minihog check
set "IS_ALREADY_CONV=0"
if "!isVideo!"=="1" if "!SRC_CONVERTED!"=="1" set "IS_ALREADY_CONV=1"
if "!isVideo!"=="0" (
    set "fnTail9=!fileName:~-9!"
    if /I "!fnTail9!"=="_webp.jpg" set "IS_ALREADY_CONV=1"
    if /I "!fnTail9!"==".webp.jpg" set "IS_ALREADY_CONV=1"
)
if "!IS_ALREADY_CONV!"=="1" (
    call :CheckMediaHog
    if /I "!CHECK_VERDICT!"=="HOG" (
        echo   Previously converted file is still HOG ^(!CHECK_DETAIL!^) - re-compressing...
    ) else if /I "!CHECK_VERDICT!"=="MINIHOG" (
        echo   Previously converted file is still MINIHOG ^(!CHECK_DETAIL!^) - re-compressing...
    ) else (
        echo   Skipped ^(already converted earlier - !CHECK_DETAIL!^).
        set /a ALREADY_COUNT+=1
        goto :PQF_UpdateBytes
    )
)

:: Pre-conversion check (VideoHogDetector criteria; no size limit, includes camera videos & photos)
if "!cfg_check_files!"=="1" (
    call :CheckMediaHog
    if "!CHECK_VERDICT!"=="BROKEN" (
        echo   [WARNING] Broken/flagged file ^(!CHECK_DETAIL!^) - trying conversion with duration check...
        >> "%ERR_LIST_FILE%" echo  - !fileName!: flagged broken ^(!CHECK_DETAIL!^)
        >> "%ERR_LIST_FILE%" echo      Path: !file!
        set /a BROKEN_COUNT+=1
    )
    if "!CHECK_VERDICT!"=="SUSPECT" (
        echo   [WARNING] Suspect file ^(!CHECK_DETAIL!^) - trying conversion with duration check...
        >> "%ERR_LIST_FILE%" echo  - !fileName!: flagged suspect ^(!CHECK_DETAIL!^)
        >> "%ERR_LIST_FILE%" echo      Path: !file!
        set /a SUSPECT_COUNT+=1
    )
)

if "!cfg_replace_orig!"=="1" (
    set "outdir=!dirWithSlash!"
    if "!outdir:~-1!"=="\" if not "!outdir:~-2!"==":\" set "outdir=!outdir:~0,-1!"
) else (
    set "dirNoSlash=!dirWithSlash:~0,-1!"
    set "parentName="
    if not "!dirNoSlash:~-1!"==":" (
        for %%P in ("!dirNoSlash!") do set "parentName=%%~nxP"
    )
    if defined baseOutOverride (
        set "baseCompressed=!baseOutOverride!"
    ) else (
        set "baseCompressed=!dirWithSlash!compressed-bat"
    )
    set "outdir=!baseCompressed!"
    if "!cfg_create_parent!"=="1" if defined parentName (
        set "outdir=!baseCompressed!\!parentName!"
    )
    if not exist "!outdir!\" mkdir "!outdir!" 2>nul
)

if not exist "!outdir!\" (
    echo   [ERROR] Cannot create or access output folder: "!outdir!"
    set /a FAILED_COUNT+=1
    goto :PQF_UpdateBytes
)

if exist "%FIRST_DIR_FILE%" goto :PQF_CheckLastDir
> "%FIRST_DIR_FILE%" echo(!outdir!
:PQF_CheckLastDir
set "PREV_LAST_DIR="
if exist "%LAST_DIR_FILE%" (
    for /f "usebackq delims=" %%D in ("%LAST_DIR_FILE%") do set "PREV_LAST_DIR=%%D"
)
if /I "!outdir!"=="!PREV_LAST_DIR!" goto :PQF_AfterTrackDirs
set /a UNIQUE_OUT_COUNT+=1
> "%LAST_DIR_FILE%" echo(!outdir!
:PQF_AfterTrackDirs

:: Also skip if a valid non-hog/non-minihog converted output already exists in outdir (even if source isn't tagged)
if "!cfg_replace_orig!"=="0" (
    set "EXIST_OUT="
    if "!isVideo!"=="1" (
        if exist "!outdir!\!nameOnly!.mp4" if /I not "!file!"=="!outdir!\!nameOnly!.mp4" set "EXIST_OUT=!outdir!\!nameOnly!.mp4"
    ) else (
        for %%E in (.webp .jpg .jpeg .png _webp.jpg) do (
            if not defined EXIST_OUT if exist "!outdir!\!nameOnly!%%E" if /I not "!file!"=="!outdir!\!nameOnly!%%E" set "EXIST_OUT=!outdir!\!nameOnly!%%E"
        )
    )
    if defined EXIST_OUT (
        set "SAVED_FILE=!file!"
        set "SAVED_EXT=!ext!"
        set "SAVED_SIZE=!origSize!"
        set "SAVED_BPS=!SRC_BPS!"
        set "SAVED_FBPS=!SRC_FMT_BPS!"
        set "SAVED_DUR=!SRC_DUR!"
        set "SAVED_HASV=!SRC_HAS_VIDEO!"
        set "SAVED_HASA=!SRC_HAS_AUDIO!"
        set "SAVED_PERR=!SRC_PROBE_ERR!"
        set "SAVED_W=!SRC_WIDTH!"
        set "SAVED_H=!SRC_HEIGHT!"
        set "SAVED_FPS=!SRC_FPS!"
        set "SAVED_COD=!SRC_CODEC!"
        set "SAVED_ACOD=!SRC_ACODEC!"
        set "SAVED_ABPS=!SRC_ABPS!"
        set "SAVED_CONV=!SRC_CONVERTED!"
        set "file=!EXIST_OUT!"
        for %%X in ("!EXIST_OUT!") do (
            set "ext=%%~xX"
            set "origSize=%%~zX"
        )
        set "SRC_BPS="
        set "SRC_FMT_BPS="
        set "SRC_DUR="
        set "SRC_HAS_VIDEO=0"
        set "SRC_HAS_AUDIO=0"
        set "SRC_PROBE_ERR="
        set "SRC_WIDTH="
        set "SRC_HEIGHT="
        set "SRC_FPS="
        set "SRC_CODEC="
        set "SRC_ACODEC="
        set "SRC_ABPS="
        set "SRC_CONVERTED=0"
        if "!isVideo!"=="1" call :ProbeVideoInfo
        call :CheckMediaHog
        set "EX_VERDICT=!CHECK_VERDICT!"
        set "EX_DETAIL=!CHECK_DETAIL!"
        set "file=!SAVED_FILE!"
        set "ext=!SAVED_EXT!"
        set "origSize=!SAVED_SIZE!"
        set "SRC_BPS=!SAVED_BPS!"
        set "SRC_FMT_BPS=!SAVED_FBPS!"
        set "SRC_DUR=!SAVED_DUR!"
        set "SRC_HAS_VIDEO=!SAVED_HASV!"
        set "SRC_HAS_AUDIO=!SAVED_HASA!"
        set "SRC_PROBE_ERR=!SAVED_PERR!"
        set "SRC_WIDTH=!SAVED_W!"
        set "SRC_HEIGHT=!SAVED_H!"
        set "SRC_FPS=!SAVED_FPS!"
        set "SRC_CODEC=!SAVED_COD!"
        set "SRC_ACODEC=!SAVED_ACOD!"
        set "SRC_ABPS=!SAVED_ABPS!"
        set "SRC_CONVERTED=!SAVED_CONV!"
        if /I not "!EX_VERDICT!"=="HOG" if /I not "!EX_VERDICT!"=="MINIHOG" (
            echo   Skipped ^(already converted in output folder - !EX_DETAIL!^).
            set /a ALREADY_COUNT+=1
            goto :PQF_UpdateBytes
        )
        echo   Existing output in folder is still !EX_VERDICT! ^(!EX_DETAIL!^) - re-compressing...
    )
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

if "!cfg_check_files!"=="1" if "!CHECK_VERDICT!"=="OK" (
    set "OK_CAN_SKIP=1"
    if "!isVideo!"=="1" if /I not "!ext!"==".mp4" set "OK_CAN_SKIP=0"
    if "!OK_CAN_SKIP!"=="1" (
        if "!cfg_replace_orig!"=="1" (
            echo   Skipped ^(already OK - !CHECK_DETAIL!^).
        ) else (
            set "U_BASE=!nameOnly!"
            set "U_EXT=!ext!"
            call :GetUniqueName
            copy /Y "!file!" "!outdir!\!UNIQUE_NAME!" >nul
            if "!cfg_preserve_meta!"=="1" (
                set "TS_DEST=!outdir!\!UNIQUE_NAME!"
                call :ApplyTimestamps
            )
            echo   Skipped ^(already OK - !CHECK_DETAIL! - copied original^).
        )
        set "OUT_SIZE=!origSize!"
        set /a OK_SKIPPED_COUNT+=1
        goto :PQF_UpdateBytes
    )
)

if "!isVideo!"=="1" (
    call :CompressVideo
) else (
    call :CompressImage
)

:PQF_UpdateBytes
:: Update batch progress counters (64-bit safe via PowerShell)
set "PS_DONE=!DONE_BYTES!"
set "PS_ADD=!origSize!"
set "PS_BO=!BATCH_ORIG_BYTES!"
set "PS_BN=!BATCH_NEW_BYTES!"
set "PS_OUT=!OUT_SIZE!"
if not defined PS_DONE set "PS_DONE=0"
if not defined PS_ADD set "PS_ADD=0"
if not defined PS_BO set "PS_BO=0"
if not defined PS_BN set "PS_BN=0"
if not defined PS_OUT set "PS_OUT=0"
for /f "usebackq tokens=1,2,3 delims=|" %%M in (`powershell -NoProfile -Command "'' + ([int64]$env:PS_DONE + [int64]$env:PS_ADD) + [char]124 + ([int64]$env:PS_BO + [int64]$env:PS_ADD) + [char]124 + ([int64]$env:PS_BN + [int64]$env:PS_OUT)" 2^>nul`) do (
    set "DONE_BYTES=%%M"
    set "BATCH_ORIG_BYTES=%%N"
    set "BATCH_NEW_BYTES=%%O"
)
endlocal & set "CUR_INDEX=%CUR_INDEX%" & set "PROCESSED_COUNT=%PROCESSED_COUNT%" & set "KEPT_COUNT=%KEPT_COUNT%" & set "ALREADY_COUNT=%ALREADY_COUNT%" & set "OK_SKIPPED_COUNT=%OK_SKIPPED_COUNT%" & set "BROKEN_COUNT=%BROKEN_COUNT%" & set "SUSPECT_COUNT=%SUSPECT_COUNT%" & set "TRUNCATED_COUNT=%TRUNCATED_COUNT%" & set "FAILED_COUNT=%FAILED_COUNT%" & set "UNIQUE_OUT_COUNT=%UNIQUE_OUT_COUNT%" & set "DONE_BYTES=%DONE_BYTES%" & set "BATCH_ORIG_BYTES=%BATCH_ORIG_BYTES%" & set "BATCH_NEW_BYTES=%BATCH_NEW_BYTES%" & set "ENC_TOTAL_SEC=%ENC_TOTAL_SEC%" & set "ENC_ELAPSED_SEC=%ENC_ELAPSED_SEC%"
exit /b 0

:: Runs inside enabledelayedexpansion; reads fileName, CUR_INDEX, TOTAL_FILES, DONE_BYTES, TOTAL_BYTES, START_EPOCH, isVideo, origSize
:PrintProgress
set "SRC_CODEC="
set "SRC_ACODEC="
set "SRC_BPS="
set "SRC_ABPS="
set "SRC_FMT_BPS="
set "SRC_WIDTH="
set "SRC_HEIGHT="
set "SRC_FPS="
set "SRC_DUR="
set "SRC_HAS_VIDEO=0"
set "SRC_HAS_AUDIO=0"
set "SRC_CONVERTED=0"
set "SRC_PROBE_ERR="
if "!isVideo!"=="1" call :ProbeVideoInfo

set "PS_DONE=!DONE_BYTES!"
set "PS_TOT=!TOTAL_BYTES!"
set "PS_START=!START_EPOCH!"
set "PS_FSIZE=!origSize!"
set "PS_DUR=!SRC_DUR!"
set "PS_BPS=!SRC_BPS!"
set "PS_ET=!ENC_TOTAL_SEC!"
set "PS_EE=!ENC_ELAPSED_SEC!"
set "PS_DEFSPD=10"
if "!video_engine!"=="libx265" set "PS_DEFSPD=3"
if "!video_engine!"=="libx264" set "PS_DEFSPD=6"
if not defined PS_DONE set "PS_DONE=0"
if not defined PS_TOT set "PS_TOT=0"
if not defined PS_START set "PS_START=0"
if not defined PS_FSIZE set "PS_FSIZE=0"
if not defined PS_ET set "PS_ET=0"
if not defined PS_EE set "PS_EE=0"
set "PROG_PCT=0%"
set "PROG_INFO=-"
set "PROG_FILE_EST=-"
set "PROG_ALL_EST=-"
set "PROG_TITLE=working..."
set "PROG_LEN=-"
set "REM_FILES=0"
set /a "REM_FILES=TOTAL_FILES - CUR_INDEX + 1"
for /f "usebackq tokens=1,2,3,4,5,6 delims=|" %%P in (`powershell -NoProfile -Command "$inv=[System.Globalization.CultureInfo]::InvariantCulture; $ns=[System.Globalization.NumberStyles]::Float; $d=[double]$env:PS_DONE; $t=[double]$env:PS_TOT; $now=[int64][DateTimeOffset]::UtcNow.ToUnixTimeSeconds(); $el=[math]::Max(0, $now - [int64]$env:PS_START); $pct=0; if($t -gt 0){ $pct=[math]::Min(99,[math]::Round(($d*100.0)/$t)) }; function Fmt([int64]$s){ if($s -ge 3600){ '{0}h {1:00}m' -f [int][math]::Floor($s/3600), [int][math]::Floor(($s%%3600)/60) } elseif($s -ge 60){ '{0}m {1:00}s' -f [int][math]::Floor($s/60), ($s%%60) } else { '{0}s' -f $s } }; $mb='{0:N1} MB' -f ([double]$env:PS_FSIZE/1MB); $info='Size: ' + $mb; $dur=0; $len='-'; $fileEst='-'; $bps=0; [void][double]::TryParse($env:PS_BPS,$ns,$inv,[ref]$bps); if([double]::TryParse($env:PS_DUR,$ns,$inv,[ref]$dur) -and $dur -gt 0){ $len=(Fmt ([int64][math]::Round($dur))); $info += '   Length: ' + $len; if([double]$env:PS_FSIZE -gt 0){ $calcBps=([double]$env:PS_FSIZE * 8.0) / $dur; if($calcBps -gt $bps){ $bps=$calcBps } }; $spd=[double]$env:PS_DEFSPD; $et=[double]$env:PS_ET; $ee=[double]$env:PS_EE; if($et -ge 20 -and $ee -ge 3){ $spd=$et/$ee }; if($spd -lt 0.5){ $spd=0.5 }; $fileSec=[int64][math]::Round($dur/$spd); $fileEst='about ' + (Fmt $fileSec) }; if($bps -gt 0){ $info += '   Quality: ' + ([int][math]::Round($bps/1000)) + ' kbps' }; $allEst='calculating...'; $ttl='calculating...'; if($t -gt 0 -and $d -gt 0 -and $el -ge 5 -and ($d -ge ($t * 0.05) -or $d -ge 26214400)){ $rem=[int64]($el * (($t-$d)/$d)); $allEst='about ' + (Fmt $rem); $ttl='All left: ~' + (Fmt $rem) }; $pStr=('{0}%%' -f $pct); $bpsOut='0'; if($bps -gt 0){ $bpsOut='' + [int64][math]::Round($bps) }; '' + $pStr + [char]124 + $info + [char]124 + $fileEst + [char]124 + $allEst + [char]124 + $ttl + [char]124 + $len + ';;' + $bpsOut" 2^>nul`) do (
    set "PROG_PCT=%%P"
    set "PROG_INFO=%%Q"
    set "PROG_FILE_EST=%%R"
    set "PROG_ALL_EST=%%S"
    set "PROG_TITLE=%%T"
    set "PROG_TAIL=%%U"
)
if "!PROG_FILE_EST!"=="-" set "PROG_FILE_EST="
if "!PROG_ALL_EST!"=="-" set "PROG_ALL_EST="
set "PROG_LEN="
if defined PROG_TAIL (
    for /f "tokens=1,2 delims=;" %%X in ("!PROG_TAIL!") do (
        if not "%%X"=="-" set "PROG_LEN=%%X"
        if not "%%Y"=="0" set "SRC_BPS=%%Y"
    )
)
if defined SRC_CODEC if not "!PROG_INFO!"=="-" set "PROG_INFO=!PROG_INFO!   (!SRC_CODEC!)"
if "!PROG_INFO!"=="-" set "PROG_INFO="
TITLE [File !CUR_INDEX!/!TOTAL_FILES!] !PROG_TITLE! - !fileName!
echo.
echo --------------------------------------------------------
echo File !CUR_INDEX! of !TOTAL_FILES!   ^(!PROG_PCT! done^)
echo   Name: "!fileName!"
if defined PROG_INFO echo   !PROG_INFO!
if defined PROG_FILE_EST echo   Time for this file: !PROG_FILE_EST!
if defined PROG_ALL_EST echo   Time for all !REM_FILES! left: !PROG_ALL_EST!
echo --------------------------------------------------------
exit /b 0

:: Single-pass ffprobe: reads stream types, codec, height, stream/format bitrate, duration, and sc_converted tag
:ProbeVideoInfo
if exist "%PROBE_FILE%" del /f /q "%PROBE_FILE%" >nul 2>&1
if exist "%PROBE_ERR_FILE%" del /f /q "%PROBE_ERR_FILE%" >nul 2>&1
if defined FFPROBE_EXE (
    "!FFPROBE_EXE!" -v error -show_entries stream=codec_type,codec_name,bit_rate,width,height,avg_frame_rate,r_frame_rate:format=duration,bit_rate:format_tags=sc_converted -of default=nw=0 "!file!" > "%PROBE_FILE%" 2> "%PROBE_ERR_FILE%"
    set "pSec="
    set "pType="
    set "pCodec="
    set "pW="
    set "pH="
    set "pFps="
    set "pRFps="
    set "pBR="
    if exist "%PROBE_FILE%" (
        for /f "usebackq tokens=1,* delims==" %%A in ("%PROBE_FILE%") do (
            set "pk=%%A"
            set "pv=%%B"
            if /I "!pk!"=="[STREAM]" (
                set "pSec=S"
                set "pType="
                set "pCodec="
                set "pW="
                set "pH="
                set "pFps="
                set "pRFps="
                set "pBR="
            ) else if /I "!pk!"=="[/STREAM]" (
                if /I "!pType!"=="video" (
                    set "SRC_HAS_VIDEO=1"
                    if not defined SRC_CODEC if defined pCodec if /I not "!pCodec!"=="N/A" set "SRC_CODEC=!pCodec!"
                    if not defined SRC_WIDTH if defined pW if /I not "!pW!"=="N/A" set "SRC_WIDTH=!pW!"
                    if not defined SRC_HEIGHT if defined pH if /I not "!pH!"=="N/A" set "SRC_HEIGHT=!pH!"
                    if not defined SRC_FPS if defined pFps if /I not "!pFps!"=="N/A" if not "!pFps!"=="0/0" set "SRC_FPS=!pFps!"
                    if not defined SRC_FPS if defined pRFps if /I not "!pRFps!"=="N/A" if not "!pRFps!"=="0/0" set "SRC_FPS=!pRFps!"
                    if not defined SRC_BPS if defined pBR if /I not "!pBR!"=="N/A" set "SRC_BPS=!pBR!"
                )
                if /I "!pType!"=="audio" (
                    set "SRC_HAS_AUDIO=1"
                    if not defined SRC_ACODEC if defined pCodec if /I not "!pCodec!"=="N/A" set "SRC_ACODEC=!pCodec!"
                    if not defined SRC_ABPS if defined pBR if /I not "!pBR!"=="N/A" set "SRC_ABPS=!pBR!"
                )
                set "pSec="
            ) else if /I "!pk!"=="[FORMAT]" (
                set "pSec=F"
            ) else if /I "!pk!"=="[/FORMAT]" (
                set "pSec="
            ) else if "!pSec!"=="S" (
                if /I "!pk!"=="codec_type" set "pType=!pv!"
                if /I "!pk!"=="codec_name" set "pCodec=!pv!"
                if /I "!pk!"=="width" set "pW=!pv!"
                if /I "!pk!"=="height" set "pH=!pv!"
                if /I "!pk!"=="avg_frame_rate" set "pFps=!pv!"
                if /I "!pk!"=="r_frame_rate" set "pRFps=!pv!"
                if /I "!pk!"=="bit_rate" set "pBR=!pv!"
            ) else if "!pSec!"=="F" (
                if /I "!pk!"=="duration" if not defined SRC_DUR if /I not "!pv!"=="N/A" set "SRC_DUR=!pv!"
                if /I "!pk!"=="bit_rate" if not defined SRC_FMT_BPS if /I not "!pv!"=="N/A" set "SRC_FMT_BPS=!pv!"
                if /I "!pk!"=="TAG:sc_converted" if "!pv!"=="1" set "SRC_CONVERTED=1"
            )
        )
    )
    if exist "%PROBE_ERR_FILE%" (
        for /f "usebackq delims=" %%E in ("%PROBE_ERR_FILE%") do (
            if not defined SRC_PROBE_ERR set "SRC_PROBE_ERR=%%E"
        )
    )
    if not defined SRC_BPS if defined SRC_FMT_BPS set "SRC_BPS=!SRC_FMT_BPS!"
    if /I "!SRC_BPS!"=="N/A" set "SRC_BPS="
    if /I "!SRC_FMT_BPS!"=="N/A" set "SRC_FMT_BPS="
    if /I "!SRC_DUR!"=="N/A" set "SRC_DUR="
    if /I "!SRC_CODEC!"=="N/A" set "SRC_CODEC="
    if /I "!SRC_ACODEC!"=="N/A" set "SRC_ACODEC="
    if /I "!SRC_WIDTH!"=="N/A" set "SRC_WIDTH="
    if /I "!SRC_HEIGHT!"=="N/A" set "SRC_HEIGHT="
    if /I "!SRC_FPS!"=="N/A" set "SRC_FPS="
    goto :ProbeDone
)

:: Fallback only when ffprobe.exe is missing: parse ffmpeg -i output
"!FFMPEG_EXE!" -hide_banner -i "!file!" > "%PROBE_FILE%" 2>&1
set "PS_PROBE=%PROBE_FILE%"
for /f "usebackq tokens=1,2,3,4,5,6 delims=|" %%A in (`powershell -NoProfile -Command "$txt=''; try{ $txt=Get-Content -LiteralPath $env:PS_PROBE -Raw -Encoding UTF8 }catch{}; $dur='-'; $bps='-'; $cod='-'; $wd='-'; $ht='-'; $fps='-'; if($txt -match 'Duration:\s*(\d+):(\d+):(\d+(?:\.\d+)?)'){ $s=[int]$matches[1]*3600 + [int]$matches[2]*60 + [double]$matches[3]; $dur='' + $s }; if($txt -match 'bitrate:\s*(\d+)\s*kb/s'){ $bps='' + ([int64]$matches[1]*1000) }; if($txt -match 'Video:\s*([a-zA-Z0-9_]+)'){ $cod=$matches[1].ToLower() }; if($txt -match 'Video:.*?(\d{2,5})x(\d{2,5})'){ $wd=$matches[1]; $ht=$matches[2] }; if($txt -match '(\d+(?:\.\d+)?)\s*fps'){ $fps=$matches[1] }; '' + $dur + [char]124 + $bps + [char]124 + $cod + [char]124 + $ht + [char]124 + $wd + [char]124 + $fps" 2^>nul`) do (
    if not "%%A"=="-" set "SRC_DUR=%%A"
    if not defined SRC_BPS if not "%%B"=="-" set "SRC_BPS=%%B"
    if not defined SRC_CODEC if not "%%C"=="-" set "SRC_CODEC=%%C"
    if not defined SRC_HEIGHT if not "%%D"=="-" set "SRC_HEIGHT=%%D"
    if not defined SRC_WIDTH if not "%%E"=="-" set "SRC_WIDTH=%%E"
    if not defined SRC_FPS if not "%%F"=="-" set "SRC_FPS=%%F"
    if not "%%C"=="-" set "SRC_HAS_VIDEO=1"
)
:ProbeDone
exit /b 0

:: Runs inside enabledelayedexpansion; reads file, outdir, nameOnly, ext, origSize, SRC_CODEC, SRC_BPS, SRC_HEIGHT, SRC_DUR
:CompressVideo
set "tmpFile=!outdir!\.tmp_vid_!RANDOM!_!RANDOM!.mp4"
set "useEngine=!video_engine!"
set "useSpeed=!engine_speed_args!"
if defined PROG_LEN echo   ^(Compare "time=" below with video length: !PROG_LEN!^)

:: Compute target bitrate with source-bitrate cap AND strict non-hog / non-minihog ceiling (< 15 MB/min total)
set "targetKbps=!cfg_v_bitrate!"
set "maxKbps="
set "bufKbps="
set "WAS_BR_CAPPED=0"
set "forceAac=0"
set "IS_SMALL_AAC=0"
set "VID_NOTICE="
set "VID_METHOD=!useEngine!"
set "ENC_DONE_EPOCH=0"
if "!SRC_HAS_AUDIO!"=="1" (
    set "PS_AC=!SRC_ACODEC!"
    set "PS_AB=!SRC_ABPS!"
    for /f "usebackq delims=" %%F in (`powershell -NoProfile -Command "$inv=[System.Globalization.CultureInfo]::InvariantCulture; $ns=[System.Globalization.NumberStyles]::Float; $ac=''; if($env:PS_AC){$ac=$env:PS_AC.ToLowerInvariant()}; $a=0; if($ac -like '*aac*' -and [double]::TryParse($env:PS_AB,$ns,$inv,[ref]$a) -and $a -gt 0 -and $a -le 192000){ '1' } else { '0' }" 2^>nul`) do set "IS_SMALL_AAC=%%F"
)
if "!SRC_HAS_AUDIO!"=="1" if /I "!cfg_a_mode!"=="aac_128" (
    if "!IS_SMALL_AAC!"=="1" (set "forceAac=0") else (set "forceAac=1")
)
if "!SRC_HAS_AUDIO!"=="1" if /I "!cfg_a_mode!"=="copy" (
    if "!IS_SMALL_AAC!"=="1" (
        set "forceAac=0"
    ) else (
        set "PS_AB=!SRC_ABPS!"
        for /f "usebackq delims=" %%F in (`powershell -NoProfile -Command "$inv=[System.Globalization.CultureInfo]::InvariantCulture; $ns=[System.Globalization.NumberStyles]::Float; $a=0; if(-not [double]::TryParse($env:PS_AB,$ns,$inv,[ref]$a) -or $a -le 0 -or $a -gt 192000){ '1' } else { '0' }" 2^>nul`) do set "forceAac=%%F"
    )
)
set "PS_SB=!SRC_BPS!"
set "PS_TB=!targetKbps!"
set "PS_AB=!SRC_ABPS!"
set "PS_HA=!SRC_HAS_AUDIO!"
set "PS_FA=!forceAac!"
for /f "usebackq tokens=1,2,3,4 delims=|" %%R in (`powershell -NoProfile -Command "$inv=[System.Globalization.CultureInfo]::InvariantCulture; $ns=[System.Globalization.NumberStyles]::Float; $s=0; $t=3000000; $tb=0; if([double]::TryParse($env:PS_TB,$ns,$inv,[ref]$tb)){ $t=$tb*1000 }; if([double]::TryParse($env:PS_SB,$ns,$inv,[ref]$s) -and $s -gt 0 -and $s -le $t){ $t=[math]::Max(350000,$s*0.75) }; $safe=[math]::Floor((14.0*1048576.0*8.0)/60.0); $aB=24000; if($env:PS_HA -eq '1'){ if($env:PS_FA -eq '1'){ $aB=144000 } else { $ab=0; [void][double]::TryParse($env:PS_AB,$ns,$inv,[ref]$ab); $aB=[math]::Min(192000,[math]::Max(0,$ab))+24000 } }; $maxV=[math]::Max(350000,$safe-$aB); $capped='0'; if($t -gt $maxV){ $t=$maxV; $capped='1' }; $tk=[int][math]::Round($t/1000); $mk=[int][math]::Max($tk+120,[math]::Round($tk*1.12)); $bk=[int][math]::Max($tk*2,$mk*2); ''+$tk+[char]124+$mk+[char]124+$bk+[char]124+$capped" 2^>nul`) do (
    set "targetKbps=%%R"
    set "maxKbps=%%S"
    set "bufKbps=%%T"
    set "WAS_BR_CAPPED=%%U"
)
if not defined maxKbps set /a "maxKbps=targetKbps+120"
if not defined bufKbps set /a "bufKbps=targetKbps*2"
if "!WAS_BR_CAPPED!"=="1" echo   Capping video bitrate to !targetKbps!k to stay below 15 MB/min.
set "rateArgs=-b:v !targetKbps!k -maxrate !maxKbps!k -bufsize !bufKbps!k"

set "FILE_START_EPOCH=0"
for /f "usebackq delims=" %%T in (`powershell -NoProfile -Command "[int64][DateTimeOffset]::UtcNow.ToUnixTimeSeconds()" 2^>nul`) do set "FILE_START_EPOCH=%%T"

:: Instant container remux (-c:v copy) for non-MP4 videos already under 15 MB/min
set "REMUX_DONE=0"
if /I not "!ext!"==".mp4" if defined SRC_DUR (
    call :RemuxVideoToMp4
    if "!REMUX_DONE!"=="1" (
        set "ORIG_BASE=!nameOnly!"
        set "F_BASE=!nameOnly!"
        set "F_OUT_EXT=.mp4"
        set "SKIP_SIZE_GUARD=1"
        call :FinalizeOutput
        exit /b 0
    )
)

:: IMPORTANT: Never wrap scaleArg/scale1080/scale720/scale480 in if (...) because parentheses inside if(gte(...)) break cmd.exe parsing!
set scale1080=-vf "scale='if(gte(iw,ih),min(1920,iw),-2)':'if(lt(iw,ih),min(1920,ih),-2)':flags=fast_bilinear"
set scale720=-vf "scale='if(gte(iw,ih),min(1280,iw),-2)':'if(lt(iw,ih),min(1280,ih),-2)':flags=fast_bilinear"
set scale480=-vf "scale='if(gte(iw,ih),min(854,iw),-2)':'if(lt(iw,ih),min(854,ih),-2)':flags=fast_bilinear"
set "CFG_LONG_EDGE=!cfg_v_maxres!"
if "!cfg_v_maxres!"=="1080" set "CFG_LONG_EDGE=1920"
if "!cfg_v_maxres!"=="720" set "CFG_LONG_EDGE=1280"
if "!cfg_v_maxres!"=="480" set "CFG_LONG_EDGE=854"
set "scaleArg="
if "!CFG_LONG_EDGE!"=="0" goto :CV_AfterScale
set scaleArg=-vf "scale='if(gte(iw,ih),min(!CFG_LONG_EDGE!,iw),-2)':'if(lt(iw,ih),min(!CFG_LONG_EDGE!,ih),-2)':flags=fast_bilinear"
:CV_AfterScale
:: Smart downscaling: never starve 4K/1080p pixels under a tight < 15 MB/min bitrate cap
set "SMART_RES=!CFG_LONG_EDGE!"
set "PS_SW=!SRC_WIDTH!"
set "PS_SH=!SRC_HEIGHT!"
set "PS_SFPS=!SRC_FPS!"
set "PS_SK=!targetKbps!"
set "PS_CM=!CFG_LONG_EDGE!"
for /f "usebackq delims=" %%R in (`powershell -NoProfile -Command "$inv=[System.Globalization.CultureInfo]::InvariantCulture; $w=0; $h=0; $tk=1800; $cm=0; [void][int]::TryParse($env:PS_SW,[ref]$w); [void][int]::TryParse($env:PS_SH,[ref]$h); [void][int]::TryParse($env:PS_SK,[ref]$tk); [void][int]::TryParse($env:PS_CM,[ref]$cm); $fps=0.0; $fs=$env:PS_SFPS; if($fs -and $fs -match '^(\d+(?:\.\d+)?)/(\d+(?:\.\d+)?)$'){ $d=[double]$matches[2]; if($d -gt 0){ $fps=[double]$matches[1]/$d } } elseif($fs){ [void][double]::TryParse($fs,[System.Globalization.NumberStyles]::Float,$inv,[ref]$fps) }; $le=[math]::Max($w,$h); $sm=0; if($le -le 0){ if($tk -lt 750){ $sm=854 } elseif($tk -le 1600){ $sm=1280 } } elseif($tk -lt 750 -and $le -gt 854){ $sm=854 } elseif($le -gt 1280 -and ($tk -le 1600 -or ($fps -ge 50.0 -and $tk -le 1950))){ $sm=1280 } elseif($le -gt 1920 -and $tk -lt 4500){ $sm=1920 }; $out=$cm; if($sm -gt 0 -and ($cm -eq 0 -or $cm -gt $sm)){ $out=$sm }; '' + $out" 2^>nul`) do set "SMART_RES=%%R"
if "!SMART_RES!"=="1920" if not "!CFG_LONG_EDGE!"=="1920" (
    set "scaleArg=!scale1080!"
    echo   Smart downscale to 1080p for sharper quality under 15 MB/min.
)
if "!SMART_RES!"=="1280" if not "!CFG_LONG_EDGE!"=="1280" (
    set "scaleArg=!scale720!"
    echo   Smart downscale to 720p for sharper quality under 15 MB/min.
)
if "!SMART_RES!"=="854" if not "!CFG_LONG_EDGE!"=="854" (
    set "scaleArg=!scale480!"
    echo   Smart downscale to 480p for sharper quality under 15 MB/min.
)

:: Pre-flight 3x 2s random clip check (videos >= 45s) to pick winning recipe BEFORE full encode; post-check ALWAYS runs after!
call :SelectBestRecipeViaPrecheck

:: Skip CPU scaling completely when source video already fits within the effective target resolution
set "EFF_RES=!SMART_RES!"
if defined PICK_RES if not "!PICK_RES!"=="SKIP" set "EFF_RES=!PICK_RES!"
set "SKIP_SCALE=0"
set "GPU_TW=0"
set "GPU_TH=0"
set "PS_SW=!SRC_WIDTH!"
set "PS_SH=!SRC_HEIGHT!"
set "PS_ER=!EFF_RES!"
for /f "usebackq tokens=1,2,3 delims=|" %%S in (`powershell -NoProfile -Command "$w=0; $h=0; $er=0; [void][int]::TryParse($env:PS_SW,[ref]$w); [void][int]::TryParse($env:PS_SH,[ref]$h); [void][int]::TryParse($env:PS_ER,[ref]$er); $bar=[char]124; if($er -le 0){ '1'+$bar+'0'+$bar+'0'; exit }; if($w -le 0 -or $h -le 0){ '0'+$bar+'0'+$bar+'0'; exit }; $le=[math]::Max($w,$h); if($le -le $er){ '1'+$bar+'0'+$bar+'0'; exit }; $sc=[double]$er/[double]$le; $tw=[int][math]::Floor(($w*$sc)/2)*2; $th=[int][math]::Floor(($h*$sc)/2)*2; if($tw -lt 2){ $tw=2 }; if($th -lt 2){ $th=2 }; '0'+$bar+$tw+$bar+$th" 2^>nul`) do (
    set "SKIP_SCALE=%%S"
    set "GPU_TW=%%T"
    set "GPU_TH=%%U"
)
if "!SKIP_SCALE!"=="1" set "scaleArg="

:: Build best-effort zero-copy GPU decode+scale args (CUDA/QSV); falls back automatically to -hwaccel auto then CPU decode
set "GPU_HW_ARGS="
set "GPU_SCALE_ARG="
set "GPU_SCALE_ARG_ALT="
set "TRY_GPU_ZC=0"
echo !useEngine! | find /i "_nvenc" >nul
if not errorlevel 1 (
    set "GPU_HW_ARGS=-hwaccel cuda -hwaccel_output_format cuda"
    if not defined scaleArg (
        set "TRY_GPU_ZC=1"
    ) else if !GPU_TW! GTR 0 if !GPU_TH! GTR 0 (
        set "GPU_SCALE_ARG=-vf scale_cuda=!GPU_TW!:!GPU_TH!"
        set "TRY_GPU_ZC=1"
    )
)
echo !useEngine! | find /i "_qsv" >nul
if not errorlevel 1 (
    set "GPU_HW_ARGS=-hwaccel qsv -hwaccel_output_format qsv"
    if not defined scaleArg (
        set "TRY_GPU_ZC=1"
    ) else if !GPU_TW! GTR 0 if !GPU_TH! GTR 0 (
        set "GPU_SCALE_ARG=-vf vpp_qsv=w=!GPU_TW!:h=!GPU_TH!:format=nv12"
        set "GPU_SCALE_ARG_ALT=-vf scale_qsv=w=!GPU_TW!:h=!GPU_TH!:format=nv12"
        set "TRY_GPU_ZC=1"
    )
)

if "!forceAac!"=="1" (
    set "audioArg=-c:a aac -b:a 128k"
) else (
    set "audioArg=-c:a copy"
)

set "metaArg=-movflags +use_metadata_tags -metadata sc_converted=1"
if "!cfg_preserve_meta!"=="1" set "metaArg=-map_metadata 0 -map_chapters 0 -movflags +use_metadata_tags -metadata sc_converted=1"
set "USED_META_ARG=!metaArg!"

:: Pass 1: best-effort zero-copy GPU decode+resize+encode (CUDA/QSV) when supported
set "FF_RC=1"
if "!TRY_GPU_ZC!"=="1" (
    "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -stats -stats_period 1 !GPU_HW_ARGS! -fflags +genpts -i "!file!" !GPU_SCALE_ARG! !metaArg! -c:v !useEngine! !useSpeed! !rateArgs! !audioArg! "!tmpFile!"
    set "FF_RC=!errorlevel!"
)

:: Pass 1a: alternate QSV zero-copy scaler (scale_qsv) if vpp_qsv isn't supported on this driver/build
if not "!FF_RC!"=="0" if defined GPU_SCALE_ARG_ALT (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -stats -stats_period 1 !GPU_HW_ARGS! -fflags +genpts -i "!file!" !GPU_SCALE_ARG_ALT! !metaArg! -c:v !useEngine! !useSpeed! !rateArgs! !audioArg! "!tmpFile!"
    set "FF_RC=!errorlevel!"
)

:: Pass 1b: fallback to -hwaccel auto + fast multi-threaded CPU resize if zero-copy GPU pipeline isn't supported for this file/driver
if not "!FF_RC!"=="0" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    if "!TRY_GPU_ZC!"=="1" (
        set "VID_NOTICE=Zero-copy GPU -> hwaccel auto (!useEngine!)"
        echo   Note: GPU resize unavailable for this file - using multi-core fallback...
    )
    "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -stats -stats_period 1 -threads 0 -filter_threads 0 -hwaccel auto -fflags +genpts -i "!file!" !scaleArg! !metaArg! -c:v !useEngine! !useSpeed! !rateArgs! !audioArg! "!tmpFile!"
    set "FF_RC=!errorlevel!"
)

:: Pass 2: retry without GPU decode if this file's format isn't supported by hwaccel
if not "!FF_RC!"=="0" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    set "VID_NOTICE=hwaccel auto -> CPU decode (!useEngine!)"
    "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -stats -stats_period 1 -threads 0 -filter_threads 0 -fflags +genpts -i "!file!" !scaleArg! !metaArg! -c:v !useEngine! !useSpeed! !rateArgs! !audioArg! "!tmpFile!"
    set "FF_RC=!errorlevel!"
)

:: Pass 2b: retry with explicit even dimensions & compatible pixel format (fixes legacy msvideo1/pal8/rgb AVIs)
if not "!FF_RC!"=="0" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    call :SetSafeVf
    set "VID_NOTICE=Compatible pixel format (!useEngine!)"
    "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -stats -stats_period 1 -threads 0 -filter_threads 0 -fflags +genpts -i "!file!" !SAFE_VF! !metaArg! -c:v !useEngine! !useSpeed! !rateArgs! !audioArg! "!tmpFile!"
    set "FF_RC=!errorlevel!"
)

:: Pass 3: audio compatibility retry if copying audio failed
if not "!FF_RC!"=="0" if "!forceAac!"=="0" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    set "VID_NOTICE=Audio copy -> AAC 128k (!useEngine!)"
    echo   Trying compatible audio...
    "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -stats -stats_period 1 -threads 0 -filter_threads 0 -fflags +genpts -i "!file!" !scaleArg! !metaArg! -c:v !useEngine! !useSpeed! !rateArgs! -c:a aac -b:a 128k "!tmpFile!"
    set "FF_RC=!errorlevel!"
)

:: Pass 4: simpler metadata retry (still keeps all main tags, dates, and sc_converted=1)
if not "!FF_RC!"=="0" if "!cfg_preserve_meta!"=="1" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    set "VID_NOTICE=Full tags -> simpler tags (!useEngine!)"
    echo   Trying simpler tag copy...
    set "USED_META_ARG=-map_metadata 0 -movflags +use_metadata_tags -metadata sc_converted=1"
    "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -stats -stats_period 1 -threads 0 -filter_threads 0 -fflags +genpts -i "!file!" !scaleArg! !USED_META_ARG! -c:v !useEngine! !useSpeed! !rateArgs! -c:a aac -b:a 128k "!tmpFile!"
    set "FF_RC=!errorlevel!"
)

:: Pass 5: backup encoder (uses only encoders actually available in this FFmpeg build)
if not "!FF_RC!"=="0" if /I not "!useEngine!"=="libx265" if /I not "!useEngine!"=="libx264" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    set "PREV_ENG=!useEngine!"
    call :PickFallbackEncoder "!PREV_ENG!"
    if defined FB_ENC if /I not "!FB_ENC!"=="!PREV_ENG!" (
        set "useEngine=!FB_ENC!"
        set "useSpeed=!FB_SPD!"
        call :SetSafeVf
        set "FB_VF=!scaleArg!"
        if not defined FB_VF set "FB_VF=!SAFE_VF!"
        set "VID_NOTICE=!PREV_ENG! -> !useEngine! (fallback)"
        echo   [FALLBACK] !VID_NOTICE!
        set "USED_META_ARG=!metaArg!"
        "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -stats -stats_period 1 -threads 0 -filter_threads 0 -fflags +genpts -i "!file!" !FB_VF! !USED_META_ARG! -c:v !useEngine! !useSpeed! !rateArgs! -c:a aac -b:a 128k "!tmpFile!"
        set "FF_RC=!errorlevel!"
        if not "!FF_RC!"=="0" (
            if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
            set "FB_VF=!SAFE_VF!"
            "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -stats -stats_period 1 -threads 0 -filter_threads 0 -fflags +genpts -i "!file!" !FB_VF! !USED_META_ARG! -c:v !useEngine! !useSpeed! !rateArgs! -c:a aac -b:a 128k "!tmpFile!"
            set "FF_RC=!errorlevel!"
        )
        if not "!FF_RC!"=="0" if "!cfg_preserve_meta!"=="1" (
            if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
            set "USED_META_ARG=-map_metadata 0 -movflags +use_metadata_tags -metadata sc_converted=1"
            "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -stats -stats_period 1 -threads 0 -filter_threads 0 -fflags +genpts -i "!file!" !FB_VF! !USED_META_ARG! -c:v !useEngine! !useSpeed! !rateArgs! -c:a aac -b:a 128k "!tmpFile!"
            set "FF_RC=!errorlevel!"
        )
    )
)

:: Pass 6: last resort without optional metadata copy flags (still tags sc_converted=1)
if not "!FF_RC!"=="0" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    echo   Trying basic mode...
    call :SetSafeVf
    set "USED_META_ARG=-movflags +use_metadata_tags -metadata sc_converted=1"
    "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -stats -stats_period 1 -threads 0 -filter_threads 0 -fflags +genpts -i "!file!" !SAFE_VF! !USED_META_ARG! -c:v !useEngine! !useSpeed! !rateArgs! -c:a aac -b:a 128k "!tmpFile!"
    set "FF_RC=!errorlevel!"
)

if not "!FF_RC!"=="0" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    echo   Could not compress this file. Continuing with next file...
    >> "%ERR_LIST_FILE%" echo  - !fileName!: failed to convert
    >> "%ERR_LIST_FILE%" echo      Path: !file!
    set /a FAILED_COUNT+=1
    exit /b 1
)

:: Strict post-encode HOG/MINIHOG check: retry with stepped-down bitrate CPU encode if output >= 15 MB/min
call :CheckOutputHog
if "!OUT_STILL_HOG!"=="1" (
    echo   [RETRY] Output was still !OUT_MBMIN_TXT! MB/min ^(>= 15 MB/min^) - stepping down to !NEXT_KBPS!k...
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    set "targetKbps=!NEXT_KBPS!"
    set /a "maxKbps=targetKbps+100"
    set /a "bufKbps=targetKbps*2"
    set "rateArgs=-b:v !targetKbps!k -maxrate !maxKbps!k -bufsize !bufKbps!k"
    set "retryScale=!scale720!"
    if "!CFG_LONG_EDGE!"=="854" set "retryScale=!scale480!"
    if !targetKbps! LSS 750 set "retryScale=!scale480!"
    call :PickFallbackEncoder ""
    if defined FB_ENC (
        set "useEngine=!FB_ENC!"
        set "useSpeed=!FB_SPD!"
    )
    "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -stats -stats_period 1 -fflags +genpts -i "!file!" !retryScale! !USED_META_ARG! -c:v !useEngine! !useSpeed! !rateArgs! -c:a aac -b:a 128k "!tmpFile!"
    set "FF_RC=!errorlevel!"
    if "!FF_RC!"=="0" call :CheckOutputHog
    if not "!FF_RC!"=="0" set "OUT_STILL_HOG=1"
)
if "!OUT_STILL_HOG!"=="1" (
    echo   [RETRY] Trying rescue encode to guarantee under 15 MB/min...
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    if !targetKbps! GTR 1400 set "targetKbps=1400"
    set /a "maxKbps=targetKbps+100"
    set /a "bufKbps=targetKbps*2"
    set "rateArgs=-b:v !targetKbps!k -maxrate !maxKbps!k -bufsize !bufKbps!k"
    set "r2Cap=!scale720!"
    if "!CFG_LONG_EDGE!"=="854" set "r2Cap=!scale480!"
    set "rMeta=-movflags +use_metadata_tags -metadata sc_converted=1"
    if "!cfg_preserve_meta!"=="1" set "rMeta=-map_metadata 0 -movflags +use_metadata_tags -metadata sc_converted=1"
    "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -stats -stats_period 1 -fflags +genpts -i "!file!" !r2Cap! !rMeta! -c:v !useEngine! !useSpeed! !rateArgs! -c:a aac -b:a 128k "!tmpFile!"
    set "FF_RC=!errorlevel!"
    if "!FF_RC!"=="0" call :CheckOutputHog
    if not "!FF_RC!"=="0" set "OUT_STILL_HOG=1"
)
if "!OUT_STILL_HOG!"=="1" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    echo   [WARNING] Rejected output ^(still !OUT_MBMIN_TXT! MB/min, >= 15 MB/min^). Original left untouched.
    >> "%ERR_LIST_FILE%" echo  - !fileName!: STILL HOG/MINIHOG ^(!OUT_MBMIN_TXT! MB/min after retries, target !targetKbps!k^)
    >> "%ERR_LIST_FILE%" echo      Path: !file!
    set /a FAILED_COUNT+=1
    exit /b 1
)

:: Update measured encoding speed so future per-file ETAs reflect this PC
set "VID_METHOD=!useEngine!"
set "PS_FS=!FILE_START_EPOCH!"
set "PS_DUR=!SRC_DUR!"
set "PS_ET=!ENC_TOTAL_SEC!"
set "PS_EE=!ENC_ELAPSED_SEC!"
if not defined PS_FS set "PS_FS=0"
if not defined PS_ET set "PS_ET=0"
if not defined PS_EE set "PS_EE=0"
set "VID_ENC_TXT="
set "VID_SPD_TXT="
for /f "usebackq tokens=1,2,3,4,5 delims=|" %%T in (`powershell -NoProfile -Command "$inv=[System.Globalization.CultureInfo]::InvariantCulture; $ns=[System.Globalization.NumberStyles]::Float; $now=[int64][DateTimeOffset]::UtcNow.ToUnixTimeSeconds(); $fs=[int64]$env:PS_FS; $el=0; if($fs -gt 0){ $el=[math]::Max(1, $now - $fs) }; $d=0; [void][double]::TryParse($env:PS_DUR,$ns,$inv,[ref]$d); $dInt=[int64][math]::Round($d); $et=[int64]$env:PS_ET; $ee=[int64]$env:PS_EE; if($dInt -ge 15 -and $el -ge 2){ $et += $dInt; $ee += $el }; $fmt=''; if($el -ge 3600){ $fmt=('{0}h {1:00}m' -f [int][math]::Floor($el/3600), [int][math]::Floor(($el%%3600)/60)) } elseif($el -ge 60){ $fmt=('{0}m {1:00}s' -f [int][math]::Floor($el/60), ($el%%60)) } else { $fmt=('{0}s' -f $el) }; $spd=if($d -gt 0 -and $el -gt 0){ ('{0:N1}x' -f ($d/$el)) } else { 'n/a' }; '' + $et + [char]124 + $ee + [char]124 + $fmt + [char]124 + $spd + [char]124 + $now" 2^>nul`) do (
    set "ENC_TOTAL_SEC=%%T"
    set "ENC_ELAPSED_SEC=%%U"
    set "VID_ENC_TXT=%%V"
    set "VID_SPD_TXT=%%W"
    set "ENC_DONE_EPOCH=%%X"
)

:: Safety check: verify converted video duration before replacing/keeping output (tolerance: max 2s or 2%)
if defined SRC_DUR (
    call :CheckOutputDuration
    if "!OUT_TRUNCATED!"=="1" (
        if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
        echo   [WARNING] Deleted converted file ^(shorter than original: !OUT_DUR_TXT! vs !ORIG_DUR_TXT!^). Kept original.
        >> "%ERR_LIST_FILE%" echo  - !fileName!: kept original ^(output shorter: !OUT_DUR_TXT! vs !ORIG_DUR_TXT!^)
        >> "%ERR_LIST_FILE%" echo      Path: !file!
        set "OUT_SIZE=!origSize!"
        set /a TRUNCATED_COUNT+=1
        set /a KEPT_COUNT+=1
        exit /b 0
    )
)

:: Quality assurance check: target SSIM >= 0.85 (triggers 720p rescue); accepts >= 0.80 only if necessary after rescue
call :CheckOutputQuality
if "!OUT_SSIM_TIER!"=="LOW" goto :CV_DoQualityRescue
if "!OUT_SSIM_TIER!"=="FALLBACK" goto :CV_DoQualityRescue
goto :CV_AfterQualityCheck
:CV_DoQualityRescue
set "qLbl=720p"
if "!CFG_LONG_EDGE!"=="854" set "qLbl=480p"
echo   [QUALITY] Quality below 0.85 ^(SSIM !OUT_SSIM_TXT!^) - rescuing at !qLbl! for best quality at same low size...
set "bestTmp=!outdir!\.tmp_best_!RANDOM!_!RANDOM!.mp4"
copy /Y "!tmpFile!" "!bestTmp!" >nul 2>&1
set "BEST_SSIM=!OUT_SSIM_VAL!"
set "BEST_SSIM_TXT=!OUT_SSIM_TXT!"
set "BEST_TIER=!OUT_SSIM_TIER!"
call :PickFallbackEncoder ""
set "qEng=!useEngine!"
set "qSpd1=!useSpeed!"
set "qSpd2=!useSpeed!"
if defined FB_ENC (
    set "qEng=!FB_ENC!"
    if "!FB_IS_CPU!"=="1" (
        set "qSpd1=-preset fast -threads 0"
        set "qSpd2=-preset medium -threads 0"
    ) else (
        set "qSpd1=!FB_SPD!"
        set "qSpd2=!FB_SPD!"
    )
)
set "qMeta=!USED_META_ARG!"
if not defined qMeta set "qMeta=-movflags +use_metadata_tags -metadata sc_converted=1"
:: Rescue pass 1: 720p (or 480p if preset capped at 480p) at the exact same capped bitrate
if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
set "qScale=!scale720!"
if "!CFG_LONG_EDGE!"=="854" set "qScale=!scale480!"
"!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -stats -stats_period 1 -fflags +genpts -i "!file!" !qScale! !qMeta! -c:v !qEng! !qSpd1! !rateArgs! -c:a aac -b:a 128k "!tmpFile!"
if "!errorlevel!"=="0" if exist "!tmpFile!" call :TryAcceptQualityCandidate
:: Rescue pass 2: slower 720p/480p medium preset (CPU) or retry ONLY if still strictly below 0.80
if "!BEST_TIER!"=="LOW" (
    echo   [QUALITY] Still below 0.80 - retrying !qLbl! for maximum quality per bit...
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -stats -stats_period 1 -fflags +genpts -i "!file!" !qScale! !qMeta! -c:v !qEng! !qSpd2! !rateArgs! -c:a aac -b:a 128k "!tmpFile!"
    if "!errorlevel!"=="0" if exist "!tmpFile!" call :TryAcceptQualityCandidate
)
if "!BEST_TIER!"=="LOW" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    if exist "!bestTmp!" del /f /q "!bestTmp!" >nul 2>&1
    echo   [WARNING] Rejected low-quality output ^(SSIM !BEST_SSIM_TXT! ^< 0.80 even at !qLbl!^). Original left untouched.
    >> "%ERR_LIST_FILE%" echo  - !fileName!: LOW QUALITY ^(SSIM !BEST_SSIM_TXT! ^< 0.80 even at !qLbl!, target !targetKbps!k^) - original untouched
    >> "%ERR_LIST_FILE%" echo      Path: !file!
    set /a FAILED_COUNT+=1
    exit /b 1
)
if "!BEST_TIER!"=="FALLBACK" (
    echo   [QUALITY] Accepted at fallback quality ^(SSIM !BEST_SSIM_TXT! ^>= 0.80 minimum^).
    >> "%ERR_LIST_FILE%" echo  - !fileName!: ACCEPTED AT FALLBACK QUALITY ^(SSIM !BEST_SSIM_TXT! ^>= 0.80 minimum, target !targetKbps!k^)
)
if exist "!bestTmp!" (
    move /Y "!bestTmp!" "!tmpFile!" >nul 2>&1
)
:CV_AfterQualityCheck

set "ORIG_BASE=!nameOnly!"
set "F_BASE=!nameOnly!"
set "F_OUT_EXT=.mp4"
set "SKIP_SIZE_GUARD=0"
call :FinalizeOutput
set "PS_FS_TOT=!FILE_START_EPOCH!"
set "PS_OSZ=!origSize!"
set "PS_NSZ=!OUT_SIZE!"
if not defined PS_FS_TOT set "PS_FS_TOT=0"
if not defined PS_OSZ set "PS_OSZ=0"
if not defined PS_NSZ set "PS_NSZ=0"
for /f "usebackq tokens=1,2 delims=|" %%P in (`powershell -NoProfile -Command "$now=[int64][DateTimeOffset]::UtcNow.ToUnixTimeSeconds(); $fs=[int64]$env:PS_FS_TOT; $el=if($fs -gt 0){[math]::Max(1,$now-$fs)}else{0}; $tFmt=if($el -ge 3600){'{0}h {1:00}m' -f [int][math]::Floor($el/3600),[int][math]::Floor(($el%%3600)/60)}elseif($el -ge 60){'{0}m {1:00}s' -f [int][math]::Floor($el/60),($el%%60)}else{'{0}s' -f $el}; $o=[double]$env:PS_OSZ; $n=[double]$env:PS_NSZ; $sz=if($o -gt 0){'{0:N2} MB -> {1:N2} MB (Saved {2:N2} MB, {3}%%)' -f ($o/1MB),($n/1MB),(($o-$n)/1MB),[math]::Round((($o-$n)*100.0)/$o,1)}else{'n/a'}; $tFmt+[char]124+$sz" 2^>nul`) do (
    echo   Summary: !VID_METHOD!  ^|  Total: %%P ^(encode !VID_ENC_TXT! • !VID_SPD_TXT!^)
    echo   Size: %%Q
)
if defined VID_NOTICE (
    echo   Note: !VID_NOTICE!
    >> "%ERR_LIST_FILE%.notes" echo  - !fileName!: !VID_NOTICE!
)
exit /b 0

:: Evaluates tmpFile candidate for quality rescue (must be < origSize, < 15 MB/min, valid duration, and higher SSIM)
:TryAcceptQualityCandidate
call :CheckOutputHog
if "!OUT_STILL_HOG!"=="1" exit /b 0
set "candBytes=0"
for %%S in ("!tmpFile!") do set "candBytes=%%~zS"
set "sCand=00000000000000000000!candBytes!"
set "sOrigQ=00000000000000000000!origSize!"
set "sCand=!sCand:~-20!"
set "sOrigQ=!sOrigQ:~-20!"
if "!sCand!" GEQ "!sOrigQ!" exit /b 0
if defined SRC_DUR (
    call :CheckOutputDuration
    if "!OUT_TRUNCATED!"=="1" exit /b 0
)
call :CheckOutputQuality
if "!OUT_SSIM_VAL!"=="-1" exit /b 0
set "PS_CS=!OUT_SSIM_VAL!"
set "PS_BS=!BEST_SSIM!"
set "IS_BETTER=0"
for /f "usebackq delims=" %%B in (`powershell -NoProfile -Command "$inv=[System.Globalization.CultureInfo]::InvariantCulture; $c=-1; $b=-1; [void][double]::TryParse($env:PS_CS,[System.Globalization.NumberStyles]::Float,$inv,[ref]$c); [void][double]::TryParse($env:PS_BS,[System.Globalization.NumberStyles]::Float,$inv,[ref]$b); if($c -gt $b){ '1' } else { '0' }" 2^>nul`) do set "IS_BETTER=%%B"
if "!IS_BETTER!"=="1" (
    set "BEST_SSIM=!OUT_SSIM_VAL!"
    set "BEST_SSIM_TXT=!OUT_SSIM_TXT!"
    set "BEST_TIER=!OUT_SSIM_TIER!"
    copy /Y "!tmpFile!" "!bestTmp!" >nul 2>&1
)
exit /b 0

:: Instant container remux (-c:v copy) for non-MP4 videos already under 15 MB/min
:RemuxVideoToMp4
set "REMUX_DONE=0"
if not defined SRC_DUR exit /b 0
set "PS_RM_SZ=!origSize!"
set "PS_RM_D=!SRC_DUR!"
set "RM_ELIG=0"
for /f "usebackq delims=" %%M in (`powershell -NoProfile -Command "$inv=[System.Globalization.CultureInfo]::InvariantCulture; $ns=[System.Globalization.NumberStyles]::Float; $b=0.0; $d=0.0; [void][double]::TryParse($env:PS_RM_SZ,$ns,$inv,[ref]$b); [void][double]::TryParse($env:PS_RM_D,$ns,$inv,[ref]$d); if($b -gt 0 -and $d -gt 0 -and (($b/1048576.0)/($d/60.0)) -lt 15.0){ '1' } else { '0' }" 2^>nul`) do set "RM_ELIG=%%M"
if not "!RM_ELIG!"=="1" exit /b 0

echo   Already small (^< 15 MB/min^) - instant remux to MP4...
set "rmMeta=-movflags +use_metadata_tags -metadata sc_converted=1"
if "!cfg_preserve_meta!"=="1" set "rmMeta=-map_metadata 0 -map_chapters 0 -movflags +use_metadata_tags -metadata sc_converted=1"
if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
"!FFMPEG_EXE!" -y -hide_banner -loglevel error -fflags +genpts -i "!file!" !rmMeta! -movflags +faststart -c:v copy -c:a copy "!tmpFile!"
set "RM_RC=!errorlevel!"
if not "!RM_RC!"=="0" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    set "rmMeta2=-movflags +use_metadata_tags -metadata sc_converted=1"
    if "!cfg_preserve_meta!"=="1" set "rmMeta2=-map_metadata 0 -movflags +use_metadata_tags -metadata sc_converted=1"
    "!FFMPEG_EXE!" -y -hide_banner -loglevel error -fflags +genpts -i "!file!" !rmMeta2! -movflags +faststart -c:v copy -c:a aac -b:a 128k "!tmpFile!"
    set "RM_RC=!errorlevel!"
)
if not "!RM_RC!"=="0" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    exit /b 0
)
if not exist "!tmpFile!" exit /b 0
call :CheckOutputDuration
if "!OUT_TRUNCATED!"=="1" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    exit /b 0
)
call :CheckOutputHog
if "!OUT_STILL_HOG!"=="1" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    exit /b 0
)
echo   Instant remuxed to MP4 ^(!OUT_MBMIN_TXT! MB/min, zero quality loss^).
set "REMUX_DONE=1"
exit /b 0

:: Pre-flight 3x 2s stratified-random clip check (videos >= 45s) matching Android selectBestRecipeViaPrecheck.
:: Keeps fast GPU encoder first (including NVIDIA p2 rescue) before ever falling back to CPU; post-check ALWAYS runs after!
:SelectBestRecipeViaPrecheck
if not defined SRC_DUR exit /b 0
set "PS_PRE_DUR=!SRC_DUR!"
set "PRE_ELIG=0"
for /f "usebackq delims=" %%E in (`powershell -NoProfile -Command "$inv=[System.Globalization.CultureInfo]::InvariantCulture; $d=0; if([double]::TryParse($env:PS_PRE_DUR,[System.Globalization.NumberStyles]::Float,$inv,[ref]$d) -and $d -ge 45.0){ '1' } else { '0' }" 2^>nul`) do set "PRE_ELIG=%%E"
if not "!PRE_ELIG!"=="1" exit /b 0

echo   Testing...
set "PS_PRE_SRC=!file!"
set "PS_PRE_OUT=!outdir!"
set "PS_PRE_FF=!FFMPEG_EXE!"
set "PS_PRE_FP=!FFPROBE_EXE!"
set "PS_PRE_ENG=!useEngine!"
set "PS_PRE_SPD=!useSpeed!"
set "PS_PRE_RES=!SMART_RES!"
set "PS_PRE_TK=!targetKbps!"
set "PS_PRE_CODEC=!cfg_v_codec!"
set "PS_PRE_SW=!SRC_WIDTH!"
set "PS_PRE_SH=!SRC_HEIGHT!"
set "PS_PRE_HA=!SRC_HAS_AUDIO!"
set "PS_PRE_FA=!forceAac!"
set "PS_PRE_AB=!SRC_ABPS!"
call :PickFallbackEncoder ""
set "PS_PRE_FB_ENC=!FB_ENC!"
set "PS_PRE_FB_SPD=!FB_SPD!"
set "PS_PRE_FB_CPU=!FB_IS_CPU!"
if not defined PS_PRE_FB_ENC (
    set "PS_PRE_FB_ENC=!useEngine!"
    set "PS_PRE_FB_SPD=!useSpeed!"
    set "PS_PRE_FB_CPU=0"
)
set "PS_PRE_TAG=!RANDOM!_!RANDOM!"

set "PICK_ENG="
set "PICK_SPD="
set "PICK_RES="
set "PICK_TK="
set "PICK_MK="
set "PICK_BK="
set "PICK_MSG="

for /f "usebackq tokens=1,2,3,4,5,6,7 delims=|" %%A in (`powershell -NoProfile -Command "$inv=[System.Globalization.CultureInfo]::InvariantCulture; $ns=[System.Globalization.NumberStyles]::Float; $q=[char]34; $sq=[char]39; $bar=[char]124; $d=0.0; if(-not [double]::TryParse($env:PS_PRE_DUR,$ns,$inv,[ref]$d) -or $d -lt 45.0){ 'SKIP'; exit }; $sw=0; $sh=0; $res0=0; $tk0=1500; [void][int]::TryParse($env:PS_PRE_SW,[ref]$sw); [void][int]::TryParse($env:PS_PRE_SH,[ref]$sh); [void][int]::TryParse($env:PS_PRE_RES,[ref]$res0); [void][int]::TryParse($env:PS_PRE_TK,[ref]$tk0); if($tk0 -lt 350){ $tk0=350 }; $aB=24000.0; if($env:PS_PRE_HA -eq '1'){ if($env:PS_PRE_FA -eq '1'){ $aB=144000.0 } else { $ab=0.0; [void][double]::TryParse($env:PS_PRE_AB,$ns,$inv,[ref]$ab); $aB=[math]::Min(192000.0,[math]::Max(0.0,$ab))+24000.0 } }; $aMb=($aB*60.0/8.0)/1048576.0; $clip=2.0; $maxEnd=[math]::Max(0.5,$d-$clip-0.5); $rng=New-Object System.Random; $bnds=@(@($d*0.10,$d*0.35-$clip),@($d*0.40,$d*0.65-$clip),@($d*0.70,$d*0.90-$clip)); $offs=@(); foreach($b in $bnds){ $lo=[math]::Max(0.2,[math]::Min($maxEnd,$b[0])); $hi=[math]::Max($lo,[math]::Min($maxEnd,$b[1])); $offs+=($lo+$rng.NextDouble()*[math]::Max(0.0,$hi-$lo)) }; $cpuEng=$env:PS_PRE_FB_ENC; $cpuSpd=$env:PS_PRE_FB_SPD; $cpuSlowSpd=$cpuSpd; if($env:PS_PRE_FB_CPU -eq '1'){ $cpuSlowSpd='-preset fast -threads 0' }; $el=$env:PS_PRE_ENG.ToLowerInvariant(); $isNv=$el.EndsWith('_nvenc'); $isGpu=($isNv -or $el.EndsWith('_qsv') -or $el.EndsWith('_amf')); function GetDim($p){ if($env:PS_PRE_FP -and (Test-Path -LiteralPath $env:PS_PRE_FP)){ $si=New-Object System.Diagnostics.ProcessStartInfo; $si.FileName=$env:PS_PRE_FP; $si.RedirectStandardOutput=$true; $si.UseShellExecute=$false; $si.CreateNoWindow=$true; $si.Arguments='-v error -select_streams v:0 -show_entries stream=width,height -of csv=p=0 '+$q+$p+$q; try{ $pr=[System.Diagnostics.Process]::Start($si); $o=$pr.StandardOutput.ReadToEnd(); $pr.WaitForExit(); if($o -match '(\d{2,5}),(\d{2,5})'){ return @([int]$matches[1],[int]$matches[2]) } }catch{} }; $si=New-Object System.Diagnostics.ProcessStartInfo; $si.FileName=$env:PS_PRE_FF; $si.RedirectStandardError=$true; $si.UseShellExecute=$false; $si.CreateNoWindow=$true; $si.Arguments='-hide_banner -i '+$q+$p+$q; try{ $pr=[System.Diagnostics.Process]::Start($si); $o=$pr.StandardError.ReadToEnd(); $pr.WaitForExit(); if($o -match 'Video:.*?(\d{2,5})x(\d{2,5})'){ return @([int]$matches[1],[int]$matches[2]) } }catch{}; return @($sw,$sh) }; function EvalRec($eng,$spd,$res,$tk){ $mk=[int][math]::Max($tk+120,[math]::Round($tk*1.12)); $bk=[int][math]::Max($tk*2,$mk*2); $sc=''; $needSc=($res -gt 0 -and ($sw -le 0 -or $sh -le 0 -or [math]::Max($sw,$sh) -gt $res)); if($needSc){ $sc=' -vf '+$q+'scale='+$sq+'if(gte(iw,ih),min('+$res+',iw),-2)'+$sq+':'+$sq+'if(lt(iw,ih),min('+$res+',ih),-2)'+$sq+':flags=fast_bilinear'+$q }; $tot=0L; $cnt=0; $ssum=0.0; $scnt=0; $rw=0; $rh=0; for($i=0;$i -lt $offs.Count;$i++){ $ss=$offs[$i].ToString('0.00',$inv); $co=Join-Path $env:PS_PRE_OUT ('.tmp_pre_'+$env:PS_PRE_TAG+'_'+$i+'.mp4'); try{ $okEnc=$false; foreach($hw in @('-hwaccel auto ','')){ $si=New-Object System.Diagnostics.ProcessStartInfo; $si.FileName=$env:PS_PRE_FF; $si.RedirectStandardError=$true; $si.UseShellExecute=$false; $si.CreateNoWindow=$true; $si.Arguments='-y -hide_banner -loglevel error -threads 0 '+$hw+'-ss '+$ss+' -t 2.0 -i '+$q+$env:PS_PRE_SRC+$q+$sc+' -an -sn -c:v '+$eng+' '+$spd+' -b:v '+$tk+'k -maxrate '+$mk+'k -bufsize '+$bk+'k '+$q+$co+$q; $pr=[System.Diagnostics.Process]::Start($si); [void]$pr.StandardError.ReadToEnd(); $pr.WaitForExit(); if($pr.ExitCode -eq 0 -and (Test-Path -LiteralPath $co) -and (Get-Item -LiteralPath $co).Length -gt 0){ $okEnc=$true; break } elseif(Test-Path -LiteralPath $co){ Remove-Item -LiteralPath $co -Force -ErrorAction SilentlyContinue } }; if(-not $okEnc){ return @{ok=$false} }; $sz=(Get-Item -LiteralPath $co).Length; $tot+=$sz; $cnt++; if($rw -le 0 -or $rh -le 0){ $dm=GetDim $co; $rw=[int]$dm[0]; $rh=[int]$dm[1] }; if($rw -gt 0 -and $rh -gt 0){ $flt='[0:v]fps=5,scale='+$rw+':'+$rh+':flags=fast_bilinear,format=yuv420p,setsar=1,setpts=PTS-STARTPTS[ref];[1:v]fps=5,format=yuv420p,setsar=1,setpts=PTS-STARTPTS[dist];[ref][dist]ssim'; $sv=-1.0; foreach($hw in @('-hwaccel auto ','')){ if($sv -ge 0){ break }; $s2=New-Object System.Diagnostics.ProcessStartInfo; $s2.FileName=$env:PS_PRE_FF; $s2.RedirectStandardError=$true; $s2.UseShellExecute=$false; $s2.CreateNoWindow=$true; $s2.Arguments='-hide_banner -loglevel info -threads 0 '+$hw+'-ss '+$ss+' -t 2.0 -i '+$q+$env:PS_PRE_SRC+$q+' '+$hw+'-i '+$q+$co+$q+' -an -sn -lavfi '+$q+$flt+$q+' -f null -'; $p2=[System.Diagnostics.Process]::Start($s2); $err=$p2.StandardError.ReadToEnd(); $p2.WaitForExit(); $ms=[regex]::Matches($err,'All:([0-9]+(?:\.[0-9]+)?)'); if($ms.Count -gt 0){ $v=[double]::Parse($ms[$ms.Count-1].Groups[1].Value,$inv); if($v -ge 0 -and $v -le 1){ $sv=$v } } }; if($sv -ge 0){ $ssum+=$sv; $scnt++ } } }catch{ return @{ok=$false} }finally{ if(Test-Path -LiteralPath $co){ Remove-Item -LiteralPath $co -Force -ErrorAction SilentlyContinue } } }; if($cnt -le 0){ return @{ok=$false} }; $mb=(($tot/1048576.0)/(($cnt*$clip)/60.0))+$aMb; $av=-1.0; if($scnt -gt 0){ $av=$ssum/$scnt }; return @{ok=$true;eng=$eng;spd=$spd;res=$res;tk=$tk;mk=$mk;bk=$bk;mb=$mb;ssim=$av} }; function FmtOut($r){ $rl='Original'; if($r.res -gt 0){ if($r.res -le 854){ $rl='480p' } elseif($r.res -le 1280){ $rl='720p' } else { $rl='1080p' } }; $sl=''; if($r.ssim -ge 0){ $sl=', SSIM '+$r.ssim.ToString('0.00',$inv) }; $spO=$r.spd; if([string]::IsNullOrWhiteSpace($spO)){ $spO='NONE' }; $msg='Picked '+$rl+' '+$r.tk+'k (est. '+$r.mb.ToString('0.0',$inv)+' MB/min'+$sl+') - encoding once...'; $r.eng+$bar+$spO+$bar+$r.res+$bar+$r.tk+$bar+$r.mk+$bar+$r.bk+$bar+$msg }; $tested=@(); $r1=EvalRec $env:PS_PRE_ENG $env:PS_PRE_SPD $res0 $tk0; if($r1.ok -and $r1.mb -lt 15.0 -and ($r1.ssim -lt 0 -or $r1.ssim -ge 0.85)){ FmtOut $r1; exit }; if($r1.ok){ $tested+=$r1 }; $stepTk=$tk0; if($r1.ok -and $r1.mb -ge 15.0){ $stepTk=[int][math]::Max(350,[math]::Min([math]::Round($tk0*0.78),[math]::Round($tk0*(12.0/$r1.mb)))); $cap=1280; if($stepTk -lt 750){ $cap=854 }; $r2Res=$res0; if($res0 -eq 0 -or $res0 -gt $cap){ $r2Res=$cap }; $r2Eng=$cpuEng; $r2Spd=$cpuSpd; if($isGpu){ $r2Eng=$env:PS_PRE_ENG; $r2Spd=$env:PS_PRE_SPD }; $r2=EvalRec $r2Eng $r2Spd $r2Res $stepTk; if($r2.ok){ if($r2.mb -lt 15.0 -and ($r2.ssim -lt 0 -or $r2.ssim -ge 0.85)){ FmtOut $r2; exit }; $tested+=$r2 } } elseif($r1.ok -and $r1.ssim -ge 0 -and $r1.ssim -lt 0.85){ $r3Res=$res0; if($res0 -eq 0 -or $res0 -gt 1280){ $r3Res=1280 }; $r3Spd=$env:PS_PRE_SPD; if($isNv -and $r3Spd -match '\bp1\b'){ $r3Spd='-preset p2' }; if($r3Res -ne $res0 -or $r3Spd -ne $env:PS_PRE_SPD){ $r3=EvalRec $env:PS_PRE_ENG $r3Spd $r3Res $tk0; if($r3.ok){ if($r3.mb -lt 15.0 -and ($r3.ssim -lt 0 -or $r3.ssim -ge 0.85)){ FmtOut $r3; exit }; $tested+=$r3 } } }; $altRes=$res0; if($res0 -eq 0 -or $res0 -gt 1280){ $altRes=1280 }; $r4=EvalRec $cpuEng $cpuSlowSpd $altRes $stepTk; if($r4.ok){ if($r4.mb -lt 15.0 -and ($r4.ssim -lt 0 -or $r4.ssim -ge 0.85)){ FmtOut $r4; exit }; $tested+=$r4 }; if($tested.Count -le 0){ 'SKIP'; exit }; $bestU=$null; $lowS=$tested[0]; foreach($c in $tested){ if($c.mb -lt $lowS.mb){ $lowS=$c }; if($c.mb -lt 15.0){ if($null -eq $bestU -or $c.ssim -gt $bestU.ssim){ $bestU=$c } } }; if($null -ne $bestU){ FmtOut $bestU } else { FmtOut $lowS }" 2^>nul`) do (
    set "PICK_ENG=%%A"
    set "PICK_SPD=%%B"
    set "PICK_RES=%%C"
    set "PICK_TK=%%D"
    set "PICK_MK=%%E"
    set "PICK_BK=%%F"
    set "PICK_MSG=%%G"
)

if not defined PICK_ENG exit /b 0
if /I "!PICK_ENG!"=="SKIP" exit /b 0
if not defined PICK_TK exit /b 0
if /I "!PICK_SPD!"=="NONE" set "PICK_SPD="

set "useEngine=!PICK_ENG!"
set "useSpeed=!PICK_SPD!"
set "targetKbps=!PICK_TK!"
set "maxKbps=!PICK_MK!"
set "bufKbps=!PICK_BK!"
set "rateArgs=-b:v !targetKbps!k -maxrate !maxKbps!k -bufsize !bufKbps!k"
if "!PICK_RES!"=="1920" set "scaleArg=!scale1080!"
if "!PICK_RES!"=="1280" set "scaleArg=!scale720!"
if "!PICK_RES!"=="854" set "scaleArg=!scale480!"
if defined PICK_MSG echo   !PICK_MSG!
exit /b 0

:: Fast sampled SSIM quality check (2x 1s clips scaled to output size; never rejects if unmeasurable)
:CheckOutputQuality
set "OUT_SSIM_TIER=GOOD"
set "OUT_SSIM_VAL=-1"
set "OUT_SSIM_TXT=n/a"
if not exist "!tmpFile!" exit /b 0
if not defined SRC_DUR exit /b 0
set "OUT_W=0"
set "OUT_H=0"
if exist "%PROBE_FILE%" del /f /q "%PROBE_FILE%" >nul 2>&1
if defined FFPROBE_EXE (
    "!FFPROBE_EXE!" -v error -select_streams v:0 -show_entries stream=width,height -of csv=p=0 "!tmpFile!" > "%PROBE_FILE%" 2>nul
    if exist "%PROBE_FILE%" (
        for /f "usebackq tokens=1,2 delims=," %%W in ("%PROBE_FILE%") do (
            if "!OUT_W!"=="0" set "OUT_W=%%W"
            if "!OUT_H!"=="0" set "OUT_H=%%X"
        )
    )
) else (
    "!FFMPEG_EXE!" -hide_banner -i "!tmpFile!" > "%PROBE_FILE%" 2>&1
    set "PS_PROBE=%PROBE_FILE%"
    for /f "usebackq tokens=1,2 delims=|" %%W in (`powershell -NoProfile -Command "$txt=''; try{ $txt=Get-Content -LiteralPath $env:PS_PROBE -Raw -Encoding UTF8 }catch{}; if($txt -match 'Video:.*?(\d{2,5})x(\d{2,5})'){ $matches[1] + [char]124 + $matches[2] } else { '0|0' }" 2^>nul`) do (
        set "OUT_W=%%W"
        set "OUT_H=%%X"
    )
)
if not defined OUT_W exit /b 0
if not defined OUT_H exit /b 0
if "!OUT_W!"=="0" exit /b 0
if "!OUT_H!"=="0" exit /b 0
set "PS_QSRC=!file!"
set "PS_QOUT=!tmpFile!"
set "PS_QFF=!FFMPEG_EXE!"
set "PS_QDUR=!SRC_DUR!"
set "PS_QOW=!OUT_W!"
set "PS_QOH=!OUT_H!"
for /f "usebackq tokens=1,2,3 delims=|" %%Q in (`powershell -NoProfile -Command "$inv=[System.Globalization.CultureInfo]::InvariantCulture; $d=0; [void][double]::TryParse($env:PS_QDUR,[System.Globalization.NumberStyles]::Float,$inv,[ref]$d); if($d -lt 3.0){ 'GOOD|-1|n/a'; exit }; $clip=1.0; $offs=@(); if($d -lt 12.0){ $offs+=([math]::Max(0.2,($d-$clip)*0.5)) } else { $offs+=([math]::Max(0.2,($d-$clip)*0.50)); $offs+=([math]::Max(0.2,$d*0.25)) }; $flt='[0:v]fps=5,scale=' + $env:PS_QOW + ':' + $env:PS_QOH + ':flags=fast_bilinear,format=yuv420p,setsar=1,setpts=PTS-STARTPTS[ref];[1:v]fps=5,format=yuv420p,setsar=1,setpts=PTS-STARTPTS[dist];[ref][dist]ssim'; $sum=0.0; $cnt=0; $idx=0; foreach($o in $offs){ $ss=$o.ToString('0.00',$inv); $sv=-1.0; foreach($hw in @('-hwaccel auto ','')){ if($sv -ge 0){ break }; $pInfo=New-Object System.Diagnostics.ProcessStartInfo; $pInfo.FileName=$env:PS_QFF; $pInfo.RedirectStandardError=$true; $pInfo.UseShellExecute=$false; $pInfo.CreateNoWindow=$true; $pInfo.Arguments='-hide_banner -loglevel info -threads 0 ' + $hw + '-ss ' + $ss + ' -t 1.0 -i ' + [char]34 + $env:PS_QSRC + [char]34 + ' ' + $hw + '-ss ' + $ss + ' -t 1.0 -i ' + [char]34 + $env:PS_QOUT + [char]34 + ' -an -sn -lavfi ' + [char]34 + $flt + [char]34 + ' -f null -'; try{ $p=[System.Diagnostics.Process]::Start($pInfo); $err=$p.StandardError.ReadToEnd(); $p.WaitForExit(); $ms=[regex]::Matches($err,'All:([0-9]+(?:\.[0-9]+)?)'); if($ms.Count -gt 0){ $v=[double]::Parse($ms[$ms.Count-1].Groups[1].Value,$inv); if($v -ge 0 -and $v -le 1){ $sv=$v } } }catch{} }; if($sv -ge 0){ $sum+=$sv; $cnt++; if($idx -eq 0 -and $sv -ge 0.88){ break } }; $idx++ }; if($cnt -le 0){ 'GOOD|-1|n/a' } else { $avg=$sum/$cnt; $tier='LOW'; if($avg -ge 0.85){ $tier='GOOD' } elseif($avg -ge 0.80){ $tier='FALLBACK' }; $tier + [char]124 + $avg.ToString('0.000',$inv) + [char]124 + $avg.ToString('0.00',$inv) }" 2^>nul`) do (
    set "OUT_SSIM_TIER=%%Q"
    set "OUT_SSIM_VAL=%%R"
    set "OUT_SSIM_TXT=%%S"
)
exit /b 0

:: Checks whether tmpFile video output still exceeds 15.0 MB/min (HOG/MINIHOG)
:CheckOutputHog
set "OUT_STILL_HOG=0"
set "OUT_MBMIN_TXT=0.0"
set "NEXT_KBPS=1200"
if not exist "!tmpFile!" (
    set "OUT_STILL_HOG=1"
    exit /b 0
)
set "tmpOutBytes=0"
for %%S in ("!tmpFile!") do set "tmpOutBytes=%%~zS"
set "PS_TB2=!tmpOutBytes!"
set "PS_OD2=!SRC_DUR!"
set "PS_TK2=!targetKbps!"
for /f "usebackq tokens=1,2,3 delims=|" %%H in (`powershell -NoProfile -Command "$inv=[System.Globalization.CultureInfo]::InvariantCulture; $ns=[System.Globalization.NumberStyles]::Float; $b=0; $d=0; $tk=1500; [void][double]::TryParse($env:PS_TB2,$ns,$inv,[ref]$b); [void][double]::TryParse($env:PS_OD2,$ns,$inv,[ref]$d); [void][double]::TryParse($env:PS_TK2,$ns,$inv,[ref]$tk); if($b -le 0){ '1|0.0|1000'; exit }; if($d -le 0){ '0|0.0|' + [int]$tk; exit }; $mbmin=($b/1048576.0)/($d/60.0); $bad=if($mbmin -ge 15.0){ '1' } else { '0' }; $nxt=if($mbmin -ge 15.0){ [int][math]::Max(350,[math]::Min([math]::Round($tk*0.75),[math]::Round($tk*(12.0/$mbmin)))) } else { [int]$tk }; $bad + [char]124 + [string]::Format($inv,'{0:0.0}',$mbmin) + [char]124 + $nxt" 2^>nul`) do (
    set "OUT_STILL_HOG=%%H"
    set "OUT_MBMIN_TXT=%%I"
    set "NEXT_KBPS=%%J"
)
exit /b 0

:: Probes temp output video duration and rejects truncated outputs (never deletes original on short output)
:CheckOutputDuration
set "OUT_TRUNCATED=0"
set "OUT_DUR="
set "OUT_DUR_TXT=unknown"
set "ORIG_DUR_TXT=unknown"
if not exist "!tmpFile!" exit /b 0
if exist "%PROBE_FILE%" del /f /q "%PROBE_FILE%" >nul 2>&1
if defined FFPROBE_EXE (
    "!FFPROBE_EXE!" -v error -show_entries format=duration -of default=nw=1:nk=1 "!tmpFile!" > "%PROBE_FILE%" 2>nul
    if exist "%PROBE_FILE%" (
        for /f "usebackq delims=" %%D in ("%PROBE_FILE%") do (
            if not defined OUT_DUR if /I not "%%D"=="N/A" set "OUT_DUR=%%D"
        )
    )
) else (
    "!FFMPEG_EXE!" -hide_banner -i "!tmpFile!" > "%PROBE_FILE%" 2>&1
    set "PS_PROBE=%PROBE_FILE%"
    for /f "usebackq delims=" %%D in (`powershell -NoProfile -Command "$txt=''; try{ $txt=Get-Content -LiteralPath $env:PS_PROBE -Raw -Encoding UTF8 }catch{}; if($txt -match 'Duration:\s*(\d+):(\d+):(\d+(?:\.\d+)?)'){ '' + ([int]$matches[1]*3600 + [int]$matches[2]*60 + [double]$matches[3]) }" 2^>nul`) do set "OUT_DUR=%%D"
)
set "PS_OD=!SRC_DUR!"
set "PS_ND=!OUT_DUR!"
for /f "usebackq tokens=1,2,3 delims=|" %%T in (`powershell -NoProfile -Command "$inv=[System.Globalization.CultureInfo]::InvariantCulture; $ns=[System.Globalization.NumberStyles]::Float; $od=0; $nd=0; [void][double]::TryParse($env:PS_OD,$ns,$inv,[ref]$od); [void][double]::TryParse($env:PS_ND,$ns,$inv,[ref]$nd); function Fmt([double]$s){ if($s -le 0){ return '0s' }; $t=[int64][math]::Round($s); if($t -ge 3600){ '{0}h {1:00}m {2:00}s' -f [int][math]::Floor($t/3600), [int][math]::Floor(($t%%3600)/60), ($t%%60) } elseif($t -ge 60){ '{0}m {1:00}s' -f [int][math]::Floor($t/60), ($t%%60) } else { '{0}s' -f $t } }; if($od -le 0){ '0|0s|0s'; exit }; $tol=[math]::Max(2.0, $od * 0.02); $bad = if($nd -le 0 -or ($od - $nd) -gt $tol){ '1' } else { '0' }; $bad + [char]124 + (Fmt $od) + [char]124 + (Fmt $nd)" 2^>nul`) do (
    set "OUT_TRUNCATED=%%T"
    set "ORIG_DUR_TXT=%%U"
    set "OUT_DUR_TXT=%%V"
)
exit /b 0

:: Pre-conversion check matching VideoHogDetector rules (no size cap, no short-duration skip)
:CheckMediaHog
set "CHECK_VERDICT=HOG"
set "CHECK_DETAIL="
if not exist "%HOG_PS%" exit /b 0
set "PS_FILE=!file!"
set "PS_EXT=!ext!"
set "PS_ISVID=!isVideo!"
set "PS_FSIZE=!origSize!"
set "PS_HASV=!SRC_HAS_VIDEO!"
set "PS_HASA=!SRC_HAS_AUDIO!"
set "PS_DUR=!SRC_DUR!"
set "PS_SBPS=!SRC_BPS!"
set "PS_FBPS=!SRC_FMT_BPS!"
set "PS_PERR=!SRC_PROBE_ERR!"
set "PS_FFMPEG=!FFMPEG_EXE!"
set "PS_LUMA=!HAS_LUMA_CHECK!"
for /f "usebackq tokens=1,* delims=|" %%R in (`powershell -NoProfile -ExecutionPolicy Bypass -File "%HOG_PS%" 2^>nul`) do (
    set "CHECK_VERDICT=%%R"
    set "CHECK_DETAIL=%%S"
)
if not defined CHECK_VERDICT set "CHECK_VERDICT=HOG"
exit /b 0

:: Runs inside enabledelayedexpansion; reads file, outdir, nameOnly, ext, origSize
:CompressImage
set "tmpExt=.webp"
set "F_OUT_EXT=_webp.jpg"
set "codecArgs=-c:v libwebp -q:v !cfg_i_quality! -compression_level 4"
if /I "!cfg_i_fmt!"=="webp" (
    set "tmpExt=.webp"
    set "F_OUT_EXT=.webp"
)
if /I "!cfg_i_fmt!"=="jpg" (
    set "tmpExt=.jpg"
    set "F_OUT_EXT=.jpg"
    set /a "qscale=((100 - cfg_i_quality) * 29 / 99) + 2"
    if !qscale! LSS 2 set "qscale=2"
    if !qscale! GTR 31 set "qscale=31"
    set "codecArgs=-c:v mjpeg -q:v !qscale!"
)
if /I "!cfg_i_fmt!"=="png" (
    set "tmpExt=.png"
    set "F_OUT_EXT=.png"
    set "codecArgs=-c:v png"
)

:: IMPORTANT: Never wrap scaleArg/rScale1920 in if (...) because parentheses inside if(gte(...)) break cmd.exe parsing!
set rScale1920=-vf "scale='if(gte(iw,ih),min(1920,iw),-2)':'if(lt(iw,ih),min(1920,ih),-2)'"
set "scaleArg="
if "!cfg_i_maxres!"=="0" goto :CI_AfterScale
set scaleArg=-vf "scale='if(gte(iw,ih),min(!cfg_i_maxres!,iw),-2)':'if(lt(iw,ih),min(!cfg_i_maxres!,ih),-2)'"
:CI_AfterScale

set "metaArg="
if "!cfg_preserve_meta!"=="1" set "metaArg=-map_metadata 0"
set "IMG_META_ARG=!metaArg!"

set "tmpFile=!outdir!\.tmp_img_!RANDOM!_!RANDOM!!tmpExt!"
"!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -i "!file!" !scaleArg! !metaArg! !codecArgs! "!tmpFile!"
set "FF_RC=!errorlevel!"
if not "!FF_RC!"=="0" if /I "!cfg_i_fmt!"=="jpg" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -i "!file!" !scaleArg! !metaArg! -pix_fmt yuvj420p !codecArgs! "!tmpFile!"
    set "FF_RC=!errorlevel!"
)
if not "!FF_RC!"=="0" if "!cfg_preserve_meta!"=="1" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    set "IMG_META_ARG="
    set "jpgPix="
    if /I "!cfg_i_fmt!"=="jpg" set "jpgPix=-pix_fmt yuvj420p"
    "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -i "!file!" !scaleArg! !jpgPix! !codecArgs! "!tmpFile!"
    set "FF_RC=!errorlevel!"
)

if not "!FF_RC!"=="0" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    echo   Could not compress this file. Continuing with next file...
    >> "%ERR_LIST_FILE%" echo  - !fileName!: failed to convert
    >> "%ERR_LIST_FILE%" echo      Path: !file!
    set /a FAILED_COUNT+=1
    exit /b 1
)

:: Strict post-encode HOG/MINIHOG check for non-PNG images (>= 0.5 MB/MP)
if /I not "!cfg_i_fmt!"=="png" (
    call :CheckOutputImageHog
    if "!IMG_STILL_HOG!"=="1" (
        set "rQual=72"
        if !cfg_i_quality! LSS 72 set "rQual=!cfg_i_quality!"
        set "rCodec=-c:v libwebp -q:v !rQual! -compression_level 6"
        if /I "!cfg_i_fmt!"=="jpg" (
            set /a "rq=((100 - rQual) * 29 / 99) + 2"
            if !rq! LSS 2 set "rq=2"
            if !rq! GTR 31 set "rq=31"
            set "rCodec=-pix_fmt yuvj420p -c:v mjpeg -q:v !rq!"
        )
        set "rTmp=!outdir!\.tmp_img_r1_!RANDOM!_!RANDOM!!tmpExt!"
        "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -i "!file!" !scaleArg! !IMG_META_ARG! !rCodec! "!rTmp!"
        if "!errorlevel!"=="0" if exist "!rTmp!" (
            set "rBytes=0"
            set "cBytes=0"
            for %%S in ("!rTmp!") do set "rBytes=%%~zS"
            for %%S in ("!tmpFile!") do set "cBytes=%%~zS"
            set "sR=00000000000000000000!rBytes!"
            set "sC=00000000000000000000!cBytes!"
            set "sR=!sR:~-20!"
            set "sC=!sC:~-20!"
            if not "!rBytes!"=="0" if "!sR!" LSS "!sC!" (
                move /Y "!rTmp!" "!tmpFile!" >nul 2>&1
                call :CheckOutputImageHog
            ) else (
                del /f /q "!rTmp!" >nul 2>&1
            )
        ) else (
            if exist "!rTmp!" del /f /q "!rTmp!" >nul 2>&1
        )
    )
    if "!IMG_STILL_HOG!"=="1" (
        set "rQual=56"
        if !cfg_i_quality! LSS 56 set "rQual=!cfg_i_quality!"
        set "rCodec=-c:v libwebp -q:v !rQual! -compression_level 6"
        if /I "!cfg_i_fmt!"=="jpg" (
            set /a "rq=((100 - rQual) * 29 / 99) + 2"
            if !rq! LSS 2 set "rq=2"
            if !rq! GTR 31 set "rq=31"
            set "rCodec=-pix_fmt yuvj420p -c:v mjpeg -q:v !rq!"
        )
        set "r2Scale=!rScale1920!"
        if !cfg_i_maxres! GTR 0 if !cfg_i_maxres! LSS 1920 set "r2Scale=!scaleArg!"
        set "rTmp=!outdir!\.tmp_img_r2_!RANDOM!_!RANDOM!!tmpExt!"
        "!FFMPEG_EXE!" -y -hide_banner -loglevel fatal -i "!file!" !r2Scale! !IMG_META_ARG! !rCodec! "!rTmp!"
        if "!errorlevel!"=="0" if exist "!rTmp!" (
            set "rBytes=0"
            set "cBytes=0"
            for %%S in ("!rTmp!") do set "rBytes=%%~zS"
            for %%S in ("!tmpFile!") do set "cBytes=%%~zS"
            set "sR=00000000000000000000!rBytes!"
            set "sC=00000000000000000000!cBytes!"
            set "sR=!sR:~-20!"
            set "sC=!sC:~-20!"
            if not "!rBytes!"=="0" if "!sR!" LSS "!sC!" (
                move /Y "!rTmp!" "!tmpFile!" >nul 2>&1
                call :CheckOutputImageHog
            ) else (
                del /f /q "!rTmp!" >nul 2>&1
            )
        ) else (
            if exist "!rTmp!" del /f /q "!rTmp!" >nul 2>&1
        )
    )
)

set "ORIG_BASE=!nameOnly!"
set "cleanBase=!nameOnly!"
set "isFakeWebp=0"
set "checkWebpSuffix=0"
if /I "!ext!"==".jpg" set "checkWebpSuffix=1"
if /I "!ext!"==".jpeg" set "checkWebpSuffix=1"
if /I "!ext!"==".webp" set "checkWebpSuffix=1"
if "!checkWebpSuffix!"=="1" call :StripWebpSuffix
set "F_BASE=!cleanBase!"

set "SKIP_SIZE_GUARD=0"
if "!isFakeWebp!"=="1" if /I "!cfg_i_fmt!"=="jpg" (
    if /I "!ext!"==".jpg" set "SKIP_SIZE_GUARD=1"
    if /I "!ext!"==".jpeg" set "SKIP_SIZE_GUARD=1"
)

if "!cfg_preserve_meta!"=="1" if defined EXIFTOOL_EXE (
    "!EXIFTOOL_EXE!" -q -q -overwrite_original -m -TagsFromFile "!file!" -all:all -icc_profile "-Orientation=" "!tmpFile!" <nul >nul 2>&1
)

call :FinalizeOutput
exit /b 0

:: Checks whether tmpFile image output is still HOG/MINIHOG (>= 0.5 MB/MP)
:CheckOutputImageHog
set "IMG_STILL_HOG=0"
if not exist "!tmpFile!" exit /b 0
if not exist "%HOG_PS%" exit /b 0
set "tmpImgBytes=0"
for %%S in ("!tmpFile!") do set "tmpImgBytes=%%~zS"
set "PS_FILE=!tmpFile!"
set "PS_EXT=!tmpExt!"
set "PS_ISVID=0"
set "PS_FSIZE=!tmpImgBytes!"
for /f "usebackq tokens=1,* delims=|" %%R in (`powershell -NoProfile -ExecutionPolicy Bypass -File "%HOG_PS%" 2^>nul`) do (
    if /I "%%R"=="HOG" set "IMG_STILL_HOG=1"
    if /I "%%R"=="MINIHOG" set "IMG_STILL_HOG=1"
)
exit /b 0

:: Runs inside enabledelayedexpansion; updates cleanBase and isFakeWebp
:StripWebpSuffix
:StripWebpLoop
if not "!cleanBase:~5!"=="" (
    set "swTail=!cleanBase:~-5!"
    if /I "!swTail!"=="_webp" (
        set "cleanBase=!cleanBase:~0,-5!"
        set "isFakeWebp=1"
        goto :StripWebpLoop
    )
    if /I "!swTail!"==".webp" (
        set "cleanBase=!cleanBase:~0,-5!"
        set "isFakeWebp=1"
        goto :StripWebpLoop
    )
)
exit /b 0

:: Runs inside enabledelayedexpansion; reads file, tmpFile, outdir, F_BASE, F_OUT_EXT, ext, origSize, ORIG_BASE, SKIP_SIZE_GUARD
:FinalizeOutput
if not exist "!tmpFile!" (
    echo   [ERROR] Output missing.
    set /a FAILED_COUNT+=1
    exit /b 1
)

set "newSize=0"
for %%S in ("!tmpFile!") do set "newSize=%%~zS"
if not defined newSize set "newSize=0"
if "!newSize!"=="0" (
    del /f /q "!tmpFile!" >nul 2>&1
    echo   [ERROR] Empty output produced.
    set /a FAILED_COUNT+=1
    exit /b 1
)

:: 64-bit safe silent size guard (never overwrite/keep a larger file)
if not defined origSize set "origSize=0"
set "sNew=00000000000000000000!newSize!"
set "sOrig=00000000000000000000!origSize!"
set "sNew=!sNew:~-20!"
set "sOrig=!sOrig:~-20!"

if "!SKIP_SIZE_GUARD!"=="0" if "!sNew!" GEQ "!sOrig!" if /I not "!F_OUT_EXT!"==".png" (
    del /f /q "!tmpFile!" >nul 2>&1
    if "!cfg_replace_orig!"=="1" (
        echo   Kept original ^(already optimal^).
    ) else (
        set "U_BASE=!ORIG_BASE!"
        set "U_EXT=!ext!"
        call :GetUniqueName
        copy /Y "!file!" "!outdir!\!UNIQUE_NAME!" >nul
        if "!cfg_preserve_meta!"=="1" (
            set "TS_DEST=!outdir!\!UNIQUE_NAME!"
            call :ApplyTimestamps
        )
        echo   Kept original copy in output folder.
    )
    set "OUT_SIZE=!origSize!"
    set /a KEPT_COUNT+=1
    exit /b 0
)

if "!cfg_replace_orig!"=="1" (
    set "PS_TARGET=!file!"
    powershell -NoProfile -Command "Add-Type -AssemblyName Microsoft.VisualBasic; [Microsoft.VisualBasic.FileIO.FileSystem]::DeleteFile($env:PS_TARGET, 'OnlyErrorDialogs', 'SendToRecycleBin')" >nul 2>&1
    if exist "!file!" (
        echo   [WARN] Could not recycle original; saving compressed file alongside it.
    )
)

set "U_BASE=!F_BASE!"
set "U_EXT=!F_OUT_EXT!"
call :GetUniqueName
move /Y "!tmpFile!" "!outdir!\!UNIQUE_NAME!" >nul
set "MV_RC=!errorlevel!"
if not "!MV_RC!"=="0" (
    del /f /q "!tmpFile!" >nul 2>&1
    echo   [ERROR] Failed to finalize output file.
    set /a FAILED_COUNT+=1
    exit /b 1
)

if "!cfg_preserve_meta!"=="1" (
    set "TS_DEST=!outdir!\!UNIQUE_NAME!"
    call :ApplyTimestamps
)
set "OUT_SIZE=!newSize!"
set /a PROCESSED_COUNT+=1
echo   Saved: "!UNIQUE_NAME!"
exit /b 0

:: Runs inside enabledelayedexpansion; reads TS_DEST and ORIG_*_TICKS / ORIG_ATTRS
:ApplyTimestamps
if not defined ORIG_CT_TICKS if not defined ORIG_MT_TICKS if not defined ORIG_AT_TICKS if not defined ORIG_ATTRS exit /b 0
set "PS_DEST=!TS_DEST!"
set "PS_CT=!ORIG_CT_TICKS!"
set "PS_MT=!ORIG_MT_TICKS!"
set "PS_AT=!ORIG_AT_TICKS!"
set "PS_ATTR=!ORIG_ATTRS!"
powershell -NoProfile -Command "$it=Get-Item -LiteralPath $env:PS_DEST; try{ if($env:PS_CT){ $it.CreationTimeUtc=[DateTime]::new([int64]$env:PS_CT,'Utc') } }catch{}; try{ if($env:PS_MT){ $it.LastWriteTimeUtc=[DateTime]::new([int64]$env:PS_MT,'Utc') } }catch{}; try{ if($env:PS_AT){ $it.LastAccessTimeUtc=[DateTime]::new([int64]$env:PS_AT,'Utc') } }catch{}; try{ if($env:PS_ATTR){ $it.Attributes=[System.IO.FileAttributes]([int]$env:PS_ATTR) } }catch{}" >nul 2>&1
exit /b 0

:: Runs inside enabledelayedexpansion; reads outdir, U_BASE, U_EXT; sets UNIQUE_NAME
:GetUniqueName
set "UNIQUE_NAME=!U_BASE!!U_EXT!"
if not exist "!outdir!\!UNIQUE_NAME!" exit /b 0
set "uIdx=1"
:UniqueLoop
set "UNIQUE_NAME=!U_BASE!_!uIdx!!U_EXT!"
if exist "!outdir!\!UNIQUE_NAME!" (
    set /a uIdx+=1
    goto :UniqueLoop
)
exit /b 0

:: Auto-detect ExifTool in script folder, PATH, and common Windows install paths
:DetectExifTool
set "EXIFTOOL_EXE="
set "ET_DIR=!SCRIPT_DIR!"
call :CheckExifToolDir
if defined EXIFTOOL_EXE exit /b 0
for /f "delims=" %%E in ('where exiftool.exe 2^>nul') do if not defined EXIFTOOL_EXE set "EXIFTOOL_EXE=%%E"
if defined EXIFTOOL_EXE exit /b 0
set "ET_DIR=!LOCALAPPDATA!\Programs\ExifTool\"
if defined LOCALAPPDATA call :CheckExifToolDir
if defined EXIFTOOL_EXE exit /b 0
set "ET_DIR=!ProgramFiles!\ExifTool\"
if defined ProgramFiles call :CheckExifToolDir
if defined EXIFTOOL_EXE exit /b 0
set "ET_PF86=!ProgramFiles(x86)!"
if defined ET_PF86 set "ET_DIR=!ET_PF86!\ExifTool\"
if defined ET_PF86 call :CheckExifToolDir
if defined EXIFTOOL_EXE exit /b 0
set "ET_DIR=C:\exiftool\"
call :CheckExifToolDir
if defined EXIFTOOL_EXE exit /b 0
for /f "usebackq delims=" %%E in (`powershell -NoProfile -Command "$c=Get-Command 'exiftool(-k).exe' -ErrorAction SilentlyContinue | Select-Object -First 1; if($c){$c.Source}" 2^>nul`) do if not defined EXIFTOOL_EXE set "EXIFTOOL_EXE=%%E"
exit /b 0

:CheckExifToolDir
if not defined ET_DIR exit /b 0
if exist "!ET_DIR!exiftool.exe" set "EXIFTOOL_EXE=!ET_DIR!exiftool.exe"
if defined EXIFTOOL_EXE exit /b 0
if exist "!ET_DIR!exiftool(-k).exe" set "EXIFTOOL_EXE=!ET_DIR!exiftool(-k).exe"
exit /b 0

#__SC_HOG_PS__
$ErrorActionPreference = 'SilentlyContinue'
$filePath = $env:PS_FILE
$ext = ('' + $env:PS_EXT).ToLower()
$isVid = ($env:PS_ISVID -eq '1')
$inv = [System.Globalization.CultureInfo]::InvariantCulture
$numStyle = [System.Globalization.NumberStyles]::Float
[double]$fileBytes = 0
[void][double]::TryParse($env:PS_FSIZE, $numStyle, $inv, [ref]$fileBytes)
if ($fileBytes -le 0) {
    Write-Output 'BROKEN|EMPTY FILE (0 bytes)'
    exit 0
}
$sizeMB = $fileBytes / 1048576.0

function Get-ImageMagicLocal {
    param([string]$path)
    try {
        $fs = [System.IO.File]::OpenRead($path)
        try {
            $buf = New-Object byte[] 16
            $read = $fs.Read($buf, 0, 16)
            if ($read -lt 4) { return $null }
            if ($buf[0] -eq 0x89 -and $buf[1] -eq 0x50 -and $buf[2] -eq 0x4E -and $buf[3] -eq 0x47) { return 'PNG' }
            if ($buf[0] -eq 0xFF -and $buf[1] -eq 0xD8 -and $buf[2] -eq 0xFF) { return 'JPG' }
            if ($buf[0] -eq 0x47 -and $buf[1] -eq 0x49 -and $buf[2] -eq 0x46 -and $buf[3] -eq 0x38) { return 'GIF' }
            if ($buf[0] -eq 0x42 -and $buf[1] -eq 0x4D) { return 'BMP' }
            if ($read -ge 12 -and $buf[0] -eq 0x52 -and $buf[1] -eq 0x49 -and $buf[2] -eq 0x46 -and $buf[3] -eq 0x46) {
                $sub = [System.Text.Encoding]::ASCII.GetString($buf, 8, 4)
                if ($sub -eq 'WEBP') { return 'WEBP' }
            }
            if ($read -ge 12 -and $buf[4] -eq 0x66 -and $buf[5] -eq 0x74 -and $buf[6] -eq 0x79 -and $buf[7] -eq 0x70) {
                $brand = [System.Text.Encoding]::ASCII.GetString($buf, 8, 4)
                if ($brand -match '^hei') { return 'HEIC' }
                if ($brand -match '^avi') { return 'AVIF' }
                if ($brand -match '^mif') { return 'HEIF' }
            }
            if (($buf[0] -eq 0x49 -and $buf[1] -eq 0x49 -and $buf[2] -eq 0x2A -and $buf[3] -eq 0x00) -or
                ($buf[0] -eq 0x4D -and $buf[1] -eq 0x4D -and $buf[2] -eq 0x00 -and $buf[3] -eq 0x2A)) { return 'TIFF' }
            return $null
        } finally { $fs.Close() }
    } catch { return $null }
}

if (-not $isVid) {
    $mp = 0.0
    try {
        Add-Type -AssemblyName System.Drawing
        $fs = [System.IO.File]::OpenRead($filePath)
        try {
            $img = [System.Drawing.Image]::FromStream($fs)
            try {
                if ($img.Width -gt 0 -and $img.Height -gt 0) {
                    $mp = ($img.Width * $img.Height) / 1000000.0
                }
            } finally { $img.Dispose() }
        } finally { $fs.Close() }
    } catch { $mp = 0.0 }

    if ($mp -gt 0) {
        $mbPerMp = $sizeMB / $mp
        $sev = $mbPerMp
        if (($ext -eq '.bmp' -or $ext -eq '.tif' -or $ext -eq '.tiff') -and $sizeMB -ge 2.0) {
            if ($sev -lt 2.0) { $sev = 2.0 }
        }
        if ($ext -eq '.png' -and $sizeMB -ge 8.0) {
            if ($sev -lt 1.5) { $sev = 1.5 }
        }
        $cls = if ($sev -ge 1.0) { 'HOG' } elseif ($sev -ge 0.5) { 'MINIHOG' } else { 'OK' }
        Write-Output ("$cls|" + [string]::Format($inv, "{0:0.00} MB/MP ({1:0.0} MP)", $mbPerMp, $mp))
        exit 0
    } else {
        $magic = Get-ImageMagicLocal $filePath
        if (-not $magic) {
            Write-Output 'BROKEN|NOT AN IMAGE (bad magic)'
            exit 0
        }
        $sev = $sizeMB / 10.0
        $cls = if ($sev -ge 1.0) { 'HOG' } elseif ($sev -ge 0.5) { 'MINIHOG' } else { 'OK' }
        Write-Output ("$cls|" + [string]::Format($inv, "{0:0.0} MB ({1} not decoded)", $sizeMB, $magic))
        exit 0
    }
}

$hasVideo = ($env:PS_HASV -eq '1')
$hasAudio = ($env:PS_HASA -eq '1')
$probeErr = ('' + $env:PS_PERR).Trim()
if (-not $hasVideo -and -not $hasAudio) {
    if ($probeErr) {
        $cleanErr = ($probeErr -replace '\r?\n', ' ' -replace '\|', '/').Trim()
        Write-Output "BROKEN|PROBE ERROR: $cleanErr"
    } else {
        Write-Output 'BROKEN|NO STREAMS (corrupt)'
    }
    exit 0
}
if (-not $hasVideo) {
    Write-Output 'BROKEN|AUDIO-ONLY (no video stream)'
    exit 0
}

[double]$dur = 0
[void][double]::TryParse($env:PS_DUR, $numStyle, $inv, [ref]$dur)
[double]$sBps = 0
[void][double]::TryParse($env:PS_SBPS, $numStyle, $inv, [ref]$sBps)
[double]$fBps = 0
[void][double]::TryParse($env:PS_FBPS, $numStyle, $inv, [ref]$fBps)
if ($dur -le 0) {
    $bestBps = if ($fBps -gt $sBps) { $fBps } else { $sBps }
    if ($bestBps -gt 0) {
        $dur = ($fileBytes * 8.0) / $bestBps
    } else {
        Write-Output 'BROKEN|NO DURATION (corrupt header)'
        exit 0
    }
}

$calcBps = ($fileBytes * 8.0) / $dur
$realBps = $calcBps
if ($sBps -gt $realBps) { $realBps = $sBps }
if ($fBps -gt $realBps) { $realBps = $fBps }

$mbPerMinBySize = $sizeMB / ($dur / 60.0)
$mbPerMinByBps = ($realBps * 60.0 / 8.0) / 1048576.0
$mbPerMin = if ($mbPerMinBySize -ge $mbPerMinByBps) { $mbPerMinBySize } else { $mbPerMinByBps }

$cls = if ($mbPerMin -ge 30.0) { 'HOG' } elseif ($mbPerMin -ge 15.0) { 'MINIHOG' } else { 'OK' }
$metricStr = [string]::Format($inv, "{0:0.0} MB/min", $mbPerMin)

if ($fBps -gt 0 -and $fileBytes -gt 0) {
    $declared = ($fBps / 8.0) * $dur
    $ratio = $declared / $fileBytes
    if ($ratio -lt 0.25 -or $ratio -gt 4.0) {
        $dMb = [math]::Round($declared / 1048576.0, 1)
        $rMb = [math]::Round($sizeMB, 1)
        Write-Output "SUSPECT|header bitrate says $dMb MB for $rMb MB of file (index mismatch)"
        exit 0
    }
}

$ffmpegExe = $env:PS_FFMPEG
$useLuma = ($env:PS_LUMA -eq '1')
if ($mbPerMin -lt 5.0 -and $dur -gt 60.0 -and $ffmpegExe -and (Test-Path -LiteralPath $ffmpegExe)) {
    $benign = @(
        'Application provided invalid.*non monotonically',
        'non monotonically increasing dts',
        'Non-monotonous DTS',
        'Non-monotonic DTS'
    )
    $filterNoise = @(
        'Failed to configure input pad',
        'Error reinitializing filters',
        'Failed to inject frame into filter network',
        'No such filter',
        'Error while filtering',
        'Reconfiguring filter graph'
    )
    function Invoke-DecodePt {
        param([int]$seekSec, [int]$lenSec, [int]$timeoutMs)
        $argsList = @('-v', 'error', '-err_detect', 'ignore_err')
        if ($seekSec -gt 0) { $argsList += @('-ss', "$seekSec") }
        $argsList += @('-t', "$lenSec", '-i', $filePath)
        if ($useLuma) { $argsList += @('-vf', 'fps=1,signalstats,metadata=mode=print:file=-') }
        $argsList += @('-f', 'null', '-')
        $psi = New-Object System.Diagnostics.ProcessStartInfo
        $psi.FileName = $ffmpegExe
        $psi.Arguments = ($argsList | ForEach-Object {
            if ($_ -match '[\s"]' -or $_ -eq '') { '"' + ($_ -replace '"', '\"') + '"' } else { $_ }
        }) -join ' '
        $psi.RedirectStandardOutput = $true
        $psi.RedirectStandardError = $true
        $psi.UseShellExecute = $false
        $psi.CreateNoWindow = $true
        $p = [System.Diagnostics.Process]::Start($psi)
        $oTask = $p.StandardOutput.ReadToEndAsync()
        $eTask = $p.StandardError.ReadToEndAsync()
        $to = $false
        if (-not $p.WaitForExit($timeoutMs)) {
            $to = $true
            try { $p.Kill() } catch {}
            try { $p.WaitForExit(500) | Out-Null } catch {}
        }
        $o = ''; $e = ''
        if ($oTask.Wait(500)) { $o = $oTask.Result }
        if ($eTask.Wait(500)) { $e = $eTask.Result }
        return [PSCustomObject]@{ Out = $o; Err = $e; TimedOut = $to }
    }

    $points = @()
    if ($dur -gt 120.0) {
        $tail = [int][math]::Floor($dur - 5.0)
        if ($tail -lt 1) { $tail = 1 }
        $mid = [int][math]::Floor($dur * 0.9)
        if ($mid -lt 1) { $mid = 1 }
        $points = @(
            [PSCustomObject]@{ Seek = 2; Len = 1; Retry = $true; Soft = $false }
            [PSCustomObject]@{ Seek = $tail; Len = 5; Retry = $true; Soft = $false }
            [PSCustomObject]@{ Seek = $mid; Len = 1; Retry = $false; Soft = $true }
        )
    } else {
        $points = @([PSCustomObject]@{ Seek = 0; Len = 1; Retry = $true; Soft = $false })
    }

    $blackPts = 0
    $sampledPts = 0
    $lumaSumAll = 0.0
    $lumaNAll = 0
    foreach ($pt in $points) {
        $r = Invoke-DecodePt $pt.Seek $pt.Len 2000
        if ($r.TimedOut -and $pt.Retry) {
            $r = Invoke-DecodePt $pt.Seek $pt.Len 4000
        }
        if ($r.Out -and $r.Out -match 'YAVG=') {
            $pSum = 0.0; $pN = 0
            foreach ($m in [regex]::Matches($r.Out, 'lavfi\.signalstats\.YAVG=([0-9]+(?:\.[0-9]+)?)')) {
                $v = 0.0
                if ([double]::TryParse($m.Groups[1].Value, $numStyle, $inv, [ref]$v)) {
                    $pSum += $v; $pN++
                }
            }
            if ($pN -gt 0) {
                $sampledPts++
                $lumaSumAll += $pSum; $lumaNAll += $pN
                if (($pSum / $pN) -le 20.0) { $blackPts++ }
            }
        }
        if ($r.TimedOut) {
            if ($pt.Soft) { continue }
            Write-Output "SUSPECT|decode timeout at $($pt.Seek)s"
            exit 0
        }
        if ($r.Err) {
            foreach ($ln in ($r.Err -split '\r?\n')) {
                $t = $ln.Trim()
                if (-not $t) { continue }
                $skip = $false
                if ($useLuma) {
                    foreach ($fp in $filterNoise) { if ($t -match $fp) { $skip = $true; break } }
                }
                if (-not $skip) {
                    foreach ($bp in $benign) { if ($t -match $bp) { $skip = $true; break } }
                }
                if (-not $skip) {
                    $clean = ($t -replace '^\[[^\]]+\]\s*', '' -replace '\|', '/').Trim()
                    Write-Output "BROKEN|CORRUPT: $($pt.Seek)s: $clean"
                    exit 0
                }
            }
        }
    }
    if ($sampledPts -ge 2 -and $blackPts -eq $sampledPts -and $lumaNAll -gt 0) {
        $avg = [math]::Round($lumaSumAll / $lumaNAll, 1)
        Write-Output "BROKEN|black video (avg luma $avg)"
        exit 0
    }
}

Write-Output "$cls|$metricStr"
exit 0
