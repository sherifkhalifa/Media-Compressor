@echo off
setlocal enabledelayedexpansion
TITLE Windows Super Compressor

:: --- 1. AUTO-DETECT FFMPEG (DEFAULT PATH -> INI -> PROMPT) ---
set "INI_FILE=%~dp0SuperCompressor.ini"
set "FFMPEG_EXE="

for /f "delims=" %%F in ('where ffmpeg 2^>nul') do (
    if not defined FFMPEG_EXE set "FFMPEG_EXE=%%~fF"
)

if not defined FFMPEG_EXE if exist "%INI_FILE%" (
    for /f "usebackq tokens=1,* delims==" %%K in ("%INI_FILE%") do (
        if /I "%%~K"=="ffmpeg_path" (
            set "CANDIDATE=%%~L"
            set "CANDIDATE=!CANDIDATE:"=!"
            if exist "!CANDIDATE!\ffmpeg.exe" (
                set "FFMPEG_EXE=!CANDIDATE!\ffmpeg.exe"
            ) else if exist "!CANDIDATE!" (
                if not exist "!CANDIDATE!\" set "FFMPEG_EXE=!CANDIDATE!"
            )
        )
    )
)

if not defined FFMPEG_EXE (
    echo.
    echo ========================================================
    echo [FFmpeg Not Found]
    echo ========================================================
    echo FFmpeg was not found in your default environment PATH.
    echo.
    echo How to download FFmpeg:
    echo   https://github.com/FFmpeg-Builds/FFmpeg-Builds/releases
    echo   - Download latest version ^(NOT master^)
    echo   - Download smallest file
    echo   - Copy exe and dll files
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
    (
        echo [Settings]
        echo ffmpeg_path=!FFMPEG_EXE!
    ) > "%INI_FILE%"
    echo Saved FFmpeg path to "%INI_FILE%".
    echo.
)

echo Using FFmpeg: "%FFMPEG_EXE%"

:: --- 2. SMART GPU DETECTION (PowerShell Get-CimInstance) ---
set "has_nv=0"
set "has_amd=0"
set "has_intel=0"
echo Detecting Hardware...
for /f "usebackq delims=" %%A in (`powershell -NoProfile -Command "Get-CimInstance Win32_VideoController | Select-Object -ExpandProperty Name" 2^>nul`) do (
    set "gpu=%%A"
    echo !gpu! | find /i "NVIDIA" >nul && set "has_nv=1"
    echo !gpu! | find /i "AMD" >nul && set "has_amd=1"
    echo !gpu! | find /i "Radeon" >nul && set "has_amd=1"
    echo !gpu! | find /i "Intel" >nul && set "has_intel=1"
)

set "video_engine=libx265"
set "quality_args=-crf 28 -preset fast"
if "!has_intel!"=="1" (
    set "video_engine=hevc_qsv"
    set "quality_args=-global_quality 28 -preset medium"
)
if "!has_amd!"=="1" (
    set "video_engine=hevc_amf"
    set "quality_args=-qp_i 28 -qp_p 28"
)
if "!has_nv!"=="1" (
    set "video_engine=hevc_nvenc"
    set "quality_args=-cq 28 -preset fast"
)

echo Selected Engine: !video_engine! ^(!quality_args!^)
echo ----------------------------------------

:: --- 3. CHECK INPUT ARGUMENTS ---
if "%~1"=="" (
    echo Drag and drop files or folders onto this script, or use Windows "Send To"!
    pause
    exit /b 0
)

set "PROCESSED_COUNT=0"
set "UNIQUE_OUT_COUNT=0"
set "LAST_OUTDIR="
set "OPEN_BASEDIR="

for %%A in (%*) do (
    if exist "%%~A\" (
        echo "%%~fA\" | find /i "\compressed-bat\" >nul
        if errorlevel 1 (
            echo Scanning Folder Recursively: "%%~nxA"
            set "CUR_BASE_OUT=%%~fA\compressed-bat"
            if not defined OPEN_BASEDIR set "OPEN_BASEDIR=!CUR_BASE_OUT!"
            for /R "%%~A" %%F in (*.*) do call :ProcessFile "%%~F" "!CUR_BASE_OUT!"
        ) else (
            echo Skipping output folder: "%%~A"
        )
    ) else (
        if exist "%%~A" (
            call :ProcessFile "%%~A" ""
        )
    )
)

echo ----------------------------------------
if !PROCESSED_COUNT! EQU 0 (
    echo No supported media files were processed.
    pause
    exit /b 0
)

echo All files processed successfully! ^(!PROCESSED_COUNT! file^(s^)^)

:: --- 4. OPEN OUTPUT FOLDER IN EXPLORER ---
set "TARGET_OPEN_DIR="
if !UNIQUE_OUT_COUNT! EQU 1 (
    set "TARGET_OPEN_DIR=!LAST_OUTDIR!"
) else if defined OPEN_BASEDIR (
    set "TARGET_OPEN_DIR=!OPEN_BASEDIR!"
) else (
    set "TARGET_OPEN_DIR=!LAST_OUTDIR!"
)

if defined TARGET_OPEN_DIR if exist "!TARGET_OPEN_DIR!\" (
    start "" explorer "!TARGET_OPEN_DIR!"
)

pause
exit /b 0

:: --- BACKGROUND HELPERS ---
:ProcessFile
set "file=%~1"
set "baseOutOverride=%~2"
set "ext=%~x1"
set "nameOnly=%~n1"
set "dirWithSlash=%~dp1"

:: Skip anything inside any compressed-bat folder
echo "!dirWithSlash!" | find /i "\compressed-bat\" >nul && exit /b 0

:: Whitelist filter
set "isVideo=0"
set "isImage=0"
for %%X in (.ts .m2ts .mts .mp4 .mov .avi .mkv .rmvb .wmv .webm .m4v .flv .3gp) do (
    if /I "!ext!"=="%%X" set "isVideo=1"
)
for %%X in (.jpg .jpeg .png .bmp .webp .heic .tif .tiff) do (
    if /I "!ext!"=="%%X" set "isImage=1"
)

if !isVideo!==0 if !isImage!==0 (
    exit /b 0
)

:: Determine parent folder name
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

if not defined OPEN_BASEDIR set "OPEN_BASEDIR=!baseCompressed!"

if not "!parentName!"=="" (
    set "outdir=!baseCompressed!\!parentName!"
) else (
    set "outdir=!baseCompressed!"
)

if not exist "!outdir!\" mkdir "!outdir!"

if /I not "!outdir!"=="!LAST_OUTDIR!" (
    set /a UNIQUE_OUT_COUNT+=1
    set "LAST_OUTDIR=!outdir!"
)

if !isVideo!==1 (
    call :CompressVideo "!file!" "!outdir!" "!nameOnly!" "!ext!" "%~z1"
) else (
    call :CompressImage "!file!" "!outdir!" "!nameOnly!"
)
exit /b 0

:CompressVideo
set "inFile=%~1"
set "outDir=%~2"
set "baseName=%~3"
set "origExt=%~4"
set "origSize=%~5"
set "tmpFile=!outDir!\.tmp_vid_!RANDOM!_!RANDOM!.mp4"

echo Compressing Video: "%~nx1"
"%FFMPEG_EXE%" -y -fflags +genpts -i "!inFile!" -c:v !video_engine! !quality_args! -c:a copy "!tmpFile!"
if errorlevel 1 (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    echo Retrying with AAC audio re-encode...
    "%FFMPEG_EXE%" -y -fflags +genpts -i "!inFile!" -c:v !video_engine! !quality_args! -c:a aac -b:a 128k "!tmpFile!"
)

if errorlevel 1 (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    echo [ERROR] Failed to compress: "%~nx1"
    exit /b 1
)

set "newSize=0"
if exist "!tmpFile!" for %%S in ("!tmpFile!") do set "newSize=%%~zS"

set "sNew=00000000000000000000!newSize!"
set "sOrig=00000000000000000000!origSize!"
set "sNew=!sNew:~-20!"
set "sOrig=!sOrig:~-20!"

if "!newSize!"=="0" (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    echo [ERROR] Empty output produced for: "%~nx1"
    exit /b 1
)

if "!sNew!" GEQ "!sOrig!" (
    del /f /q "!tmpFile!" >nul 2>&1
    echo Output would not be smaller ^(!newSize! ^>= !origSize! bytes^). Keeping original...
    call :GetUniqueName "!outDir!" "!baseName!" "!origExt!"
    copy /Y "!inFile!" "!outDir!\!UNIQUE_NAME!" >nul
    set /a PROCESSED_COUNT+=1
    exit /b 0
)

call :GetUniqueName "!outDir!" "!baseName!" ".mp4"
ren "!tmpFile!" "!UNIQUE_NAME!"
set /a PROCESSED_COUNT+=1
exit /b 0

:CompressImage
set "inFile=%~1"
set "outDir=%~2"
set "baseName=%~3"
set "tmpFile=!outDir!\.tmp_img_!RANDOM!_!RANDOM!.webp"

echo Compressing Image: "%~nx1"
"%FFMPEG_EXE%" -y -i "!inFile!" -c:v libwebp -q:v 84 -compression_level 6 "!tmpFile!"
if errorlevel 1 (
    if exist "!tmpFile!" del /f /q "!tmpFile!" >nul 2>&1
    echo [ERROR] Failed to compress: "%~nx1"
    exit /b 1
)

if not exist "!tmpFile!" (
    echo [ERROR] Missing output for: "%~nx1"
    exit /b 1
)

call :GetUniqueName "!outDir!" "!baseName!" "_webp.jpg"
ren "!tmpFile!" "!UNIQUE_NAME!"
set /a PROCESSED_COUNT+=1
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
