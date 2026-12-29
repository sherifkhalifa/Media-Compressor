package com.media.compressor;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.ProgressDialog;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.ExifInterface;
import android.media.MediaMetadataRetriever;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.StrictMode;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.FFprobeKit;
import com.arthenica.ffmpegkit.MediaInformation;
import com.arthenica.ffmpegkit.MediaInformationSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.arthenica.ffmpegkit.StreamInformation;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.FileTime;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    private static final int REQ_NOTIFICATIONS = 101;
    private static final int REQ_STORAGE_LEGACY = 102;
    private static final int REQ_TRASH = 123;
    private static final int REQ_PICK_FILES = 201;
    private static final int REQ_PICK_SINGLE_FOLDER_SAF = 202;
    private static final int REQ_EXPORT_BACKUP = 301;
    private static final int REQ_IMPORT_BACKUP = 302;

    public static final String EXTRA_FROM_SHARE_TRAMPOLINE = "extra_from_share_trampoline";
    public static final String EXTRA_OPEN_PROGRESS = "extra_open_progress";

    private static final int NOTIFY_ID = 1;
    private static final String CHANNEL_ID = "CompressorChannel";

    private static final String PREFS_NAME = "super_compressor_prefs";
    private static final String KEY_LAST_SEEN_VERSION_CODE = "last_seen_version_code";
    private static final String KEY_LAST_SEEN_VERSION_NAME = "last_seen_version_name";
    private static final String KEY_LAST_SEEN_CHANGELOG_REV = "last_seen_changelog_rev";
    private static final String KEY_HIDE_CHANGELOG_POPUP = "hide_changelog_popup_v2";
    private static final int CURRENT_CHANGELOG_REV = 9;
    private static final int MENU_ID_SPONSOR = 1001;
    private static final String SPONSOR_URL = "https://github.com/sponsors/sherifkhalifa";
    private static final String KEY_DEFAULT_PRESET = "default_preset_json";
    private static final String KEY_CUSTOM_PRESETS = "custom_presets_json";
    private static final String KEY_CUSTOM_SAVE_PATH = "custom_save_path";
    private static final String KEY_AUTO_START_SHARE = "auto_start_share";
    private static final String KEY_PRESERVE_METADATA = "preserve_metadata";
    private static final String KEY_DELETE_ORIGINAL_DEFAULT = "delete_original_default";
    private static final String KEY_CREATE_PARENT_FOLDER = "create_parent_folder";
    private static final String KEY_AUTO_NOMEDIA = "auto_create_nomedia";
    private static final String KEY_CHECK_BEFORE_CONVERT = "check_before_convert";
    private static final String KEY_HISTORY = "compression_history_json";
    private static final String KEY_RECYCLE_BIN = "recycle_bin_json";
    private static final int MAX_HISTORY_ENTRIES = 200;
    private static final long RECYCLE_RETENTION_DAYS = 30L;
    private static final long RECYCLE_RETENTION_MS = RECYCLE_RETENTION_DAYS * 24L * 60L * 60L * 1000L;

    private static final long MIN_VIDEO_BITRATE_BPS = 350_000L;
    private static final String TAG_SC_CONVERTED = "sc_converted";
    private static final double VID_HOG_MB_PER_MIN = 30.0;
    private static final double VID_MINIHOG_MB_PER_MIN = 15.0;
    private static final double VID_SAFE_TARGET_MB_PER_MIN = 14.0;
    private static final double VID_TARGET_SSIM = 0.85;
    private static final double VID_MIN_SSIM = 0.80;
    private static final double VID_SUSPICIOUS_MB_PER_MIN = 5.0;
    private static final int DECODE_TAIL_SEC = 5;
    private static final double LUMA_BLACK_MAX = 20.0;

    private static final Pattern YAVG_PATTERN = Pattern.compile("lavfi\\.signalstats\\.YAVG=([0-9]+(?:\\.[0-9]+)?)");
    private static final Pattern SSIM_PATTERN = Pattern.compile("All:([0-9]+(?:\\.[0-9]+)?)");
    private static final String[] BENIGN_ERR_PATTERNS = new String[]{
            "application provided invalid",
            "non monotonically increasing dts",
            "non-monotonous dts",
            "non-monotonic dts"
    };
    private static final String[] FILTER_NOISE_PATTERNS = new String[]{
            "failed to configure input pad",
            "error reinitializing filters",
            "failed to inject frame into filter network",
            "no such filter",
            "error while filtering",
            "reconfiguring filter graph"
    };
    private static final String[] HARMLESS_FFMPEG_LOG_PATTERNS = new String[]{
            "failed setup for format",
            "invalid nal unit size",
            "missing picture in access unit",
            "non-monotonous dts",
            "non-monotonic dts",
            "non monotonically increasing dts"
    };

    private static final String CODEC_HEVC = "hevc_mediacodec";
    private static final String CODEC_H264 = "h264_mediacodec";
    private static final String CODEC_MPEG4_FALLBACK = "mpeg4";

    private static final String AUDIO_COPY = "copy";
    private static final String AUDIO_AAC = "aac_128";

    private static final String IMG_FMT_WEBP_JPG = "webp_jpg";
    private static final String IMG_FMT_WEBP = "webp";
    private static final String IMG_FMT_JPG = "jpg";
    private static final String IMG_FMT_PNG = "png";

    private static final int BTN_PRIMARY_BLUE = 0xFF1565C0;
    private static final int BTN_PRIMARY_BLUE_PRESSED = 0xFF0D47A1;
    private static final int BTN_SUCCESS_GREEN = 0xFF2E7D32;
    private static final int BTN_SUCCESS_GREEN_PRESSED = 0xFF1B5E20;
    private static final int BTN_BASIC_INDIGO = 0xFF3949AB;
    private static final int BTN_BASIC_INDIGO_PRESSED = 0xFF283593;
    private static final int BTN_ADV_PURPLE = 0xFF6A1B9A;
    private static final int BTN_ADV_PURPLE_PRESSED = 0xFF4A148C;
    private static final int BTN_TEAL = 0xFF00796B;
    private static final int BTN_TEAL_PRESSED = 0xFF004D40;
    private static final int BTN_SLATE = 0xFF455A64;
    private static final int BTN_SLATE_PRESSED = 0xFF263238;
    private static final int BTN_WARNING_ORANGE = 0xFFE65100;
    private static final int BTN_WARNING_ORANGE_PRESSED = 0xFFBF360C;
    private static final int BTN_PAUSE_YELLOW = 0xFFFBC02D;
    private static final int BTN_PAUSE_YELLOW_PRESSED = 0xFFF9A825;
    private static final int BTN_PAUSE_YELLOW_TEXT = 0xFF1E293B;
    private static final int BTN_DANGER_RED = 0xFFC62828;
    private static final int BTN_DANGER_RED_PRESSED = 0xFF8E0000;
    private static final int BTN_SPONSOR_PINK = 0xFFDB2777;
    private static final int BTN_SPONSOR_PINK_PRESSED = 0xFFBE185D;
    private static final int BTN_CARD_BG = 0xFFE8F0FE;
    private static final int BTN_CARD_PRESSED = 0xFFD2E3FC;
    private static final int BTN_CARD_BORDER = 0xFF1565C0;
    private static final int BTN_CARD_TEXT = 0xFF0D47A1;

    private static final Set<String> VIDEO_EXTENSIONS = new HashSet<>(Arrays.asList(
            ".ts", ".m2ts", ".mts", ".mp4", ".mkv", ".mov", ".avi",
            ".webm", ".m4v", ".flv", ".3gp", ".wmv", ".rmvb"
    ));

    private static final Set<String> IMAGE_EXTENSIONS = new HashSet<>(Arrays.asList(
            ".jpg", ".jpeg", ".png", ".webp", ".bmp", ".heic", ".heif", ".tif", ".tiff"
    ));

    private enum MediaType {
        VIDEO, IMAGE, UNSUPPORTED
    }

    private static class Preset {
        String name;
        String videoCodec;
        int videoBitrateKbps;
        int videoMaxRes;
        String audioMode;
        String imageFormat;
        int imageQuality;
        int imageMaxRes;
        boolean preserveParentFolder;

        Preset copy() {
            Preset p = new Preset();
            p.name = name;
            p.videoCodec = videoCodec;
            p.videoBitrateKbps = videoBitrateKbps;
            p.videoMaxRes = videoMaxRes;
            p.audioMode = audioMode;
            p.imageFormat = imageFormat;
            p.imageQuality = imageQuality;
            p.imageMaxRes = imageMaxRes;
            p.preserveParentFolder = preserveParentFolder;
            return p;
        }

        static Preset createBalancedDefault() {
            Preset p = new Preset();
            p.name = "Balanced (Default)";
            p.videoCodec = CODEC_HEVC;
            p.videoBitrateKbps = 3000;
            p.videoMaxRes = 0;
            p.audioMode = AUDIO_COPY;
            p.imageFormat = IMG_FMT_WEBP_JPG;
            p.imageQuality = 84;
            p.imageMaxRes = 0;
            p.preserveParentFolder = false;
            return p;
        }

        static List<Preset> builtInPresets() {
            List<Preset> list = new ArrayList<>();

            list.add(createBalancedDefault());

            Preset small = createBalancedDefault();
            small.name = "Smallest Size";
            small.videoBitrateKbps = 1500;
            small.videoMaxRes = 720;
            small.audioMode = AUDIO_AAC;
            small.imageQuality = 75;
            small.imageMaxRes = 1280;
            list.add(small);

            Preset high = createBalancedDefault();
            high.name = "High Quality";
            high.videoBitrateKbps = 5000;
            high.imageQuality = 92;
            list.add(high);

            Preset compat = createBalancedDefault();
            compat.name = "Old Device Compat";
            compat.videoCodec = CODEC_H264;
            compat.videoBitrateKbps = 3000;
            compat.videoMaxRes = 1080;
            compat.audioMode = AUDIO_AAC;
            compat.imageFormat = IMG_FMT_JPG;
            compat.imageQuality = 84;
            list.add(compat);

            return list;
        }

        JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("name", name);
                obj.put("videoCodec", videoCodec);
                obj.put("videoBitrateKbps", videoBitrateKbps);
                obj.put("videoMaxRes", videoMaxRes);
                obj.put("audioMode", audioMode);
                obj.put("imageFormat", imageFormat);
                obj.put("imageQuality", imageQuality);
                obj.put("imageMaxRes", imageMaxRes);
                obj.put("preserveParentFolder", preserveParentFolder);
            } catch (Exception ignored) {
            }
            return obj;
        }

        void sanitize() {
            if (name == null || name.trim().isEmpty()) {
                name = "Custom Preset";
            } else {
                name = name.trim();
            }
            if (!CODEC_H264.equals(videoCodec) && !CODEC_HEVC.equals(videoCodec)) {
                videoCodec = CODEC_HEVC;
            }
            if (videoBitrateKbps < 350 || videoBitrateKbps > 50000) {
                videoBitrateKbps = (videoBitrateKbps > 50000) ? 50000 : 3000;
            }
            if (videoMaxRes < 0 || videoMaxRes > 4320) {
                videoMaxRes = 0;
            }
            if (!AUDIO_COPY.equals(audioMode) && !AUDIO_AAC.equals(audioMode)) {
                audioMode = AUDIO_COPY;
            }
            if (!IMG_FMT_WEBP_JPG.equals(imageFormat)
                    && !IMG_FMT_WEBP.equals(imageFormat)
                    && !IMG_FMT_JPG.equals(imageFormat)
                    && !IMG_FMT_PNG.equals(imageFormat)) {
                imageFormat = IMG_FMT_WEBP_JPG;
            }
            if (imageQuality <= 0) {
                imageQuality = 84;
            } else if (imageQuality > 99) {
                imageQuality = 99;
            }
            if (imageMaxRes < 0 || imageMaxRes > 16384) {
                imageMaxRes = 0;
            }
        }

        static Preset fromJson(JSONObject obj) {
            Preset p = createBalancedDefault();
            if (obj == null) return p;
            p.name = obj.optString("name", p.name);
            p.videoCodec = obj.optString("videoCodec", p.videoCodec);
            p.videoBitrateKbps = obj.optInt("videoBitrateKbps", p.videoBitrateKbps);
            p.videoMaxRes = obj.optInt("videoMaxRes", p.videoMaxRes);
            p.audioMode = obj.optString("audioMode", p.audioMode);
            p.imageFormat = obj.optString("imageFormat", p.imageFormat);
            p.imageQuality = obj.optInt("imageQuality", p.imageQuality);
            p.imageMaxRes = obj.optInt("imageMaxRes", p.imageMaxRes);
            p.preserveParentFolder = obj.optBoolean("preserveParentFolder", p.preserveParentFolder);
            p.sanitize();
            return p;
        }
    }

    private static class MediaItem {
        final Uri uri;
        final File sourceFile;
        final String displayName;
        final String mimeType;
        final MediaType mediaType;
        final String parentFolder;

        MediaItem(Uri uri, String displayName, String mimeType, MediaType mediaType, String parentFolder) {
            this.uri = uri;
            this.sourceFile = null;
            this.displayName = displayName;
            this.mimeType = mimeType;
            this.mediaType = mediaType;
            this.parentFolder = parentFolder;
        }

        MediaItem(File sourceFile, MediaType mediaType, String parentFolder) {
            this.uri = null;
            this.sourceFile = sourceFile;
            this.displayName = sourceFile.getName();
            this.mimeType = null;
            this.mediaType = mediaType;
            this.parentFolder = parentFolder;
        }
    }

    private static class ProcessedRecord {
        String itemId;
        String origName;
        String origPath;
        String origUri;
        long origSize;
        boolean origDeleted;
        String newName;
        String newPath;
        long newSize;
        boolean movedToOriginal;
        String method;
        long elapsedMs;
        long encodeElapsedMs;
        long durationMs;
        double speedX;
        double encodeSpeedX;
        String fallbackNote;

        JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("itemId", itemId);
                obj.put("origName", origName);
                obj.put("origPath", origPath != null ? origPath : "");
                obj.put("origUri", origUri != null ? origUri : "");
                obj.put("origSize", origSize);
                obj.put("origDeleted", origDeleted);
                obj.put("newName", newName);
                obj.put("newPath", newPath != null ? newPath : "");
                obj.put("newSize", newSize);
                obj.put("movedToOriginal", movedToOriginal);
                if (method != null && !method.isEmpty()) obj.put("method", method);
                if (elapsedMs > 0L) obj.put("elapsedMs", elapsedMs);
                if (encodeElapsedMs > 0L) obj.put("encodeElapsedMs", encodeElapsedMs);
                if (durationMs > 0L) obj.put("durationMs", durationMs);
                if (speedX > 0.0) obj.put("speedX", speedX);
                if (encodeSpeedX > 0.0) obj.put("encodeSpeedX", encodeSpeedX);
                if (fallbackNote != null && !fallbackNote.isEmpty()) obj.put("fallbackNote", fallbackNote);
            } catch (Exception ignored) {
            }
            return obj;
        }

        static ProcessedRecord fromJson(JSONObject obj) {
            ProcessedRecord r = new ProcessedRecord();
            if (obj == null) return r;
            r.itemId = obj.optString("itemId", "");
            r.origName = obj.optString("origName", "file");
            r.origPath = obj.optString("origPath", "");
            r.origUri = obj.optString("origUri", "");
            r.origSize = obj.optLong("origSize", 0);
            r.origDeleted = obj.optBoolean("origDeleted", false);
            r.newName = obj.optString("newName", r.origName);
            r.newPath = obj.optString("newPath", "");
            r.newSize = obj.optLong("newSize", 0);
            r.movedToOriginal = obj.optBoolean("movedToOriginal", false);
            r.method = obj.optString("method", "");
            r.elapsedMs = obj.optLong("elapsedMs", 0L);
            r.encodeElapsedMs = obj.optLong("encodeElapsedMs", 0L);
            r.durationMs = obj.optLong("durationMs", 0L);
            r.speedX = obj.optDouble("speedX", 0.0);
            r.encodeSpeedX = obj.optDouble("encodeSpeedX", 0.0);
            r.fallbackNote = obj.optString("fallbackNote", "");
            return r;
        }
    }

    private static class RecycleEntry {
        String trashId;
        String historyItemId;
        boolean isOriginal;
        String origName;
        String origPath;
        String trashedPath;
        long sizeBytes;
        long deletedAt;

        JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("trashId", trashId != null ? trashId : "");
                obj.put("historyItemId", historyItemId != null ? historyItemId : "");
                obj.put("isOriginal", isOriginal);
                obj.put("origName", origName != null ? origName : "");
                obj.put("origPath", origPath != null ? origPath : "");
                obj.put("trashedPath", trashedPath != null ? trashedPath : "");
                obj.put("sizeBytes", sizeBytes);
                obj.put("deletedAt", deletedAt);
            } catch (Exception ignored) {
            }
            return obj;
        }

        static RecycleEntry fromJson(JSONObject obj) {
            RecycleEntry e = new RecycleEntry();
            if (obj == null) return e;
            e.trashId = obj.optString("trashId", "");
            e.historyItemId = obj.optString("historyItemId", "");
            e.isOriginal = obj.optBoolean("isOriginal", true);
            e.origName = obj.optString("origName", "file");
            e.origPath = obj.optString("origPath", "");
            e.trashedPath = obj.optString("trashedPath", "");
            e.sizeBytes = obj.optLong("sizeBytes", 0);
            e.deletedAt = obj.optLong("deletedAt", 0);
            return e;
        }
    }

    private interface PresetCallback {
        void onSelected(Preset preset);
    }

    private interface ProgressCallback {
        void onUpdate(double fileFraction, String stage, boolean fileIndeterminate);
    }

    private interface NoticeCallback {
        void onNotice(String message);
    }

    private static class IndexedFolder {
        final File dir;
        final String relPath;
        final String relPathLower;

        IndexedFolder(File dir, String relPath) {
            this.dir = dir;
            this.relPath = relPath;
            this.relPathLower = relPath.toLowerCase(Locale.US);
        }
    }

    private static class CompressionJob {
        final ArrayList<MediaItem> items;
        final Preset preset;
        final boolean finishAfter;
        final boolean deleteOriginalsToBin;
        final boolean createParentFolder;
        final boolean checkBeforeConvert;
        final File saveBaseDir;
        final boolean preserveMeta;

        CompressionJob(
                List<MediaItem> items,
                Preset preset,
                boolean finishAfter,
                boolean deleteOriginalsToBin,
                boolean createParentFolder,
                boolean checkBeforeConvert,
                File saveBaseDir,
                boolean preserveMeta
        ) {
            this.items = new ArrayList<>(items);
            this.preset = preset != null ? preset.copy() : Preset.createBalancedDefault();
            this.finishAfter = finishAfter;
            this.deleteOriginalsToBin = deleteOriginalsToBin;
            this.createParentFolder = createParentFolder;
            this.checkBeforeConvert = checkBeforeConvert;
            this.saveBaseDir = saveBaseDir;
            this.preserveMeta = preserveMeta;
        }
    }

    private static class VideoProbeInfo {
        long durationMs = 0;
        long streamBitrateBps = 0;
        long audioBitrateBps = 0;
        long formatBitrateBps = 0;
        long realBitrateBps = 0;
        int width = 0;
        int height = 0;
        double fps = 0.0;
        String videoCodec = "";
        String audioCodec = "";
        boolean hasVideo = false;
        boolean hasAudio = false;
        boolean hasConvertedTag = false;
        long creationTimeMs = 0;
        boolean probeFailed = false;
        String probeError = "";
    }

    private static class PreCheckResult {
        final String status; // HOG, MINIHOG, OK, BROKEN, SUSPECT, ALREADY
        final String detail;
        final VideoProbeInfo probe;

        PreCheckResult(String status, String detail, VideoProbeInfo probe) {
            this.status = status;
            this.detail = detail;
            this.probe = probe;
        }
    }

    private ProgressBar progressFileBar;
    private ProgressBar progressTotalBar;
    private TextView progressFileTitleView;
    private TextView progressFileInfoView;
    private TextView progressFileEtaView;
    private TextView progressFileStageView;
    private TextView progressFileNoticeView;
    private TextView progressTotalLabelView;
    private TextView progressEtaView;
    private TextView progressQueueView;
    private TextView progressHeaderTitleView;
    private Button progressPauseBtn;
    private Button progressStopBtn;
    private View activeProgressScreenView;
    private Boolean lumaFilterAvailable = null;

    private static final Object queueLock = new Object();
    private static final ArrayDeque<CompressionJob> jobQueue = new ArrayDeque<>();
    private static final Set<String> activeJobItemKeys = new HashSet<>();
    private static final ArrayList<String> sessionErrorItems = new ArrayList<>();
    private static final ArrayList<String> sessionAlreadyConvertedNames = new ArrayList<>();
    private static final ArrayList<ProcessedRecord> sessionSkippedOriginalRecords = new ArrayList<>();
    private static int sessionBatchesCompleted = 0;
    private static double encTotalSec = 0.0;
    private static double encElapsedSec = 0.0;

    private static final Object controlLock = new Object();
    private static volatile boolean isPaused = false;
    private static volatile boolean isStopRequested = false;
    private static volatile boolean sessionWasStopped = false;
    private static volatile long activeFfmpegSessionId = -1L;
    private static volatile File activeTempOutputFile = null;
    private static volatile File pendingOneRunSaveDir = null;

    private static volatile boolean isProcessing = false;
    private static WeakReference<MainActivity> currentActivityRef = new WeakReference<>(null);
    private static volatile String activePresetName = "";
    private static volatile int activeTotalFiles = 0;
    private static volatile int activeCompletedFiles = 0;
    private static volatile String activeFileTitle = "Preparing...";
    private static volatile String activeFileInfo = "";
    private static volatile String activeFileEta = "";
    private static volatile String activeFileStage = "Starting...";
    private static volatile String activeFileNotice = "";
    private static volatile int activeFilePermille = 0;
    private static volatile boolean activeFileIndet = false;
    private static volatile int activeTotalPermille = 0;
    private static volatile int activeTotalPct = 0;
    private static volatile String activeTotalEtaText = "";

    private Preset activePreset;
    private List<ProcessedRecord> pendingTrashRecords;
    private Runnable pendingTrashCompleteCallback;

    private Runnable currentBackAction;
    private long lastBackPressMs = 0L;
    private boolean isOnLauncherScreen = false;
    private boolean isOnSettingsScreen = false;

    private Button permissionButton;
    private Button settingsBackgroundBtn;
    private TextView statusText;
    private TextView activeConfigText;
    private TextView mainSaveFolderLabel;
    private Switch mainAutoStartSwitch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        currentActivityRef = new WeakReference<>(this);

        StrictMode.VmPolicy.Builder builder = new StrictMode.VmPolicy.Builder();
        StrictMode.setVmPolicy(builder.build());

        activePreset = loadDefaultPreset();

        requestNotificationPermissionIfNeeded();
        ensureSaveBaseDir();
        if (hasStoragePermission()) {
            getRecycleBinDir();
        }
        new Thread(this::purgeExpiredRecycleBin).start();

        Intent intent = getIntent();
        boolean launchedFromHistory = intent != null && (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0;
        String action = (!launchedFromHistory && intent != null) ? intent.getAction() : null;

        if (Intent.ACTION_SEND.equals(action) || Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            if (!hasStoragePermission()) {
                requestStoragePermission(true);
                return;
            }
            handleShareIntent(intent);
            return;
        }

        if (isProcessing) {
            returnToActiveProgressScreen();
            return;
        }

        buildLauncherMenu();
        checkAndShowChangelogPopup();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        currentActivityRef = new WeakReference<>(this);
        setIntent(intent);
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_SEND.equals(action) || Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            if (!hasStoragePermission()) {
                requestStoragePermission(false);
                return;
            }
            handleShareIntent(intent);
            return;
        }
        if (isProcessing || intent.getBooleanExtra(EXTRA_OPEN_PROGRESS, false)) {
            if (isProcessing) {
                returnToActiveProgressScreen();
            }
        }
    }

    @Override
    protected void onDestroy() {
        MainActivity ref = currentActivityRef.get();
        if (ref == this) {
            currentActivityRef = new WeakReference<>(null);
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (currentBackAction != null) {
            currentBackAction.run();
            return;
        }
        if (isOnLauncherScreen) {
            long now = System.currentTimeMillis();
            if (now - lastBackPressMs <= 2000L) {
                lastBackPressMs = 0L;
                super.onBackPressed();
            } else {
                lastBackPressMs = now;
                Toast.makeText(this, "Press back again to exit", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        buildLauncherMenu();
    }

    @Override
    public boolean onCreateOptionsMenu(android.view.Menu menu) {
        if (!isOnLauncherScreen) {
            return super.onCreateOptionsMenu(menu);
        }
        android.view.MenuItem sponsorItem = menu.add(android.view.Menu.NONE, MENU_ID_SPONSOR, android.view.Menu.NONE, "Sponsor on GitHub ↗");
        sponsorItem.setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS);

        android.widget.FrameLayout actionWrap = new android.widget.FrameLayout(this);
        actionWrap.setPadding(dp(4), dp(6), dp(12), dp(6));

        LinearLayout sponsorPill = new LinearLayout(this);
        sponsorPill.setOrientation(LinearLayout.HORIZONTAL);
        sponsorPill.setGravity(Gravity.CENTER);
        sponsorPill.setPadding(dp(9), dp(4), dp(8), dp(4));
        sponsorPill.setContentDescription("Sponsor on GitHub (opens webpage)");
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setShape(GradientDrawable.RECTANGLE);
        pillBg.setCornerRadius(dp(16));
        pillBg.setColor(0xFFFFF1F2);
        pillBg.setStroke(dp(1), 0xFFFDA4AF);
        sponsorPill.setBackground(pillBg);
        sponsorPill.setClickable(true);
        sponsorPill.setFocusable(true);
        sponsorPill.setOnClickListener(v -> openExternalUrl(SPONSOR_URL));

        TextView heartTv = new TextView(this);
        heartTv.setText("♥");
        heartTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        heartTv.setTextColor(0xFFE11D48);
        sponsorPill.addView(heartTv);

        TextView arrowTv = new TextView(this);
        arrowTv.setText(" ↗");
        arrowTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        arrowTv.setTextColor(0xFF9F1239);
        sponsorPill.addView(arrowTv);

        actionWrap.addView(sponsorPill, new android.widget.FrameLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
        ));
        sponsorItem.setActionView(actionWrap);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(android.view.MenuItem item) {
        if (item != null && item.getItemId() == MENU_ID_SPONSOR) {
            openExternalUrl(SPONSOR_URL);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void clearShareIntent() {
        Intent clean = new Intent(this, MainActivity.class);
        clean.setAction(Intent.ACTION_MAIN);
        clean.addCategory(Intent.CATEGORY_LAUNCHER);
        setIntent(clean);
    }

    @Override
    protected void onResume() {
        super.onResume();
        currentActivityRef = new WeakReference<>(this);
        if (isOnSettingsScreen && settingsBackgroundBtn != null) {
            updateBackgroundButtonState(settingsBackgroundBtn);
        }
        if (isOnLauncherScreen) {
            if (permissionButton != null) {
                boolean granted = hasStoragePermission();
                permissionButton.setVisibility(granted ? View.GONE : View.VISIBLE);
                if (statusText != null && !isProcessing) {
                    statusText.setText(granted
                            ? "Ready. Internal storage writes directly at full speed."
                            : "Storage permission is required to save compressed files.");
                }
            }
            if (mainAutoStartSwitch != null) {
                mainAutoStartSwitch.setChecked(isAutoStartOnShare());
            }
            updateMainConfigSummary();
        }
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
    }

    private Preset loadDefaultPreset() {
        String json = prefs().getString(KEY_DEFAULT_PRESET, null);
        if (json == null) return Preset.createBalancedDefault();
        try {
            return Preset.fromJson(new JSONObject(json));
        } catch (Exception e) {
            return Preset.createBalancedDefault();
        }
    }

    private void saveDefaultPreset(Preset preset) {
        activePreset = preset.copy();
        prefs().edit().putString(KEY_DEFAULT_PRESET, activePreset.toJson().toString()).apply();
        updateMainConfigSummary();
    }

    private List<Preset> loadCustomPresets() {
        List<Preset> list = new ArrayList<>();
        String json = prefs().getString(KEY_CUSTOM_PRESETS, null);
        if (json == null) return list;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                list.add(Preset.fromJson(arr.getJSONObject(i)));
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    private void saveCustomPresets(List<Preset> presets) {
        JSONArray arr = new JSONArray();
        for (Preset p : presets) {
            arr.put(p.toJson());
        }
        prefs().edit().putString(KEY_CUSTOM_PRESETS, arr.toString()).apply();
    }

    private void saveOrUpdateCustomPreset(Preset preset) {
        if (preset == null) return;
        Preset clean = preset.copy();
        clean.sanitize();
        List<Preset> list = loadCustomPresets();
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).name.equalsIgnoreCase(clean.name)) {
                list.set(i, clean);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            list.add(clean);
        }
        saveCustomPresets(list);
    }

    private void deleteCustomPresetByName(String presetName) {
        if (presetName == null || presetName.trim().isEmpty()) return;
        List<Preset> list = loadCustomPresets();
        boolean removed = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).name.equalsIgnoreCase(presetName.trim())) {
                list.remove(i);
                removed = true;
            }
        }
        if (removed) {
            saveCustomPresets(list);
        }
    }

    private static boolean isBuiltInPresetName(String name) {
        if (name == null) return false;
        String t = name.trim();
        for (Preset b : Preset.builtInPresets()) {
            if (b.name.equalsIgnoreCase(t)) return true;
        }
        return false;
    }

    private File getDefaultCompressedDir() {
        return new File(Environment.getExternalStorageDirectory(), "DCIM/Compressed");
    }

    private File ensureSaveBaseDir() {
        File oneRun = pendingOneRunSaveDir;
        File dir = oneRun != null ? oneRun : getDefaultCompressedDir();
        if (!dir.exists()) {
            if (!dir.mkdirs()) {
                dir = getDefaultCompressedDir();
                if (!dir.exists()) dir.mkdirs();
            }
        }
        return dir;
    }

    private void setOneRunSaveDir(File dir) {
        // Clear any legacy saved custom path so the app always reverts to DCIM/Compressed after one run
        prefs().edit().remove(KEY_CUSTOM_SAVE_PATH).apply();
        if (dir == null || dir.getAbsolutePath().equalsIgnoreCase(getDefaultCompressedDir().getAbsolutePath())) {
            pendingOneRunSaveDir = null;
        } else {
            pendingOneRunSaveDir = dir;
        }
        updateMainConfigSummary();
    }

    private File consumeSaveDirForJob() {
        File chosen = ensureSaveBaseDir();
        pendingOneRunSaveDir = null;
        prefs().edit().remove(KEY_CUSTOM_SAVE_PATH).apply();
        updateMainConfigSummary();
        return chosen;
    }

    private void setCustomSavePath(String path) {
        if (path == null || path.trim().isEmpty()) {
            setOneRunSaveDir(null);
        } else {
            setOneRunSaveDir(new File(path.trim()));
        }
    }

    private boolean isAutoStartOnShare() {
        return prefs().getBoolean(KEY_AUTO_START_SHARE, false);
    }

    private void setAutoStartOnShare(boolean autoStart) {
        prefs().edit().putBoolean(KEY_AUTO_START_SHARE, autoStart).apply();
        updateMainConfigSummary();
    }

    private boolean isPreserveMetadataEnabled() {
        return prefs().getBoolean(KEY_PRESERVE_METADATA, true);
    }

    private void setPreserveMetadataEnabled(boolean enabled) {
        prefs().edit().putBoolean(KEY_PRESERVE_METADATA, enabled).apply();
        updateMainConfigSummary();
    }

    private boolean isDeleteOriginalDefault() {
        return prefs().getBoolean(KEY_DELETE_ORIGINAL_DEFAULT, false);
    }

    private void setDeleteOriginalDefault(boolean enabled) {
        prefs().edit().putBoolean(KEY_DELETE_ORIGINAL_DEFAULT, enabled).apply();
        updateMainConfigSummary();
    }

    private boolean isCreateParentFolderEnabled() {
        return prefs().getBoolean(KEY_CREATE_PARENT_FOLDER, false);
    }

    private void setCreateParentFolderEnabled(boolean enabled) {
        prefs().edit().putBoolean(KEY_CREATE_PARENT_FOLDER, enabled).commit();
        updateMainConfigSummary();
    }

    private boolean isAutoNoMediaEnabled() {
        return prefs().getBoolean(KEY_AUTO_NOMEDIA, true);
    }

    private void setAutoNoMediaEnabled(boolean enabled) {
        prefs().edit().putBoolean(KEY_AUTO_NOMEDIA, enabled).apply();
    }

    private boolean isCheckBeforeConvertEnabled() {
        return prefs().getBoolean(KEY_CHECK_BEFORE_CONVERT, true);
    }

    private void setCheckBeforeConvertEnabled(boolean enabled) {
        prefs().edit().putBoolean(KEY_CHECK_BEFORE_CONVERT, enabled).apply();
        updateMainConfigSummary();
    }

    private void ensureNoMediaFile(File dir) {
        if (!isAutoNoMediaEnabled() || dir == null) return;
        if (!dir.exists()) {
            dir.mkdirs();
        }
        File nomedia = new File(dir, ".nomedia");
        if (!nomedia.exists()) {
            try {
                nomedia.createNewFile();
            } catch (Exception ignored) {
            }
        }
    }

    private void resetAllToDefaults() {
        Preset def = Preset.createBalancedDefault();
        activePreset = def.copy();
        prefs().edit()
                .putString(KEY_DEFAULT_PRESET, def.toJson().toString())
                .remove(KEY_CUSTOM_SAVE_PATH)
                .putBoolean(KEY_AUTO_START_SHARE, false)
                .putBoolean(KEY_PRESERVE_METADATA, true)
                .putBoolean(KEY_DELETE_ORIGINAL_DEFAULT, false)
                .putBoolean(KEY_CREATE_PARENT_FOLDER, false)
                .putBoolean(KEY_AUTO_NOMEDIA, true)
                .putBoolean(KEY_CHECK_BEFORE_CONVERT, true)
                .commit();
        updateMainConfigSummary();
    }

    // --- SCREEN 1: MAIN MENU ---
    private void buildLauncherMenu() {
        setTitle("Super Compressor");
        currentBackAction = null;
        isOnLauncherScreen = true;
        isOnSettingsScreen = false;
        invalidateOptionsMenu();

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = dp(20);
        root.setPadding(pad, dp(16), pad, dp(24));

        // Neat app icon + centered title header
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER);
        headerRow.setPadding(0, dp(2), 0, dp(8));

        android.widget.ImageView appIconView = new android.widget.ImageView(this);
        appIconView.setImageResource(R.drawable.ic_launcher);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        iconLp.rightMargin = dp(10);
        headerRow.addView(appIconView, iconLp);

        TextView appTitleView = new TextView(this);
        appTitleView.setText("Super Compressor");
        appTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        appTitleView.setTypeface(Typeface.DEFAULT_BOLD);
        headerRow.addView(appTitleView);
        root.addView(headerRow, createMatchWrapParams(dp(6)));

        LinearLayout summaryCard = new LinearLayout(this);
        summaryCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sumBg = new GradientDrawable();
        sumBg.setColor(0xFFF8FAFC);
        sumBg.setCornerRadius(dp(12));
        sumBg.setStroke(dp(1), 0xFFCBD5E1);
        summaryCard.setBackground(sumBg);
        summaryCard.setPadding(dp(12), dp(10), dp(12), dp(10));

        activeConfigText = new TextView(this);
        activeConfigText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        activeConfigText.setTextColor(0xFF1E293B);
        activeConfigText.setGravity(Gravity.CENTER);
        activeConfigText.setSingleLine(false);
        summaryCard.addView(activeConfigText);
        root.addView(summaryCard, createMatchWrapParams(dp(12)));
        updateMainConfigSummary();

        // Prominent Auto-start on Share toggle card directly on main screen
        LinearLayout autoStartCard = new LinearLayout(this);
        autoStartCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xFFEFF6FF);
        cardBg.setCornerRadius(dp(12));
        cardBg.setStroke(dp(1), 0xFF93C5FD);
        autoStartCard.setBackground(cardBg);
        autoStartCard.setPadding(dp(12), dp(10), dp(12), dp(10));

        mainAutoStartSwitch = new Switch(this);
        mainAutoStartSwitch.setText("Auto-start on Share (skip confirmation screen)");
        mainAutoStartSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        mainAutoStartSwitch.setTextColor(0xFF0F172A);
        mainAutoStartSwitch.setTypeface(Typeface.DEFAULT_BOLD);
        mainAutoStartSwitch.setSingleLine(false);
        mainAutoStartSwitch.setChecked(isAutoStartOnShare());
        mainAutoStartSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> setAutoStartOnShare(isChecked));
        autoStartCard.addView(mainAutoStartSwitch, createMatchWrapParams(0));
        root.addView(autoStartCard, createMatchWrapParams(dp(10)));

        // Save Folder display + quick Change / Subfolder card on main screen
        root.addView(buildSaveFolderCard(
                isCreateParentFolderEnabled(),
                true,
                null,
                () -> {
                    if (!ensureStorageReadyForAction()) return;
                    showSaveLocationScreen(this::buildLauncherMenu);
                },
                () -> {
                    if (!ensureStorageReadyForAction()) return;
                    showCreateSubfolderDialog(getDefaultCompressedDir(), this::buildLauncherMenu);
                }
        ), createMatchWrapParams(dp(12)));

        permissionButton = createStyledButton("Grant Storage Permission", BTN_WARNING_ORANGE, BTN_WARNING_ORANGE_PRESSED, Color.WHITE);
        permissionButton.setOnClickListener(v -> requestStoragePermission(false));
        permissionButton.setVisibility(hasStoragePermission() ? View.GONE : View.VISIBLE);
        root.addView(permissionButton, createButtonLayoutParams());

        Button pickFilesBtn = createStyledButton("Pick Files (Multi-Select)", BTN_PRIMARY_BLUE, BTN_PRIMARY_BLUE_PRESSED, Color.WHITE);
        pickFilesBtn.setOnClickListener(v -> {
            if (!ensureStorageReadyForAction()) return;
            launchFilePicker();
        });
        root.addView(pickFilesBtn, createButtonLayoutParams());

        Button pickFolderMultiBtn = createStyledButton("Pick Folder(s) (Multi-Select)", BTN_PRIMARY_BLUE, BTN_PRIMARY_BLUE_PRESSED, Color.WHITE);
        pickFolderMultiBtn.setOnClickListener(v -> {
            if (!ensureStorageReadyForAction()) return;
            showMultiSelectFolderBrowser();
        });
        root.addView(pickFolderMultiBtn, createButtonLayoutParams());

        Button pickSingleFolderBtn = createStyledButton("Pick 1 Folder (System Picker)", BTN_PRIMARY_BLUE, BTN_PRIMARY_BLUE_PRESSED, Color.WHITE);
        pickSingleFolderBtn.setOnClickListener(v -> {
            if (!ensureStorageReadyForAction()) return;
            launchNativeSingleFolderPicker();
        });
        root.addView(pickSingleFolderBtn, createButtonLayoutParams());

        Button openFolderBtn = createStyledButton("Open Save Folder", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
        openFolderBtn.setOnClickListener(v -> openFolder(ensureSaveBaseDir(), false));
        root.addView(openFolderBtn, createButtonLayoutParams());

        Button historyBtn = createStyledButton("Compression History", BTN_SLATE, BTN_SLATE_PRESSED, Color.WHITE);
        historyBtn.setOnClickListener(v -> showHistoryScreen(0));
        root.addView(historyBtn, createButtonLayoutParams());

        Button settingsBtn = createStyledButton("Settings (Presets, Save Folder, Dates, Backup)", BTN_SLATE, BTN_SLATE_PRESSED, Color.WHITE);
        settingsBtn.setOnClickListener(v -> showSettingsScreen());
        root.addView(settingsBtn, createButtonLayoutParams());

        statusText = new TextView(this);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusText.setGravity(Gravity.CENTER);
        statusText.setPadding(0, dp(10), 0, 0);
        statusText.setText(hasStoragePermission()
                ? "Ready. Internal storage writes directly at full speed."
                : "Storage permission is required to save compressed files.");
        root.addView(statusText);

        scroll.addView(root);
        setContentView(scroll);
    }

    private long getAppVersionCode() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (Build.VERSION.SDK_INT >= 28) {
                return info.getLongVersionCode();
            }
            return info.versionCode;
        } catch (Exception ignored) {
            return 1L;
        }
    }

    private String getAppVersionName() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (info.versionName != null && !info.versionName.isEmpty()) {
                return info.versionName;
            }
        } catch (Exception ignored) {
        }
        return "1.0";
    }

    private static final class ChangelogEntry {
        final int rev;
        final String title;
        final String notes;

        ChangelogEntry(int rev, String title, String notes) {
            this.rev = rev;
            this.title = title;
            this.notes = notes;
        }
    }

    private static final ChangelogEntry[] CHANGELOG_ENTRIES = new ChangelogEntry[]{
            new ChangelogEntry(
                    9,
                    "Update 9 — Sponsor Button, Cleaner Notes & Settings",
                    "• Added a top-right heart Sponsor button on the Home screen and a Sponsor on GitHub button at the bottom of Settings.\n"
                    + "• Removed unused media permissions (READ_MEDIA_VIDEO / READ_MEDIA_IMAGES) and capped legacy storage permissions to Android 10.\n"
                    + "• Disabled the automatic What's New popup after updates by default (uncheck in Settings → About to show it).\n"
                    + "• Stopped showing already-OK skipped files inside the amber Notes box on the completion screen, keeping notes brief and expandable.\n"
                    + "• Replaced long description paragraphs in Settings with compact tappable ? help icons.\n"
                    + "• Fixed the notification showing a stuck 100% progress bar after completion.\n"
                    + "• Hardened FFmpeg fallbacks for odd-dimension/legacy AVIs (even dimensions + yuv420p) and reduced early batch ETA spikes on tiny first clips."
            ),
            new ChangelogEntry(
                    8,
                    "Update 8 — Non-Hog File Handling, Clean Home & Back Guard",
                    "• Already-OK (non-hog) files are now copied to your target folder; when Delete Originals is ON, the file is moved to the target folder and a restorable copy is saved in the 30-day Recycle Bin (with .nomedia always ensured).\n"
                    + "• Removed the What's New button from the Home screen (still available in Settings → About).\n"
                    + "• Tapping Done after conversion now resets the task to the Home screen so reopening from Recents always opens Home.\n"
                    + "• Pressing Back now steps back or returns to Home, and exiting from Home requires pressing Back again after a toast prompt."
            ),
            new ChangelogEntry(
                    7,
                    "Update 7 — Custom & Built-In Preset Audit Fixes",
                    "• Fixed video resolution caps (1080p, 720p, 480p) on non-default & custom presets so landscape videos scale to true 1080p/720p/480p instead of shrinking to 608p/404p/270p, and rounded both Media3 resize dimensions to even pixels.\n"
                    + "• Added full preset validation/sanitization on load, save, apply, and JSON backup import (with duplicate-name dedupe), blocked overwriting built-in preset names, added Delete for custom presets, and persisted presets chosen inside Settings.\n"
                    + "• Synced the H.264/HEVC switch in Basic mode, added 480p and 2560/1920/1024px image options in Advanced mode, and pre-filled custom preset names when saving.\n"
                    + "• Hardened custom JPG presets (yuvj420p fallback for PNG/10-bit HEIC), kept dropped-metadata & autorotate safety across image retries, capped image retry size to your preset's max side, guarded silent Media3 videos from AAC forcing, and kept 480p cap on software video fallback."
            ),
            new ChangelogEntry(
                    6,
                    "Update 6 — Stronger Media3 Bitrate Control & Cleaner Home",
                    "• Hardened Media3 GPU bitrate control: strict CBR fails fast instead of silently dropping your cap, peak bitrate is explicitly set alongside average bitrate, and a fast tighter Media3 retry (720p/480p) runs before ever falling back to FFmpeg.\n"
                    + "• Added encoder attempt info (CBR/VBR/Native + requested kbps) to Media3 fallback notes.\n"
                    + "• Removed Add to Obtainium and GitHub Releases buttons from inside the app (both remain on the GitHub README)."
            ),
            new ChangelogEntry(
                    5,
                    "Update 5 — Media3 1.11.1, Auto-Updates & 4 Safe Speedups",
                    "• Upgraded AndroidX Media3 Transformer to 1.11.1 with compileSdk 36 (keeping targetSdk 34 so your button layout stays unchanged) and AGP 8.10.1 / Gradle 8.11.1.\n"
                    + "• Unlocked GitHub Dependabot auto-updates for the latest minor/patch FFmpeg and Media3 releases (major jumps stay blocked; every PR still test-builds before merging for Obtainium).\n"
                    + "• Skipped duplicate probing of finished Media3 videos and skipped re-encoding audio that is already small AAC (<= 192 kbps).\n"
                    + "• Sped up the final SSIM quality check and FFmpeg fallback pre-check using hardware decoding and fps=5 sampling (same 0.85/0.80 quality guards)."
            ),
            new ChangelogEntry(
                    4,
                    "Update 4 — Faster Media3 Flow & What's New Controls",
                    "• Media3 GPU encodes directly without running the FFmpeg pre-flight test first; all mandatory post-encode duration, < 15 MB/min, and SSIM checks still run.\n"
                    + "• Completion summary now separates encode time/speed (x) from total time (with checks).\n"
                    + "• Simplified live test text to \"Testing...\".\n"
                    + "• Upgraded What's New popup: compares skipped updates across multiple versions, adds a \"Don't show again\" checkbox, and adds a What's New button + toggle in Settings → About."
            ),
            new ChangelogEntry(
                    3,
                    "Update 3 — Media3 HEVC Fix & Clearer Progress UI",
                    "• Fixed Media3 HEVC encoder rejection (clears mismatched avc1.*/hvc1.* codec tags, rounds odd fractional FPS, retries once with standard SDR BT.709 color & native bitrate mode, and shows concise failure cause).\n"
                    + "• Kept Media3 fallback/error reasons continuously visible in an amber banner during conversion and repeated them in the final summary.\n"
                    + "• Added detailed post-conversion summary showing method, time, speed (x), old → new size, saved space, and per-file details.\n"
                    + "• Recolored Pause to yellow (Resume stays green) and Stop to red."
            ),
            new ChangelogEntry(
                    2,
                    "Update 2 — Media3 GPU Engine & FFmpeg Speedups",
                    "• Added AndroidX Media3 Transformer (1.4.1) zero-copy hardware video engine with automatic FFmpeg fallback (-hwaccel mediacodec → CPU decode → backup codec → SW mpeg4).\n"
                    + "• Added live engine & speed readout while converting (e.g., Media3 GPU • 2.4x, FFmpeg HW • 1.9x).\n"
                    + "• Added instant container remux (-c:v copy) for non-MP4 videos already under 15 MB/min.\n"
                    + "• Added Windows CUDA/QSV zero-copy scaling, instant remux, and smart GPU-first pre-check.\n"
                    + "• Added Dependabot auto-updates for FFmpegKit and Media3 1.4.x, plus Add to Obtainium & GitHub links."
            ),
            new ChangelogEntry(
                    1,
                    "Update 1 — Core Quality Guards & Recycle Bin",
                    "• Strict < 15.0 MB/min video and < 0.5 MB/MP photo guards with sampled SSIM protection (0.85 target / 0.80 floor).\n"
                    + "• Skip already-converted & already-good files, 30-day Recycle Bin, Share Sheet support, metadata/timestamp preservation, custom presets, and JSON settings backup/restore."
            )
    };

    private void checkAndShowChangelogPopup() {
        SharedPreferences prefs = prefs();
        long currCode = getAppVersionCode();
        String currName = getAppVersionName();
        long prevCode = prefs.getLong(KEY_LAST_SEEN_VERSION_CODE, -1L);
        String prevName = prefs.getString(KEY_LAST_SEEN_VERSION_NAME, "");
        int prevRev = prefs.getInt(KEY_LAST_SEEN_CHANGELOG_REV, -1);
        boolean hidePopup = prefs.getBoolean(KEY_HIDE_CHANGELOG_POPUP, true);
        prefs.edit()
                .putLong(KEY_LAST_SEEN_VERSION_CODE, currCode)
                .putString(KEY_LAST_SEEN_VERSION_NAME, currName)
                .putInt(KEY_LAST_SEEN_CHANGELOG_REV, CURRENT_CHANGELOG_REV)
                .apply();
        if (!hidePopup && prevCode > 0L && currCode > prevCode) {
            showChangelogDialog(prevName, prevCode, prevRev, currName, currCode, true);
        }
    }

    private void showChangelogDialogManual() {
        SharedPreferences prefs = prefs();
        long currCode = getAppVersionCode();
        String currName = getAppVersionName();
        long prevCode = prefs.getLong(KEY_LAST_SEEN_VERSION_CODE, -1L);
        String prevName = prefs.getString(KEY_LAST_SEEN_VERSION_NAME, "");
        int prevRev = prefs.getInt(KEY_LAST_SEEN_CHANGELOG_REV, -1);
        showChangelogDialog(prevName, prevCode, prevRev, currName, currCode, false);
    }

    private void showChangelogDialog(String prevName, long prevCode, int prevRev, String currName, long currCode, boolean isUpgrade) {
        if (isFinishing() || isDestroyed()) return;
        String header;
        if (isUpgrade && prevCode > 0L) {
            String pLabel = (prevName != null && !prevName.isEmpty()) ? ("v" + prevName) : ("build " + prevCode);
            header = "Updated: " + pLabel + "  →  v" + currName + " (build " + currCode + ")";
        } else {
            header = "Installed Version: v" + currName + " (build " + currCode + ")";
        }

        List<ChangelogEntry> toShow = new ArrayList<>();
        if (isUpgrade && prevRev >= 0 && prevRev < CURRENT_CHANGELOG_REV) {
            for (ChangelogEntry entry : CHANGELOG_ENTRIES) {
                if (entry.rev > prevRev && entry.rev <= CURRENT_CHANGELOG_REV) {
                    toShow.add(entry);
                }
            }
        }
        if (toShow.isEmpty()) {
            for (ChangelogEntry entry : CHANGELOG_ENTRIES) {
                toShow.add(entry);
            }
        }

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(14), dp(20), dp(10));

        TextView verTv = new TextView(this);
        verTv.setText(header);
        verTv.setTypeface(null, Typeface.BOLD);
        verTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        verTv.setTextColor(Color.parseColor("#1565C0"));
        verTv.setPadding(0, 0, 0, dp(4));
        body.addView(verTv);

        if (isUpgrade && toShow.size() > 1 && prevRev >= 0 && prevRev < CURRENT_CHANGELOG_REV) {
            TextView jumpedTv = new TextView(this);
            jumpedTv.setText("Showing all changes across " + toShow.size() + " updates since your previous version.");
            jumpedTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            jumpedTv.setTextColor(Color.parseColor("#475569"));
            jumpedTv.setPadding(0, 0, 0, dp(10));
            body.addView(jumpedTv);
        }

        for (int i = 0; i < toShow.size(); i++) {
            ChangelogEntry entry = toShow.get(i);
            TextView titleTv = new TextView(this);
            titleTv.setText(entry.title);
            titleTv.setTypeface(null, Typeface.BOLD);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            titleTv.setTextColor(Color.parseColor("#0F172A"));
            titleTv.setPadding(0, i == 0 ? dp(6) : dp(12), 0, dp(4));
            body.addView(titleTv);

            TextView notesTv = new TextView(this);
            notesTv.setText(entry.notes);
            notesTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            notesTv.setLineSpacing(dp(2), 1.15f);
            notesTv.setTextColor(Color.parseColor("#334155"));
            notesTv.setSingleLine(false);
            body.addView(notesTv);
        }

        final SharedPreferences prefs = prefs();
        CheckBox dontShowCb = new CheckBox(this);
        dontShowCb.setText("Disable What's New popup after updates (uncheck to show)");
        dontShowCb.setChecked(prefs.getBoolean(KEY_HIDE_CHANGELOG_POPUP, true));
        dontShowCb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        dontShowCb.setPadding(0, dp(14), 0, dp(2));
        dontShowCb.setOnCheckedChangeListener((btn, isChecked) ->
                prefs.edit().putBoolean(KEY_HIDE_CHANGELOG_POPUP, isChecked).apply());
        body.addView(dontShowCb);

        TextView hintTv = new TextView(this);
        hintTv.setText("You can reopen What's New or re-enable this popup anytime in Settings → About.");
        hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hintTv.setTextColor(Color.parseColor("#64748B"));
        hintTv.setPadding(0, 0, 0, dp(4));
        body.addView(hintTv);

        scroll.addView(body);

        new AlertDialog.Builder(this)
                .setTitle(isUpgrade ? "What's New in Super Compressor" : "Changelog & Updates")
                .setView(scroll)
                .setPositiveButton("Got it", null)
                .show();
    }

    private void updateMainConfigSummary() {
        File saveDir = ensureSaveBaseDir();
        String relSave = formatRelativePathForDisplay(saveDir);
        String oneRunSuffix = pendingOneRunSaveDir != null ? " (this run only)" : "";
        boolean keepParent = isCreateParentFolderEnabled();
        if (mainSaveFolderLabel != null) {
            mainSaveFolderLabel.setText("Save to: " + relSave + (keepParent ? "/<ParentFolder>/" : "/") + oneRunSuffix);
        }
        if (activeConfigText == null || activePreset == null) return;
        String shareMode = isAutoStartOnShare() ? "Auto-start ON" : "1-tap Confirm";
        String metaMode = isPreserveMetadataEnabled() ? "ON" : "OFF";
        String delMode = isDeleteOriginalDefault() ? "ON (30d Bin)" : "OFF";
        String checkMode = isCheckBeforeConvertEnabled() ? "ON" : "OFF";
        activeConfigText.setText(
                "Active Preset: " + activePreset.name + "\n"
                        + describePresetFull(activePreset) + "\n"
                        + "Save Folder: " + relSave + "  |  Share: " + shareMode + "\n"
                        + "Pre-check: " + checkMode + "  |  Tags: " + metaMode + "  |  Delete: " + delMode
        );
    }

    private LinearLayout buildQuickCodecSwitchCard(Preset targetPreset, Runnable onChanged) {
        return buildQuickCodecSwitchCard(targetPreset, onChanged, null);
    }

    private LinearLayout buildQuickCodecSwitchCard(Preset targetPreset, Runnable onChanged, Runnable[] outSyncRef) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFEEF2FF);
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), 0xFFA5B4FC);
        card.setBackground(bg);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));

        boolean isH264 = CODEC_H264.equals(targetPreset.videoCodec);
        final boolean[] isSyncing = new boolean[]{false};
        Switch speedSwitch = new Switch(this);
        speedSwitch.setText(isH264
                ? "Fast Video Codec: H.264 ON (2-3x faster)"
                : "Fast Video Codec: HEVC (switch ON for faster H.264)");
        speedSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        speedSwitch.setTextColor(0xFF1E1B4B);
        speedSwitch.setTypeface(Typeface.DEFAULT_BOLD);
        speedSwitch.setSingleLine(false);
        speedSwitch.setChecked(isH264);
        speedSwitch.setOnCheckedChangeListener((b, checked) -> {
            if (isSyncing[0]) return;
            targetPreset.videoCodec = checked ? CODEC_H264 : CODEC_HEVC;
            speedSwitch.setText(checked
                    ? "Fast Video Codec: H.264 ON (2-3x faster)"
                    : "Fast Video Codec: HEVC (switch ON for faster H.264)");
            if (onChanged != null) onChanged.run();
        });
        if (outSyncRef != null && outSyncRef.length > 0) {
            outSyncRef[0] = () -> {
                isSyncing[0] = true;
                boolean h = CODEC_H264.equals(targetPreset.videoCodec);
                speedSwitch.setChecked(h);
                speedSwitch.setText(h
                        ? "Fast Video Codec: H.264 ON (2-3x faster)"
                        : "Fast Video Codec: HEVC (switch ON for faster H.264)");
                isSyncing[0] = false;
            };
        }
        card.addView(speedSwitch, createMatchWrapParams(dp(2)));

        TextView note = new TextView(this);
        note.setText("H.264 is usually 2-3x faster and works on older devices; HEVC makes smaller files.");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        note.setTextColor(0xFF3730A3);
        note.setSingleLine(false);
        card.addView(note, createMatchWrapParams(0));

        return card;
    }

    private LinearLayout buildSaveFolderCard(
            boolean createParentFolder,
            boolean isMainCard,
            TextView[] outLabelRef,
            Runnable onChangeFolder,
            Runnable onSubfolder
    ) {
        LinearLayout folderCard = new LinearLayout(this);
        folderCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFF0FDFA);
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), 0xFF5EEAD4);
        folderCard.setBackground(bg);
        folderCard.setPadding(dp(12), dp(10), dp(12), dp(10));

        String relPath = formatRelativePathForDisplay(ensureSaveBaseDir());
        String oneRunSuffix = pendingOneRunSaveDir != null ? " (this run only)" : "";
        TextView label = new TextView(this);
        label.setText("Save to: " + relPath + (createParentFolder ? "/<ParentFolder>/" : "/") + oneRunSuffix);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        label.setTextColor(0xFF0F172A);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setSingleLine(false);
        if (isMainCard) {
            mainSaveFolderLabel = label;
        }
        if (outLabelRef != null && outLabelRef.length > 0) {
            outLabelRef[0] = label;
        }
        folderCard.addView(label, createMatchWrapParams(dp(8)));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);

        Button changeBtn = createStyledButton("Change Folder", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
        changeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        changeBtn.setMinHeight(dp(46));
        changeBtn.setMinimumHeight(dp(46));
        changeBtn.setGravity(Gravity.CENTER);
        changeBtn.setPadding(dp(8), dp(10), dp(8), dp(10));
        changeBtn.setMaxLines(2);
        changeBtn.setOnClickListener(v -> onChangeFolder.run());
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        leftLp.setMargins(0, 0, dp(5), 0);
        row.addView(changeBtn, leftLp);

        Button subBtn = createStyledButton("New Subfolder", BTN_PRIMARY_BLUE, BTN_PRIMARY_BLUE_PRESSED, Color.WHITE);
        subBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        subBtn.setMinHeight(dp(46));
        subBtn.setMinimumHeight(dp(46));
        subBtn.setGravity(Gravity.CENTER);
        subBtn.setPadding(dp(8), dp(10), dp(8), dp(10));
        subBtn.setMaxLines(2);
        subBtn.setOnClickListener(v -> onSubfolder.run());
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        rightLp.setMargins(dp(5), 0, 0, 0);
        row.addView(subBtn, rightLp);

        folderCard.addView(row, createMatchWrapParams(0));
        return folderCard;
    }

    private LinearLayout createSubScreenBase(String screenTitle, Runnable onBack, LinearLayout outContentHost) {
        isOnLauncherScreen = false;
        isOnSettingsScreen = false;
        invalidateOptionsMenu();
        lastBackPressMs = 0L;
        mainSaveFolderLabel = null;
        setTitle(screenTitle);
        currentBackAction = onBack;

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);

        // Top bar with Back button
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(12), dp(10), dp(12), dp(10));

        Button backBtn = createOutlineButton("← Back", BTN_CARD_BORDER, BTN_CARD_BG, BTN_CARD_PRESSED, BTN_CARD_TEXT);
        backBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        backBtn.setOnClickListener(v -> onBack.run());
        topBar.addView(backBtn);

        TextView headerTitle = new TextView(this);
        headerTitle.setText(screenTitle);
        headerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        headerTitle.setTypeface(Typeface.DEFAULT_BOLD);
        headerTitle.setPadding(dp(12), 0, 0, 0);
        headerTitle.setSingleLine(false);
        topBar.addView(headerTitle);

        outer.addView(topBar);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1.0f
        ));
        scroll.setFillViewport(true);

        outContentHost.setOrientation(LinearLayout.VERTICAL);
        outContentHost.setPadding(dp(18), dp(8), dp(18), dp(24));
        scroll.addView(outContentHost);
        outer.addView(scroll);

        return outer;
    }

    // --- SCREEN 2: PRESETS — BASIC (SEPARATE WINDOW, COMPLETE UNWRAPPED TEXT) ---
    private void showBasicPresetScreen(Preset currentPreset, PresetCallback onChosen, Runnable onBack) {
        LinearLayout content = new LinearLayout(this);
        LinearLayout screen = createSubScreenBase("Presets — Basic", onBack, content);

        List<Preset> allPresets = new ArrayList<>();
        allPresets.addAll(Preset.builtInPresets());
        allPresets.addAll(loadCustomPresets());

        final Preset working = currentPreset.copy();

        content.addView(makeSectionTitle("Choose a Preset"));

        RadioGroup presetGroup = new RadioGroup(this);
        presetGroup.setOrientation(RadioGroup.VERTICAL);
        final List<RadioButton> presetRadios = new ArrayList<>();
        int selectedPresetIdx = 0;

        for (int i = 0; i < allPresets.size(); i++) {
            Preset p = allPresets.get(i);
            RadioButton rb = makeWrappedRadioButton(
                    p.name + "\n" + describePresetFull(p),
                    View.generateViewId()
            );
            rb.setTag(i);
            presetGroup.addView(rb);
            presetRadios.add(rb);
            if (p.name.equalsIgnoreCase(currentPreset.name)) {
                selectedPresetIdx = i;
            }
        }
        presetRadios.get(selectedPresetIdx).setChecked(true);
        content.addView(presetGroup);

        content.addView(makeSectionTitle("Image Output Format"));

        final String[] fmtValues = new String[]{IMG_FMT_WEBP_JPG, IMG_FMT_WEBP, IMG_FMT_JPG, IMG_FMT_PNG};
        final String[] fmtLabels = new String[]{
                "WebP saved as _webp.jpg (Default — small size, visible in all galleries)",
                "Real .webp (Native WebP format)",
                "Real .jpg (Universal JPEG compatibility)",
                "Lossless .png (Maximum quality, larger file)"
        };

        RadioGroup fmtGroup = new RadioGroup(this);
        fmtGroup.setOrientation(RadioGroup.VERTICAL);
        final List<RadioButton> fmtRadios = new ArrayList<>();
        int selectedFmtIdx = 0;
        for (int i = 0; i < fmtValues.length; i++) {
            RadioButton rb = makeWrappedRadioButton(fmtLabels[i], View.generateViewId());
            rb.setTag(i);
            fmtGroup.addView(rb);
            fmtRadios.add(rb);
            if (fmtValues[i].equals(working.imageFormat)) {
                selectedFmtIdx = i;
            }
        }
        fmtRadios.get(selectedFmtIdx).setChecked(true);
        content.addView(fmtGroup);

        final int builtInCount = Preset.builtInPresets().size();
        final int[] currentSelectedIdx = new int[]{selectedPresetIdx};
        final Runnable[] syncCodecSwitchRef = new Runnable[]{null};
        final Button deleteCustomBtn = createStyledButton("Delete Selected Custom Preset", BTN_DANGER_RED, BTN_DANGER_RED_PRESSED, Color.WHITE);
        deleteCustomBtn.setVisibility(selectedPresetIdx >= builtInCount ? View.VISIBLE : View.GONE);

        presetGroup.setOnCheckedChangeListener((group, checkedId) -> {
            View v = group.findViewById(checkedId);
            if (v == null || !(v.getTag() instanceof Integer)) return;
            int idx = (Integer) v.getTag();
            if (idx < 0 || idx >= allPresets.size()) return;
            currentSelectedIdx[0] = idx;
            Preset picked = allPresets.get(idx);
            working.name = picked.name;
            working.videoCodec = picked.videoCodec;
            working.videoBitrateKbps = picked.videoBitrateKbps;
            working.videoMaxRes = picked.videoMaxRes;
            working.audioMode = picked.audioMode;
            working.imageFormat = picked.imageFormat;
            working.imageQuality = picked.imageQuality;
            working.imageMaxRes = picked.imageMaxRes;
            working.preserveParentFolder = picked.preserveParentFolder;

            for (int i = 0; i < fmtValues.length; i++) {
                if (fmtValues[i].equals(working.imageFormat)) {
                    fmtRadios.get(i).setChecked(true);
                    break;
                }
            }
            if (syncCodecSwitchRef[0] != null) {
                syncCodecSwitchRef[0].run();
            }
            deleteCustomBtn.setVisibility(idx >= builtInCount ? View.VISIBLE : View.GONE);
        });

        fmtGroup.setOnCheckedChangeListener((group, checkedId) -> {
            View v = group.findViewById(checkedId);
            if (v == null || !(v.getTag() instanceof Integer)) return;
            int idx = (Integer) v.getTag();
            if (idx >= 0 && idx < fmtValues.length) {
                working.imageFormat = fmtValues[idx];
            }
        });

        content.addView(buildQuickCodecSwitchCard(working, null, syncCodecSwitchRef), createMatchWrapParams(dp(12)));

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(1, dp(8)));
        content.addView(spacer);

        Button useBtn = createStyledButton("Use This Preset", BTN_SUCCESS_GREEN, BTN_SUCCESS_GREEN_PRESSED, Color.WHITE);
        useBtn.setOnClickListener(v -> {
            working.sanitize();
            if (onChosen != null) onChosen.onSelected(working);
        });
        content.addView(useBtn, createButtonLayoutParams());

        Button saveDefaultBtn = createStyledButton("Save as Default", BTN_BASIC_INDIGO, BTN_BASIC_INDIGO_PRESSED, Color.WHITE);
        saveDefaultBtn.setOnClickListener(v -> {
            working.sanitize();
            saveDefaultPreset(working);
            Toast.makeText(this, "Saved \"" + working.name + "\" as default.", Toast.LENGTH_SHORT).show();
        });
        content.addView(saveDefaultBtn, createButtonLayoutParams());

        deleteCustomBtn.setOnClickListener(v -> {
            int idx = currentSelectedIdx[0];
            if (idx < builtInCount || idx >= allPresets.size()) return;
            String delName = allPresets.get(idx).name;
            new AlertDialog.Builder(this)
                    .setTitle("Delete Custom Preset?")
                    .setMessage("Delete \"" + delName + "\"?")
                    .setPositiveButton("Delete", (d, w) -> {
                        deleteCustomPresetByName(delName);
                        if (activePreset != null && activePreset.name.equalsIgnoreCase(delName)) {
                            saveDefaultPreset(Preset.createBalancedDefault());
                        }
                        Toast.makeText(this, "Deleted \"" + delName + "\".", Toast.LENGTH_SHORT).show();
                        showBasicPresetScreen(loadDefaultPreset(), onChosen, onBack);
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
        content.addView(deleteCustomBtn, createButtonLayoutParams());

        Button resetBtn = createStyledButton("Reset to Factory Default", BTN_DANGER_RED, BTN_DANGER_RED_PRESSED, Color.WHITE);
        resetBtn.setOnClickListener(v -> {
            resetAllToDefaults();
            Toast.makeText(this, "Reset preset and save location to factory defaults.", Toast.LENGTH_SHORT).show();
            showBasicPresetScreen(loadDefaultPreset(), onChosen, onBack);
        });
        content.addView(resetBtn, createButtonLayoutParams());

        setContentView(screen);
    }

    // --- SCREEN 3: PRESETS — ADVANCED (SEPARATE WINDOW, COMPLETE UNWRAPPED TEXT) ---
    private void showAdvancedPresetScreen(Preset currentPreset, PresetCallback onChosen, Runnable onBack) {
        LinearLayout content = new LinearLayout(this);
        LinearLayout screen = createSubScreenBase("Presets — Advanced", onBack, content);

        final Preset working = currentPreset.copy();

        // Video Codec
        final String[] codecVals = new String[]{CODEC_HEVC, CODEC_H264};
        final String[] codecLabels = new String[]{
                "HEVC / H.265 (hevc_mediacodec — smaller files)",
                "H.264 (h264_mediacodec — older device compatibility)"
        };
        addRadioSection(content, "Video Codec", codecLabels, indexOf(codecVals, working.videoCodec),
                idx -> working.videoCodec = codecVals[idx]);

        // Video Bitrate
        final int[] bitrateVals = new int[]{1000, 1500, 2000, 3000, 5000, 8000};
        final String[] bitrateLabels = new String[]{
                "1 Mbps (Very small)",
                "1.5 Mbps (Small)",
                "2 Mbps (Compact)",
                "3 Mbps (Balanced Default)",
                "5 Mbps (High quality)",
                "8 Mbps (Very high quality)"
        };
        addRadioSection(content, "Max Video Bitrate", bitrateLabels, indexOfInt(bitrateVals, working.videoBitrateKbps, 3),
                idx -> working.videoBitrateKbps = bitrateVals[idx]);

        // Video Max Resolution
        final int[] resVals = new int[]{0, 1080, 720, 480};
        final String[] resLabels = new String[]{
                "Original resolution (Keep source dimensions)",
                "Cap at 1080p",
                "Cap at 720p",
                "Cap at 480p"
        };
        addRadioSection(content, "Video Max Resolution", resLabels, indexOfInt(resVals, working.videoMaxRes, 0),
                idx -> working.videoMaxRes = resVals[idx]);

        // Audio Track
        final String[] audioVals = new String[]{AUDIO_COPY, AUDIO_AAC};
        final String[] audioLabels = new String[]{
                "Copy Original Audio (Automatic AAC fallback if needed)",
                "Re-encode Audio to AAC 128k"
        };
        addRadioSection(content, "Audio Track", audioLabels, indexOf(audioVals, working.audioMode),
                idx -> working.audioMode = audioVals[idx]);

        // Image Format
        final String[] fmtVals = new String[]{IMG_FMT_WEBP_JPG, IMG_FMT_WEBP, IMG_FMT_JPG, IMG_FMT_PNG};
        final String[] fmtLabels = new String[]{
                "WebP saved as _webp.jpg (Default)",
                "Real .webp (Native WebP)",
                "Real .jpg (Universal JPEG)",
                "Lossless .png"
        };
        addRadioSection(content, "Image Format", fmtLabels, indexOf(fmtVals, working.imageFormat),
                idx -> working.imageFormat = fmtVals[idx]);

        // Image Quality
        final int[] qVals = new int[]{50, 65, 75, 84, 92};
        final String[] qLabels = new String[]{
                "50 (Tiny)",
                "65 (Small)",
                "75 (Compact)",
                "84 (Balanced Default)",
                "92 (High quality)"
        };
        addRadioSection(content, "Image Quality", qLabels, indexOfInt(qVals, working.imageQuality, 3),
                idx -> working.imageQuality = qVals[idx]);

        // Image Max Side
        final int[] imgResVals = new int[]{0, 2560, 2048, 1920, 1280, 1024};
        final String[] imgResLabels = new String[]{
                "Original dimensions",
                "Max 2560px longest side",
                "Max 2048px longest side",
                "Max 1920px longest side",
                "Max 1280px longest side",
                "Max 1024px longest side"
        };
        addRadioSection(content, "Image Max Size", imgResLabels, indexOfInt(imgResVals, working.imageMaxRes, 0),
                idx -> working.imageMaxRes = imgResVals[idx]);

        CheckBox preserveFolderCb = new CheckBox(this);
        preserveFolderCb.setText("Create parent folder matching original folder name (default: OFF)");
        preserveFolderCb.setSingleLine(false);
        preserveFolderCb.setChecked(isCreateParentFolderEnabled());
        preserveFolderCb.setPadding(0, dp(10), 0, dp(12));
        preserveFolderCb.setOnCheckedChangeListener((b, checked) -> {
            working.preserveParentFolder = checked;
            setCreateParentFolderEnabled(checked);
        });
        content.addView(preserveFolderCb);

        Button applyBtn = createStyledButton("Apply This Preset", BTN_SUCCESS_GREEN, BTN_SUCCESS_GREEN_PRESSED, Color.WHITE);
        applyBtn.setOnClickListener(v -> {
            if ("Balanced (Default)".equals(working.name)) {
                working.name = "Custom";
            }
            working.sanitize();
            if (onChosen != null) onChosen.onSelected(working);
        });
        content.addView(applyBtn, createButtonLayoutParams());

        Button saveNamedBtn = createStyledButton("Save as Named Preset", BTN_ADV_PURPLE, BTN_ADV_PURPLE_PRESSED, Color.WHITE);
        saveNamedBtn.setOnClickListener(v -> {
            EditText nameInput = new EditText(this);
            nameInput.setHint("My Custom Preset");
            if (working.name != null && !working.name.trim().isEmpty()
                    && !isBuiltInPresetName(working.name)
                    && !"Custom".equalsIgnoreCase(working.name.trim())
                    && !"Custom Default".equalsIgnoreCase(working.name.trim())) {
                nameInput.setText(working.name.trim());
                nameInput.setSelection(nameInput.getText().length());
            }
            new AlertDialog.Builder(this)
                    .setTitle("Save Named Preset")
                    .setView(nameInput)
                    .setPositiveButton("Save", (d, w) -> {
                        String n = nameInput.getText().toString().trim();
                        if (n.isEmpty()) n = "Custom Preset";
                        if (isBuiltInPresetName(n)) {
                            Toast.makeText(this, "Please choose a name different from built-in presets.", Toast.LENGTH_LONG).show();
                            return;
                        }
                        working.name = n;
                        working.sanitize();
                        saveOrUpdateCustomPreset(working);
                        Toast.makeText(this, "Saved preset \"" + n + "\".", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
        content.addView(saveNamedBtn, createButtonLayoutParams());

        Button saveDefaultBtn = createStyledButton("Save as Default", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
        saveDefaultBtn.setOnClickListener(v -> {
            if ("Balanced (Default)".equals(working.name)) {
                working.name = "Custom Default";
            }
            working.sanitize();
            saveDefaultPreset(working);
            Toast.makeText(this, "Saved as default preset.", Toast.LENGTH_SHORT).show();
        });
        content.addView(saveDefaultBtn, createButtonLayoutParams());

        Button resetBtn = createStyledButton("Reset to Factory Default", BTN_DANGER_RED, BTN_DANGER_RED_PRESSED, Color.WHITE);
        resetBtn.setOnClickListener(v -> {
            resetAllToDefaults();
            Toast.makeText(this, "Reset to factory defaults.", Toast.LENGTH_SHORT).show();
            showAdvancedPresetScreen(loadDefaultPreset(), onChosen, onBack);
        });
        content.addView(resetBtn, createButtonLayoutParams());

        setContentView(screen);
    }

    private interface IntChoiceListener {
        void onChosen(int index);
    }

    private void addRadioSection(
            LinearLayout parent,
            String sectionTitle,
            String[] labels,
            int initialIndex,
            IntChoiceListener listener
    ) {
        parent.addView(makeSectionTitle(sectionTitle));
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(RadioGroup.VERTICAL);
        List<RadioButton> radios = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            RadioButton rb = makeWrappedRadioButton(labels[i], View.generateViewId());
            rb.setTag(i);
            group.addView(rb);
            radios.add(rb);
        }
        int safeIdx = Math.max(0, Math.min(initialIndex, radios.size() - 1));
        radios.get(safeIdx).setChecked(true);
        group.setOnCheckedChangeListener((g, checkedId) -> {
            View v = g.findViewById(checkedId);
            if (v != null && v.getTag() instanceof Integer) {
                listener.onChosen((Integer) v.getTag());
            }
        });
        parent.addView(group);
    }

    private TextView makeSectionTitle(String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setSingleLine(false);
        tv.setPadding(0, dp(12), 0, dp(4));
        return tv;
    }

    private void openExternalUrl(String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Could not open browser.", Toast.LENGTH_SHORT).show();
        }
    }

    private TextView makeHelpIconButton(String title, String description, int borderColor, int textColor) {
        TextView btn = new TextView(this);
        btn.setText("?");
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(textColor);
        btn.setGravity(Gravity.CENTER);
        btn.setContentDescription("Help: " + title);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xFFFFFFFF);
        bg.setStroke(dp(1), borderColor);
        btn.setBackground(bg);
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(description)
                .setPositiveButton("OK", null)
                .show());
        return btn;
    }

    private LinearLayout makeRowWithHelp(View control, String helpTitle, String helpText, int borderColor, int textColor) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ctrlLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(control, ctrlLp);
        LinearLayout.LayoutParams helpLp = new LinearLayout.LayoutParams(dp(26), dp(26));
        helpLp.leftMargin = dp(8);
        row.addView(makeHelpIconButton(helpTitle, helpText, borderColor, textColor), helpLp);
        return row;
    }

    private LinearLayout makeSectionTitleWithHelp(String title, String helpText) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(4));
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(tv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams helpLp = new LinearLayout.LayoutParams(dp(24), dp(24));
        helpLp.leftMargin = dp(8);
        row.addView(makeHelpIconButton(title, helpText, 0xFF94A3B8, 0xFF475569), helpLp);
        return row;
    }

    private RadioButton makeWrappedRadioButton(String text, int id) {
        RadioButton rb = new RadioButton(this);
        rb.setId(id);
        rb.setText(text);
        rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        rb.setSingleLine(false);
        rb.setPadding(dp(6), dp(6), dp(6), dp(6));
        return rb;
    }

    private LinearLayout.LayoutParams createMatchWrapParams(int bottomMarginPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.bottomMargin = bottomMarginPx;
        return lp;
    }

    // --- SCREEN 4: SAVE LOCATION (SEPARATE WINDOW) ---
    private void showSaveLocationScreen(Runnable onDone) {
        LinearLayout content = new LinearLayout(this);
        LinearLayout screen = createSubScreenBase("Change Save Location", onDone, content);

        final File storageRoot = Environment.getExternalStorageDirectory();
        final File[] currentDirHolder = new File[]{ensureSaveBaseDir()};
        if (!currentDirHolder[0].getAbsolutePath().startsWith(storageRoot.getAbsolutePath())) {
            currentDirHolder[0] = storageRoot;
        }

        TextView hintView = new TextView(this);
        hintView.setText("Fast: Internal storage folders (like DCIM/Compressed) write directly at full speed.\nSlow: External SD cards or remote/SAF folders require temporary cache copying.");
        hintView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hintView.setSingleLine(false);
        hintView.setPadding(0, dp(4), 0, dp(10));
        content.addView(hintView);

        TextView pathHeader = new TextView(this);
        pathHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        pathHeader.setTypeface(Typeface.DEFAULT_BOLD);
        pathHeader.setSingleLine(false);
        pathHeader.setPadding(0, dp(4), 0, dp(10));
        content.addView(pathHeader);

        Button useBtn = createStyledButton("Use Current Folder (This Run Only)", BTN_SUCCESS_GREEN, BTN_SUCCESS_GREEN_PRESSED, Color.WHITE);
        useBtn.setOnClickListener(v -> {
            setOneRunSaveDir(currentDirHolder[0]);
            Toast.makeText(this, "Using " + formatRelativePathForDisplay(currentDirHolder[0]) + " for this run (reverts to default next run).", Toast.LENGTH_SHORT).show();
            onDone.run();
        });
        content.addView(useBtn, createButtonLayoutParams());

        Button createSubBtn = createStyledButton("Create / Choose Subfolder in Default Folder", BTN_PRIMARY_BLUE, BTN_PRIMARY_BLUE_PRESSED, Color.WHITE);
        createSubBtn.setOnClickListener(v -> showCreateSubfolderDialog(getDefaultCompressedDir(), onDone));
        content.addView(createSubBtn, createButtonLayoutParams());

        Button resetBtn = createStyledButton("Reset to Default (DCIM/Compressed)", BTN_DANGER_RED, BTN_DANGER_RED_PRESSED, Color.WHITE);
        resetBtn.setOnClickListener(v -> {
            setCustomSavePath(null);
            Toast.makeText(this, "Reset save location to DCIM/Compressed.", Toast.LENGTH_SHORT).show();
            onDone.run();
        });
        content.addView(resetBtn, createButtonLayoutParams());

        LinearLayout listLayout = new LinearLayout(this);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        content.addView(listLayout);

        final Runnable refresh = new Runnable() {
            @Override
            public void run() {
                File cur = currentDirHolder[0];
                pathHeader.setText("Browsing: " + formatRelativePathForDisplay(cur));
                listLayout.removeAllViews();

                String rootAbs = storageRoot.getAbsolutePath();
                String curAbs = cur.getAbsolutePath();
                if (!curAbs.equals(rootAbs) && cur.getParentFile() != null) {
                    Button upBtn = createOutlineButton(".. (Up to parent folder)", BTN_CARD_BORDER, BTN_CARD_BG, BTN_CARD_PRESSED, BTN_CARD_TEXT);
                    upBtn.setOnClickListener(v -> {
                        currentDirHolder[0] = cur.getParentFile();
                        this.run();
                    });
                    listLayout.addView(upBtn, createButtonLayoutParams());
                }

                File[] children = cur.listFiles();
                if (children == null) return;
                ArrayList<File> subDirs = new ArrayList<>();
                for (File f : children) {
                    if (f.isDirectory() && !f.getName().startsWith(".")) {
                        subDirs.add(f);
                    }
                }
                subDirs.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (File sub : subDirs) {
                    Button row = createOutlineButton(sub.getName() + "/", BTN_CARD_BORDER, BTN_CARD_BG, BTN_CARD_PRESSED, BTN_CARD_TEXT);
                    row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                    row.setOnClickListener(v -> {
                        currentDirHolder[0] = sub;
                        this.run();
                    });
                    listLayout.addView(row, createButtonLayoutParams());
                }
            }
        };

        refresh.run();
        setContentView(screen);
    }

    private void showCreateSubfolderDialog(File baseFolder, Runnable onSelected) {
        if (!baseFolder.exists()) {
            baseFolder.mkdirs();
        }
        final ArrayList<File> existingSubs = new ArrayList<>();
        File[] rawChildren = baseFolder.listFiles();
        if (rawChildren != null) {
            for (File f : rawChildren) {
                if (f.isDirectory() && !f.getName().startsWith(".")) {
                    existingSubs.add(f);
                }
            }
            existingSubs.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        }

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(18), dp(10), dp(18), dp(4));

        TextView baseTv = new TextView(this);
        baseTv.setText("Default folder: " + formatRelativePathForDisplay(baseFolder));
        baseTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        baseTv.setTextColor(0xFF475569);
        baseTv.setPadding(0, 0, 0, dp(8));
        container.addView(baseTv);

        EditText nameInput = new EditText(this);
        nameInput.setHint("Type subfolder name (e.g. Vacation)");
        nameInput.setSingleLine(true);
        container.addView(nameInput, createMatchWrapParams(dp(8)));

        TextView statusTv = new TextView(this);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusTv.setSingleLine(false);
        statusTv.setPadding(0, 0, 0, dp(8));
        container.addView(statusTv);

        ScrollView listScroll = new ScrollView(this);
        LinearLayout matchesList = new LinearLayout(this);
        matchesList.setOrientation(LinearLayout.VERTICAL);
        listScroll.addView(matchesList);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(170)
        );
        container.addView(listScroll, scrollLp);

        final File[] exactMatchHolder = new File[]{null};
        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Create or Choose Subfolder")
                .setView(container)
                .setPositiveButton("Create & Use", null)
                .setNeutralButton("Use Default", (d, w) -> {
                    setCustomSavePath(null);
                    Toast.makeText(this, "Using default folder: " + formatRelativePathForDisplay(baseFolder), Toast.LENGTH_SHORT).show();
                    if (onSelected != null) onSelected.run();
                })
                .setNegativeButton("Cancel", null)
                .create();

        final Runnable refreshMatches = () -> {
            String raw = nameInput.getText() != null ? nameInput.getText().toString().trim() : "";
            String clean = sanitizeFolderName(raw);
            String queryLower = clean.toLowerCase(Locale.US);

            File exact = null;
            ArrayList<File> filtered = new ArrayList<>();
            for (File sub : existingSubs) {
                String subLower = sub.getName().toLowerCase(Locale.US);
                if (!queryLower.isEmpty() && subLower.equals(queryLower)) {
                    exact = sub;
                }
                if (queryLower.isEmpty() || subLower.contains(queryLower)) {
                    filtered.add(sub);
                }
            }
            exactMatchHolder[0] = exact;

            Button posBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (clean.isEmpty()) {
                statusTv.setText(existingSubs.isEmpty()
                        ? "No subfolders in default folder yet. Type a name to create one."
                        : "Existing subfolders (" + existingSubs.size() + "). Type a name to search or create one.");
                statusTv.setTextColor(0xFF475569);
                if (posBtn != null) {
                    posBtn.setText("Create & Use");
                    posBtn.setEnabled(false);
                }
            } else if (exact != null) {
                statusTv.setText("Folder \"" + exact.getName() + "\" already exists. Do you want to use it?");
                statusTv.setTextColor(0xFFB45309);
                statusTv.setTypeface(Typeface.DEFAULT_BOLD);
                if (posBtn != null) {
                    posBtn.setText("Use Existing");
                    posBtn.setEnabled(true);
                }
            } else {
                statusTv.setText("New folder will be created: " + formatRelativePathForDisplay(new File(baseFolder, clean)));
                statusTv.setTextColor(0xFF166534);
                statusTv.setTypeface(Typeface.DEFAULT);
                if (posBtn != null) {
                    posBtn.setText("Create & Use");
                    posBtn.setEnabled(true);
                }
            }

            matchesList.removeAllViews();
            if (filtered.isEmpty() && !queryLower.isEmpty()) {
                TextView emptyTv = new TextView(this);
                emptyTv.setText("No existing subfolder matches \"" + clean + "\".");
                emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                emptyTv.setTextColor(0xFF64748B);
                matchesList.addView(emptyTv);
            } else {
                for (File sub : filtered) {
                    final boolean isExact = (exact != null && sub.getAbsolutePath().equals(exact.getAbsolutePath()));
                    Button rowBtn = createOutlineButton(
                            (isExact ? "✓ " : "") + sub.getName() + "/",
                            isExact ? 0xFFF59E0B : BTN_CARD_BORDER,
                            isExact ? 0xFFFFFBEB : BTN_CARD_BG,
                            BTN_CARD_PRESSED,
                            BTN_CARD_TEXT
                    );
                    rowBtn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                    rowBtn.setMinHeight(dp(40));
                    rowBtn.setOnClickListener(v -> {
                        setOneRunSaveDir(sub);
                        Toast.makeText(this, "Using " + formatRelativePathForDisplay(sub) + " for this run (reverts to default next run).", Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                        if (onSelected != null) onSelected.run();
                    });
                    matchesList.addView(rowBtn, createButtonLayoutParams());
                }
            }
        };

        nameInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                refreshMatches.run();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        dialog.setOnShowListener(d -> {
            refreshMatches.run();
            Button posBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (posBtn != null) {
                posBtn.setOnClickListener(v -> {
                    String raw = nameInput.getText() != null ? nameInput.getText().toString().trim() : "";
                    String clean = sanitizeFolderName(raw);
                    if (clean.isEmpty()) {
                        Toast.makeText(this, "Please enter a valid folder name.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    File target = exactMatchHolder[0] != null ? exactMatchHolder[0] : new File(baseFolder, clean);
                    if (!target.exists() && !target.mkdirs()) {
                        Toast.makeText(this, "Could not create subfolder. Check storage permission.", Toast.LENGTH_LONG).show();
                        return;
                    }
                    ensureNoMediaFile(target);
                    setOneRunSaveDir(target);
                    String msg = exactMatchHolder[0] != null
                            ? "Using " + formatRelativePathForDisplay(target) + " for this run (reverts to default next run)."
                            : "Created " + formatRelativePathForDisplay(target) + " for this run (reverts to default next run).";
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                    if (onSelected != null) onSelected.run();
                });
            }
        });

        dialog.show();
    }

    // --- SCREEN 5: MULTI-SELECT FOLDER BROWSER WITH SEARCH (SEPARATE WINDOW) ---
    private void showMultiSelectFolderBrowser() {
        final AtomicBoolean screenActive = new AtomicBoolean(true);
        LinearLayout content = new LinearLayout(this);
        LinearLayout screen = createSubScreenBase("Pick Folder(s) (Multi-Select)", () -> {
            screenActive.set(false);
            buildLauncherMenu();
        }, content);

        final File storageRoot = Environment.getExternalStorageDirectory();
        final File saveBaseDir = ensureSaveBaseDir();
        final File[] currentDirHolder = new File[]{storageRoot};
        final Set<String> selectedPaths = new LinkedHashSet<>();
        final List<IndexedFolder> allIndexedFolders = new ArrayList<>();
        final AtomicBoolean indexingComplete = new AtomicBoolean(false);
        final List<File> currentlyVisibleFolders = new ArrayList<>();

        TextView hintView = new TextView(this);
        hintView.setText("Search any folder by name, or browse below. Tap a folder row to select/unselect it, or tap Open to browse inside.");
        hintView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hintView.setSingleLine(false);
        hintView.setPadding(0, dp(2), 0, dp(8));
        content.addView(hintView);

        // Search box + clear button row
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);

        EditText searchInput = new EditText(this);
        searchInput.setHint("Search folders (e.g. Camera, WhatsApp, Movies)...");
        searchInput.setHintTextColor(0xFF6B7280);
        searchInput.setTextColor(0xFF111827);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        searchInput.setSingleLine(true);
        GradientDrawable searchBg = new GradientDrawable();
        searchBg.setColor(Color.WHITE);
        searchBg.setCornerRadius(dp(10));
        searchBg.setStroke(dp(2), BTN_PRIMARY_BLUE);
        searchInput.setBackground(searchBg);
        searchInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        searchLp.rightMargin = dp(8);
        searchRow.addView(searchInput, searchLp);

        Button clearSearchBtn = createStyledButton("Clear", BTN_SLATE, BTN_SLATE_PRESSED, Color.WHITE);
        clearSearchBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        clearSearchBtn.setVisibility(View.GONE);
        searchRow.addView(clearSearchBtn);
        content.addView(searchRow, createMatchWrapParams(dp(10)));

        TextView pathHeader = new TextView(this);
        pathHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        pathHeader.setTypeface(Typeface.DEFAULT_BOLD);
        pathHeader.setSingleLine(false);
        pathHeader.setPadding(0, dp(2), 0, dp(8));
        content.addView(pathHeader);

        Button compressBtn = createStyledButton("Compress Selected Folders (0)", BTN_SUCCESS_GREEN, BTN_SUCCESS_GREEN_PRESSED, Color.WHITE);
        compressBtn.setEnabled(false);
        compressBtn.setOnClickListener(v -> {
            if (!selectedPaths.isEmpty()) {
                screenActive.set(false);
                ArrayList<String> chosen = new ArrayList<>(selectedPaths);
                buildLauncherMenu();
                scanSelectedFoldersAndCompress(chosen);
            }
        });
        content.addView(compressBtn, createButtonLayoutParams());

        // Quick selection action bar
        LinearLayout quickBar = new LinearLayout(this);
        quickBar.setOrientation(LinearLayout.HORIZONTAL);
        Button selectVisibleBtn = createStyledButton("Select Visible", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
        LinearLayout.LayoutParams leftBtnLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        leftBtnLp.rightMargin = dp(6);
        quickBar.addView(selectVisibleBtn, leftBtnLp);

        Button clearSelBtn = createStyledButton("Clear Selected", BTN_DANGER_RED, BTN_DANGER_RED_PRESSED, Color.WHITE);
        clearSelBtn.setEnabled(false);
        LinearLayout.LayoutParams rightBtnLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        rightBtnLp.leftMargin = dp(6);
        quickBar.addView(clearSelBtn, rightBtnLp);
        content.addView(quickBar, createMatchWrapParams(dp(10)));

        LinearLayout listLayout = new LinearLayout(this);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        content.addView(listLayout);

        final Runnable updateActionButtons = () -> {
            compressBtn.setEnabled(!selectedPaths.isEmpty());
            compressBtn.setText("Compress Selected Folders (" + selectedPaths.size() + ")");
            clearSelBtn.setEnabled(!selectedPaths.isEmpty());
            selectVisibleBtn.setEnabled(!currentlyVisibleFolders.isEmpty());
        };

        final Runnable refreshList = new Runnable() {
            @Override
            public void run() {
                String query = searchInput.getText() != null ? searchInput.getText().toString().trim() : "";
                clearSearchBtn.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);

                File cur = currentDirHolder[0];
                String rootAbs = storageRoot.getAbsolutePath();
                String curAbs = cur.getAbsolutePath();
                String relDisplay = curAbs.equals(rootAbs)
                        ? "/"
                        : curAbs.substring(Math.min(rootAbs.length(), curAbs.length()));

                listLayout.removeAllViews();
                currentlyVisibleFolders.clear();

                ArrayList<File> displayDirs = new ArrayList<>();
                boolean searchMode = !query.isEmpty();
                boolean truncated = false;

                if (searchMode) {
                    String[] tokens = query.toLowerCase(Locale.US).split("\\s+");
                    synchronized (allIndexedFolders) {
                        for (IndexedFolder entry : allIndexedFolders) {
                            boolean match = true;
                            for (String tok : tokens) {
                                if (!tok.isEmpty() && !entry.relPathLower.contains(tok)) {
                                    match = false;
                                    break;
                                }
                            }
                            if (match) {
                                if (displayDirs.size() >= 120) {
                                    truncated = true;
                                    break;
                                }
                                displayDirs.add(entry.dir);
                            }
                        }
                    }
                    final boolean isTruncated = truncated;
                    String statusSuffix = !indexingComplete.get() ? " (scanning...)" : "";
                    pathHeader.setText("Search \"" + query + "\": " + displayDirs.size()
                            + (isTruncated ? "+" : "") + " folder(s)" + statusSuffix
                            + "  •  " + selectedPaths.size() + " selected");
                } else {
                    pathHeader.setText("Location: " + relDisplay + "  •  " + selectedPaths.size() + " selected");

                    if (!curAbs.equals(rootAbs) && cur.getParentFile() != null) {
                        Button upBtn = createOutlineButton(".. (Up to parent folder)", BTN_CARD_BORDER, BTN_CARD_BG, BTN_CARD_PRESSED, BTN_CARD_TEXT);
                        upBtn.setOnClickListener(v -> {
                            currentDirHolder[0] = cur.getParentFile();
                            this.run();
                        });
                        listLayout.addView(upBtn, createButtonLayoutParams());
                    }

                    File[] children = cur.listFiles();
                    if (children == null) {
                        TextView empty = new TextView(MainActivity.this);
                        empty.setText("Unable to list this directory.");
                        empty.setPadding(dp(8), dp(12), dp(8), dp(12));
                        listLayout.addView(empty);
                        updateActionButtons.run();
                        return;
                    }

                    for (File f : children) {
                        if (f.isDirectory() && !f.getName().startsWith(".") && !isOutputDirectory(f, saveBaseDir)) {
                            displayDirs.add(f);
                        }
                    }
                    displayDirs.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                }

                currentlyVisibleFolders.addAll(displayDirs);
                updateActionButtons.run();

                if (displayDirs.isEmpty()) {
                    TextView none = new TextView(MainActivity.this);
                    if (searchMode && !indexingComplete.get()) {
                        none.setText("Scanning storage folders...");
                    } else if (searchMode) {
                        none.setText("No folders match \"" + query + "\".");
                    } else {
                        none.setText("(No subfolders here)");
                    }
                    none.setPadding(dp(8), dp(12), dp(8), dp(12));
                    listLayout.addView(none);
                    return;
                }

                for (File sub : displayDirs) {
                    String subPath = sub.getAbsolutePath();
                    boolean isSelected = selectedPaths.contains(subPath);

                    LinearLayout row = new LinearLayout(MainActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(8), dp(8), dp(8), dp(8));

                    GradientDrawable rowBg = new GradientDrawable();
                    rowBg.setCornerRadius(dp(10));
                    rowBg.setColor(isSelected ? 0xFFDCFCE7 : 0xFFF8FAFC);
                    rowBg.setStroke(dp(1), isSelected ? BTN_SUCCESS_GREEN : 0xFFCBD5E1);
                    row.setBackground(rowBg);

                    CheckBox cb = new CheckBox(MainActivity.this);
                    cb.setChecked(isSelected);
                    row.addView(cb);

                    LinearLayout labelCol = new LinearLayout(MainActivity.this);
                    labelCol.setOrientation(LinearLayout.VERTICAL);
                    labelCol.setPadding(dp(8), dp(2), dp(8), dp(2));
                    labelCol.setLayoutParams(new LinearLayout.LayoutParams(
                            0,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            1.0f
                    ));

                    TextView title = new TextView(MainActivity.this);
                    title.setText(sub.getName() + "/");
                    title.setTextColor(0xFF0F172A);
                    title.setTypeface(Typeface.DEFAULT_BOLD);
                    title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                    title.setSingleLine(false);
                    labelCol.addView(title);

                    String relFolderPath = subPath.startsWith(rootAbs + "/")
                            ? subPath.substring(rootAbs.length() + 1)
                            : subPath;
                    TextView subPathView = new TextView(MainActivity.this);
                    subPathView.setText(relFolderPath);
                    subPathView.setTextColor(0xFF475569);
                    subPathView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    subPathView.setSingleLine(false);
                    labelCol.addView(subPathView);

                    row.addView(labelCol);

                    Button openSubBtn = createOutlineButton("Open", BTN_CARD_BORDER, BTN_CARD_BG, BTN_CARD_PRESSED, BTN_CARD_TEXT);
                    openSubBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                    openSubBtn.setPadding(dp(12), dp(6), dp(12), dp(6));
                    openSubBtn.setOnClickListener(v -> {
                        currentDirHolder[0] = sub;
                        if (searchMode) {
                            searchInput.setText("");
                        } else {
                            this.run();
                        }
                    });
                    row.addView(openSubBtn);

                    final boolean rowTruncated = truncated;
                    Runnable applySelectionVisual = () -> {
                        boolean nowSelected = selectedPaths.contains(subPath);
                        GradientDrawable updatedBg = new GradientDrawable();
                        updatedBg.setCornerRadius(dp(10));
                        updatedBg.setColor(nowSelected ? 0xFFDCFCE7 : 0xFFF8FAFC);
                        updatedBg.setStroke(dp(1), nowSelected ? BTN_SUCCESS_GREEN : 0xFFCBD5E1);
                        row.setBackground(updatedBg);
                        if (searchMode) {
                            String statusSuffix = !indexingComplete.get() ? " (scanning...)" : "";
                            pathHeader.setText("Search \"" + query + "\": " + displayDirs.size()
                                    + (rowTruncated ? "+" : "") + " folder(s)" + statusSuffix
                                    + "  •  " + selectedPaths.size() + " selected");
                        } else {
                            pathHeader.setText("Location: " + relDisplay + "  •  " + selectedPaths.size() + " selected");
                        }
                        updateActionButtons.run();
                    };

                    cb.setOnCheckedChangeListener((buttonView, isChecked) -> {
                        if (isChecked) {
                            selectedPaths.add(subPath);
                        } else {
                            selectedPaths.remove(subPath);
                        }
                        applySelectionVisual.run();
                    });

                    labelCol.setOnClickListener(v -> cb.setChecked(!cb.isChecked()));

                    listLayout.addView(row, createMatchWrapParams(dp(8)));
                }

                if (truncated) {
                    TextView moreNote = new TextView(MainActivity.this);
                    moreNote.setText("Showing first 120 matches. Type more letters to narrow down.");
                    moreNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    moreNote.setPadding(dp(4), dp(4), dp(4), dp(8));
                    listLayout.addView(moreNote);
                }
            }
        };

        selectVisibleBtn.setOnClickListener(v -> {
            for (File f : currentlyVisibleFolders) {
                selectedPaths.add(f.getAbsolutePath());
            }
            refreshList.run();
        });

        clearSelBtn.setOnClickListener(v -> {
            selectedPaths.clear();
            refreshList.run();
        });

        clearSearchBtn.setOnClickListener(v -> searchInput.setText(""));

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                refreshList.run();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        new Thread(() -> {
            List<IndexedFolder> scanned = indexFoldersUnderRoot(storageRoot, saveBaseDir, 5000, 8);
            synchronized (allIndexedFolders) {
                allIndexedFolders.clear();
                allIndexedFolders.addAll(scanned);
            }
            indexingComplete.set(true);
            runOnUiThread(() -> {
                if (!screenActive.get() || isFinishing() || isDestroyed()) return;
                String currentQuery = searchInput.getText() != null ? searchInput.getText().toString().trim() : "";
                if (!currentQuery.isEmpty()) {
                    refreshList.run();
                }
            });
        }).start();

        refreshList.run();
        setContentView(screen);
    }

    private List<IndexedFolder> indexFoldersUnderRoot(File storageRoot, File saveBaseDir, int maxFolders, int maxDepth) {
        List<IndexedFolder> results = new ArrayList<>();
        String rootAbs = storageRoot.getAbsolutePath();
        ArrayDeque<File> queue = new ArrayDeque<>();
        ArrayDeque<Integer> depths = new ArrayDeque<>();
        queue.add(storageRoot);
        depths.add(0);

        while (!queue.isEmpty() && results.size() < maxFolders) {
            File dir = queue.poll();
            int depth = depths.poll();
            if (depth >= maxDepth) continue;

            File[] children = dir.listFiles();
            if (children == null) continue;
            Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));

            for (File child : children) {
                if (!child.isDirectory()) continue;
                String name = child.getName();
                if (name.startsWith(".")) continue;
                if (isOutputDirectory(child, saveBaseDir)) continue;

                String abs = child.getAbsolutePath();
                String rel = abs.startsWith(rootAbs + "/") ? abs.substring(rootAbs.length() + 1) : name;
                String relLower = rel.toLowerCase(Locale.US);
                if (relLower.equals("android/data")
                        || relLower.equals("android/obb")
                        || relLower.equals("android/obj")) {
                    continue;
                }

                results.add(new IndexedFolder(child, rel));
                if (results.size() >= maxFolders) break;
                queue.add(child);
                depths.add(depth + 1);
            }
        }
        return results;
    }

    // --- SCREEN 6: COMPRESSION HISTORY (BATCHES / OLD FILES / NEW FILES / RECYCLE BIN TABS) ---
    private void showHistoryScreen(int initialTab) {
        final int activeTab = (initialTab >= 0 && initialTab <= 3) ? initialTab : 0;
        LinearLayout content = new LinearLayout(this);
        String screenTitle = activeTab == 3 ? "Recycle Bin (30-Day)" : "Compression History";
        // Back on tabs 1..3 returns to tab 0 (Batches); Back on tab 0 returns to Home screen
        Runnable backAction = (activeTab == 0) ? this::buildLauncherMenu : () -> showHistoryScreen(0);
        LinearLayout screen = createSubScreenBase(screenTitle, backAction, content);

        int binCount = getRecycleBinCount();

        // Single clean horizontal tab bar with active bottom underline indicator
        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackgroundColor(Color.WHITE);

        String[] tabNames = new String[]{"Batches", "Old", "New", "Bin (" + binCount + ")"};
        for (int t = 0; t < 4; t++) {
            final int tabIdx = t;
            boolean isActive = (t == activeTab);
            int activeColor = (t == 3) ? BTN_WARNING_ORANGE : BTN_PRIMARY_BLUE;

            LinearLayout tabItem = new LinearLayout(this);
            tabItem.setOrientation(LinearLayout.VERTICAL);
            tabItem.setGravity(Gravity.CENTER_HORIZONTAL);
            tabItem.setClickable(true);
            tabItem.setFocusable(true);
            tabItem.setBackgroundColor(isActive ? 0xFFF8FAFC : Color.WHITE);
            tabItem.setOnClickListener(v -> showHistoryScreen(tabIdx));

            TextView tabLabel = new TextView(this);
            tabLabel.setText(tabNames[t]);
            tabLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            tabLabel.setGravity(Gravity.CENTER);
            tabLabel.setSingleLine(true);
            tabLabel.setTypeface(isActive ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tabLabel.setTextColor(isActive ? activeColor : 0xFF64748B);
            tabLabel.setPadding(dp(4), dp(12), dp(4), dp(10));
            tabItem.addView(tabLabel, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));

            View indicator = new View(this);
            indicator.setBackgroundColor(isActive ? activeColor : 0xFFE2E8F0);
            tabItem.addView(indicator, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(isActive ? 3 : 1)
            ));

            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
            tabBar.addView(tabItem, tlp);
        }
        content.addView(tabBar, createMatchWrapParams(dp(12)));

        if (activeTab == 3) {
            buildHistoryRecycleBinTab(content);
            setContentView(screen);
            return;
        }

        JSONArray arr = loadHistoryArray();
        if (arr.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText("No compression history yet.");
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            empty.setPadding(0, dp(16), 0, dp(16));
            content.addView(empty);
            setContentView(screen);
            return;
        }

        if (activeTab == 0) {
            buildHistoryBatchesTab(content, arr);
        } else if (activeTab == 1) {
            buildHistoryOldFilesTab(content, arr);
        } else {
            buildHistoryNewFilesTab(content, arr);
        }

        setContentView(screen);
    }

    private void buildHistoryBatchesTab(LinearLayout content, JSONArray arr) {
        Button clearBtn = createStyledButton("Clear All History", BTN_DANGER_RED, BTN_DANGER_RED_PRESSED, Color.WHITE);
        clearBtn.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("Clear History")
                    .setMessage("Remove all history records? (This will not delete your files.)")
                    .setPositiveButton("Clear", (d, w) -> {
                        prefs().edit().remove(KEY_HISTORY).apply();
                        Toast.makeText(this, "History cleared.", Toast.LENGTH_SHORT).show();
                        showHistoryScreen(0);
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
        content.addView(clearBtn, createButtonLayoutParams());

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            if (obj == null) continue;
            long time = obj.optLong("time", 0);
            String preset = obj.optString("preset", "Default");
            int ok = obj.optInt("succeeded", 0);
            int tot = obj.optInt("total", 0);
            long origB = obj.optLong("origBytes", 0);
            long outB = obj.optLong("outBytes", 0);
            String dest = obj.optString("destPath", "");
            JSONArray itemsArr = obj.optJSONArray("items");
            int trackedCount = itemsArr != null ? itemsArr.length() : 0;

            LinearLayout cardBox = new LinearLayout(this);
            cardBox.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(12));
            bg.setColor(0xFFF8FAFC);
            bg.setStroke(dp(1), 0xFFCBD5E1);
            cardBox.setBackground(bg);
            cardBox.setPadding(dp(12), dp(12), dp(12), dp(12));

            TextView card = new TextView(this);
            card.setText(String.format(
                    Locale.getDefault(),
                    "%s  •  %d/%d file(s)\nPreset: %s\n%s → %s (%d%% saved)\nFolder: %s",
                    sdf.format(new Date(time)),
                    ok,
                    tot,
                    preset,
                    formatSizeMb(origB),
                    formatSizeMb(outB),
                    origB > 0 ? (int) Math.round(((origB - outB) * 100.0) / origB) : 0,
                    dest
            ));
            card.setTextColor(0xFF0F172A);
            card.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            card.setSingleLine(false);
            card.setPadding(0, 0, 0, dp(8));
            cardBox.addView(card);

            if (!dest.isEmpty()) {
                Button openBtn = createStyledButton("Open Folder", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
                openBtn.setOnClickListener(v -> openFolder(new File(dest), false));
                cardBox.addView(openBtn, createButtonLayoutParams());
            }

            if (trackedCount > 0) {
                LinearLayout rowBtns = new LinearLayout(this);
                rowBtns.setOrientation(LinearLayout.HORIZONTAL);

                Button oldTabBtn = createStyledButton("Old Files (" + trackedCount + ")", BTN_WARNING_ORANGE, BTN_WARNING_ORANGE_PRESSED, Color.WHITE);
                oldTabBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                oldTabBtn.setOnClickListener(v -> showHistoryScreen(1));
                LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                lp1.rightMargin = dp(6);
                rowBtns.addView(oldTabBtn, lp1);

                Button newTabBtn = createStyledButton("New Files (" + trackedCount + ")", BTN_ADV_PURPLE, BTN_ADV_PURPLE_PRESSED, Color.WHITE);
                newTabBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                newTabBtn.setOnClickListener(v -> showHistoryScreen(2));
                LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                lp2.leftMargin = dp(6);
                rowBtns.addView(newTabBtn, lp2);

                cardBox.addView(rowBtns, createMatchWrapParams(0));
            }

            content.addView(cardBox, createMatchWrapParams(dp(12)));
        }
    }

    private void buildHistoryOldFilesTab(LinearLayout content, JSONArray arr) {
        final Set<String> selectedItemIds = new LinkedHashSet<>();
        final List<ProcessedRecord> allSelectable = new ArrayList<>();
        final Map<String, CheckBox> itemCheckBoxes = new HashMap<>();

        TextView info = new TextView(this);
        info.setText("Original source files grouped by conversion date/batch. Deleting moves files to this app's Recycle Bin and permanently removes them after 30 days.");
        info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        info.setSingleLine(false);
        info.setPadding(0, 0, 0, dp(8));
        content.addView(info);

        Button deleteSelectedBtn = createStyledButton("Move Selected Old Files to Recycle Bin (0)", BTN_DANGER_RED, BTN_DANGER_RED_PRESSED, Color.WHITE);
        deleteSelectedBtn.setEnabled(false);
        content.addView(deleteSelectedBtn, createButtonLayoutParams());

        LinearLayout quickBar = new LinearLayout(this);
        quickBar.setOrientation(LinearLayout.HORIZONTAL);
        Button selectAllBtn = createStyledButton("Select All Existing", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
        LinearLayout.LayoutParams q1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        q1.rightMargin = dp(6);
        quickBar.addView(selectAllBtn, q1);

        Button clearSelBtn = createStyledButton("Clear Selection", BTN_SLATE, BTN_SLATE_PRESSED, Color.WHITE);
        clearSelBtn.setEnabled(false);
        LinearLayout.LayoutParams q2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        q2.leftMargin = dp(6);
        quickBar.addView(clearSelBtn, q2);
        content.addView(quickBar, createMatchWrapParams(dp(12)));

        final Runnable updateButtons = () -> {
            deleteSelectedBtn.setEnabled(!selectedItemIds.isEmpty());
            deleteSelectedBtn.setText("Move Selected Old Files to Recycle Bin (" + selectedItemIds.size() + ")");
            clearSelBtn.setEnabled(!selectedItemIds.isEmpty());
        };

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
        int renderedCount = 0;

        for (int b = 0; b < arr.length(); b++) {
            JSONObject batch = arr.optJSONObject(b);
            if (batch == null) continue;
            JSONArray itemsArr = batch.optJSONArray("items");
            if (itemsArr == null || itemsArr.length() == 0) continue;

            long time = batch.optLong("time", 0);
            String preset = batch.optString("preset", "Default");
            final List<ProcessedRecord> batchExisting = new ArrayList<>();
            List<ProcessedRecord> batchRecords = new ArrayList<>();

            for (int j = 0; j < itemsArr.length(); j++) {
                ProcessedRecord rec = ProcessedRecord.fromJson(itemsArr.optJSONObject(j));
                if (rec.itemId.isEmpty()) {
                    rec.itemId = b + "_" + j;
                }
                if (isOriginalRecordExisting(rec)) {
                    batchExisting.add(rec);
                    allSelectable.add(rec);
                }
                batchRecords.add(rec);
            }

            if (batchRecords.isEmpty()) continue;
            renderedCount++;

            LinearLayout batchHeader = new LinearLayout(this);
            batchHeader.setOrientation(LinearLayout.HORIZONTAL);
            batchHeader.setGravity(Gravity.CENTER_VERTICAL);
            batchHeader.setPadding(dp(10), dp(8), dp(10), dp(8));
            GradientDrawable hb = new GradientDrawable();
            hb.setCornerRadius(dp(10));
            hb.setColor(0xFFE2E8F0);
            batchHeader.setBackground(hb);

            TextView batchTitle = new TextView(this);
            batchTitle.setText(sdf.format(new Date(time)) + " • " + preset + "\n" + batchExisting.size() + " existing / " + batchRecords.size() + " total");
            batchTitle.setTextColor(0xFF0F172A);
            batchTitle.setTypeface(Typeface.DEFAULT_BOLD);
            batchTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            batchTitle.setSingleLine(false);
            batchTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
            batchHeader.addView(batchTitle);

            if (!batchExisting.isEmpty()) {
                Button selBatchBtn = createOutlineButton("Select Batch", BTN_CARD_BORDER, BTN_CARD_BG, BTN_CARD_PRESSED, BTN_CARD_TEXT);
                selBatchBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                selBatchBtn.setPadding(dp(10), dp(6), dp(10), dp(6));
                selBatchBtn.setOnClickListener(v -> {
                    boolean allAlreadySelected = true;
                    for (ProcessedRecord r : batchExisting) {
                        if (!selectedItemIds.contains(r.itemId)) {
                            allAlreadySelected = false;
                            break;
                        }
                    }
                    for (ProcessedRecord r : batchExisting) {
                        if (allAlreadySelected) selectedItemIds.remove(r.itemId);
                        else selectedItemIds.add(r.itemId);
                        CheckBox cb = itemCheckBoxes.get(r.itemId);
                        if (cb != null) cb.setChecked(!allAlreadySelected);
                    }
                    updateButtons.run();
                });
                batchHeader.addView(selBatchBtn);
            }
            content.addView(batchHeader, createMatchWrapParams(dp(8)));

            for (ProcessedRecord rec : batchRecords) {
                boolean exists = isOriginalRecordExisting(rec);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(8), dp(8), dp(8), dp(8));

                GradientDrawable rowBg = new GradientDrawable();
                rowBg.setCornerRadius(dp(10));
                rowBg.setColor(exists ? 0xFFFFFBEB : 0xFFF1F5F9);
                rowBg.setStroke(dp(1), exists ? 0xFFF59E0B : 0xFFCBD5E1);
                row.setBackground(rowBg);

                CheckBox cb = new CheckBox(this);
                cb.setEnabled(exists);
                cb.setChecked(false);
                if (exists) {
                    itemCheckBoxes.put(rec.itemId, cb);
                }
                row.addView(cb);

                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding(dp(8), 0, dp(4), 0);
                col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));

                TextView nameTv = new TextView(this);
                nameTv.setText(rec.origName + "  (" + formatSizeMb(rec.origSize) + ")");
                nameTv.setTextColor(exists ? 0xFF0F172A : 0xFF64748B);
                nameTv.setTypeface(Typeface.DEFAULT_BOLD);
                nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                nameTv.setSingleLine(false);
                col.addView(nameTv);

                TextView subTv = new TextView(this);
                String locText = !rec.origPath.isEmpty() ? rec.origPath : rec.origUri;
                subTv.setText((exists ? "Original exists: " : "Deleted ✓  (") + locText + (exists ? "" : ")"));
                subTv.setTextColor(exists ? 0xFF92400E : 0xFF64748B);
                subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                subTv.setSingleLine(false);
                col.addView(subTv);

                row.addView(col);

                if (exists) {
                    final String itemId = rec.itemId;
                    cb.setOnCheckedChangeListener((bView, checked) -> {
                        if (checked) selectedItemIds.add(itemId);
                        else selectedItemIds.remove(itemId);
                        GradientDrawable updated = new GradientDrawable();
                        updated.setCornerRadius(dp(10));
                        updated.setColor(checked ? 0xFFFEE2E2 : 0xFFFFFBEB);
                        updated.setStroke(dp(1), checked ? BTN_DANGER_RED : 0xFFF59E0B);
                        row.setBackground(updated);
                        updateButtons.run();
                    });
                    col.setOnClickListener(v -> cb.setChecked(!cb.isChecked()));
                }

                content.addView(row, createMatchWrapParams(dp(8)));
            }
        }

        if (renderedCount == 0) {
            TextView noItems = new TextView(this);
            noItems.setText("Older history entries do not list individual files. New compressions will list all original and compressed files here.");
            noItems.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            noItems.setSingleLine(false);
            noItems.setPadding(0, dp(12), 0, dp(12));
            content.addView(noItems);
        }

        selectAllBtn.setEnabled(!allSelectable.isEmpty());
        selectAllBtn.setOnClickListener(v -> {
            for (ProcessedRecord r : allSelectable) {
                selectedItemIds.add(r.itemId);
                CheckBox cb = itemCheckBoxes.get(r.itemId);
                if (cb != null) cb.setChecked(true);
            }
            updateButtons.run();
        });

        clearSelBtn.setOnClickListener(v -> {
            selectedItemIds.clear();
            for (CheckBox cb : itemCheckBoxes.values()) {
                cb.setChecked(false);
            }
            updateButtons.run();
        });

        deleteSelectedBtn.setOnClickListener(v -> {
            if (selectedItemIds.isEmpty()) return;
            List<ProcessedRecord> toDelete = new ArrayList<>();
            for (ProcessedRecord r : allSelectable) {
                if (selectedItemIds.contains(r.itemId)) toDelete.add(r);
            }
            if (toDelete.isEmpty()) return;

            new AlertDialog.Builder(this)
                    .setTitle("Move Originals to Recycle Bin")
                    .setMessage("Move " + toDelete.size() + " selected original file(s) to the Recycle Bin? They will be permanently deleted after 30 days.")
                    .setPositiveButton("Move to Bin", (d, w) -> deleteOriginalRecordsWithFallback(toDelete, () -> showHistoryScreen(1)))
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }

    private void buildHistoryNewFilesTab(LinearLayout content, JSONArray arr) {
        final Set<String> selectedItemIds = new LinkedHashSet<>();
        final List<ProcessedRecord> allExistingNew = new ArrayList<>();
        final Map<String, CheckBox> itemCheckBoxes = new HashMap<>();

        TextView info = new TextView(this);
        info.setText("Newly compressed files grouped by conversion date/batch. Move selected files to replace originals, or move unwanted compressed files to the 30-day Recycle Bin.");
        info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        info.setSingleLine(false);
        info.setPadding(0, 0, 0, dp(8));
        content.addView(info);

        Button moveReplaceBtn = createStyledButton("Move Selected & Replace Originals (0)", BTN_ADV_PURPLE, BTN_ADV_PURPLE_PRESSED, Color.WHITE);
        moveReplaceBtn.setEnabled(false);
        content.addView(moveReplaceBtn, createButtonLayoutParams());

        Button deleteNewBtn = createStyledButton("Move Selected New Files to Recycle Bin (0)", BTN_DANGER_RED, BTN_DANGER_RED_PRESSED, Color.WHITE);
        deleteNewBtn.setEnabled(false);
        content.addView(deleteNewBtn, createButtonLayoutParams());

        LinearLayout quickBar = new LinearLayout(this);
        quickBar.setOrientation(LinearLayout.HORIZONTAL);
        Button selectAllBtn = createStyledButton("Select All Movable", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
        LinearLayout.LayoutParams q1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        q1.rightMargin = dp(6);
        quickBar.addView(selectAllBtn, q1);

        Button clearSelBtn = createStyledButton("Clear Selection", BTN_SLATE, BTN_SLATE_PRESSED, Color.WHITE);
        clearSelBtn.setEnabled(false);
        LinearLayout.LayoutParams q2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        q2.leftMargin = dp(6);
        quickBar.addView(clearSelBtn, q2);
        content.addView(quickBar, createMatchWrapParams(dp(12)));

        final Runnable updateButtons = () -> {
            int count = selectedItemIds.size();
            moveReplaceBtn.setEnabled(count > 0);
            moveReplaceBtn.setText("Move Selected & Replace Originals (" + count + ")");
            deleteNewBtn.setEnabled(count > 0);
            deleteNewBtn.setText("Move Selected New Files to Recycle Bin (" + count + ")");
            clearSelBtn.setEnabled(count > 0);
        };

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
        int renderedCount = 0;

        for (int b = 0; b < arr.length(); b++) {
            JSONObject batch = arr.optJSONObject(b);
            if (batch == null) continue;
            JSONArray itemsArr = batch.optJSONArray("items");
            if (itemsArr == null || itemsArr.length() == 0) continue;

            long time = batch.optLong("time", 0);
            String preset = batch.optString("preset", "Default");
            final List<ProcessedRecord> batchMovable = new ArrayList<>();
            List<ProcessedRecord> batchRecords = new ArrayList<>();

            for (int j = 0; j < itemsArr.length(); j++) {
                ProcessedRecord rec = ProcessedRecord.fromJson(itemsArr.optJSONObject(j));
                if (rec.itemId.isEmpty()) {
                    rec.itemId = b + "_" + j;
                }
                if (isNewRecordExisting(rec)) {
                    allExistingNew.add(rec);
                    if (canMoveToOriginalFolder(rec) && !rec.movedToOriginal) {
                        batchMovable.add(rec);
                    }
                }
                batchRecords.add(rec);
            }

            if (batchRecords.isEmpty()) continue;
            renderedCount++;

            LinearLayout batchHeader = new LinearLayout(this);
            batchHeader.setOrientation(LinearLayout.HORIZONTAL);
            batchHeader.setGravity(Gravity.CENTER_VERTICAL);
            batchHeader.setPadding(dp(10), dp(8), dp(10), dp(8));
            GradientDrawable hb = new GradientDrawable();
            hb.setCornerRadius(dp(10));
            hb.setColor(0xFFE2E8F0);
            batchHeader.setBackground(hb);

            TextView batchTitle = new TextView(this);
            batchTitle.setText(sdf.format(new Date(time)) + " • " + preset + "\n" + batchRecords.size() + " new file(s)");
            batchTitle.setTextColor(0xFF0F172A);
            batchTitle.setTypeface(Typeface.DEFAULT_BOLD);
            batchTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            batchTitle.setSingleLine(false);
            batchTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));
            batchHeader.addView(batchTitle);

            if (!batchMovable.isEmpty()) {
                Button selBatchBtn = createOutlineButton("Select Batch", BTN_CARD_BORDER, BTN_CARD_BG, BTN_CARD_PRESSED, BTN_CARD_TEXT);
                selBatchBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                selBatchBtn.setPadding(dp(10), dp(6), dp(10), dp(6));
                selBatchBtn.setOnClickListener(v -> {
                    boolean allAlreadySelected = true;
                    for (ProcessedRecord r : batchMovable) {
                        if (!selectedItemIds.contains(r.itemId)) {
                            allAlreadySelected = false;
                            break;
                        }
                    }
                    for (ProcessedRecord r : batchMovable) {
                        if (allAlreadySelected) selectedItemIds.remove(r.itemId);
                        else selectedItemIds.add(r.itemId);
                        CheckBox cb = itemCheckBoxes.get(r.itemId);
                        if (cb != null) cb.setChecked(!allAlreadySelected);
                    }
                    updateButtons.run();
                });
                batchHeader.addView(selBatchBtn);
            }
            content.addView(batchHeader, createMatchWrapParams(dp(8)));

            for (ProcessedRecord rec : batchRecords) {
                boolean exists = isNewRecordExisting(rec);
                boolean canMove = exists && canMoveToOriginalFolder(rec);

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(8), dp(8), dp(8), dp(8));

                GradientDrawable rowBg = new GradientDrawable();
                rowBg.setCornerRadius(dp(10));
                rowBg.setColor(exists ? 0xFFF8FAFC : 0xFFF1F5F9);
                rowBg.setStroke(dp(1), exists ? 0xFFCBD5E1 : 0xFFE2E8F0);
                row.setBackground(rowBg);

                CheckBox cb = new CheckBox(this);
                cb.setEnabled(exists);
                cb.setChecked(false);
                if (exists) {
                    itemCheckBoxes.put(rec.itemId, cb);
                }
                row.addView(cb);

                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding(dp(8), 0, dp(4), 0);
                col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));

                int savedPct = rec.origSize > 0
                        ? (int) Math.round(((rec.origSize - rec.newSize) * 100.0) / rec.origSize)
                        : 0;
                TextView nameTv = new TextView(this);
                nameTv.setText(rec.newName + "  (" + formatSizeMb(rec.newSize) + ", -" + savedPct + "%)");
                nameTv.setTextColor(exists ? 0xFF0F172A : 0xFF64748B);
                nameTv.setTypeface(Typeface.DEFAULT_BOLD);
                nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                nameTv.setSingleLine(false);
                col.addView(nameTv);

                TextView subTv = new TextView(this);
                String targetLine;
                if (!exists) {
                    targetLine = "File no longer at: " + rec.newPath;
                } else if (rec.movedToOriginal) {
                    targetLine = "Moved to original location ✓\n" + rec.newPath;
                } else if (canMove) {
                    File origParent = new File(rec.origPath).getParentFile();
                    targetLine = "Current: " + rec.newPath + "\nWill replace into: " + (origParent != null ? origParent.getAbsolutePath() : "");
                } else {
                    targetLine = "Current: " + rec.newPath + "\nOriginal folder path unknown (cannot auto-move)";
                }
                subTv.setText(targetLine);
                subTv.setTextColor(rec.movedToOriginal ? 0xFF15803D : 0xFF475569);
                subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                subTv.setSingleLine(false);
                col.addView(subTv);

                row.addView(col);

                if (exists) {
                    final String itemId = rec.itemId;
                    cb.setOnCheckedChangeListener((bView, checked) -> {
                        if (checked) selectedItemIds.add(itemId);
                        else selectedItemIds.remove(itemId);
                        GradientDrawable updated = new GradientDrawable();
                        updated.setCornerRadius(dp(10));
                        updated.setColor(checked ? 0xFFF3E8FF : 0xFFF8FAFC);
                        updated.setStroke(dp(1), checked ? BTN_ADV_PURPLE : 0xFFCBD5E1);
                        row.setBackground(updated);
                        updateButtons.run();
                    });
                    col.setOnClickListener(v -> cb.setChecked(!cb.isChecked()));
                }

                content.addView(row, createMatchWrapParams(dp(8)));
            }
        }

        if (renderedCount == 0) {
            TextView noItems = new TextView(this);
            noItems.setText("Older history entries do not list individual files. New compressions will list all original and compressed files here.");
            noItems.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            noItems.setSingleLine(false);
            noItems.setPadding(0, dp(12), 0, dp(12));
            content.addView(noItems);
        }

        List<ProcessedRecord> allMovable = new ArrayList<>();
        for (ProcessedRecord r : allExistingNew) {
            if (canMoveToOriginalFolder(r) && !r.movedToOriginal) {
                allMovable.add(r);
            }
        }

        selectAllBtn.setEnabled(!allMovable.isEmpty());
        selectAllBtn.setOnClickListener(v -> {
            for (ProcessedRecord r : allMovable) {
                selectedItemIds.add(r.itemId);
                CheckBox cb = itemCheckBoxes.get(r.itemId);
                if (cb != null) cb.setChecked(true);
            }
            updateButtons.run();
        });

        clearSelBtn.setOnClickListener(v -> {
            selectedItemIds.clear();
            for (CheckBox cb : itemCheckBoxes.values()) {
                cb.setChecked(false);
            }
            updateButtons.run();
        });

        moveReplaceBtn.setOnClickListener(v -> {
            if (selectedItemIds.isEmpty()) return;
            List<ProcessedRecord> toMove = new ArrayList<>();
            for (ProcessedRecord r : allExistingNew) {
                if (selectedItemIds.contains(r.itemId)) toMove.add(r);
            }
            if (toMove.isEmpty()) return;

            new AlertDialog.Builder(this)
                    .setTitle("Move & Replace Originals")
                    .setMessage("Move " + toMove.size() + " compressed file(s) back to their original folders and move the original files to the 30-day Recycle Bin?")
                    .setPositiveButton("Move & Replace", (d, w) -> moveNewRecordsToOriginalAndReplace(toMove, () -> showHistoryScreen(2)))
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        deleteNewBtn.setOnClickListener(v -> {
            if (selectedItemIds.isEmpty()) return;
            List<ProcessedRecord> toDel = new ArrayList<>();
            for (ProcessedRecord r : allExistingNew) {
                if (selectedItemIds.contains(r.itemId)) toDel.add(r);
            }
            if (toDel.isEmpty()) return;

            new AlertDialog.Builder(this)
                    .setTitle("Move Compressed Files to Recycle Bin")
                    .setMessage("Move " + toDel.size() + " selected compressed file(s) to the Recycle Bin? They will be permanently deleted after 30 days.")
                    .setPositiveButton("Move to Bin", (d, w) -> moveNewRecordsToRecycleBin(toDel, () -> showHistoryScreen(2)))
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }

    private void buildHistoryRecycleBinTab(LinearLayout content) {
        purgeExpiredRecycleBin();
        final List<RecycleEntry> entries = loadActiveRecycleEntries();
        final Set<String> selectedTrashIds = new LinkedHashSet<>();
        final Map<String, CheckBox> itemCheckBoxes = new HashMap<>();

        long totalBytes = 0;
        for (RecycleEntry e : entries) {
            totalBytes += Math.max(0, e.sizeBytes);
        }

        LinearLayout infoBox = new LinearLayout(this);
        infoBox.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable ib = new GradientDrawable();
        ib.setCornerRadius(dp(10));
        ib.setColor(0xFFFFF7ED);
        ib.setStroke(dp(1), 0xFFFDBA74);
        infoBox.setBackground(ib);
        infoBox.setPadding(dp(12), dp(10), dp(12), dp(10));

        TextView info = new TextView(this);
        info.setText("App Recycle Bin: " + entries.size() + " file(s) (" + formatSizeMb(totalBytes) + ")\n"
                + "Files deleted in Super Compressor are stored in DCIM/Compressed/.RecycleBin and automatically deleted permanently after 30 days.\n"
                + "(Android does not share one global bin across apps—Gallery and MiXplorer keep separate bins.)");
        info.setTextColor(0xFF7C2D12);
        info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        info.setSingleLine(false);
        infoBox.addView(info);
        content.addView(infoBox, createMatchWrapParams(dp(12)));

        Button openBinFolderBtn = createStyledButton("Open Recycle Bin Folder", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
        openBinFolderBtn.setOnClickListener(v -> openFolder(getRecycleBinDir(), false));
        content.addView(openBinFolderBtn, createButtonLayoutParams());

        if (entries.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Recycle Bin is empty.");
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            empty.setPadding(0, dp(16), 0, dp(16));
            content.addView(empty);
            return;
        }

        Button restoreBtn = createStyledButton("Restore Selected (0)", BTN_SUCCESS_GREEN, BTN_SUCCESS_GREEN_PRESSED, Color.WHITE);
        restoreBtn.setEnabled(false);
        content.addView(restoreBtn, createButtonLayoutParams());

        Button permDeleteBtn = createStyledButton("Delete Permanently (0)", BTN_DANGER_RED, BTN_DANGER_RED_PRESSED, Color.WHITE);
        permDeleteBtn.setEnabled(false);
        content.addView(permDeleteBtn, createButtonLayoutParams());

        Button emptyBinBtn = createStyledButton("Empty Recycle Bin Now (" + entries.size() + ")", BTN_WARNING_ORANGE, BTN_WARNING_ORANGE_PRESSED, Color.WHITE);
        content.addView(emptyBinBtn, createButtonLayoutParams());

        LinearLayout quickBar = new LinearLayout(this);
        quickBar.setOrientation(LinearLayout.HORIZONTAL);
        Button selectAllBtn = createStyledButton("Select All", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
        LinearLayout.LayoutParams q1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        q1.rightMargin = dp(6);
        quickBar.addView(selectAllBtn, q1);

        Button clearSelBtn = createStyledButton("Clear Selection", BTN_SLATE, BTN_SLATE_PRESSED, Color.WHITE);
        clearSelBtn.setEnabled(false);
        LinearLayout.LayoutParams q2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        q2.leftMargin = dp(6);
        quickBar.addView(clearSelBtn, q2);
        content.addView(quickBar, createMatchWrapParams(dp(12)));

        final Runnable updateButtons = () -> {
            int count = selectedTrashIds.size();
            restoreBtn.setEnabled(count > 0);
            restoreBtn.setText("Restore Selected (" + count + ")");
            permDeleteBtn.setEnabled(count > 0);
            permDeleteBtn.setText("Delete Permanently (" + count + ")");
            clearSelBtn.setEnabled(count > 0);
        };

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
        long now = System.currentTimeMillis();

        for (RecycleEntry entry : entries) {
            long ageMs = Math.max(0L, now - entry.deletedAt);
            long remMs = Math.max(0L, RECYCLE_RETENTION_MS - ageMs);
            long daysLeft = (remMs + (24L * 60L * 60L * 1000L) - 1L) / (24L * 60L * 60L * 1000L);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            GradientDrawable rowBg = new GradientDrawable();
            rowBg.setCornerRadius(dp(10));
            rowBg.setColor(0xFFFFFBEB);
            rowBg.setStroke(dp(1), 0xFFF59E0B);
            row.setBackground(rowBg);
            row.setPadding(dp(8), dp(8), dp(8), dp(8));

            CheckBox cb = new CheckBox(this);
            cb.setChecked(false);
            itemCheckBoxes.put(entry.trashId, cb);
            row.addView(cb);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(dp(8), 0, dp(4), 0);
            col.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));

            TextView nameTv = new TextView(this);
            nameTv.setText(entry.origName + "  (" + formatSizeMb(entry.sizeBytes) + ")");
            nameTv.setTextColor(0xFF0F172A);
            nameTv.setTypeface(Typeface.DEFAULT_BOLD);
            nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            nameTv.setSingleLine(false);
            col.addView(nameTv);

            TextView subTv = new TextView(this);
            String kindLabel = entry.isOriginal ? "Original file" : "Compressed file";
            subTv.setText(kindLabel + " • Expires in " + daysLeft + " day(s)\nDeleted: " + sdf.format(new Date(entry.deletedAt))
                    + "\nFrom: " + entry.origPath);
            subTv.setTextColor(0xFF78350F);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            subTv.setSingleLine(false);
            col.addView(subTv);

            row.addView(col);

            final String tid = entry.trashId;
            cb.setOnCheckedChangeListener((bView, checked) -> {
                if (checked) selectedTrashIds.add(tid);
                else selectedTrashIds.remove(tid);
                GradientDrawable updated = new GradientDrawable();
                updated.setCornerRadius(dp(10));
                updated.setColor(checked ? 0xFFFEE2E2 : 0xFFFFFBEB);
                updated.setStroke(dp(1), checked ? BTN_DANGER_RED : 0xFFF59E0B);
                row.setBackground(updated);
                row.setPadding(dp(8), dp(8), dp(8), dp(8));
                updateButtons.run();
            });
            col.setOnClickListener(v -> cb.setChecked(!cb.isChecked()));

            content.addView(row, createMatchWrapParams(dp(8)));
        }

        selectAllBtn.setOnClickListener(v -> {
            for (RecycleEntry e : entries) {
                selectedTrashIds.add(e.trashId);
                CheckBox cb = itemCheckBoxes.get(e.trashId);
                if (cb != null) cb.setChecked(true);
            }
            updateButtons.run();
        });

        clearSelBtn.setOnClickListener(v -> {
            selectedTrashIds.clear();
            for (CheckBox cb : itemCheckBoxes.values()) {
                cb.setChecked(false);
            }
            updateButtons.run();
        });

        restoreBtn.setOnClickListener(v -> {
            if (selectedTrashIds.isEmpty()) return;
            List<RecycleEntry> chosen = new ArrayList<>();
            for (RecycleEntry e : entries) {
                if (selectedTrashIds.contains(e.trashId)) chosen.add(e);
            }
            if (chosen.isEmpty()) return;
            restoreRecycleEntries(chosen, () -> showHistoryScreen(3));
        });

        permDeleteBtn.setOnClickListener(v -> {
            if (selectedTrashIds.isEmpty()) return;
            List<RecycleEntry> chosen = new ArrayList<>();
            for (RecycleEntry e : entries) {
                if (selectedTrashIds.contains(e.trashId)) chosen.add(e);
            }
            if (chosen.isEmpty()) return;
            new AlertDialog.Builder(this)
                    .setTitle("Delete Permanently")
                    .setMessage("Permanently delete " + chosen.size() + " file(s) from the Recycle Bin? This cannot be undone.")
                    .setPositiveButton("Delete Forever", (d, w) -> permanentlyDeleteRecycleEntries(chosen, false, () -> showHistoryScreen(3)))
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        emptyBinBtn.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Empty Recycle Bin")
                .setMessage("Permanently delete all " + entries.size() + " file(s) in the Recycle Bin? This cannot be undone.")
                .setPositiveButton("Empty Bin", (d, w) -> permanentlyDeleteRecycleEntries(entries, true, () -> showHistoryScreen(3)))
                .setNegativeButton("Cancel", null)
                .show());
    }

    // --- SCREEN 7: SETTINGS (PRESETS, DATES, TAGS, SHARE, SAVE LOCATION, BACKUP & RESTORE) ---
    private void showSettingsScreen() {
        LinearLayout content = new LinearLayout(this);
        LinearLayout screen = createSubScreenBase("Settings", this::buildLauncherMenu, content);
        isOnSettingsScreen = true;

        // 1. Presets (Basic & Advanced)
        content.addView(makeSectionTitle("Presets"));

        if (activePreset != null) {
            TextView presetSummaryTv = new TextView(this);
            presetSummaryTv.setText("Active Preset: " + activePreset.name + "\n" + describePresetFull(activePreset));
            presetSummaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            presetSummaryTv.setSingleLine(false);
            presetSummaryTv.setPadding(0, 0, 0, dp(8));
            content.addView(presetSummaryTv);
        }

        Button basicPresetsBtn = createStyledButton("Basic Presets", BTN_BASIC_INDIGO, BTN_BASIC_INDIGO_PRESSED, Color.WHITE);
        basicPresetsBtn.setOnClickListener(v -> showBasicPresetScreen(
                activePreset,
                chosen -> {
                    saveDefaultPreset(chosen);
                    showSettingsScreen();
                },
                this::showSettingsScreen
        ));
        content.addView(basicPresetsBtn, createButtonLayoutParams());

        Button advPresetsBtn = createStyledButton("Advanced Presets", BTN_ADV_PURPLE, BTN_ADV_PURPLE_PRESSED, Color.WHITE);
        advPresetsBtn.setOnClickListener(v -> showAdvancedPresetScreen(
                activePreset,
                chosen -> {
                    saveDefaultPreset(chosen);
                    showSettingsScreen();
                },
                this::showSettingsScreen
        ));
        content.addView(advPresetsBtn, createButtonLayoutParams());

        if (activePreset != null) {
            content.addView(buildQuickCodecSwitchCard(activePreset, () -> saveDefaultPreset(activePreset)), createMatchWrapParams(dp(12)));
        }

        // Pre-conversion Check card (VideoHogDetector criteria)
        content.addView(makeSectionTitle("Pre-Conversion Check"));

        LinearLayout checkCard = new LinearLayout(this);
        checkCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable checkBg = new GradientDrawable();
        checkBg.setColor(0xFFFFFBEB);
        checkBg.setCornerRadius(dp(12));
        checkBg.setStroke(dp(1), 0xFFFCD34D);
        checkCard.setBackground(checkBg);
        checkCard.setPadding(dp(12), dp(10), dp(12), dp(10));

        Switch checkBeforeSwitch = new Switch(this);
        checkBeforeSwitch.setText("Check files before conversion (hog & error check)");
        checkBeforeSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        checkBeforeSwitch.setTextColor(0xFF78350F);
        checkBeforeSwitch.setTypeface(Typeface.DEFAULT_BOLD);
        checkBeforeSwitch.setSingleLine(false);
        checkBeforeSwitch.setChecked(isCheckBeforeConvertEnabled());
        checkBeforeSwitch.setOnCheckedChangeListener((b, isChecked) -> setCheckBeforeConvertEnabled(isChecked));
        checkCard.addView(makeRowWithHelp(
                checkBeforeSwitch,
                "Pre-Conversion Check",
                "Default: ON.\n\nMatches VideoHogDetector rules (VID >= 15 MB/min, IMG >= 0.5 MB/MP, PNG >= 8 MB, BMP/TIF >= 2 MB, plus corrupt/decode/black-video checks).\n\nShort videos & hoggers are never skipped by size. Previously converted files are always excluded even if this toggle is OFF.",
                0xFFF59E0B,
                0xFF92400E
        ), createMatchWrapParams(0));

        content.addView(checkCard, createMatchWrapParams(dp(14)));

        // 2. Dates & Metadata card
        content.addView(makeSectionTitle("File Dates & Metadata"));

        LinearLayout metaCard = new LinearLayout(this);
        metaCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable metaBg = new GradientDrawable();
        metaBg.setColor(0xFFF0FDF4);
        metaBg.setCornerRadius(dp(12));
        metaBg.setStroke(dp(1), 0xFF86EFAC);
        metaCard.setBackground(metaBg);
        metaCard.setPadding(dp(12), dp(10), dp(12), dp(10));

        CheckBox preserveMetaCheck = new CheckBox(this);
        preserveMetaCheck.setText("Keep original dates & tags (Date Modified, EXIF, GPS, video creation_time)");
        preserveMetaCheck.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        preserveMetaCheck.setTextColor(0xFF0F172A);
        preserveMetaCheck.setTypeface(Typeface.DEFAULT_BOLD);
        preserveMetaCheck.setSingleLine(false);
        preserveMetaCheck.setChecked(isPreserveMetadataEnabled());
        preserveMetaCheck.setOnCheckedChangeListener((buttonView, isChecked) -> setPreserveMetadataEnabled(isChecked));
        metaCard.addView(makeRowWithHelp(
                preserveMetaCheck,
                "File Dates & Metadata",
                "Default: ON.\n\nLosslessly splices original image metadata blocks (JPEG APP1 EXIF/XMP, APP2 ICC, APP13, COM; PNG chunks with CRC check; WebP EXIF/XMP/ICCP + VP8X), copies video tags & chapters, and restores original Date Modified.",
                0xFF4ADE80,
                0xFF166534
        ), createMatchWrapParams(0));

        content.addView(metaCard, createMatchWrapParams(dp(14)));

        // Delete Originals Default card (30-day Recycle Bin)
        content.addView(makeSectionTitle("Delete Originals"));

        LinearLayout delCard = new LinearLayout(this);
        delCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable delBg = new GradientDrawable();
        delBg.setColor(0xFFFEF2F2);
        delBg.setCornerRadius(dp(12));
        delBg.setStroke(dp(1), 0xFFFCA5A5);
        delCard.setBackground(delBg);
        delCard.setPadding(dp(12), dp(10), dp(12), dp(10));

        Switch deleteOrigSwitch = new Switch(this);
        deleteOrigSwitch.setText("Delete original files by default (move to 30-day Recycle Bin)");
        deleteOrigSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        deleteOrigSwitch.setTextColor(0xFF7F1D1D);
        deleteOrigSwitch.setTypeface(Typeface.DEFAULT_BOLD);
        deleteOrigSwitch.setSingleLine(false);
        final boolean[] ignoreDelChange = new boolean[]{false};
        deleteOrigSwitch.setChecked(isDeleteOriginalDefault());
        deleteOrigSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (ignoreDelChange[0]) return;
            if (isChecked) {
                new AlertDialog.Builder(this)
                        .setTitle("Confirm Delete Originals Default")
                        .setMessage("Enable moving original files to the Recycle Bin automatically after compression? Files stay in History → Recycle Bin for 30 days before permanent deletion.")
                        .setPositiveButton("Confirm", (d, w) -> {
                            setDeleteOriginalDefault(true);
                            Toast.makeText(this, "Default enabled: originals move to 30-day Recycle Bin.", Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton("Cancel", (d, w) -> {
                            ignoreDelChange[0] = true;
                            deleteOrigSwitch.setChecked(false);
                            ignoreDelChange[0] = false;
                            setDeleteOriginalDefault(false);
                        })
                        .setOnCancelListener(d -> {
                            ignoreDelChange[0] = true;
                            deleteOrigSwitch.setChecked(false);
                            ignoreDelChange[0] = false;
                            setDeleteOriginalDefault(false);
                        })
                        .show();
            } else {
                setDeleteOriginalDefault(false);
            }
        });
        delCard.addView(makeRowWithHelp(
                deleteOrigSwitch,
                "Delete Originals",
                "Deleted originals go to the 30-day Recycle Bin (History → Recycle Bin tab) where you can restore them to their original location anytime before automatic removal.",
                0xFFF87171,
                0xFF991B1B
        ), createMatchWrapParams(0));

        content.addView(delCard, createMatchWrapParams(dp(14)));

        // 2. Sharing behavior
        content.addView(makeSectionTitle("Sharing"));

        LinearLayout shareCard = new LinearLayout(this);
        shareCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable shareBg = new GradientDrawable();
        shareBg.setColor(0xFFEFF6FF);
        shareBg.setCornerRadius(dp(12));
        shareBg.setStroke(dp(1), 0xFF93C5FD);
        shareCard.setBackground(shareBg);
        shareCard.setPadding(dp(12), dp(10), dp(12), dp(10));

        Switch autoStartSwitch = new Switch(this);
        autoStartSwitch.setText("Auto-start on Share (skip confirmation screen)");
        autoStartSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        autoStartSwitch.setTextColor(0xFF0F172A);
        autoStartSwitch.setTypeface(Typeface.DEFAULT_BOLD);
        autoStartSwitch.setSingleLine(false);
        autoStartSwitch.setChecked(isAutoStartOnShare());
        autoStartSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> setAutoStartOnShare(isChecked));
        shareCard.addView(autoStartSwitch, createMatchWrapParams(0));

        content.addView(shareCard, createMatchWrapParams(dp(14)));

        // 3. Storage / Save Location
        content.addView(makeSectionTitle("Storage"));

        TextView currentSaveTv = new TextView(this);
        currentSaveTv.setText("Save Folder: " + formatRelativePathForDisplay(ensureSaveBaseDir()));
        currentSaveTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        currentSaveTv.setSingleLine(false);
        currentSaveTv.setPadding(0, 0, 0, dp(8));
        content.addView(currentSaveTv);

        Button changeSaveBtn = createStyledButton("Change Save Location", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
        changeSaveBtn.setOnClickListener(v -> {
            if (!ensureStorageReadyForAction()) return;
            showSaveLocationScreen(this::showSettingsScreen);
        });
        content.addView(changeSaveBtn, createButtonLayoutParams());

        Button subfolderBtn = createStyledButton("Create / Choose Subfolder in Default Folder", BTN_PRIMARY_BLUE, BTN_PRIMARY_BLUE_PRESSED, Color.WHITE);
        subfolderBtn.setOnClickListener(v -> {
            if (!ensureStorageReadyForAction()) return;
            showCreateSubfolderDialog(getDefaultCompressedDir(), this::showSettingsScreen);
        });
        content.addView(subfolderBtn, createButtonLayoutParams());

        LinearLayout folderOptsCard = new LinearLayout(this);
        folderOptsCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable foBg = new GradientDrawable();
        foBg.setColor(0xFFF0FDFA);
        foBg.setCornerRadius(dp(12));
        foBg.setStroke(dp(1), 0xFF5EEAD4);
        folderOptsCard.setBackground(foBg);
        folderOptsCard.setPadding(dp(12), dp(10), dp(12), dp(10));

        Switch parentFolderSwitch = new Switch(this);
        parentFolderSwitch.setText("Create parent folder matching original folder name");
        parentFolderSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        parentFolderSwitch.setTextColor(0xFF0F172A);
        parentFolderSwitch.setTypeface(Typeface.DEFAULT_BOLD);
        parentFolderSwitch.setSingleLine(false);
        parentFolderSwitch.setChecked(isCreateParentFolderEnabled());
        parentFolderSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> setCreateParentFolderEnabled(isChecked));
        folderOptsCard.addView(parentFolderSwitch, createMatchWrapParams(dp(8)));

        Switch noMediaSwitch = new Switch(this);
        noMediaSwitch.setText("Auto-create .nomedia in output folder (hide from Gallery)");
        noMediaSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        noMediaSwitch.setTextColor(0xFF0F172A);
        noMediaSwitch.setTypeface(Typeface.DEFAULT_BOLD);
        noMediaSwitch.setSingleLine(false);
        noMediaSwitch.setChecked(isAutoNoMediaEnabled());
        noMediaSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> setAutoNoMediaEnabled(isChecked));
        folderOptsCard.addView(noMediaSwitch, createMatchWrapParams(0));

        content.addView(folderOptsCard, createMatchWrapParams(dp(14)));

        // Background execution permission button (requested by user)
        content.addView(makeSectionTitle("Background"));

        settingsBackgroundBtn = createStyledButton("Allow Running in Background", BTN_PRIMARY_BLUE, BTN_PRIMARY_BLUE_PRESSED, Color.WHITE);
        updateBackgroundButtonState(settingsBackgroundBtn);
        settingsBackgroundBtn.setOnClickListener(v -> {
            if (isIgnoringBatteryOptimizationsCompat()) {
                Toast.makeText(this, "Already allowed to run in background.", Toast.LENGTH_SHORT).show();
            } else {
                requestAllowBackgroundRun();
            }
        });
        content.addView(settingsBackgroundBtn, createButtonLayoutParams());

        // 4. Backup & Restore
        content.addView(makeSectionTitleWithHelp(
                "Backup & Restore",
                "Export your default preset, custom saved presets, dates/tags setting, delete originals default, folder options (.nomedia & parent folder), share auto-start toggle, and save location to a JSON file—or restore them from a previous backup."
        ));

        Button exportBtn = createStyledButton("Export Settings Backup (.json)", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
        exportBtn.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, "super_compressor_backup.json");
            try {
                startActivityForResult(intent, REQ_EXPORT_BACKUP);
            } catch (Exception e) {
                Toast.makeText(this, "Unable to open file saver.", Toast.LENGTH_SHORT).show();
            }
        });
        content.addView(exportBtn, createButtonLayoutParams());

        Button importBtn = createStyledButton("Import Settings Backup (.json)", BTN_PRIMARY_BLUE, BTN_PRIMARY_BLUE_PRESSED, Color.WHITE);
        importBtn.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            try {
                startActivityForResult(intent, REQ_IMPORT_BACKUP);
            } catch (Exception e) {
                Toast.makeText(this, "Unable to open file picker.", Toast.LENGTH_SHORT).show();
            }
        });
        content.addView(importBtn, createButtonLayoutParams());

        // 5. Reset
        content.addView(makeSectionTitle("Reset"));

        Button resetAllBtn = createStyledButton("Reset All Settings to Defaults", BTN_DANGER_RED, BTN_DANGER_RED_PRESSED, Color.WHITE);
        resetAllBtn.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Reset Settings")
                .setMessage("Restore default preset, check files before conversion ON, keep dates & tags ON, turn delete originals default OFF, turn create parent folder OFF, turn auto-create .nomedia ON, turn Auto-start on Share OFF, and reset the save folder to DCIM/Compressed? (Custom saved presets and history are kept.)")
                .setPositiveButton("Reset", (d, w) -> {
                    resetAllToDefaults();
                    Toast.makeText(this, "Settings reset to defaults.", Toast.LENGTH_SHORT).show();
                    showSettingsScreen();
                })
                .setNegativeButton("Cancel", null)
                .show());
        content.addView(resetAllBtn, createButtonLayoutParams());

        // 6. About / FFmpeg Version
        content.addView(makeSectionTitle("About"));

        LinearLayout aboutCard = new LinearLayout(this);
        aboutCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable aboutBg = new GradientDrawable();
        aboutBg.setColor(0xFFF1F5F9);
        aboutBg.setCornerRadius(dp(12));
        aboutBg.setStroke(dp(1), 0xFFCBD5E1);
        aboutCard.setBackground(aboutBg);
        aboutCard.setPadding(dp(12), dp(10), dp(12), dp(10));

        String appVer = "Unknown";
        try {
            String vn = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (vn != null && !vn.isEmpty()) appVer = vn;
        } catch (Exception ignored) {
        }

        String ffmpegVer = "Unavailable";
        try {
            String v = FFmpegKitConfig.getFFmpegVersion();
            if (v != null && !v.trim().isEmpty()) ffmpegVer = v.trim();
        } catch (Throwable ignored) {
        }

        String kitVer = "8.1.9";
        try {
            String v = FFmpegKitConfig.getVersion();
            if (v != null && !v.trim().isEmpty()) kitVer = v.trim();
        } catch (Throwable ignored) {
        }

        TextView aboutTv = new TextView(this);
        aboutTv.setText(
                "Super Compressor v" + appVer + "\n"
                        + "FFmpeg version: " + ffmpegVer + "\n"
                        + "FFmpeg-Kit: " + kitVer
        );
        aboutTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        aboutTv.setTextColor(0xFF334155);
        aboutTv.setSingleLine(false);
        aboutCard.addView(aboutTv, createMatchWrapParams(0));

        content.addView(aboutCard, createMatchWrapParams(dp(10)));

        Button settingsWhatsNewBtn = createStyledButton("What's New / Changelog", BTN_SLATE, BTN_SLATE_PRESSED, Color.WHITE);
        settingsWhatsNewBtn.setOnClickListener(v -> showChangelogDialogManual());
        content.addView(settingsWhatsNewBtn, createButtonLayoutParams());

        CheckBox hideChangelogCb = new CheckBox(this);
        hideChangelogCb.setText("Disable What's New popup after updates (uncheck to show)");
        hideChangelogCb.setChecked(prefs().getBoolean(KEY_HIDE_CHANGELOG_POPUP, true));
        hideChangelogCb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hideChangelogCb.setPadding(0, dp(4), 0, dp(10));
        hideChangelogCb.setOnCheckedChangeListener((btn, isChecked) ->
                prefs().edit().putBoolean(KEY_HIDE_CHANGELOG_POPUP, isChecked).apply());
        content.addView(hideChangelogCb, createMatchWrapParams(dp(6)));

        Button sponsorSettingsBtn = createStyledButton("♥  Sponsor on GitHub  ↗", BTN_SPONSOR_PINK, BTN_SPONSOR_PINK_PRESSED, Color.WHITE);
        sponsorSettingsBtn.setOnClickListener(v -> openExternalUrl(SPONSOR_URL));
        content.addView(sponsorSettingsBtn, createButtonLayoutParams());

        setContentView(screen);
    }

    // --- SCREEN 8: SHARE CONFIRMATION (SEPARATE WINDOW) ---
    private void showShareConfirmationScreen(ArrayList<MediaItem> items, Preset batchPreset) {
        showShareConfirmationScreen(items, batchPreset, isDeleteOriginalDefault(), isCreateParentFolderEnabled(), isCheckBeforeConvertEnabled());
    }

    private void showShareConfirmationScreen(ArrayList<MediaItem> items, Preset batchPreset, boolean deleteOrigInitial) {
        showShareConfirmationScreen(items, batchPreset, deleteOrigInitial, isCreateParentFolderEnabled(), isCheckBeforeConvertEnabled());
    }

    private void showShareConfirmationScreen(ArrayList<MediaItem> items, Preset batchPreset, boolean deleteOrigInitial, boolean createParentInitial) {
        showShareConfirmationScreen(items, batchPreset, deleteOrigInitial, createParentInitial, isCheckBeforeConvertEnabled());
    }

    private void showShareConfirmationScreen(
            ArrayList<MediaItem> items,
            Preset batchPreset,
            boolean deleteOrigInitial,
            boolean createParentInitial,
            boolean checkBeforeInitial
    ) {
        final boolean runningNow = isProcessing;
        Runnable cancelAction = runningNow
                ? this::returnToActiveProgressScreen
                : () -> {
                    clearShareIntent();
                    buildLauncherMenu();
                };
        LinearLayout content = new LinearLayout(this);
        LinearLayout screen = createSubScreenBase(
                runningNow ? "Add to Queue — Super Compressor" : "Share to Super Compressor",
                cancelAction,
                content
        );

        final boolean[] deleteOrigHolder = new boolean[]{deleteOrigInitial};
        final boolean[] createParentHolder = new boolean[]{createParentInitial};
        final boolean[] checkBeforeHolder = new boolean[]{checkBeforeInitial};
        final TextView[] shareSaveLabelRef = new TextView[]{null};

        if (runningNow) {
            LinearLayout queueBanner = new LinearLayout(this);
            queueBanner.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable qBg = new GradientDrawable();
            qBg.setColor(0xFFDBEAFE);
            qBg.setCornerRadius(dp(12));
            qBg.setStroke(dp(1), 0xFF3B82F6);
            queueBanner.setBackground(qBg);
            queueBanner.setPadding(dp(12), dp(10), dp(12), dp(10));

            int qCount;
            synchronized (queueLock) {
                qCount = jobQueue.size();
            }
            TextView qTv = new TextView(this);
            qTv.setText("Conversion already running"
                    + (qCount > 0 ? " (" + qCount + " more batch(es) waiting)." : ".")
                    + "\nThis batch will be added to the end of the queue with the settings you choose below.");
            qTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            qTv.setTypeface(Typeface.DEFAULT_BOLD);
            qTv.setTextColor(0xFF1E3A8A);
            qTv.setSingleLine(false);
            queueBanner.addView(qTv, createMatchWrapParams(0));
            content.addView(queueBanner, createMatchWrapParams(dp(10)));
        }

        int vidCount = 0;
        int imgCount = 0;
        for (MediaItem m : items) {
            if (m.mediaType == MediaType.VIDEO) vidCount++;
            else if (m.mediaType == MediaType.IMAGE) imgCount++;
        }

        TextView filesHeader = new TextView(this);
        filesHeader.setText((runningNow ? "Queue " : "Ready to compress ") + items.size() + " file(s): " + vidCount + " video(s), " + imgCount + " image(s)");
        filesHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        filesHeader.setTypeface(Typeface.DEFAULT_BOLD);
        filesHeader.setSingleLine(false);
        filesHeader.setPadding(0, dp(4), 0, dp(8));
        content.addView(filesHeader);

        final TextView detailsView = new TextView(this);
        detailsView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        detailsView.setSingleLine(false);
        detailsView.setPadding(0, 0, 0, dp(8));
        detailsView.setText("Preset: " + batchPreset.name + "\n" + describePresetFull(batchPreset));
        content.addView(detailsView);

        // Quick H.264 / HEVC speed switch right on Share screen
        content.addView(buildQuickCodecSwitchCard(
                batchPreset,
                () -> detailsView.setText("Preset: " + batchPreset.name + "\n" + describePresetFull(batchPreset))
        ), createMatchWrapParams(dp(10)));

        // Check files before conversion toggle card (default ON)
        LinearLayout checkCard = new LinearLayout(this);
        checkCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable checkBg = new GradientDrawable();
        checkBg.setColor(0xFFFFFBEB);
        checkBg.setCornerRadius(dp(12));
        checkBg.setStroke(dp(1), 0xFFFCD34D);
        checkCard.setBackground(checkBg);
        checkCard.setPadding(dp(12), dp(10), dp(12), dp(10));

        Switch checkBeforeSwitch = new Switch(this);
        checkBeforeSwitch.setText("Check files before conversion (hog & error check)");
        checkBeforeSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        checkBeforeSwitch.setTextColor(0xFF78350F);
        checkBeforeSwitch.setTypeface(Typeface.DEFAULT_BOLD);
        checkBeforeSwitch.setSingleLine(false);
        checkBeforeSwitch.setChecked(checkBeforeHolder[0]);
        checkBeforeSwitch.setOnCheckedChangeListener((b, isChecked) -> checkBeforeHolder[0] = isChecked);
        checkCard.addView(checkBeforeSwitch, createMatchWrapParams(dp(2)));

        TextView checkNote = new TextView(this);
        checkNote.setText("Skips already-OK files & flags corrupt/black files using VideoHogDetector rules. Previously converted files are ALWAYS excluded.");
        checkNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        checkNote.setTextColor(0xFF92400E);
        checkNote.setSingleLine(false);
        checkCard.addView(checkNote, createMatchWrapParams(0));
        content.addView(checkCard, createMatchWrapParams(dp(10)));

        // Save Folder display + Change / Subfolder right on Share window
        LinearLayout saveCard = buildSaveFolderCard(
                createParentHolder[0],
                false,
                shareSaveLabelRef,
                () -> showSaveLocationScreen(() -> showShareConfirmationScreen(items, batchPreset, deleteOrigHolder[0], createParentHolder[0], checkBeforeHolder[0])),
                () -> showCreateSubfolderDialog(
                        getDefaultCompressedDir(),
                        () -> showShareConfirmationScreen(items, batchPreset, deleteOrigHolder[0], createParentHolder[0], checkBeforeHolder[0])
                )
        );
        CheckBox createParentCb = new CheckBox(this);
        createParentCb.setText("Create parent folder matching original parent folder name");
        createParentCb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        createParentCb.setTextColor(0xFF0F172A);
        createParentCb.setSingleLine(false);
        createParentCb.setChecked(createParentHolder[0]);
        createParentCb.setPadding(0, dp(8), 0, 0);
        createParentCb.setOnCheckedChangeListener((b, isChecked) -> {
            createParentHolder[0] = isChecked;
            if (shareSaveLabelRef[0] != null) {
                String rel = formatRelativePathForDisplay(ensureSaveBaseDir());
                shareSaveLabelRef[0].setText("Save to: " + rel + (isChecked ? "/<ParentFolder>/" : "/"));
            }
        });
        saveCard.addView(createParentCb, createMatchWrapParams(0));
        content.addView(saveCard, createMatchWrapParams(dp(10)));

        // Delete Originals toggle card on Share window
        LinearLayout delCard = new LinearLayout(this);
        delCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable delBg = new GradientDrawable();
        delBg.setColor(0xFFFEF2F2);
        delBg.setCornerRadius(dp(12));
        delBg.setStroke(dp(1), 0xFFFCA5A5);
        delCard.setBackground(delBg);
        delCard.setPadding(dp(12), dp(10), dp(12), dp(10));

        Switch deleteOrigSwitch = new Switch(this);
        deleteOrigSwitch.setText("Delete original files after compression (30-day Recycle Bin)");
        deleteOrigSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        deleteOrigSwitch.setTextColor(0xFF7F1D1D);
        deleteOrigSwitch.setTypeface(Typeface.DEFAULT_BOLD);
        deleteOrigSwitch.setSingleLine(false);
        final boolean[] ignoreDelChange = new boolean[]{false};
        deleteOrigSwitch.setChecked(deleteOrigHolder[0]);
        deleteOrigSwitch.setOnCheckedChangeListener((b, isChecked) -> {
            if (ignoreDelChange[0]) return;
            if (isChecked) {
                new AlertDialog.Builder(this)
                        .setTitle("Confirm Delete Originals")
                        .setMessage("Original files will be moved to the 30-day Recycle Bin (History → Recycle Bin) after compression completes.")
                        .setPositiveButton("Confirm", (d, w) -> deleteOrigHolder[0] = true)
                        .setNegativeButton("Cancel", (d, w) -> {
                            ignoreDelChange[0] = true;
                            deleteOrigSwitch.setChecked(false);
                            ignoreDelChange[0] = false;
                            deleteOrigHolder[0] = false;
                        })
                        .setOnCancelListener(d -> {
                            ignoreDelChange[0] = true;
                            deleteOrigSwitch.setChecked(false);
                            ignoreDelChange[0] = false;
                            deleteOrigHolder[0] = false;
                        })
                        .show();
            } else {
                deleteOrigHolder[0] = false;
            }
        });
        delCard.addView(deleteOrigSwitch, createMatchWrapParams(0));
        content.addView(delCard, createMatchWrapParams(dp(10)));

        LinearLayout autoStartCard = new LinearLayout(this);
        autoStartCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xFFEFF6FF);
        cardBg.setCornerRadius(dp(12));
        cardBg.setStroke(dp(1), 0xFF93C5FD);
        autoStartCard.setBackground(cardBg);
        autoStartCard.setPadding(dp(12), dp(10), dp(12), dp(10));

        Switch autoStartSwitch = new Switch(this);
        autoStartSwitch.setText("Auto-start on Share (skip this confirmation screen next time)");
        autoStartSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        autoStartSwitch.setTextColor(0xFF0F172A);
        autoStartSwitch.setTypeface(Typeface.DEFAULT_BOLD);
        autoStartSwitch.setSingleLine(false);
        autoStartSwitch.setChecked(isAutoStartOnShare());
        autoStartSwitch.setOnCheckedChangeListener((b, isChecked) -> setAutoStartOnShare(isChecked));
        autoStartCard.addView(autoStartSwitch, createMatchWrapParams(0));
        content.addView(autoStartCard, createMatchWrapParams(dp(14)));

        Button compressBtn = createStyledButton(
                isProcessing ? "Add to Queue" : "Compress Now",
                BTN_SUCCESS_GREEN,
                BTN_SUCCESS_GREEN_PRESSED,
                Color.WHITE
        );
        compressBtn.setOnClickListener(v -> {
            setAutoStartOnShare(autoStartSwitch.isChecked());
            Runnable launchJob = () -> {
                CompressionJob job = new CompressionJob(
                        items,
                        batchPreset,
                        true,
                        deleteOrigHolder[0],
                        createParentHolder[0],
                        checkBeforeHolder[0],
                        consumeSaveDirForJob(),
                        isPreserveMetadataEnabled()
                );
                boolean queued = enqueueOrStartJob(job);
                if (queued) {
                    returnToActiveProgressScreen();
                }
            };
            if (deleteOrigHolder[0]) {
                new AlertDialog.Builder(this)
                        .setTitle("Confirm Delete Originals")
                        .setMessage("After compression succeeds, " + items.size() + " original file(s) will be moved to the 30-day Recycle Bin (History → Recycle Bin). " + (isProcessing ? "Add to queue?" : "Start now?"))
                        .setPositiveButton(isProcessing ? "Confirm & Queue" : "Confirm & Start", (d, w) -> launchJob.run())
                        .setNegativeButton("Cancel", null)
                        .show();
            } else {
                launchJob.run();
            }
        });
        content.addView(compressBtn, createButtonLayoutParams());

        Button basicPresetBtn = createStyledButton("Basic Presets", BTN_BASIC_INDIGO, BTN_BASIC_INDIGO_PRESSED, Color.WHITE);
        basicPresetBtn.setOnClickListener(v -> showBasicPresetScreen(
                batchPreset,
                chosen -> showShareConfirmationScreen(items, chosen, deleteOrigHolder[0], createParentHolder[0], checkBeforeHolder[0]),
                () -> showShareConfirmationScreen(items, batchPreset, deleteOrigHolder[0], createParentHolder[0], checkBeforeHolder[0])
        ));
        content.addView(basicPresetBtn, createButtonLayoutParams());

        Button advPresetBtn = createStyledButton("Advanced Presets", BTN_ADV_PURPLE, BTN_ADV_PURPLE_PRESSED, Color.WHITE);
        advPresetBtn.setOnClickListener(v -> showAdvancedPresetScreen(
                batchPreset,
                chosen -> showShareConfirmationScreen(items, chosen, deleteOrigHolder[0], createParentHolder[0], checkBeforeHolder[0]),
                () -> showShareConfirmationScreen(items, batchPreset, deleteOrigHolder[0], createParentHolder[0], checkBeforeHolder[0])
        ));
        content.addView(advPresetBtn, createButtonLayoutParams());

        Button cancelBtn = createStyledButton(
                runningNow ? "Back to Progress" : "Cancel",
                BTN_SLATE,
                BTN_SLATE_PRESSED,
                Color.WHITE
        );
        cancelBtn.setOnClickListener(v -> cancelAction.run());
        content.addView(cancelBtn, createButtonLayoutParams());

        setContentView(screen);
    }

    private void returnToActiveProgressScreen() {
        if (isProcessing) {
            if (activeProgressScreenView == null) {
                showCompressionProgressScreen(
                        activePresetName != null && !activePresetName.isEmpty() ? activePresetName : (activePreset != null ? activePreset.name : ""),
                        Math.max(1, activeTotalFiles)
                );
                applyActiveProgressSnapshotToViews();
            } else {
                isOnLauncherScreen = false;
                isOnSettingsScreen = false;
                invalidateOptionsMenu();
                setTitle("Compressing Media");
                currentBackAction = () -> Toast.makeText(this, "Compression in progress. Please wait...", Toast.LENGTH_SHORT).show();
                setContentView(activeProgressScreenView);
                applyActiveProgressSnapshotToViews();
                refreshQueueBanner();
            }
        } else {
            buildLauncherMenu();
        }
    }

    private void applyActiveProgressSnapshotToViews() {
        if (progressHeaderTitleView != null) {
            progressHeaderTitleView.setText(isPaused ? "Paused" : (isStopRequested ? "Stopping..." : "Compressing Media..."));
        }
        if (progressFileTitleView != null) {
            progressFileTitleView.setText(activeFileTitle);
        }
        if (progressFileInfoView != null) {
            progressFileInfoView.setText(activeFileInfo);
            progressFileInfoView.setVisibility(activeFileInfo.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (progressFileEtaView != null) {
            progressFileEtaView.setText(activeFileEta);
            progressFileEtaView.setVisibility(activeFileEta.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (progressFileStageView != null) {
            progressFileStageView.setText(activeFileStage);
        }
        if (progressFileNoticeView != null) {
            progressFileNoticeView.setText(activeFileNotice);
            progressFileNoticeView.setVisibility(activeFileNotice.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (progressFileBar != null) {
            progressFileBar.setIndeterminate(activeFileIndet);
            if (!activeFileIndet) {
                progressFileBar.setProgress(activeFilePermille);
            }
        }
        if (progressTotalLabelView != null && activeTotalFiles > 0) {
            progressTotalLabelView.setText("Total Progress: " + activeTotalPct + "%  (" + activeCompletedFiles + " / " + activeTotalFiles + " files)");
        }
        if (progressTotalBar != null) {
            progressTotalBar.setProgress(activeTotalPermille);
        }
        if (progressEtaView != null && !activeTotalEtaText.isEmpty()) {
            progressEtaView.setText(activeTotalEtaText);
        }
        updateProgressControlButtons();
    }

    private void updateProgressControlButtons() {
        if (progressHeaderTitleView != null) {
            progressHeaderTitleView.setText(isStopRequested ? "Stopping..." : (isPaused ? "Paused" : "Compressing Media..."));
        }
        if (progressPauseBtn != null) {
            progressPauseBtn.setEnabled(!isStopRequested);
            if (isPaused) {
                progressPauseBtn.setText("Resume");
                progressPauseBtn.setTextColor(Color.WHITE);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(BTN_SUCCESS_GREEN);
                bg.setCornerRadius(dp(12));
                GradientDrawable pr = new GradientDrawable();
                pr.setColor(BTN_SUCCESS_GREEN_PRESSED);
                pr.setCornerRadius(dp(12));
                StateListDrawable st = new StateListDrawable();
                st.addState(new int[]{android.R.attr.state_pressed}, pr);
                st.addState(new int[]{}, bg);
                progressPauseBtn.setBackground(st);
            } else {
                progressPauseBtn.setText("Pause");
                progressPauseBtn.setTextColor(BTN_PAUSE_YELLOW_TEXT);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(BTN_PAUSE_YELLOW);
                bg.setCornerRadius(dp(12));
                GradientDrawable pr = new GradientDrawable();
                pr.setColor(BTN_PAUSE_YELLOW_PRESSED);
                pr.setCornerRadius(dp(12));
                StateListDrawable st = new StateListDrawable();
                st.addState(new int[]{android.R.attr.state_pressed}, pr);
                st.addState(new int[]{}, bg);
                progressPauseBtn.setBackground(st);
            }
        }
        if (progressStopBtn != null) {
            progressStopBtn.setEnabled(!isStopRequested);
            progressStopBtn.setText(isStopRequested ? "Stopping..." : "Stop");
            progressStopBtn.setTextColor(Color.WHITE);
            GradientDrawable sBg = new GradientDrawable();
            sBg.setColor(BTN_DANGER_RED);
            sBg.setCornerRadius(dp(12));
            GradientDrawable sPr = new GradientDrawable();
            sPr.setColor(BTN_DANGER_RED_PRESSED);
            sPr.setCornerRadius(dp(12));
            StateListDrawable sSt = new StateListDrawable();
            sSt.addState(new int[]{android.R.attr.state_pressed}, sPr);
            sSt.addState(new int[]{}, sBg);
            progressStopBtn.setBackground(sSt);
        }
    }

    private void togglePauseCompression() {
        if (!isProcessing || isStopRequested) return;
        boolean nowPaused;
        synchronized (controlLock) {
            isPaused = !isPaused;
            nowPaused = isPaused;
            if (!nowPaused) {
                controlLock.notifyAll();
            }
        }
        if (nowPaused) {
            activeFileStage = "Paused — tap Resume to continue";
            activeFileIndet = false;
            long sid = activeFfmpegSessionId;
            if (sid > 0) {
                try {
                    FFmpegKit.cancel(sid);
                } catch (Throwable ignored) {
                }
            }
            if (isProcessing && activeTotalPermille < 1000) {
                CompressionService.startOrUpdate(
                        getApplicationContext(),
                        "Super Compressor (Paused — " + activeTotalPct + "%)",
                        "Tap to resume compression",
                        activeTotalPermille,
                        false
                );
            }
            Toast.makeText(this, "Paused. Current file will restart cleanly on Resume.", Toast.LENGTH_SHORT).show();
        } else {
            activeFileStage = "Resuming...";
            Toast.makeText(this, "Resuming compression...", Toast.LENGTH_SHORT).show();
        }
        updateProgressControlButtons();
        if (progressFileStageView != null) {
            progressFileStageView.setText(activeFileStage);
        }
    }

    private void confirmStopCompression() {
        if (!isProcessing || isStopRequested) return;
        new AlertDialog.Builder(this)
                .setTitle("Stop Compression")
                .setMessage("Stop converting now? Any files already finished will be kept, and waiting batches will be cleared.")
                .setPositiveButton("Stop", (d, w) -> {
                    synchronized (queueLock) {
                        jobQueue.clear();
                    }
                    synchronized (controlLock) {
                        isStopRequested = true;
                        sessionWasStopped = true;
                        isPaused = false;
                        controlLock.notifyAll();
                    }
                    activeFileStage = "Stopping...";
                    long sid = activeFfmpegSessionId;
                    if (sid > 0) {
                        try {
                            FFmpegKit.cancel(sid);
                        } catch (Throwable ignored) {
                        }
                    }
                    File tmp = activeTempOutputFile;
                    if (tmp != null && tmp.exists()) {
                        try { tmp.delete(); } catch (Throwable ignored) {}
                    }
                    updateProgressControlButtons();
                    if (progressFileStageView != null) {
                        progressFileStageView.setText(activeFileStage);
                    }
                    refreshQueueBanner();
                })
                .setNegativeButton("Continue", null)
                .show();
    }

    private FFmpegSession executeTrackedFfmpeg(String cmd, File tempOutput) {
        if (isPaused || isStopRequested) return null;
        activeTempOutputFile = tempOutput;
        final java.util.concurrent.atomic.AtomicReference<FFmpegSession> doneRef = new java.util.concurrent.atomic.AtomicReference<>(null);
        final CountDownLatch latch = new CountDownLatch(1);
        FFmpegSession started = FFmpegKit.executeAsync(cmd, completed -> {
            doneRef.set(completed);
            latch.countDown();
        });
        if (started == null) {
            activeTempOutputFile = null;
            return null;
        }
        activeFfmpegSessionId = started.getSessionId();
        try {
            if (isPaused || isStopRequested) {
                try { FFmpegKit.cancel(started.getSessionId()); } catch (Throwable ignored) {}
            }
            latch.await();
        } catch (InterruptedException e) {
            try { FFmpegKit.cancel(started.getSessionId()); } catch (Throwable ignored) {}
            Thread.currentThread().interrupt();
        } finally {
            activeFfmpegSessionId = -1L;
            activeTempOutputFile = null;
        }
        FFmpegSession completed = doneRef.get();
        return completed != null ? completed : started;
    }

    private boolean isIgnoringBatteryOptimizationsCompat() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    private void requestAllowBackgroundRun() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
                return;
            }
        } catch (Throwable ignored) {
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            }
        } catch (Throwable ignored) {
            Toast.makeText(this, "Could not open battery optimization settings.", Toast.LENGTH_SHORT).show();
        }
    }

    private void updateBackgroundButtonState(Button btn) {
        if (btn == null) return;
        boolean allowed = isIgnoringBatteryOptimizationsCompat();
        if (allowed) {
            String base = "Allow Running in Background  ";
            String tick = "✓";
            SpannableString ss = new SpannableString(base + tick);
            ss.setSpan(new ForegroundColorSpan(0xFF16A34A), base.length(), base.length() + tick.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            btn.setText(ss);
            btn.setTextColor(0xFF475569);
            btn.setAllCaps(false);
            btn.setElevation(0);

            GradientDrawable activeBg = new GradientDrawable();
            activeBg.setColor(0xFFE2E8F0);
            activeBg.setCornerRadius(dp(12));
            activeBg.setStroke(dp(1), 0xFFCBD5E1);
            btn.setBackground(activeBg);
        } else {
            btn.setText("Allow Running in Background");
            btn.setTextColor(Color.WHITE);
            btn.setAllCaps(false);
            btn.setElevation(dp(2));

            GradientDrawable normalBg = new GradientDrawable();
            normalBg.setColor(BTN_PRIMARY_BLUE);
            normalBg.setCornerRadius(dp(12));
            GradientDrawable pressedBg = new GradientDrawable();
            pressedBg.setColor(BTN_PRIMARY_BLUE_PRESSED);
            pressedBg.setCornerRadius(dp(12));
            StateListDrawable states = new StateListDrawable();
            states.addState(new int[]{android.R.attr.state_pressed}, pressedBg);
            states.addState(new int[]{}, normalBg);
            btn.setBackground(states);
        }
    }

    private Button createMenuButton(String label) {
        return createStyledButton(label, BTN_PRIMARY_BLUE, BTN_PRIMARY_BLUE_PRESSED, Color.WHITE);
    }

    private Button createStyledButton(String label, int bgColor, int pressedColor, int textColor) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setSingleLine(false);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(textColor);
        btn.setElevation(dp(2));

        GradientDrawable normalBg = new GradientDrawable();
        normalBg.setColor(bgColor);
        normalBg.setCornerRadius(dp(12));

        GradientDrawable pressedBg = new GradientDrawable();
        pressedBg.setColor(pressedColor);
        pressedBg.setCornerRadius(dp(12));

        GradientDrawable disabledBg = new GradientDrawable();
        disabledBg.setColor(0xFF9CA3AF);
        disabledBg.setCornerRadius(dp(12));

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled}, disabledBg);
        states.addState(new int[]{android.R.attr.state_pressed}, pressedBg);
        states.addState(new int[]{}, normalBg);
        btn.setBackground(states);
        btn.setPadding(dp(16), dp(13), dp(16), dp(13));

        return btn;
    }

    private Button createOutlineButton(String label, int borderColor, int bgColor, int pressedColor, int textColor) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setSingleLine(false);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(textColor);

        GradientDrawable normalBg = new GradientDrawable();
        normalBg.setColor(bgColor);
        normalBg.setCornerRadius(dp(10));
        normalBg.setStroke(dp(1), borderColor);

        GradientDrawable pressedBg = new GradientDrawable();
        pressedBg.setColor(pressedColor);
        pressedBg.setCornerRadius(dp(10));
        pressedBg.setStroke(dp(1), borderColor);

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, pressedBg);
        states.addState(new int[]{}, normalBg);
        btn.setBackground(states);
        btn.setPadding(dp(14), dp(11), dp(14), dp(11));

        return btn;
    }

    private LinearLayout.LayoutParams createButtonLayoutParams() {
        return createMatchWrapParams(dp(10));
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                getResources().getDisplayMetrics()
        );
    }

    private boolean ensureStorageReadyForAction() {
        if (isProcessing) {
            Toast.makeText(this, "Compression already in progress.", Toast.LENGTH_SHORT).show();
            return false;
        }
        if (!hasStoragePermission()) {
            requestStoragePermission(false);
            return false;
        }
        return true;
    }

    private boolean hasStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestStoragePermission(boolean finishAfterPrompt) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
            intent.setData(Uri.parse("package:" + getPackageName()));
            try {
                startActivity(intent);
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
            Toast.makeText(this, "Please allow storage access, then try again.", Toast.LENGTH_LONG).show();
            if (finishAfterPrompt) {
                finish();
            }
        } else {
            requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
            }, REQ_STORAGE_LEGACY);
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
            }
        }
    }

    private void launchFilePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "video/*",
                "image/*",
                "video/mp2ts",
                "application/octet-stream"
        });
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(Intent.createChooser(intent, "Select Photos, Videos, or .ts Files"), REQ_PICK_FILES);
        } catch (Exception e) {
            Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
            fallback.setType("*/*");
            fallback.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(Intent.createChooser(fallback, "Select Files"), REQ_PICK_FILES);
        }
    }

    private void launchNativeSingleFolderPicker() {
        Toast.makeText(
                this,
                "Tip: External SD cards / system-picked locations can be slower than internal storage.",
                Toast.LENGTH_LONG
        ).show();
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_PICK_SINGLE_FOLDER_SAF);
        } catch (Exception e) {
            Toast.makeText(this, "No system folder picker available on this device.", Toast.LENGTH_SHORT).show();
        }
    }

    private int indexOf(String[] arr, String val) {
        for (int i = 0; i < arr.length; i++) {
            if (arr[i].equals(val)) return i;
        }
        return 0;
    }

    private int indexOfInt(int[] arr, int val, int fallback) {
        for (int i = 0; i < arr.length; i++) {
            if (arr[i] == val) return i;
        }
        return fallback;
    }

    private String describePresetFull(Preset p) {
        String codec = CODEC_H264.equals(p.videoCodec) ? "H.264" : "HEVC";
        String br = (p.videoBitrateKbps % 1000 == 0)
                ? (p.videoBitrateKbps / 1000) + " Mbps"
                : (p.videoBitrateKbps / 1000.0) + " Mbps";
        String res = p.videoMaxRes > 0 ? p.videoMaxRes + "p" : "Original res";
        String aud = AUDIO_AAC.equals(p.audioMode) ? "AAC 128k" : "Copy audio";
        String img = formatImageFormatLabel(p.imageFormat) + " Q" + p.imageQuality
                + (p.imageMaxRes > 0 ? " max " + p.imageMaxRes + "px" : "");
        return codec + " " + br + " • " + res + " • " + aud + " • Image: " + img;
    }

    private String formatImageFormatLabel(String fmt) {
        if (IMG_FMT_WEBP.equals(fmt)) return ".webp";
        if (IMG_FMT_JPG.equals(fmt)) return ".jpg";
        if (IMG_FMT_PNG.equals(fmt)) return ".png";
        return "_webp.jpg";
    }

    private void scanSelectedFoldersAndCompress(List<String> folderPaths) {
        if (folderPaths.isEmpty()) return;

        ProgressDialog scanDialog = new ProgressDialog(this);
        scanDialog.setTitle("Super Compressor");
        scanDialog.setMessage("Scanning selected folders...");
        scanDialog.setIndeterminate(true);
        scanDialog.setCancelable(false);
        scanDialog.show();

        File saveBaseDir = ensureSaveBaseDir();

        new Thread(() -> {
            ArrayList<MediaItem> foundItems = new ArrayList<>();
            Set<String> seenFiles = new HashSet<>();

            for (String path : folderPaths) {
                File folder = new File(path);
                if (!folder.exists() || !folder.isDirectory() || isOutputDirectory(folder, saveBaseDir)) {
                    continue;
                }
                String parentFolderName = sanitizeFolderName(folder.getName());
                scanDirectoryRecursive(folder, parentFolderName, saveBaseDir, foundItems, seenFiles);
            }

            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && scanDialog.isShowing()) {
                    scanDialog.dismiss();
                }
                if (foundItems.isEmpty()) {
                    Toast.makeText(MainActivity.this, "No supported photo, video, or .ts files found.", Toast.LENGTH_LONG).show();
                    return;
                }
                confirmThenStartCompression(foundItems, activePreset, false);
            });
        }).start();
    }

    private void scanDirectoryRecursive(
            File dir,
            String selectedFolderName,
            File saveBaseDir,
            List<MediaItem> outItems,
            Set<String> seenFiles
    ) {
        if (isOutputDirectory(dir, saveBaseDir)) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) return;

        Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));

        for (File child : children) {
            if (child.getName().startsWith(".")) continue;
            if (child.isDirectory()) {
                scanDirectoryRecursive(child, selectedFolderName, saveBaseDir, outItems, seenFiles);
            } else if (child.isFile()) {
                MediaType type = detectMediaType(child.getName(), null);
                if (type != MediaType.UNSUPPORTED && seenFiles.add(child.getAbsolutePath())) {
                    outItems.add(new MediaItem(child, type, selectedFolderName));
                }
            }
        }
    }

    private boolean isOutputDirectory(File dir, File saveBaseDir) {
        String p = dir.getAbsolutePath().toLowerCase(Locale.US);
        String c = saveBaseDir.getAbsolutePath().toLowerCase(Locale.US);
        String def = getDefaultCompressedDir().getAbsolutePath().toLowerCase(Locale.US);
        return p.equals(c) || p.startsWith(c + "/")
                || p.equals(def) || p.startsWith(def + "/");
    }

    private void scanSafTreeAndCompress(Uri treeUri) {
        ProgressDialog scanDialog = new ProgressDialog(this);
        scanDialog.setTitle("Super Compressor");
        scanDialog.setMessage("Scanning folder...");
        scanDialog.setIndeterminate(true);
        scanDialog.setCancelable(false);
        scanDialog.show();

        new Thread(() -> {
            ArrayList<MediaItem> foundItems = new ArrayList<>();
            Set<String> seenUris = new HashSet<>();
            try {
                String rootDocId = DocumentsContract.getTreeDocumentId(treeUri);
                String folderName = getTreeFolderName(treeUri, rootDocId);
                scanSafRecursive(treeUri, rootDocId, folderName, foundItems, seenUris);
            } catch (Exception ignored) {
            }

            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && scanDialog.isShowing()) {
                    scanDialog.dismiss();
                }
                if (foundItems.isEmpty()) {
                    Toast.makeText(MainActivity.this, "No supported photo, video, or .ts files found.", Toast.LENGTH_LONG).show();
                    return;
                }
                confirmThenStartCompression(foundItems, activePreset, false);
            });
        }).start();
    }

    private void scanSafRecursive(
            Uri treeUri,
            String parentDocId,
            String selectedFolderName,
            List<MediaItem> outItems,
            Set<String> seenUris
    ) {
        if (isCompressedDocId(parentDocId)) return;

        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId);
        String[] projection = new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };

        try (Cursor cursor = getContentResolver().query(childrenUri, projection, null, null, null)) {
            if (cursor == null) return;
            int idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID);
            int nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
            int mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE);

            while (cursor.moveToNext()) {
                String docId = idCol >= 0 ? cursor.getString(idCol) : null;
                String displayName = nameCol >= 0 ? cursor.getString(nameCol) : null;
                String mime = mimeCol >= 0 ? cursor.getString(mimeCol) : null;
                if (docId == null) continue;

                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    if (!isCompressedDocId(docId)) {
                        scanSafRecursive(treeUri, docId, selectedFolderName, outItems, seenUris);
                    }
                } else {
                    MediaType type = detectMediaType(displayName, mime);
                    if (type != MediaType.UNSUPPORTED) {
                        Uri fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
                        if (seenUris.add(fileUri.toString())) {
                            outItems.add(new MediaItem(fileUri, displayName, mime, type, selectedFolderName));
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private boolean isCompressedDocId(String docId) {
        if (docId == null) return false;
        int colon = docId.indexOf(':');
        String rel = (colon >= 0 && colon + 1 < docId.length() ? docId.substring(colon + 1) : docId).toLowerCase(Locale.US);
        return rel.equals("dcim/compressed") || rel.startsWith("dcim/compressed/");
    }

    private String getTreeFolderName(Uri treeUri, String rootDocId) {
        try {
            Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId);
            try (Cursor c = getContentResolver().query(
                    docUri,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                    null,
                    null,
                    null
            )) {
                if (c != null && c.moveToFirst()) {
                    int idx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
                    if (idx >= 0) {
                        String name = sanitizeFolderName(c.getString(idx));
                        if (!name.isEmpty()) return name;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        int colon = rootDocId.indexOf(':');
        String rel = colon >= 0 && colon + 1 < rootDocId.length() ? rootDocId.substring(colon + 1) : rootDocId;
        int slash = rel.lastIndexOf('/');
        String fallback = sanitizeFolderName(slash >= 0 ? rel.substring(slash + 1) : rel);
        return fallback.isEmpty() ? "Folder" : fallback;
    }

    private void handleShareIntent(Intent intent) {
        String action = intent.getAction();
        ArrayList<Uri> rawUris = new ArrayList<>();
        Set<String> seenRaw = new HashSet<>();

        if (Intent.ACTION_SEND.equals(action)) {
            Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (uri != null && seenRaw.add(uri.toString())) rawUris.add(uri);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            ArrayList<Uri> uris = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (uris != null) {
                for (Uri uri : uris) {
                    if (uri != null && seenRaw.add(uri.toString())) rawUris.add(uri);
                }
            }
        }

        if (intent.getClipData() != null) {
            ClipData clip = intent.getClipData();
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null && seenRaw.add(uri.toString())) rawUris.add(uri);
            }
        }

        if (rawUris.isEmpty()) {
            String extraText = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (extraText != null && !extraText.trim().isEmpty()) {
                for (String line : extraText.split("\\r?\\n")) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty()) continue;
                    Uri parsed = null;
                    if (trimmed.startsWith("file://") || trimmed.startsWith("content://")) {
                        parsed = Uri.parse(trimmed);
                    } else if (trimmed.startsWith("/")) {
                        File f = new File(trimmed);
                        if (f.exists()) parsed = Uri.fromFile(f);
                    }
                    if (parsed != null && seenRaw.add(parsed.toString())) {
                        rawUris.add(parsed);
                    }
                }
            }
        }

        clearShareIntent();

        if (rawUris.isEmpty()) {
            Toast.makeText(this, "No supported photo, video, or .ts files found.", Toast.LENGTH_SHORT).show();
            buildLauncherMenu();
            return;
        }

        ProgressDialog scanDialog = new ProgressDialog(this);
        scanDialog.setTitle("Super Compressor");
        scanDialog.setMessage("Scanning shared files and folders...");
        scanDialog.setIndeterminate(true);
        scanDialog.setCancelable(false);
        scanDialog.show();

        final File saveBaseDir = ensureSaveBaseDir();

        new Thread(() -> {
            ArrayList<MediaItem> items = buildMediaItemsFromUris(rawUris, saveBaseDir);

            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && scanDialog.isShowing()) {
                    scanDialog.dismiss();
                }
                if (isFinishing() || isDestroyed()) return;

                if (items.isEmpty()) {
                    Toast.makeText(this, "No supported photo, video, or .ts files found.", Toast.LENGTH_LONG).show();
                    if (!isProcessing) finish();
                    return;
                }

                // Skip files already converting right now or waiting in the queue
                int skippedDuplicates = filterOutActiveOrQueuedDuplicates(items);
                if (skippedDuplicates > 0) {
                    Toast.makeText(
                            this,
                            "Skipped " + skippedDuplicates + " file(s) already converting or in queue.",
                            Toast.LENGTH_LONG
                    ).show();
                }
                if (items.isEmpty()) {
                    if (isProcessing) {
                        returnToActiveProgressScreen();
                    } else {
                        finish();
                    }
                    return;
                }

                if (isAutoStartOnShare()) {
                    final boolean runningNow = isProcessing;
                    Runnable runAuto = () -> {
                        CompressionJob job = new CompressionJob(
                                items,
                                activePreset,
                                true,
                                isDeleteOriginalDefault(),
                                isCreateParentFolderEnabled(),
                                isCheckBeforeConvertEnabled(),
                                consumeSaveDirForJob(),
                                isPreserveMetadataEnabled()
                        );
                        enqueueOrStartJob(job);
                    };
                    if (isDeleteOriginalDefault()) {
                        new AlertDialog.Builder(this)
                                .setTitle("Confirm Delete Originals")
                                .setMessage("Delete originals is enabled by default. After compressing " + items.size() + " file(s), originals will be moved to the 30-day Recycle Bin. " + (runningNow ? "Add to queue?" : "Start now?"))
                                .setPositiveButton(runningNow ? "Confirm & Queue" : "Confirm & Start", (d, w) -> runAuto.run())
                                .setNeutralButton("Review Options", (d, w) -> showShareConfirmationScreen(items, activePreset.copy(), true, isCreateParentFolderEnabled(), isCheckBeforeConvertEnabled()))
                                .setNegativeButton("Cancel", (d, w) -> {
                                    if (!isProcessing) finish();
                                    else returnToActiveProgressScreen();
                                })
                                .setOnCancelListener(d -> {
                                    if (!isProcessing) finish();
                                    else returnToActiveProgressScreen();
                                })
                                .show();
                    } else {
                        runAuto.run();
                    }
                } else {
                    showShareConfirmationScreen(items, activePreset.copy(), isDeleteOriginalDefault(), isCreateParentFolderEnabled(), isCheckBeforeConvertEnabled());
                }
            });
        }).start();
    }

    private ArrayList<MediaItem> buildMediaItemsFromUris(List<Uri> uris) {
        return buildMediaItemsFromUris(uris, ensureSaveBaseDir());
    }

    private ArrayList<MediaItem> buildMediaItemsFromUris(List<Uri> uris, File saveBaseDir) {
        ArrayList<MediaItem> items = new ArrayList<>();
        Set<String> seenUris = new HashSet<>();
        Set<String> seenFiles = new HashSet<>();

        for (Uri uri : uris) {
            if (uri == null) continue;
            String key = uri.toString();
            if (!seenUris.add(key)) continue;

            String realPath = getRealPathFromURI(uri);
            File realFile = (realPath != null && !realPath.isEmpty()) ? new File(realPath) : null;

            if (realFile != null && realFile.exists() && realFile.isDirectory()) {
                String folderName = sanitizeFolderName(realFile.getName());
                if (folderName.isEmpty()) folderName = "Folder";
                scanDirectoryRecursive(realFile, folderName, saveBaseDir, items, seenFiles);
                continue;
            }

            if (DocumentsContract.isTreeUri(uri)) {
                try {
                    String rootDocId = DocumentsContract.getTreeDocumentId(uri);
                    String folderName = getTreeFolderName(uri, rootDocId);
                    scanSafRecursive(uri, rootDocId, folderName, items, seenUris);
                    continue;
                } catch (Exception ignored) {
                }
            }

            String mime = getMimeTypeSafe(uri);
            if (isFolderMimeType(mime)) {
                if (DocumentsContract.isDocumentUri(this, uri)) {
                    try {
                        String docId = DocumentsContract.getDocumentId(uri);
                        String folderName = sanitizeFolderName(getFileName(uri));
                        if (folderName.isEmpty()) folderName = "Folder";
                        scanSafRecursive(uri, docId, folderName, items, seenUris);
                        continue;
                    } catch (Exception ignored) {
                    }
                }
            }

            if (realFile != null && realFile.exists() && realFile.isFile() && realFile.canRead()) {
                MediaType type = detectMediaType(realFile.getName(), mime);
                if (type != MediaType.UNSUPPORTED && seenFiles.add(realFile.getAbsolutePath())) {
                    String parentFolder = extractParentFolderFromUri(uri);
                    items.add(new MediaItem(realFile, type, parentFolder));
                    continue;
                }
            }

            String name = getFileName(uri);
            MediaType type = detectMediaType(name, mime);
            if (type != MediaType.UNSUPPORTED) {
                String parentFolder = extractParentFolderFromUri(uri);
                items.add(new MediaItem(uri, name, mime, type, parentFolder));
            }
        }
        return items;
    }

    private boolean isFolderMimeType(String mime) {
        if (mime == null) return false;
        String lower = mime.toLowerCase(Locale.US);
        return "resource/folder".equals(lower)
                || "inode/directory".equals(lower)
                || DocumentsContract.Document.MIME_TYPE_DIR.equals(lower);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQ_TRASH) {
            if (resultCode == RESULT_OK && pendingTrashRecords != null) {
                Set<String> deletedIds = new HashSet<>();
                for (ProcessedRecord r : pendingTrashRecords) {
                    r.origDeleted = true;
                    deletedIds.add(r.itemId);
                }
                markHistoryOriginalsDeleted(deletedIds);
                Toast.makeText(this, "Original file(s) moved to Trash.", Toast.LENGTH_SHORT).show();
            }
            Runnable cb = pendingTrashCompleteCallback;
            pendingTrashRecords = null;
            pendingTrashCompleteCallback = null;
            if (cb != null) cb.run();
            return;
        }

        if (requestCode == REQ_PICK_FILES) {
            if (resultCode != RESULT_OK || data == null) return;

            ArrayList<Uri> selectedUris = new ArrayList<>();
            ClipData clipData = data.getClipData();
            if (clipData != null) {
                for (int i = 0; i < clipData.getItemCount(); i++) {
                    Uri u = clipData.getItemAt(i).getUri();
                    if (u != null) selectedUris.add(u);
                }
            } else if (data.getData() != null) {
                selectedUris.add(data.getData());
            }

            ArrayList<MediaItem> items = buildMediaItemsFromUris(selectedUris);
            if (items.isEmpty()) {
                Toast.makeText(this, "No supported media files selected.", Toast.LENGTH_SHORT).show();
                return;
            }
            confirmThenStartCompression(items, activePreset, false);
            return;
        }

        if (requestCode == REQ_PICK_SINGLE_FOLDER_SAF) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            Uri treeUri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
            }
            scanSafTreeAndCompress(treeUri);
            return;
        }

        if (requestCode == REQ_EXPORT_BACKUP) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            exportSettingsToUri(data.getData());
            return;
        }

        if (requestCode == REQ_IMPORT_BACKUP) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            importSettingsFromUri(data.getData());
        }
    }

    private void showCompressionProgressScreen(String presetName, int totalFiles) {
        isOnLauncherScreen = false;
        isOnSettingsScreen = false;
        invalidateOptionsMenu();
        setTitle("Compressing Media");
        currentBackAction = () -> Toast.makeText(this, "Use Pause or Stop buttons to control compression.", Toast.LENGTH_SHORT).show();

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));

        progressHeaderTitleView = new TextView(this);
        progressHeaderTitleView.setText(isPaused ? "Paused" : "Compressing Media...");
        progressHeaderTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        progressHeaderTitleView.setTypeface(Typeface.DEFAULT_BOLD);
        progressHeaderTitleView.setPadding(0, 0, 0, dp(4));
        root.addView(progressHeaderTitleView);

        TextView sub = new TextView(this);
        sub.setText("Preset: " + presetName + "  •  " + totalFiles + " file(s)");
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setPadding(0, 0, 0, dp(10));
        root.addView(sub);

        // Live Queue Banner (shown when extra shared batches are waiting)
        progressQueueView = new TextView(this);
        GradientDrawable qBg = new GradientDrawable();
        qBg.setCornerRadius(dp(10));
        qBg.setColor(0xFFDBEAFE);
        qBg.setStroke(dp(1), 0xFF3B82F6);
        progressQueueView.setBackground(qBg);
        progressQueueView.setPadding(dp(12), dp(8), dp(12), dp(8));
        progressQueueView.setTextColor(0xFF1E3A8A);
        progressQueueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        progressQueueView.setTypeface(Typeface.DEFAULT_BOLD);
        progressQueueView.setSingleLine(false);
        progressQueueView.setVisibility(View.GONE);
        root.addView(progressQueueView, createMatchWrapParams(dp(12)));

        // Card 1: Current File Info & Progress
        LinearLayout fileCard = new LinearLayout(this);
        fileCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable fBg = new GradientDrawable();
        fBg.setCornerRadius(dp(12));
        fBg.setColor(0xFFF8FAFC);
        fBg.setStroke(dp(1), 0xFFCBD5E1);
        fileCard.setBackground(fBg);
        fileCard.setPadding(dp(14), dp(14), dp(14), dp(14));

        progressFileTitleView = new TextView(this);
        progressFileTitleView.setText("Preparing file 1 of " + totalFiles + "...");
        progressFileTitleView.setTextColor(0xFF0F172A);
        progressFileTitleView.setTypeface(Typeface.DEFAULT_BOLD);
        progressFileTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        progressFileTitleView.setSingleLine(false);
        fileCard.addView(progressFileTitleView);

        progressFileInfoView = new TextView(this);
        progressFileInfoView.setText("");
        progressFileInfoView.setTextColor(0xFF475569);
        progressFileInfoView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        progressFileInfoView.setSingleLine(false);
        progressFileInfoView.setPadding(0, dp(3), 0, 0);
        fileCard.addView(progressFileInfoView);

        progressFileEtaView = new TextView(this);
        progressFileEtaView.setText("");
        progressFileEtaView.setTextColor(0xFF1D4ED8);
        progressFileEtaView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        progressFileEtaView.setTypeface(Typeface.DEFAULT_BOLD);
        progressFileEtaView.setSingleLine(false);
        progressFileEtaView.setPadding(0, dp(2), 0, 0);
        fileCard.addView(progressFileEtaView);

        progressFileStageView = new TextView(this);
        progressFileStageView.setText("Starting...");
        progressFileStageView.setTextColor(0xFF334155);
        progressFileStageView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        progressFileStageView.setPadding(0, dp(6), 0, dp(8));
        fileCard.addView(progressFileStageView);

        progressFileNoticeView = new TextView(this);
        GradientDrawable nBg = new GradientDrawable();
        nBg.setCornerRadius(dp(8));
        nBg.setColor(0xFFFFFBEB);
        nBg.setStroke(dp(1), 0xFFF59E0B);
        progressFileNoticeView.setBackground(nBg);
        progressFileNoticeView.setPadding(dp(10), dp(8), dp(10), dp(8));
        progressFileNoticeView.setTextColor(0xFF92400E);
        progressFileNoticeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        progressFileNoticeView.setTypeface(Typeface.DEFAULT_BOLD);
        progressFileNoticeView.setSingleLine(false);
        progressFileNoticeView.setText("");
        progressFileNoticeView.setVisibility(View.GONE);
        LinearLayout.LayoutParams noticeLp = createMatchWrapParams(dp(8));
        fileCard.addView(progressFileNoticeView, noticeLp);

        progressFileBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressFileBar.setMax(1000);
        progressFileBar.setProgress(0);
        progressFileBar.setProgressTintList(ColorStateList.valueOf(BTN_PRIMARY_BLUE));
        fileCard.addView(progressFileBar, createMatchWrapParams(0));

        root.addView(fileCard, createMatchWrapParams(dp(16)));

        // Card 2: Total Batch Progress & ETA
        LinearLayout totalCard = new LinearLayout(this);
        totalCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable tBg = new GradientDrawable();
        tBg.setCornerRadius(dp(12));
        tBg.setColor(0xFFF0FDF4);
        tBg.setStroke(dp(1), 0xFF86EFAC);
        totalCard.setBackground(tBg);
        totalCard.setPadding(dp(14), dp(14), dp(14), dp(14));

        progressTotalLabelView = new TextView(this);
        progressTotalLabelView.setText("Total Progress: 0%  (0 / " + totalFiles + " files)");
        progressTotalLabelView.setTextColor(0xFF0F172A);
        progressTotalLabelView.setTypeface(Typeface.DEFAULT_BOLD);
        progressTotalLabelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        totalCard.addView(progressTotalLabelView);

        progressTotalBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressTotalBar.setMax(1000);
        progressTotalBar.setProgress(0);
        progressTotalBar.setProgressTintList(ColorStateList.valueOf(BTN_SUCCESS_GREEN));
        LinearLayout.LayoutParams tBarLp = createMatchWrapParams(dp(8));
        tBarLp.topMargin = dp(8);
        totalCard.addView(progressTotalBar, tBarLp);

        progressEtaView = new TextView(this);
        progressEtaView.setText("Elapsed: 0s  •  Time for all " + totalFiles + " left: calculating...");
        progressEtaView.setTextColor(0xFF166534);
        progressEtaView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        progressEtaView.setTypeface(Typeface.DEFAULT_BOLD);
        progressEtaView.setSingleLine(false);
        totalCard.addView(progressEtaView);

        root.addView(totalCard, createMatchWrapParams(dp(16)));

        // Pause / Resume & Stop controls
        LinearLayout ctrlRow = new LinearLayout(this);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);

        progressPauseBtn = createStyledButton(
                isPaused ? "Resume" : "Pause",
                isPaused ? BTN_SUCCESS_GREEN : BTN_PAUSE_YELLOW,
                isPaused ? BTN_SUCCESS_GREEN_PRESSED : BTN_PAUSE_YELLOW_PRESSED,
                isPaused ? Color.WHITE : BTN_PAUSE_YELLOW_TEXT
        );
        progressPauseBtn.setOnClickListener(v -> togglePauseCompression());
        LinearLayout.LayoutParams pLeftLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        pLeftLp.rightMargin = dp(6);
        ctrlRow.addView(progressPauseBtn, pLeftLp);

        progressStopBtn = createStyledButton("Stop", BTN_DANGER_RED, BTN_DANGER_RED_PRESSED, Color.WHITE);
        progressStopBtn.setOnClickListener(v -> confirmStopCompression());
        LinearLayout.LayoutParams pRightLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        pRightLp.leftMargin = dp(6);
        ctrlRow.addView(progressStopBtn, pRightLp);

        root.addView(ctrlRow, createMatchWrapParams(dp(12)));
        updateProgressControlButtons();

        scroll.addView(root);
        outer.addView(scroll);
        activeProgressScreenView = outer;
        setContentView(outer);
        refreshQueueBanner();
    }

    private void refreshQueueBanner() {
        if (progressQueueView == null) return;
        int batches;
        int files = 0;
        synchronized (queueLock) {
            batches = jobQueue.size();
            for (CompressionJob j : jobQueue) {
                files += j.items.size();
            }
        }
        if (batches > 0) {
            progressQueueView.setText("Queue: " + batches + " more batch(es) waiting (" + files + " file(s)) — each will run next with its own settings.");
            progressQueueView.setVisibility(View.VISIBLE);
        } else {
            progressQueueView.setVisibility(View.GONE);
        }
    }

    private long queryMediaItemSize(MediaItem item) {
        if (item.sourceFile != null && item.sourceFile.exists()) {
            return item.sourceFile.length();
        }
        if (item.uri != null) {
            try (Cursor c = getContentResolver().query(item.uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    int idx = c.getColumnIndex(OpenableColumns.SIZE);
                    if (idx >= 0) {
                        long sz = c.getLong(idx);
                        if (sz > 0) return sz;
                    }
                }
            } catch (Exception ignored) {
            }
            String real = getRealPathFromURI(item.uri);
            if (real != null) {
                File f = new File(real);
                if (f.exists()) return f.length();
            }
        }
        return 0;
    }

    private String formatDurationShort(long millis) {
        if (millis < 0) millis = 0;
        long totalSec = millis / 1000L;
        long hrs = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        if (hrs > 0) {
            return String.format(Locale.US, "%dh %02dm", hrs, mins);
        }
        if (mins > 0) {
            return String.format(Locale.US, "%dm %02ds", mins, secs);
        }
        return secs + "s";
    }

    private String formatSizeMb(long bytes) {
        return String.format(Locale.getDefault(), "%.2f MB", bytes / (1024.0 * 1024.0));
    }

    private void confirmThenStartCompression(List<MediaItem> items, Preset presetUsed, boolean finishAfter) {
        if (isDeleteOriginalDefault()) {
            new AlertDialog.Builder(this)
                    .setTitle("Confirm Delete Originals")
                    .setMessage("After compression succeeds, " + items.size() + " original file(s) will be moved to the 30-day Recycle Bin (History → Recycle Bin). Start now?")
                    .setPositiveButton("Confirm & Start", (d, w) -> startCompression(items, presetUsed, finishAfter, true))
                    .setNegativeButton("Cancel", finishAfter ? (d, w) -> finish() : null)
                    .show();
        } else {
            startCompression(items, presetUsed, finishAfter, false);
        }
    }

    private void startCompression(List<MediaItem> items, Preset presetUsed, boolean finishAfter) {
        startCompression(items, presetUsed, finishAfter, false);
    }

    private void startCompression(List<MediaItem> items, Preset presetUsed, boolean finishAfter, boolean deleteOriginalsToBin) {
        startCompression(items, presetUsed, finishAfter, deleteOriginalsToBin, isCreateParentFolderEnabled());
    }

    private void startCompression(List<MediaItem> items, Preset presetUsed, boolean finishAfter, boolean deleteOriginalsToBin, boolean createParentFolder) {
        if (items == null || items.isEmpty()) return;
        CompressionJob job = new CompressionJob(
                items,
                presetUsed,
                finishAfter,
                deleteOriginalsToBin,
                createParentFolder,
                isCheckBeforeConvertEnabled(),
                consumeSaveDirForJob(),
                isPreserveMetadataEnabled()
        );
        enqueueOrStartJob(job);
    }

    private List<String> buildMediaItemKeys(MediaItem item) {
        ArrayList<String> keys = new ArrayList<>();
        if (item == null) return keys;
        try {
            String path = null;
            if (item.sourceFile != null) {
                path = item.sourceFile.getAbsolutePath();
            } else if (item.uri != null) {
                path = getRealPathFromURI(item.uri);
            }
            if (path != null && !path.isEmpty()) {
                keys.add("path:" + path.toLowerCase(Locale.US));
            }
            if (item.uri != null) {
                keys.add("uri:" + item.uri.toString().toLowerCase(Locale.US));
            }
            String name = item.displayName != null ? item.displayName : getFileName(item.uri);
            long sz = queryMediaItemSize(item);
            if (name != null && !name.isEmpty() && sz > 0) {
                keys.add("ns:" + name.toLowerCase(Locale.US) + "|" + sz);
            }
        } catch (Throwable ignored) {
        }
        return keys;
    }

    private int filterOutActiveOrQueuedDuplicates(List<MediaItem> candidateItems) {
        if (candidateItems == null || candidateItems.isEmpty()) return 0;
        Set<String> occupied = new HashSet<>();
        synchronized (queueLock) {
            occupied.addAll(activeJobItemKeys);
            for (CompressionJob qj : jobQueue) {
                for (MediaItem qi : qj.items) {
                    occupied.addAll(buildMediaItemKeys(qi));
                }
            }
        }
        if (occupied.isEmpty()) return 0;
        int skipped = 0;
        ArrayList<MediaItem> kept = new ArrayList<>();
        for (MediaItem item : candidateItems) {
            List<String> itemKeys = buildMediaItemKeys(item);
            boolean dup = false;
            for (String k : itemKeys) {
                if (occupied.contains(k)) {
                    dup = true;
                    break;
                }
            }
            if (dup) {
                skipped++;
            } else {
                kept.add(item);
                occupied.addAll(itemKeys);
            }
        }
        candidateItems.clear();
        candidateItems.addAll(kept);
        return skipped;
    }

    /**
     * Thread-safe queue entry point. Guarantees two compression tasks never run simultaneously
     * and skips any file already converting or already waiting in the queue.
     * Returns true if the job was appended to the queue (because a task is already running),
     * or false if it started immediately (or nothing remained after duplicate filtering).
     */
    private boolean enqueueOrStartJob(CompressionJob job) {
        if (job == null || job.items.isEmpty()) return false;
        int queuePos = -1;
        int skippedDuplicates = 0;
        int keptCount = 0;
        synchronized (queueLock) {
            Set<String> occupied = new HashSet<>(activeJobItemKeys);
            for (CompressionJob qj : jobQueue) {
                for (MediaItem qi : qj.items) {
                    occupied.addAll(buildMediaItemKeys(qi));
                }
            }
            ArrayList<MediaItem> uniqueItems = new ArrayList<>();
            for (MediaItem item : job.items) {
                List<String> keys = buildMediaItemKeys(item);
                boolean dup = false;
                for (String k : keys) {
                    if (occupied.contains(k)) {
                        dup = true;
                        break;
                    }
                }
                if (dup) {
                    skippedDuplicates++;
                } else {
                    uniqueItems.add(item);
                    occupied.addAll(keys);
                }
            }
            if (uniqueItems.isEmpty()) {
                final int dupCount = skippedDuplicates;
                final boolean running = isProcessing;
                runOnUiThread(() -> Toast.makeText(
                        this,
                        "Skipped " + dupCount + " duplicate file(s) already converting or in queue.",
                        Toast.LENGTH_LONG
                ).show());
                return running;
            }
            job.items.clear();
            job.items.addAll(uniqueItems);
            keptCount = uniqueItems.size();

            if (isProcessing) {
                jobQueue.addLast(job);
                queuePos = jobQueue.size();
            } else {
                isProcessing = true;
                isPaused = false;
                isStopRequested = false;
                sessionWasStopped = false;
                activeFfmpegSessionId = -1L;
                activeTempOutputFile = null;
                sessionBatchesCompleted = 0;
                sessionErrorItems.clear();
                sessionAlreadyConvertedNames.clear();
                sessionSkippedOriginalRecords.clear();
                activeJobItemKeys.clear();
                for (MediaItem item : job.items) {
                    activeJobItemKeys.addAll(buildMediaItemKeys(item));
                }
            }
        }
        if (queuePos > 0) {
            final int pos = queuePos;
            final int added = keptCount;
            final int dupCount = skippedDuplicates;
            runOnUiThread(() -> {
                refreshQueueBanner();
                String msg = "Added " + added + " file(s) to queue (#" + pos + ") with your chosen settings.";
                if (dupCount > 0) {
                    msg += " Skipped " + dupCount + " duplicate(s).";
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            });
            return true;
        }
        runCompressionJob(job);
        return false;
    }

    private void runCompressionJob(final CompressionJob job) {
        final List<MediaItem> items = job.items;
        final Preset preset = job.preset.copy();
        final boolean preserveMeta = job.preserveMeta;
        final boolean deleteOriginalsToBin = job.deleteOriginalsToBin;
        final boolean createParentFolder = job.createParentFolder;
        final boolean checkBeforeConvert = job.checkBeforeConvert;
        final boolean finishAfter = job.finishAfter;
        final File saveBaseDir = job.saveBaseDir != null ? job.saveBaseDir : ensureSaveBaseDir();
        final int totalFiles = items.size();

        final Context appCtx = getApplicationContext();
        activePresetName = preset.name != null ? preset.name : "";
        activeTotalFiles = totalFiles;
        activeCompletedFiles = 0;
        activeFileTitle = "Preparing file 1 of " + totalFiles + "...";
        activeFileInfo = "";
        activeFileEta = "";
        activeFileStage = "Starting...";
        activeFileNotice = "";
        activeFilePermille = 0;
        activeFileIndet = false;
        activeTotalPermille = 0;
        activeTotalPct = 0;
        activeTotalEtaText = "Elapsed: 0s  •  Time for all " + totalFiles + " left: calculating...";

        if (!isFinishing() && !isDestroyed()) {
            showCompressionProgressScreen(preset.name, totalFiles);
        }

        CompressionService.startOrUpdate(
                appCtx,
                "Super Compressor",
                "Preparing " + totalFiles + " file(s)...",
                0,
                true
        );

        final long batchStartMs = System.currentTimeMillis();
        final double[] maxTotalFractionSeen = new double[]{0.0};
        final int[] completedFilesHolder = new int[]{0};
        final double[] currentFileFracHolder = new double[]{0.0};
        final boolean[] currentFileIndetHolder = new boolean[]{false};
        final String[] currentFileTitleHolder = new String[]{"Preparing..."};
        final String[] currentFileInfoHolder = new String[]{""};
        final String[] currentFileEtaHolder = new String[]{""};
        final String[] currentFileStageHolder = new String[]{"Starting..."};
        final String[] currentFileNoticeHolder = new String[]{""};
        final long[] currentFileStartMsHolder = new long[]{0L};
        final long[] currentFilePassStartMsHolder = new long[]{0L};
        final long[] currentFileDurMsHolder = new long[]{0L};
        final double[] totalWeightHolder = new double[]{Math.max(1, totalFiles)};
        final double[] completedWeightHolder = new double[]{0.0};
        final double[] currentWeightHolder = new double[]{1.0};
        final long[] lastUiPushMs = new long[]{0L};
        final long[] lastNotifPushMs = new long[]{0L};

        final Handler uiHandler = new Handler(Looper.getMainLooper());
        final Runnable pushUiSnapshot = () -> {
            if (!isProcessing) return;
            double totalFrac = (completedWeightHolder[0] + currentFileFracHolder[0] * currentWeightHolder[0]) / totalWeightHolder[0];
            if (totalFrac < maxTotalFractionSeen[0]) {
                totalFrac = maxTotalFractionSeen[0];
            }
            if (totalFrac > 1.0) totalFrac = 1.0;
            maxTotalFractionSeen[0] = totalFrac;

            int filePermille = (int) Math.round(Math.max(0.0, Math.min(1.0, currentFileFracHolder[0])) * 1000.0);
            int totalPermille = (int) Math.round(totalFrac * 1000.0);
            int totalPct = (int) Math.round(totalFrac * 100.0);

            int remFiles = Math.max(0, totalFiles - completedFilesHolder[0]);
            long elapsedMs = System.currentTimeMillis() - batchStartMs;
            String allEtaPart;
            if ((totalFrac >= 0.05 && elapsedMs >= 5000)
                    || (completedFilesHolder[0] >= 3 && totalFrac >= 0.02 && elapsedMs >= 5000)) {
                long remMs = (long) (elapsedMs * ((1.0 - totalFrac) / totalFrac));
                allEtaPart = "Time for all " + remFiles + " left: ~" + formatDurationShort(remMs);
            } else {
                allEtaPart = "Time for all " + remFiles + " left: calculating...";
            }

            // Refine live per-file ETA from current pass elapsed time (prevents 40m+ spikes when a retry resets progress)
            String fileEtaDisplay = currentFileEtaHolder[0];
            long passStartMs = currentFilePassStartMsHolder[0] > 0 ? currentFilePassStartMsHolder[0] : currentFileStartMsHolder[0];
            if (passStartMs > 0 && currentFileFracHolder[0] >= 0.08 && currentFileFracHolder[0] < 0.99 && !currentFileIndetHolder[0]) {
                long fElapsed = System.currentTimeMillis() - passStartMs;
                if (fElapsed >= 2500) {
                    long fRem = (long) (fElapsed * ((1.0 - currentFileFracHolder[0]) / currentFileFracHolder[0]));
                    fileEtaDisplay = "Time for this file: ~" + formatDurationShort(fRem) + " left";
                }
            }

            String totalEtaLine = "Elapsed: " + formatDurationShort(elapsedMs) + "  •  " + allEtaPart;

            activeCompletedFiles = completedFilesHolder[0];
            activeFileTitle = currentFileTitleHolder[0];
            activeFileInfo = currentFileInfoHolder[0];
            activeFileEta = fileEtaDisplay;
            activeFileStage = currentFileStageHolder[0];
            activeFileNotice = currentFileNoticeHolder[0];
            activeFilePermille = filePermille;
            activeFileIndet = currentFileIndetHolder[0];
            activeTotalPermille = totalPermille;
            activeTotalPct = totalPct;
            activeTotalEtaText = totalEtaLine;

            MainActivity ui = currentActivityRef.get();
            if (ui != null && !ui.isFinishing() && !ui.isDestroyed()) {
                if (ui.progressFileTitleView != null) {
                    ui.progressFileTitleView.setText(currentFileTitleHolder[0]);
                }
                if (ui.progressFileInfoView != null) {
                    ui.progressFileInfoView.setText(currentFileInfoHolder[0]);
                    ui.progressFileInfoView.setVisibility(currentFileInfoHolder[0].isEmpty() ? View.GONE : View.VISIBLE);
                }
                if (ui.progressFileEtaView != null) {
                    ui.progressFileEtaView.setText(fileEtaDisplay);
                    ui.progressFileEtaView.setVisibility(fileEtaDisplay.isEmpty() ? View.GONE : View.VISIBLE);
                }
                if (ui.progressFileStageView != null) {
                    ui.progressFileStageView.setText(currentFileStageHolder[0]);
                }
                if (ui.progressFileNoticeView != null) {
                    ui.progressFileNoticeView.setText(currentFileNoticeHolder[0]);
                    ui.progressFileNoticeView.setVisibility(currentFileNoticeHolder[0].isEmpty() ? View.GONE : View.VISIBLE);
                }
                if (ui.progressFileBar != null) {
                    ui.progressFileBar.setIndeterminate(currentFileIndetHolder[0]);
                    if (!currentFileIndetHolder[0]) {
                        ui.progressFileBar.setProgress(filePermille);
                    }
                }
                if (ui.progressTotalLabelView != null) {
                    ui.progressTotalLabelView.setText("Total Progress: " + totalPct + "%  (" + completedFilesHolder[0] + " / " + totalFiles + " files)");
                }
                if (ui.progressTotalBar != null) {
                    ui.progressTotalBar.setProgress(totalPermille);
                }
                if (ui.progressEtaView != null) {
                    ui.progressEtaView.setText(totalEtaLine);
                }
                ui.refreshQueueBanner();
            }

            long nowMs = System.currentTimeMillis();
            if (isProcessing && totalPermille < 1000 && nowMs - lastNotifPushMs[0] >= 500) {
                lastNotifPushMs[0] = nowMs;
                int qCount;
                synchronized (queueLock) {
                    qCount = jobQueue.size();
                }
                String qSuffix = qCount > 0 ? " (+" + qCount + " queued)" : "";
                String notifTitle = isStopRequested
                        ? "Super Compressor (Stopping...)"
                        : (isPaused
                            ? "Super Compressor (Paused — " + totalPct + "%)" + qSuffix
                            : "Super Compressor (" + totalPct + "%)" + qSuffix);
                String notifText = isPaused
                        ? "Tap to resume compression"
                        : currentFileStageHolder[0] + " • " + allEtaPart;
                CompressionService.startOrUpdate(
                        appCtx,
                        notifTitle,
                        notifText,
                        totalPermille,
                        false
                );
            }
        };

        final Runnable etaTicker = new Runnable() {
            @Override
            public void run() {
                if (!isProcessing) return;
                pushUiSnapshot.run();
                uiHandler.postDelayed(this, 1000L);
            }
        };
        uiHandler.postDelayed(etaTicker, 1000L);

        new Thread(() -> {
            final ConvertedHistoryIndex convertedIndex = loadConvertedHistoryIndex();

            // Compute per-file weights accurately on background thread
            long[] itemWeights = new long[totalFiles];
            long knownSum = 0;
            int knownCount = 0;
            for (int i = 0; i < totalFiles; i++) {
                long sz = queryMediaItemSize(items.get(i));
                itemWeights[i] = sz;
                if (sz > 0) {
                    knownSum += sz;
                    knownCount++;
                }
            }
            long fallbackWeight = knownCount > 0 ? Math.max(1024L, knownSum / knownCount) : (1024L * 1024L);
            double sumWeights = 0.0;
            for (int i = 0; i < totalFiles; i++) {
                if (itemWeights[i] <= 0) itemWeights[i] = fallbackWeight;
                sumWeights += itemWeights[i];
            }
            totalWeightHolder[0] = Math.max(1.0, sumWeights);

            boolean hasError = false;
            final ArrayList<ProcessedRecord> createdRecords = new ArrayList<>();
            final ArrayList<String> errorItems = new ArrayList<>();
            final ArrayList<String> alreadyConvertedNames = new ArrayList<>();
            final ArrayList<ProcessedRecord> skippedOriginalRecords = new ArrayList<>();
            Set<String> destinationPaths = new LinkedHashSet<>();
            long totalOriginalBytes = 0;
            long totalOutputBytes = 0;
            int alreadyConvertedCount = 0;
            int okSkippedCount = 0;
            int okAutoTrashedCount = 0;
            int okBinSeq = 0;
            int brokenCount = 0;
            int suspectCount = 0;
            int truncatedCount = 0;
            final String batchId = "batch_" + batchStartMs;

            for (int i = 0; i < totalFiles; i++) {
                if (isStopRequested) break;
                if (isPaused) {
                    currentFileStageHolder[0] = "Paused — tap Resume to continue";
                    currentFileIndetHolder[0] = false;
                    uiHandler.post(pushUiSnapshot);
                    synchronized (controlLock) {
                        while (isPaused && !isStopRequested) {
                            try {
                                controlLock.wait();
                            } catch (InterruptedException ignored) {
                            }
                        }
                    }
                    if (isStopRequested) break;
                }

                final MediaItem item = items.get(i);
                final int currentFileNum = i + 1;
                final double thisWeight = itemWeights[i];
                final String rawOrigName = item.displayName != null ? item.displayName : getFileName(item.uri);
                final String origName = stripBinPrefix(rawOrigName);
                final String ext = getExtensionLower(origName);
                File tempInputToCleanup = null;
                String displayPath = item.uri != null ? item.uri.toString() : "";
                try {

                currentWeightHolder[0] = thisWeight;
                currentFileTitleHolder[0] = "File " + currentFileNum + " of " + totalFiles + ": " + origName;
                currentFileInfoHolder[0] = "";
                currentFileEtaHolder[0] = "";
                currentFileStartMsHolder[0] = 0L;
                currentFilePassStartMsHolder[0] = 0L;
                currentFileDurMsHolder[0] = 0L;
                currentFileFracHolder[0] = 0.0;
                currentFileIndetHolder[0] = false;
                currentFileStageHolder[0] = "Checking file...";
                currentFileNoticeHolder[0] = "";
                uiHandler.post(pushUiSnapshot);

                File inputFile = null;
                Uri directSafVideoUri = null;
                boolean deleteTempInputAfter = false;
                String resolvedOrigPath = item.sourceFile != null
                        ? item.sourceFile.getAbsolutePath()
                        : getRealPathFromURI(item.uri);
                if (resolvedOrigPath != null && !resolvedOrigPath.isEmpty()) {
                    displayPath = resolvedOrigPath;
                }
                final String logLabel = displayPath.isEmpty() ? origName : (origName + " [" + displayPath + "]");
                long origLastModifiedMs = queryOriginalLastModifiedMs(item, resolvedOrigPath);

                // Resolve destination folder EARLY so same-location duplicate detection happens before reading/copying
                File outDir = saveBaseDir;
                if (createParentFolder
                        && item.parentFolder != null
                        && !item.parentFolder.isEmpty()
                        && !item.parentFolder.equalsIgnoreCase(saveBaseDir.getName())) {
                    outDir = new File(saveBaseDir, item.parentFolder);
                }

                // Quick path / filename / same-location history check BEFORE copying or probing!
                long quickSize = queryMediaItemSize(item);
                String origUriStr = item.uri != null ? item.uri.toString() : "";
                boolean isOutputItself = isAlreadyOutputFile(resolvedOrigPath, origName, quickSize, item.mediaType, saveBaseDir, convertedIndex);
                ConvertedMatch quickMatch = isOutputItself ? null : findConvertedOutputMatch(resolvedOrigPath, origUriStr, origName, quickSize, item.mediaType, outDir, convertedIndex);
                boolean quickSkipOk = false;
                if (quickMatch != null) {
                    File existingOut = new File(quickMatch.newPath);
                    if (existingOut.exists()) {
                        boolean outStillHog = isExistingOutputStillHog(existingOut, item.mediaType, quickMatch.probedOutput);
                        if (!outStillHog) {
                            quickSkipOk = true;
                        } else {
                            currentFileStageHolder[0] = "Previous output was still HOG/MINIHOG — re-compressing...";
                            uiHandler.post(pushUiSnapshot);
                        }
                    }
                } else if (isOutputItself && item.mediaType == MediaType.IMAGE) {
                    File selfImg = (resolvedOrigPath != null && !resolvedOrigPath.isEmpty()) ? new File(resolvedOrigPath) : item.sourceFile;
                    if (selfImg != null && selfImg.exists() && !isImageFileStillHogOrMiniHog(selfImg, getExtensionLower(selfImg.getName()))) {
                        quickSkipOk = true;
                    }
                }
                if (quickSkipOk) {
                    alreadyConvertedCount++;
                    if (quickMatch != null) {
                        alreadyConvertedNames.add(origName + " → " + quickMatch.newName);
                        addSkippedOriginalRecordIfAbsent(skippedOriginalRecords, item, origName, resolvedOrigPath, quickSize, quickMatch);
                    } else {
                        alreadyConvertedNames.add(origName);
                    }
                    currentFileStageHolder[0] = "Already converted — skipped (" + origName + ")";
                    completedWeightHolder[0] += thisWeight;
                    completedFilesHolder[0] = currentFileNum;
                    currentFileFracHolder[0] = 1.0;
                    uiHandler.post(pushUiSnapshot);
                    continue;
                }

                // Always convert directly from the original file location whenever readable (no cache copy!)
                File directResolvedFile = (resolvedOrigPath != null && !resolvedOrigPath.isEmpty()) ? new File(resolvedOrigPath) : null;
                if (item.sourceFile != null && item.sourceFile.exists() && item.sourceFile.canRead()) {
                    inputFile = item.sourceFile;
                } else if (directResolvedFile != null && directResolvedFile.exists() && directResolvedFile.isFile() && directResolvedFile.canRead()) {
                    inputFile = directResolvedFile;
                } else if (item.mediaType == MediaType.VIDEO && item.uri != null && "content".equalsIgnoreCase(item.uri.getScheme())) {
                    // Stream directly from Android content descriptor via FFmpegKit SAF parameter (0 cache copy!)
                    try {
                        String testSaf = FFmpegKitConfig.getSafParameterForRead(appCtx, item.uri);
                        if (testSaf != null && !testSaf.isEmpty()) {
                            directSafVideoUri = item.uri;
                        }
                    } catch (Throwable ignored) {
                    }
                }

                if (inputFile == null && directSafVideoUri == null) {
                    currentFileStageHolder[0] = "Reading shared file...";
                    currentFileIndetHolder[0] = true;
                    uiHandler.post(pushUiSnapshot);

                    String inputPath = copyToCache(item.uri, ext);
                    if (inputPath == null) {
                        hasError = true;
                        brokenCount++;
                        errorItems.add(origName + " — could not read shared file" + (displayPath.isEmpty() ? "" : "\n   Path: " + displayPath));
                        appendErrorLog(saveBaseDir, logLabel, "Could not read shared file into cache.");
                        completedWeightHolder[0] += thisWeight;
                        completedFilesHolder[0] = currentFileNum;
                        continue;
                    }
                    inputFile = new File(inputPath);
                    tempInputToCleanup = inputFile;
                    if (preserveMeta && origLastModifiedMs > 0) {
                        applyFileTimestamp(inputFile, origLastModifiedMs);
                    }
                    deleteTempInputAfter = true;
                }

                long originalSize = inputFile != null ? inputFile.length() : quickSize;
                VideoProbeInfo probe = null;
                if (item.mediaType == MediaType.VIDEO) {
                    if (directSafVideoUri != null) {
                        probe = probeVideoFromSaf(appCtx, directSafVideoUri, originalSize);
                    } else {
                        probe = probeVideo(inputFile, originalSize);
                    }
                    if (origLastModifiedMs <= 0 && probe != null && probe.creationTimeMs > 0) {
                        origLastModifiedMs = probe.creationTimeMs;
                    }
                    if (origLastModifiedMs <= 0) {
                        origLastModifiedMs = extractVideoMetadataDateMs(inputFile, appCtx, directSafVideoUri);
                    }
                    if (origLastModifiedMs <= 0) {
                        origLastModifiedMs = extractDateFromFileNameMs(origName);
                    }
                    // Exclude previously converted videos ONLY if they actually pass the non-hog/non-minihog check (< 15 MB/min)
                    boolean vidIsOutput = probe.hasConvertedTag || isAlreadyOutputFile(resolvedOrigPath, origName, originalSize, item.mediaType, saveBaseDir, convertedIndex);
                    ConvertedMatch vidMatch = vidIsOutput ? null : findConvertedOutputMatch(resolvedOrigPath, origUriStr, origName, originalSize, MediaType.VIDEO, outDir, convertedIndex);
                    boolean skipVid = false;
                    if (vidMatch != null) {
                        File existingOut = new File(vidMatch.newPath);
                        if (existingOut.exists() && !isExistingOutputStillHog(existingOut, MediaType.VIDEO, vidMatch.probedOutput)) {
                            skipVid = true;
                        } else {
                            currentFileStageHolder[0] = "Previous output was still HOG/MINIHOG — re-compressing...";
                            uiHandler.post(pushUiSnapshot);
                        }
                    } else if (vidIsOutput) {
                        double selfMbPerMin = computeVideoMbPerMin(originalSize, probe != null ? probe.durationMs : 0L, probe != null ? probe.realBitrateBps : 0L);
                        if (probe != null && probe.durationMs > 0 && selfMbPerMin < VID_MINIHOG_MB_PER_MIN) {
                            skipVid = true;
                        } else if (probe != null && probe.durationMs > 0) {
                            currentFileStageHolder[0] = String.format(Locale.US, "Converted video is still %.1f MB/min — re-compressing...", selfMbPerMin);
                            uiHandler.post(pushUiSnapshot);
                        }
                    }
                    if (skipVid) {
                        alreadyConvertedCount++;
                        if (vidMatch != null) {
                            alreadyConvertedNames.add(origName + " → " + vidMatch.newName);
                            addSkippedOriginalRecordIfAbsent(skippedOriginalRecords, item, origName, resolvedOrigPath, originalSize, vidMatch);
                        } else {
                            alreadyConvertedNames.add(origName);
                        }
                        currentFileStageHolder[0] = "Already converted — skipped (" + origName + ")";
                        if (deleteTempInputAfter && inputFile != null) inputFile.delete();
                        completedWeightHolder[0] += thisWeight;
                        completedFilesHolder[0] = currentFileNum;
                        currentFileFracHolder[0] = 1.0;
                        uiHandler.post(pushUiSnapshot);
                        continue;
                    }
                } else {
                    if (origLastModifiedMs <= 0 && inputFile != null) {
                        origLastModifiedMs = extractExifTimestampMs(inputFile);
                    }
                    if (origLastModifiedMs <= 0) {
                        origLastModifiedMs = extractDateFromFileNameMs(origName);
                    }
                    boolean imgIsOutput = isAlreadyOutputFile(resolvedOrigPath, origName, originalSize, item.mediaType, saveBaseDir, convertedIndex);
                    ConvertedMatch imgMatch = imgIsOutput ? null : findConvertedOutputMatch(resolvedOrigPath, origUriStr, origName, originalSize, MediaType.IMAGE, outDir, convertedIndex);
                    boolean skipImg = false;
                    if (imgMatch != null) {
                        File existingOut = new File(imgMatch.newPath);
                        if (existingOut.exists() && !isExistingOutputStillHog(existingOut, MediaType.IMAGE, null)) {
                            skipImg = true;
                        }
                    } else if (imgIsOutput && inputFile != null) {
                        if (!isImageFileStillHogOrMiniHog(inputFile, ext)) {
                            skipImg = true;
                        }
                    }
                    if (skipImg) {
                        alreadyConvertedCount++;
                        if (imgMatch != null) {
                            alreadyConvertedNames.add(origName + " → " + imgMatch.newName);
                            addSkippedOriginalRecordIfAbsent(skippedOriginalRecords, item, origName, resolvedOrigPath, originalSize, imgMatch);
                        } else {
                            alreadyConvertedNames.add(origName);
                        }
                        currentFileStageHolder[0] = "Already converted — skipped (" + origName + ")";
                        if (deleteTempInputAfter && inputFile != null) inputFile.delete();
                        completedWeightHolder[0] += thisWeight;
                        completedFilesHolder[0] = currentFileNum;
                        currentFileFracHolder[0] = 1.0;
                        uiHandler.post(pushUiSnapshot);
                        continue;
                    }
                }

                // Populate clear per-file info line (Size, Length, Quality kbps, codec)
                StringBuilder infoSb = new StringBuilder();
                infoSb.append("Size: ").append(String.format(Locale.US, "%.1f MB", originalSize / (1024.0 * 1024.0)));
                if (probe != null && probe.durationMs > 0) {
                    infoSb.append("  •  Length: ").append(formatDurationShort(probe.durationMs));
                    currentFileDurMsHolder[0] = probe.durationMs;
                    double spd = (encTotalSec >= 20.0 && encElapsedSec >= 3.0)
                            ? Math.max(0.5, encTotalSec / encElapsedSec)
                            : (CODEC_H264.equals(preset.videoCodec) ? 6.0 : 3.0);
                    long estMs = (long) Math.round(probe.durationMs / spd);
                    currentFileEtaHolder[0] = "Time for this file: about " + formatDurationShort(estMs);
                }
                if (probe != null && probe.realBitrateBps > 0) {
                    infoSb.append("  •  Quality: ").append(Math.round(probe.realBitrateBps / 1000.0)).append(" kbps");
                }
                if (probe != null && probe.videoCodec != null && !probe.videoCodec.isEmpty()) {
                    infoSb.append(" (").append(probe.videoCodec).append(")");
                }
                currentFileInfoHolder[0] = infoSb.toString();
                uiHandler.post(pushUiSnapshot);

                // Pre-conversion VideoHogDetector check (default ON; covers both direct files and SAF-streamed videos)
                if (checkBeforeConvert && (inputFile != null || (item.mediaType == MediaType.VIDEO && probe != null && probe.durationMs > 0))) {
                    currentFileStageHolder[0] = "Checking integrity & hog score...";
                    currentFileIndetHolder[0] = true;
                    uiHandler.post(pushUiSnapshot);

                    if (inputFile != null) {
                        PreCheckResult check = checkMediaBeforeConversion(inputFile, originalSize, ext, item.mediaType, probe);
                        if ("BROKEN".equals(check.status)) {
                            brokenCount++;
                            errorItems.add(origName + " — flagged broken (" + check.detail + ")" + (displayPath.isEmpty() ? "" : "\n   Path: " + displayPath));
                            appendErrorLog(saveBaseDir, logLabel, "BROKEN (attempting conversion with duration check): " + check.detail);
                            currentFileStageHolder[0] = "Broken/flagged (" + check.detail + ") — trying conversion with duration check...";
                            uiHandler.post(pushUiSnapshot);
                        } else if ("SUSPECT".equals(check.status)) {
                            suspectCount++;
                            errorItems.add(origName + " — flagged suspect (" + check.detail + ")" + (displayPath.isEmpty() ? "" : "\n   Path: " + displayPath));
                            appendErrorLog(saveBaseDir, logLabel, "SUSPECT (attempting conversion with duration check): " + check.detail);
                            currentFileStageHolder[0] = "Suspect (" + check.detail + ") — trying conversion with duration check...";
                            uiHandler.post(pushUiSnapshot);
                        } else if ("OK".equals(check.status) && (item.mediaType != MediaType.VIDEO || ".mp4".equalsIgnoreCase(ext))) {
                            okSkippedCount++;
                            if (!outDir.exists()) outDir.mkdirs();
                            ensureNoMediaFile(outDir);
                            String okBase = stripExtension(origName);
                            if (okBase.isEmpty()) okBase = "file_" + System.currentTimeMillis();
                            String okExt = (ext != null && !ext.isEmpty()) ? ext : (item.mediaType == MediaType.VIDEO ? ".mp4" : ".jpg");
                            File origLocal = (resolvedOrigPath != null && !resolvedOrigPath.isEmpty()) ? new File(resolvedOrigPath) : null;
                            boolean sameFolder = origLocal != null && origLocal.exists() && origLocal.getParentFile() != null
                                    && origLocal.getParentFile().getAbsolutePath().equalsIgnoreCase(outDir.getAbsolutePath());
                            File okDest = sameFolder ? origLocal : getUniqueOutputFile(outDir, okBase, okExt);
                            boolean copiedToTarget = sameFolder || copyFile(inputFile, okDest);
                            boolean movedWithBin = false;
                            if (copiedToTarget) {
                                if (!sameFolder) {
                                    if (preserveMeta && origLastModifiedMs > 0) {
                                        applyFileTimestamp(okDest, origLastModifiedMs);
                                    }
                                    scanAndSyncTimestamp(appCtx, okDest, preserveMeta ? origLastModifiedMs : 0L);
                                }
                                String okItemId = batchId + "_" + createdRecords.size();
                                boolean binCopySaved = false;
                                if (deleteOriginalsToBin && !sameFolder) {
                                    synchronized (recycleLock) {
                                        JSONArray binArr = loadRecycleBinArray();
                                        if (origLocal != null && origLocal.exists()
                                                && !origLocal.getAbsolutePath().equalsIgnoreCase(okDest.getAbsolutePath())) {
                                            if (moveCopyToRecycleBinAndDeleteOrig(origLocal, okDest, origLocal.getAbsolutePath(), origName, okItemId, binArr, okBinSeq++)) {
                                                saveRecycleBinArray(binArr);
                                                movedWithBin = true;
                                                binCopySaved = true;
                                                okAutoTrashedCount++;
                                            }
                                        } else if (item.uri != null) {
                                            String restorePath = (resolvedOrigPath != null && !resolvedOrigPath.isEmpty()) ? resolvedOrigPath : origName;
                                            if (copyFileToRecycleBinEntry(okDest, restorePath, origName, true, okItemId, binArr, okBinSeq++)) {
                                                saveRecycleBinArray(binArr);
                                                binCopySaved = true;
                                            }
                                        }
                                    }
                                }
                                ProcessedRecord okRec = new ProcessedRecord();
                                okRec.itemId = okItemId;
                                okRec.origName = origName;
                                okRec.origPath = resolvedOrigPath != null ? resolvedOrigPath : "";
                                okRec.origUri = item.uri != null ? item.uri.toString() : "";
                                okRec.origSize = originalSize;
                                okRec.origDeleted = movedWithBin;
                                okRec.newName = okDest.getName();
                                okRec.newPath = okDest.getAbsolutePath();
                                okRec.newSize = okDest.length();
                                okRec.movedToOriginal = false;
                                okRec.method = sameFolder
                                        ? "Kept in place (Already OK)"
                                        : ((movedWithBin || binCopySaved) ? "Moved (Already OK)" : "Copied (Already OK)");
                                okRec.elapsedMs = 0L;
                                okRec.encodeElapsedMs = 0L;
                                okRec.durationMs = (item.mediaType == MediaType.VIDEO && probe != null && probe.durationMs > 0L) ? probe.durationMs : 0L;
                                okRec.speedX = 0.0;
                                okRec.encodeSpeedX = 0.0;
                                okRec.fallbackNote = "";
                                createdRecords.add(okRec);
                                destinationPaths.add(outDir.getAbsolutePath());
                                totalOriginalBytes += originalSize;
                                totalOutputBytes += okDest.length();
                                currentFileStageHolder[0] = (movedWithBin || binCopySaved)
                                        ? "Moved to target & copied to Recycle Bin (already OK — " + check.detail + ")"
                                        : (sameFolder
                                            ? "Already in target folder (already OK — " + check.detail + ")"
                                            : "Copied to target (already OK — " + check.detail + ")");
                            } else {
                                currentFileStageHolder[0] = "Skipped (already OK, could not copy — " + check.detail + ")";
                            }
                            if (deleteTempInputAfter) inputFile.delete();
                            completedWeightHolder[0] += thisWeight;
                            completedFilesHolder[0] = currentFileNum;
                            currentFileFracHolder[0] = 1.0;
                            uiHandler.post(pushUiSnapshot);
                            continue;
                        }
                    } else {
                        double safMbPerMin = computeVideoMbPerMin(originalSize, probe.durationMs, probe.realBitrateBps);
                        if (safMbPerMin > 0.0 && safMbPerMin < VID_MINIHOG_MB_PER_MIN && ".mp4".equalsIgnoreCase(ext)) {
                            okSkippedCount++;
                            if (!outDir.exists()) outDir.mkdirs();
                            ensureNoMediaFile(outDir);
                            String okBase = stripExtension(origName);
                            if (okBase.isEmpty()) okBase = "file_" + System.currentTimeMillis();
                            File okDest = getUniqueOutputFile(outDir, okBase, ".mp4");
                            boolean copiedToTarget = false;
                            if (directSafVideoUri != null) {
                                copiedToTarget = copyUriToFile(appCtx, directSafVideoUri, okDest);
                            }
                            if (copiedToTarget) {
                                if (preserveMeta && origLastModifiedMs > 0) {
                                    applyFileTimestamp(okDest, origLastModifiedMs);
                                }
                                scanAndSyncTimestamp(appCtx, okDest, preserveMeta ? origLastModifiedMs : 0L);
                                String okItemId = batchId + "_" + createdRecords.size();
                                boolean binCopySaved = false;
                                if (deleteOriginalsToBin) {
                                    synchronized (recycleLock) {
                                        JSONArray binArr = loadRecycleBinArray();
                                        if (copyFileToRecycleBinEntry(okDest, (resolvedOrigPath != null && !resolvedOrigPath.isEmpty()) ? resolvedOrigPath : origName, origName, true, okItemId, binArr, okBinSeq++)) {
                                            saveRecycleBinArray(binArr);
                                            binCopySaved = true;
                                        }
                                    }
                                }
                                ProcessedRecord okRec = new ProcessedRecord();
                                okRec.itemId = okItemId;
                                okRec.origName = origName;
                                okRec.origPath = resolvedOrigPath != null ? resolvedOrigPath : "";
                                okRec.origUri = item.uri != null ? item.uri.toString() : "";
                                okRec.origSize = originalSize;
                                okRec.origDeleted = false;
                                okRec.newName = okDest.getName();
                                okRec.newPath = okDest.getAbsolutePath();
                                okRec.newSize = okDest.length();
                                okRec.movedToOriginal = false;
                                okRec.method = binCopySaved ? "Moved (Already OK)" : "Copied (Already OK)";
                                okRec.elapsedMs = 0L;
                                okRec.encodeElapsedMs = 0L;
                                okRec.durationMs = (probe != null && probe.durationMs > 0L) ? probe.durationMs : 0L;
                                okRec.speedX = 0.0;
                                okRec.encodeSpeedX = 0.0;
                                okRec.fallbackNote = "";
                                createdRecords.add(okRec);
                                destinationPaths.add(outDir.getAbsolutePath());
                                totalOriginalBytes += originalSize;
                                totalOutputBytes += okDest.length();
                                currentFileStageHolder[0] = String.format(Locale.US,
                                        binCopySaved ? "Moved to target & copied to Recycle Bin (already OK — %.1f MB/min)"
                                                : "Copied to target (already OK — %.1f MB/min)",
                                        safMbPerMin);
                            } else {
                                currentFileStageHolder[0] = String.format(Locale.US, "Skipped (already OK, could not copy — %.1f MB/min)", safMbPerMin);
                            }
                            completedWeightHolder[0] += thisWeight;
                            completedFilesHolder[0] = currentFileNum;
                            currentFileFracHolder[0] = 1.0;
                            uiHandler.post(pushUiSnapshot);
                            continue;
                        }
                    }
                }

                String baseName = stripExtension(origName);
                if (baseName.isEmpty()) {
                    baseName = "compressed_" + System.currentTimeMillis();
                }

                if (!outDir.exists()) {
                    outDir.mkdirs();
                }
                ensureNoMediaFile(outDir);

                final double baseFileFrac = deleteTempInputAfter ? 0.08 : 0.0;
                currentFileStartMsHolder[0] = System.currentTimeMillis();
                currentFilePassStartMsHolder[0] = currentFileStartMsHolder[0];
                final ProgressCallback fileReporter = (rawFrac, stage, indeterminate) -> {
                    double mapped = baseFileFrac + (Math.max(0.0, Math.min(1.0, rawFrac)) * (1.0 - baseFileFrac));
                    if (mapped < currentFileFracHolder[0] - 0.15) {
                        currentFilePassStartMsHolder[0] = System.currentTimeMillis();
                        currentFileEtaHolder[0] = "Time for this file: recalculating retry...";
                    }
                    currentFileFracHolder[0] = mapped;
                    currentFileStageHolder[0] = stage;
                    currentFileIndetHolder[0] = indeterminate;
                    long now = System.currentTimeMillis();
                    if (now - lastUiPushMs[0] >= 200 || rawFrac <= 0.0 || rawFrac >= 0.99) {
                        lastUiPushMs[0] = now;
                        uiHandler.post(pushUiSnapshot);
                    }
                };

                File outFile;
                boolean[] outTruncated = new boolean[]{false};
                boolean[] outKeptOriginal = new boolean[]{false};
                String[] outMethod = new String[]{""};
                String[] outNotice = new String[]{""};
                long[] outEncodeMs = new long[]{0L};
                final NoticeCallback noticeReporter = message -> {
                    if (message == null || message.trim().isEmpty()) return;
                    currentFileNoticeHolder[0] = message.trim();
                    uiHandler.post(pushUiSnapshot);
                };
                long encodeStartMs = System.currentTimeMillis();
                long fileElapsedMs;
                if (item.mediaType == MediaType.VIDEO) {
                    outFile = compressVideoWithGuard(
                            inputFile,
                            appCtx,
                            directSafVideoUri,
                            originalSize,
                            outDir,
                            baseName,
                            ext,
                            origName,
                            currentFileNum,
                            totalFiles,
                            saveBaseDir,
                            preset,
                            preserveMeta,
                            origLastModifiedMs,
                            probe,
                            outTruncated,
                            outKeptOriginal,
                            outMethod,
                            outNotice,
                            outEncodeMs,
                            fileReporter,
                            noticeReporter
                    );
                    fileElapsedMs = Math.max(1L, System.currentTimeMillis() - encodeStartMs);
                    long encMsForAvg = outEncodeMs[0] > 0L ? outEncodeMs[0] : fileElapsedMs;
                    long encodeElapsedSec = encMsForAvg / 1000L;
                    if (!isPaused && !isStopRequested && outFile != null && probe != null && probe.durationMs >= 15000 && encodeElapsedSec >= 2) {
                        encTotalSec += (probe.durationMs / 1000.0);
                        encElapsedSec += encodeElapsedSec;
                    }
                } else {
                    outMethod[0] = "Image compress";
                    outFile = compressImageWithPreset(
                            inputFile,
                            originalSize,
                            outDir,
                            baseName,
                            ext,
                            origName,
                            currentFileNum,
                            totalFiles,
                            saveBaseDir,
                            preset,
                            preserveMeta,
                            origLastModifiedMs,
                            fileReporter
                    );
                    fileElapsedMs = Math.max(1L, System.currentTimeMillis() - encodeStartMs);
                }

                if (isStopRequested) {
                    if (tempInputToCleanup != null && tempInputToCleanup.exists()) {
                        try { tempInputToCleanup.delete(); } catch (Throwable ignored) {}
                    }
                    break;
                }
                if (isPaused) {
                    if (tempInputToCleanup != null && tempInputToCleanup.exists()) {
                        try { tempInputToCleanup.delete(); } catch (Throwable ignored) {}
                    }
                    i--; // Restart this exact file cleanly when Resume is tapped
                    continue;
                }

                if (outTruncated[0]) {
                    truncatedCount++;
                    errorItems.add(origName + " — kept original (converted video was shorter)" + (displayPath.isEmpty() ? "" : "\n   Path: " + displayPath));
                    currentFileStageHolder[0] = "Kept original (converted video was shorter)";
                } else if (outFile != null && outFile.exists() && outFile.length() > 0) {
                    if (preserveMeta && origLastModifiedMs > 0) {
                        boolean tsOk = applyFileTimestamp(outFile, origLastModifiedMs);
                        if (!tsOk) {
                            appendErrorLog(saveBaseDir, logLabel, "Could not update file modified date (OS/FUSE kept current time).");
                        }
                    }
                    scanAndSyncTimestamp(appCtx, outFile, preserveMeta ? origLastModifiedMs : 0L);
                    long outputBytes = outFile.length();
                    if (outKeptOriginal[0]) {
                        errorItems.add(origName + " — kept original size (" + formatSizeMb(outputBytes) + ", no encoder made it smaller)" + (displayPath.isEmpty() ? "" : "\n   Path: " + displayPath));
                    }
                    ProcessedRecord rec = new ProcessedRecord();
                    rec.itemId = batchId + "_" + createdRecords.size();
                    rec.origName = origName;
                    rec.origPath = resolvedOrigPath != null ? resolvedOrigPath : "";
                    rec.origUri = item.uri != null ? item.uri.toString() : "";
                    rec.origSize = originalSize;
                    rec.origDeleted = false;
                    rec.newName = outFile.getName();
                    rec.newPath = outFile.getAbsolutePath();
                    rec.newSize = outputBytes;
                    rec.movedToOriginal = false;
                    rec.method = (outMethod[0] != null && !outMethod[0].isEmpty()) ? outMethod[0] : (item.mediaType == MediaType.VIDEO ? "FFmpeg" : "Image compress");
                    rec.elapsedMs = fileElapsedMs;
                    rec.encodeElapsedMs = (item.mediaType == MediaType.VIDEO && outEncodeMs[0] > 0L) ? Math.min(outEncodeMs[0], fileElapsedMs) : 0L;
                    rec.durationMs = (item.mediaType == MediaType.VIDEO && probe != null && probe.durationMs > 0L) ? probe.durationMs : 0L;
                    rec.speedX = (rec.durationMs > 0L && fileElapsedMs > 0L) ? (rec.durationMs / (double) fileElapsedMs) : 0.0;
                    rec.encodeSpeedX = (rec.durationMs > 0L && rec.encodeElapsedMs > 0L) ? (rec.durationMs / (double) rec.encodeElapsedMs) : 0.0;
                    rec.fallbackNote = outNotice[0] != null ? outNotice[0] : "";
                    createdRecords.add(rec);

                    destinationPaths.add(outDir.getAbsolutePath());
                    totalOriginalBytes += originalSize;
                    totalOutputBytes += outputBytes;
                } else {
                    hasError = true;
                    errorItems.add(origName + " — failed to convert" + (displayPath.isEmpty() ? "" : "\n   Path: " + displayPath));
                }

                if (deleteTempInputAfter) {
                    inputFile.delete();
                    tempInputToCleanup = null;
                }

                completedWeightHolder[0] += thisWeight;
                completedFilesHolder[0] = currentFileNum;
                currentFileFracHolder[0] = 1.0;
                currentFileIndetHolder[0] = false;
                currentFileStageHolder[0] = "Finished " + origName;
                uiHandler.post(pushUiSnapshot);
                } catch (Throwable t) {
                    hasError = true;
                    String errMsg = t.getMessage() != null && !t.getMessage().trim().isEmpty()
                            ? t.getMessage().trim()
                            : t.getClass().getSimpleName();
                    String catchLabel = displayPath.isEmpty() ? origName : (origName + " [" + displayPath + "]");
                    errorItems.add(origName + " — error: " + errMsg + (displayPath.isEmpty() ? "" : "\n   Path: " + displayPath));
                    appendErrorLog(saveBaseDir, catchLabel, "Unexpected error (continuing): " + errMsg);
                    if (tempInputToCleanup != null && tempInputToCleanup.exists()) {
                        try { tempInputToCleanup.delete(); } catch (Throwable ignored) {}
                    }
                    completedWeightHolder[0] += thisWeight;
                    completedFilesHolder[0] = currentFileNum;
                    currentFileFracHolder[0] = 1.0;
                    currentFileIndetHolder[0] = false;
                    currentFileStageHolder[0] = "Error on " + origName + " — continuing...";
                    uiHandler.post(pushUiSnapshot);
                }
            }

            final File targetOpenDir = destinationPaths.size() == 1
                    ? new File(destinationPaths.iterator().next())
                    : saveBaseDir;

            if (!createdRecords.isEmpty()) {
                recordHistoryEntry(
                        batchId,
                        batchStartMs,
                        preset.name,
                        createdRecords.size(),
                        totalFiles,
                        totalOriginalBytes,
                        totalOutputBytes,
                        targetOpenDir.getAbsolutePath(),
                        createdRecords
                );
            }

            int autoTrashed = okAutoTrashedCount;
            final ArrayList<Uri> pendingAutoMediaUris = new ArrayList<>();
            final ArrayList<ProcessedRecord> pendingAutoMediaRecords = new ArrayList<>();
            if (deleteOriginalsToBin && !createdRecords.isEmpty()) {
                Set<String> movedIds = new HashSet<>();
                synchronized (recycleLock) {
                    JSONArray binArr = loadRecycleBinArray();
                    int seq = okBinSeq;
                    for (ProcessedRecord rec : createdRecords) {
                        if (rec.origDeleted) continue;
                        boolean moved = false;
                        if (rec.origPath != null && !rec.origPath.isEmpty()) {
                            File origF = new File(rec.origPath);
                            if (origF.exists()
                                    && (rec.newPath == null || !origF.getAbsolutePath().equalsIgnoreCase(rec.newPath))) {
                                if (moveLocalFileToRecycleBin(origF, origF.getAbsolutePath(), rec.origName, true, rec.itemId, binArr, seq++)) {
                                    moved = true;
                                }
                            }
                        }
                        if (!moved && rec.origUri != null && !rec.origUri.isEmpty()) {
                            try {
                                Uri u = Uri.parse(rec.origUri);
                                if ("media".equals(u.getAuthority()) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    pendingAutoMediaUris.add(u);
                                    pendingAutoMediaRecords.add(rec);
                                } else {
                                    if (DocumentsContract.deleteDocument(appCtx.getContentResolver(), u)) {
                                        moved = true;
                                    }
                                }
                            } catch (Exception ignored) {
                            }
                        }
                        if (moved) {
                            rec.origDeleted = true;
                            movedIds.add(rec.itemId);
                        }
                    }
                    if (!movedIds.isEmpty()) {
                        saveRecycleBinArray(binArr);
                    }
                }
                if (!movedIds.isEmpty()) {
                    markHistoryOriginalsDeleted(movedIds);
                }
                autoTrashed += movedIds.size();
            }

            final boolean finalError = hasError;
            final long finalOrigBytes = totalOriginalBytes;
            final long finalOutBytes = totalOutputBytes;
            final int finalAutoTrashed = autoTrashed;
            final int finalAlready = alreadyConvertedCount;
            final int finalOkSkipped = okSkippedCount;
            final int finalBroken = brokenCount;
            final int finalSuspect = suspectCount;
            final int finalTruncated = truncatedCount;
            final long finalBatchElapsedMs = Math.max(0L, System.currentTimeMillis() - batchStartMs);

            uiHandler.post(() -> {
                uiHandler.removeCallbacks(etaTicker);
                CompressionJob nextJob;
                int completedCount;
                ArrayList<String> allSessionErrors;
                ArrayList<String> allAlreadyConverted;
                ArrayList<ProcessedRecord> allSkippedOriginals;
                final boolean wasStopped = sessionWasStopped || isStopRequested;
                synchronized (queueLock) {
                    sessionErrorItems.addAll(errorItems);
                    sessionAlreadyConvertedNames.addAll(alreadyConvertedNames);
                    for (ProcessedRecord sr : skippedOriginalRecords) {
                        boolean dup = false;
                        for (ProcessedRecord existing : sessionSkippedOriginalRecords) {
                            if (sr.origPath != null && !sr.origPath.isEmpty() && sr.origPath.equalsIgnoreCase(existing.origPath)) {
                                dup = true;
                                break;
                            }
                            if (sr.origUri != null && !sr.origUri.isEmpty() && sr.origUri.equalsIgnoreCase(existing.origUri)) {
                                dup = true;
                                break;
                            }
                        }
                        if (!dup) sessionSkippedOriginalRecords.add(sr);
                    }
                    sessionBatchesCompleted++;
                    completedCount = sessionBatchesCompleted;
                    activeJobItemKeys.clear();
                    nextJob = wasStopped ? null : jobQueue.pollFirst();
                    if (nextJob == null) {
                        isProcessing = false;
                        isPaused = false;
                        isStopRequested = false;
                        sessionWasStopped = false;
                        MainActivity live = currentActivityRef.get();
                        if (live != null) {
                            live.activeProgressScreenView = null;
                        }
                        allSessionErrors = new ArrayList<>(sessionErrorItems);
                        sessionErrorItems.clear();
                        allAlreadyConverted = new ArrayList<>(sessionAlreadyConvertedNames);
                        sessionAlreadyConvertedNames.clear();
                        allSkippedOriginals = new ArrayList<>(sessionSkippedOriginalRecords);
                        sessionSkippedOriginalRecords.clear();
                    } else {
                        for (MediaItem ni : nextJob.items) {
                            activeJobItemKeys.addAll(buildMediaItemKeys(ni));
                        }
                        allSessionErrors = new ArrayList<>();
                        allAlreadyConverted = new ArrayList<>();
                        allSkippedOriginals = new ArrayList<>();
                    }
                }

                MainActivity ui = currentActivityRef.get();
                if (nextJob != null) {
                    if (ui != null && !ui.isFinishing() && !ui.isDestroyed()) {
                        Toast.makeText(
                                ui,
                                "Batch done! Starting next queued batch (" + nextJob.items.size() + " file(s))...",
                                Toast.LENGTH_SHORT
                        ).show();
                        ui.runCompressionJob(nextJob);
                    } else {
                        runCompressionJob(nextJob);
                    }
                    return;
                }

                CompressionService.stop(appCtx);

                if (ui == null || ui.isFinishing() || ui.isDestroyed()) {
                    return;
                }

                if (!wasStopped && createdRecords.isEmpty() && allAlreadyConverted.isEmpty() && finalAlready == 0 && finalOkSkipped == 0 && finalBroken == 0 && finalSuspect == 0 && finalTruncated == 0 && allSessionErrors.isEmpty()) {
                    Toast.makeText(ui, "No files succeeded. Check error_log.txt", Toast.LENGTH_LONG).show();
                    ui.clearShareIntent();
                    ui.buildLauncherMenu();
                    if (finishAfter) {
                        ui.moveTaskToBack(true);
                    }
                    return;
                }

                final int totalAlreadyShown = Math.max(finalAlready, allAlreadyConverted.size());
                if (!wasStopped && createdRecords.isEmpty() && totalAlreadyShown > 0 && allSessionErrors.isEmpty()) {
                    Toast.makeText(
                            ui,
                            allSkippedOriginals.isEmpty()
                                    ? "Already converted — skipped " + totalAlreadyShown + " file(s)."
                                    : "Already converted — skipped " + totalAlreadyShown + " file(s). You can move originals to Recycle Bin.",
                            Toast.LENGTH_LONG
                    ).show();
                }

                Runnable renderDone = () -> ui.showCompletionScreen(
                        createdRecords,
                        totalFiles,
                        finalOrigBytes,
                        finalOutBytes,
                        targetOpenDir,
                        finalError || !allSessionErrors.isEmpty(),
                        finishAfter,
                        finalAutoTrashed,
                        totalAlreadyShown,
                        finalOkSkipped,
                        finalBroken,
                        finalSuspect,
                        finalTruncated,
                        completedCount,
                        allSessionErrors,
                        allAlreadyConverted,
                        wasStopped,
                        allSkippedOriginals,
                        finalBatchElapsedMs
                );

                // If Android 11+ MediaStore URIs needed system Trash confirmation, launch it automatically now
                if (!wasStopped && !pendingAutoMediaUris.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    try {
                        ui.pendingTrashRecords = pendingAutoMediaRecords;
                        ui.pendingTrashCompleteCallback = renderDone;
                        PendingIntent trashIntent = MediaStore.createTrashRequest(ui.getContentResolver(), pendingAutoMediaUris, true);
                        ui.startIntentSenderForResult(trashIntent.getIntentSender(), REQ_TRASH, null, 0, 0, 0);
                        return;
                    } catch (Exception ignored) {
                        ui.pendingTrashRecords = null;
                        ui.pendingTrashCompleteCallback = null;
                    }
                }

                renderDone.run();
            });
        }).start();
    }

    // --- SCREEN 9: COMPRESSION COMPLETE (NO FLASH CLOSE) ---
    private void showCompletionScreen(
            List<ProcessedRecord> records,
            int totalAttempted,
            long totalOrigBytes,
            long totalOutBytes,
            File targetOpenDir,
            boolean hadError,
            boolean finishOnDone,
            int autoTrashedCount
    ) {
        showCompletionScreen(records, totalAttempted, totalOrigBytes, totalOutBytes, targetOpenDir, hadError, finishOnDone, autoTrashedCount, 0, 0, 0, 0, 0, 1, new ArrayList<>());
    }

    private void showCompletionScreen(
            List<ProcessedRecord> records,
            int totalAttempted,
            long totalOrigBytes,
            long totalOutBytes,
            File targetOpenDir,
            boolean hadError,
            boolean finishOnDone,
            int autoTrashedCount,
            int alreadyConvertedCount,
            int okSkippedCount,
            int brokenCount,
            int suspectCount,
            int truncatedCount,
            int sessionBatchesCount,
            List<String> errorItems
    ) {
        showCompletionScreen(
                records, totalAttempted, totalOrigBytes, totalOutBytes, targetOpenDir,
                hadError, finishOnDone, autoTrashedCount, alreadyConvertedCount, okSkippedCount,
                brokenCount, suspectCount, truncatedCount, sessionBatchesCount, errorItems,
                new ArrayList<>(), false
        );
    }

    private void showCompletionScreen(
            List<ProcessedRecord> records,
            int totalAttempted,
            long totalOrigBytes,
            long totalOutBytes,
            File targetOpenDir,
            boolean hadError,
            boolean finishOnDone,
            int autoTrashedCount,
            int alreadyConvertedCount,
            int okSkippedCount,
            int brokenCount,
            int suspectCount,
            int truncatedCount,
            int sessionBatchesCount,
            List<String> errorItems,
            List<String> alreadyConvertedNames,
            boolean wasStopped
    ) {
        showCompletionScreen(
                records, totalAttempted, totalOrigBytes, totalOutBytes, targetOpenDir,
                hadError, finishOnDone, autoTrashedCount, alreadyConvertedCount, okSkippedCount,
                brokenCount, suspectCount, truncatedCount, sessionBatchesCount, errorItems,
                alreadyConvertedNames, wasStopped, new ArrayList<>()
        );
    }

    private void showCompletionScreen(
            List<ProcessedRecord> records,
            int totalAttempted,
            long totalOrigBytes,
            long totalOutBytes,
            File targetOpenDir,
            boolean hadError,
            boolean finishOnDone,
            int autoTrashedCount,
            int alreadyConvertedCount,
            int okSkippedCount,
            int brokenCount,
            int suspectCount,
            int truncatedCount,
            int sessionBatchesCount,
            List<String> errorItems,
            List<String> alreadyConvertedNames,
            boolean wasStopped,
            List<ProcessedRecord> skippedOriginalRecords
    ) {
        showCompletionScreen(
                records, totalAttempted, totalOrigBytes, totalOutBytes, targetOpenDir,
                hadError, finishOnDone, autoTrashedCount, alreadyConvertedCount, okSkippedCount,
                brokenCount, suspectCount, truncatedCount, sessionBatchesCount, errorItems,
                alreadyConvertedNames, wasStopped, skippedOriginalRecords, 0L
        );
    }

    private void showCompletionScreen(
            List<ProcessedRecord> records,
            int totalAttempted,
            long totalOrigBytes,
            long totalOutBytes,
            File targetOpenDir,
            boolean hadError,
            boolean finishOnDone,
            int autoTrashedCount,
            int alreadyConvertedCount,
            int okSkippedCount,
            int brokenCount,
            int suspectCount,
            int truncatedCount,
            int sessionBatchesCount,
            List<String> errorItems,
            List<String> alreadyConvertedNames,
            boolean wasStopped,
            List<ProcessedRecord> skippedOriginalRecords,
            long totalElapsedMs
    ) {
        Runnable onBackToHome = () -> {
            clearShareIntent();
            buildLauncherMenu();
        };
        Runnable onDone = () -> {
            clearShareIntent();
            buildLauncherMenu();
            if (finishOnDone) {
                moveTaskToBack(true);
            }
        };
        String screenHeading = wasStopped
                ? "Compression Stopped"
                : (records.isEmpty() && alreadyConvertedCount > 0 ? "Already Converted" : "Compression Complete");
        LinearLayout content = new LinearLayout(this);
        LinearLayout screen = createSubScreenBase(screenHeading, onBackToHome, content);

        int existingOrigCount = 0;
        int deletedOrigCount = 0;
        int movableNewCount = 0;
        int movedNewCount = 0;
        for (ProcessedRecord r : records) {
            if (isOriginalRecordExisting(r)) existingOrigCount++;
            else if (r != null && r.origDeleted) deletedOrigCount++;
            if (isNewRecordExisting(r) && canMoveToOriginalFolder(r) && !r.movedToOriginal) movableNewCount++;
            else if (r != null && r.movedToOriginal) movedNewCount++;
        }

        int existingSkippedOrigCount = 0;
        int deletedSkippedOrigCount = 0;
        if (skippedOriginalRecords != null) {
            for (ProcessedRecord sr : skippedOriginalRecords) {
                if (sr == null) continue;
                if (isOriginalRecordExisting(sr) && isNewRecordExisting(sr)) existingSkippedOrigCount++;
                else if (sr.origDeleted) deletedSkippedOrigCount++;
            }
        }

        long diffBytes = totalOrigBytes - totalOutBytes;
        int savedPct = totalOrigBytes > 0
                ? (int) Math.round((diffBytes * 100.0) / totalOrigBytes)
                : 0;
        String savedLine = totalOrigBytes > 0
                ? (diffBytes >= 0
                    ? "Saved space: " + formatSizeMb(diffBytes) + " (" + savedPct + "% saved)"
                    : "Size change: +" + formatSizeMb(-diffBytes) + " (" + Math.abs(savedPct) + "% larger)")
                : "No new files compressed in this batch";
        String binLine = deletedOrigCount > 0
                ? "\nMoved to 30-day Recycle Bin / Trash: " + deletedOrigCount + " original file(s)"
                : (autoTrashedCount > 0
                    ? "\nMoved to 30-day Recycle Bin: " + autoTrashedCount + " original file(s)"
                    : "");
        StringBuilder extraSb = new StringBuilder();
        if (sessionBatchesCount > 1) {
            extraSb.append("\nQueued batches completed: ").append(sessionBatchesCount);
        }
        if (alreadyConvertedCount > 0) {
            extraSb.append("\nExcluded (already converted earlier): ").append(alreadyConvertedCount);
        }
        if (okSkippedCount > 0) {
            extraSb.append("\nAlready OK (copied/moved): ").append(okSkippedCount);
        }
        if (brokenCount > 0) {
            extraSb.append("\nBroken / flagged files attempted: ").append(brokenCount).append(" (see error list below)");
        }
        if (suspectCount > 0) {
            extraSb.append("\nSuspect files attempted: ").append(suspectCount);
        }
        if (truncatedCount > 0) {
            extraSb.append("\nKept original (converted video shorter): ").append(truncatedCount);
        }
        if (existingOrigCount > 0 && deletedOrigCount == 0 && movableNewCount == 0) {
            extraSb.append("\nNote: Original folder path was unavailable (shared URI). Tap the red button below to move originals to Trash.");
        }

        boolean showWarningStyle = wasStopped || hadError || brokenCount > 0 || truncatedCount > 0;
        boolean showAllSkippedStyle = !showWarningStyle && records.isEmpty() && alreadyConvertedCount > 0;
        String statusHeadline = wasStopped
                ? "Stopped — completed files kept"
                : (records.isEmpty() && alreadyConvertedCount > 0
                    ? "Already converted — no new files to compress"
                    : (hadError || brokenCount > 0 || truncatedCount > 0
                        ? "Completed with warnings/errors (check error_log.txt)"
                        : "Done!"));

        LinearLayout summaryCard = new LinearLayout(this);
        summaryCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sBg = new GradientDrawable();
        sBg.setCornerRadius(dp(12));
        sBg.setColor(showWarningStyle ? 0xFFFFFBEB : (showAllSkippedStyle ? 0xFFEFF6FF : 0xFFF0FDF4));
        sBg.setStroke(dp(1), showWarningStyle ? 0xFFF59E0B : (showAllSkippedStyle ? 0xFF3B82F6 : BTN_SUCCESS_GREEN));
        summaryCard.setBackground(sBg);
        summaryCard.setPadding(dp(14), dp(14), dp(14), dp(14));

        long sumRecordElapsedMs = 0L;
        long totalVidDurMs = 0L;
        long totalVidElapsedMs = 0L;
        long totalVidEncodeDurMs = 0L;
        long totalVidEncodeMs = 0L;
        HashMap<String, Integer> methodCounts = new HashMap<>();
        ArrayList<String> methodOrder = new ArrayList<>();
        ArrayList<String> fallbackSummaries = new ArrayList<>();
        for (ProcessedRecord r : records) {
            if (r == null) continue;
            if (r.elapsedMs > 0L) sumRecordElapsedMs += r.elapsedMs;
            if (r.durationMs > 0L && r.elapsedMs > 0L) {
                totalVidDurMs += r.durationMs;
                totalVidElapsedMs += r.elapsedMs;
            }
            if (r.durationMs > 0L && r.encodeElapsedMs > 0L) {
                totalVidEncodeDurMs += r.durationMs;
                totalVidEncodeMs += r.encodeElapsedMs;
            }
            if (r.method != null && !r.method.isEmpty()) {
                if (!methodCounts.containsKey(r.method)) {
                    methodOrder.add(r.method);
                    methodCounts.put(r.method, 1);
                } else {
                    methodCounts.put(r.method, methodCounts.get(r.method) + 1);
                }
            }
            boolean isAlreadyOkRec = r.method != null && r.method.contains("(Already OK)");
            if (!isAlreadyOkRec && r.fallbackNote != null && !r.fallbackNote.isEmpty()) {
                fallbackSummaries.add((r.origName != null ? r.origName : "video") + ": " + r.fallbackNote);
            }
        }
        long displayElapsedMs = totalElapsedMs > 0L ? totalElapsedMs : sumRecordElapsedMs;
        double avgSpeedX = (totalVidDurMs > 0L && totalVidElapsedMs > 0L) ? (totalVidDurMs / (double) totalVidElapsedMs) : 0.0;
        double avgEncodeSpeedX = (totalVidEncodeDurMs > 0L && totalVidEncodeMs > 0L) ? (totalVidEncodeDurMs / (double) totalVidEncodeMs) : 0.0;
        StringBuilder methodLineSb = new StringBuilder();
        for (int mi = 0; mi < methodOrder.size(); mi++) {
            String m = methodOrder.get(mi);
            int c = methodCounts.get(m);
            if (mi > 0) methodLineSb.append(", ");
            methodLineSb.append(m);
            if (records.size() > 1) {
                methodLineSb.append(" (").append(c).append(")");
            }
        }
        String methodSummaryLine = methodLineSb.length() > 0 ? ("\nMethod: " + methodLineSb.toString()) : "";
        String timeSpeedLine;
        if (totalVidEncodeMs > 0L && displayElapsedMs > 0L) {
            timeSpeedLine = "\nEncode: " + formatDurationShort(totalVidEncodeMs)
                    + (avgEncodeSpeedX > 0.01 ? String.format(Locale.US, " (%.1fx)", avgEncodeSpeedX) : "")
                    + "  •  Total (with checks): " + formatDurationShort(displayElapsedMs)
                    + (avgSpeedX > 0.01 ? String.format(Locale.US, " (%.1fx)", avgSpeedX) : "");
        } else if (displayElapsedMs > 0L) {
            timeSpeedLine = "\nTime: " + formatDurationShort(displayElapsedMs)
                    + (avgSpeedX > 0.01 ? String.format(Locale.US, "  •  Speed: %.2fx", avgSpeedX) : "");
        } else {
            timeSpeedLine = "";
        }

        TextView summaryTv = new TextView(this);
        summaryTv.setText(String.format(
                Locale.getDefault(),
                "%s\nCompressed: %d of %d file(s)%s%s\nOld → New: %s → %s\n%s%s%s\nSaved to: %s",
                statusHeadline,
                records.size(),
                totalAttempted,
                methodSummaryLine,
                timeSpeedLine,
                formatSizeMb(totalOrigBytes),
                formatSizeMb(totalOutBytes),
                savedLine,
                binLine,
                extraSb.toString(),
                formatRelativePathForDisplay(targetOpenDir)
        ));
        summaryTv.setTextColor(0xFF0F172A);
        summaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        summaryTv.setSingleLine(false);
        summaryCard.addView(summaryTv);
        content.addView(summaryCard, createMatchWrapParams(dp(12)));

        if (!fallbackSummaries.isEmpty()) {
            LinearLayout fbCard = new LinearLayout(this);
            fbCard.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable fbBg = new GradientDrawable();
            fbBg.setCornerRadius(dp(12));
            fbBg.setColor(0xFFFFFBEB);
            fbBg.setStroke(dp(1), 0xFFF59E0B);
            fbCard.setBackground(fbBg);
            fbCard.setPadding(dp(14), dp(12), dp(14), dp(12));

            TextView fbTitle = new TextView(this);
            fbTitle.setText("Notes (" + fallbackSummaries.size() + ")");
            fbTitle.setTextColor(0xFF92400E);
            fbTitle.setTypeface(null, Typeface.BOLD);
            fbTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            fbCard.addView(fbTitle);

            final int maxPreview = 3;
            StringBuilder shortSb = new StringBuilder();
            StringBuilder fullSb = new StringBuilder();
            for (int fi = 0; fi < fallbackSummaries.size(); fi++) {
                if (fi > 0) fullSb.append("\n");
                fullSb.append("• ").append(fallbackSummaries.get(fi));
                if (fi < maxPreview) {
                    if (fi > 0) shortSb.append("\n");
                    shortSb.append("• ").append(fallbackSummaries.get(fi));
                }
            }
            final String shortText = shortSb.toString();
            final String fullText = fullSb.toString();

            TextView fbBody = new TextView(this);
            fbBody.setText(fallbackSummaries.size() > maxPreview ? shortText : fullText);
            fbBody.setTextColor(0xFF78350F);
            fbBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            fbBody.setSingleLine(false);
            fbBody.setPadding(0, dp(4), 0, 0);
            fbCard.addView(fbBody);

            if (fallbackSummaries.size() > maxPreview) {
                final boolean[] expanded = new boolean[]{false};
                TextView toggleTv = new TextView(this);
                toggleTv.setText("Show all " + fallbackSummaries.size() + " notes");
                toggleTv.setTextColor(0xFFB45309);
                toggleTv.setTypeface(null, Typeface.BOLD);
                toggleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                toggleTv.setPadding(0, dp(6), 0, 0);
                toggleTv.setClickable(true);
                toggleTv.setFocusable(true);
                toggleTv.setOnClickListener(v -> {
                    expanded[0] = !expanded[0];
                    fbBody.setText(expanded[0] ? fullText : shortText);
                    toggleTv.setText(expanded[0] ? "Show fewer" : ("Show all " + fallbackSummaries.size() + " notes"));
                });
                fbCard.addView(toggleTv);
            }
            content.addView(fbCard, createMatchWrapParams(dp(12)));
        }

        if (!records.isEmpty()) {
            LinearLayout detailsCard = new LinearLayout(this);
            detailsCard.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable dBg = new GradientDrawable();
            dBg.setCornerRadius(dp(12));
            dBg.setColor(0xFFF8FAFC);
            dBg.setStroke(dp(1), 0xFFCBD5E1);
            detailsCard.setBackground(dBg);
            detailsCard.setPadding(dp(14), dp(12), dp(14), dp(12));

            TextView dTitle = new TextView(this);
            dTitle.setText("Conversion Details (" + records.size() + ")");
            dTitle.setTextColor(0xFF0F172A);
            dTitle.setTypeface(null, Typeface.BOLD);
            dTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            dTitle.setPadding(0, 0, 0, dp(6));
            detailsCard.addView(dTitle);

            for (int ri = 0; ri < records.size(); ri++) {
                ProcessedRecord r = records.get(ri);
                if (r == null) continue;
                String nameHeader = (r.newName != null && !r.newName.isEmpty() && !r.newName.equals(r.origName))
                        ? (r.origName + "  →  " + r.newName)
                        : (r.origName != null ? r.origName : "file");
                long rSaved = r.origSize - r.newSize;
                int rPct = r.origSize > 0 ? (int) Math.round((rSaved * 100.0) / r.origSize) : 0;
                String rSavedTxt = r.origSize > 0
                        ? (rSaved >= 0
                            ? ("Saved " + formatSizeMb(rSaved) + " (" + rPct + "%)")
                            : ("+" + formatSizeMb(-rSaved) + " (" + Math.abs(rPct) + "% larger)"))
                        : "";
                StringBuilder metaSb = new StringBuilder();
                if (r.method != null && !r.method.isEmpty()) {
                    metaSb.append(r.method);
                }
                if (r.encodeElapsedMs > 0L) {
                    if (metaSb.length() > 0) metaSb.append("  •  ");
                    metaSb.append("Encode ").append(formatDurationShort(r.encodeElapsedMs));
                    if (r.encodeSpeedX > 0.01) {
                        metaSb.append(String.format(Locale.US, r.encodeSpeedX < 1.0 ? " (%.2fx)" : " (%.1fx)", r.encodeSpeedX));
                    }
                    if (r.elapsedMs > 0L) {
                        metaSb.append("  •  Total ").append(formatDurationShort(r.elapsedMs));
                    }
                } else {
                    if (r.elapsedMs > 0L) {
                        if (metaSb.length() > 0) metaSb.append("  •  ");
                        metaSb.append(formatDurationShort(r.elapsedMs));
                    }
                    if (r.speedX > 0.01) {
                        if (metaSb.length() > 0) metaSb.append("  •  ");
                        metaSb.append(String.format(Locale.US, r.speedX < 1.0 ? "%.2fx" : "%.1fx", r.speedX));
                    }
                }

                TextView rNameTv = new TextView(this);
                rNameTv.setText(nameHeader);
                rNameTv.setTextColor(0xFF0F172A);
                rNameTv.setTypeface(null, Typeface.BOLD);
                rNameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                rNameTv.setSingleLine(false);
                if (ri > 0) rNameTv.setPadding(0, dp(8), 0, 0);
                detailsCard.addView(rNameTv);

                TextView rMetaTv = new TextView(this);
                String sizeLine = formatSizeMb(r.origSize) + " → " + formatSizeMb(r.newSize)
                        + (rSavedTxt.isEmpty() ? "" : "  •  " + rSavedTxt);
                rMetaTv.setText(metaSb.length() > 0 ? (metaSb.toString() + "\n" + sizeLine) : sizeLine);
                rMetaTv.setTextColor(0xFF334155);
                rMetaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                rMetaTv.setSingleLine(false);
                detailsCard.addView(rMetaTv);

                boolean isAlreadyOkDetail = r.method != null && r.method.contains("(Already OK)");
                if (!isAlreadyOkDetail && r.fallbackNote != null && !r.fallbackNote.isEmpty()) {
                    TextView rFbTv = new TextView(this);
                    rFbTv.setText("Note: " + r.fallbackNote);
                    rFbTv.setTextColor(0xFF92400E);
                    rFbTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    rFbTv.setSingleLine(false);
                    detailsCard.addView(rFbTv);
                }
            }
            content.addView(detailsCard, createMatchWrapParams(dp(16)));
        }

        final Runnable refreshThisCompletion = () -> showCompletionScreen(
                records, totalAttempted, totalOrigBytes, totalOutBytes, targetOpenDir,
                hadError, finishOnDone, autoTrashedCount,
                alreadyConvertedCount, okSkippedCount, brokenCount, suspectCount, truncatedCount,
                sessionBatchesCount, errorItems, alreadyConvertedNames, wasStopped, skippedOriginalRecords,
                totalElapsedMs
        );

        LinearLayout skipCard = null;
        if (alreadyConvertedNames != null && !alreadyConvertedNames.isEmpty()) {
            skipCard = new LinearLayout(this);
            skipCard.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable skBg = new GradientDrawable();
            skBg.setCornerRadius(dp(12));
            skBg.setColor(0xFFEFF6FF);
            skBg.setStroke(dp(1), 0xFF93C5FD);
            skipCard.setBackground(skBg);
            skipCard.setPadding(dp(14), dp(14), dp(14), dp(14));

            TextView skHeader = new TextView(this);
            skHeader.setText("Already Converted — Skipped (" + alreadyConvertedNames.size() + ")");
            skHeader.setTextColor(0xFF1E3A8A);
            skHeader.setTypeface(null, Typeface.BOLD);
            skHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            skipCard.addView(skHeader);

            StringBuilder skSb = new StringBuilder();
            for (int sIdx = 0; sIdx < alreadyConvertedNames.size(); sIdx++) {
                if (sIdx > 0) skSb.append("\n");
                skSb.append("• ").append(alreadyConvertedNames.get(sIdx));
            }
            TextView skBody = new TextView(this);
            skBody.setText(skSb.toString());
            skBody.setTextColor(0xFF1E40AF);
            skBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            skBody.setSingleLine(false);
            skBody.setTextIsSelectable(true);
            skBody.setPadding(0, dp(6), 0, 0);
            skipCard.addView(skBody);

            if (existingSkippedOrigCount > 0 || deletedSkippedOrigCount > 0) {
                TextView skOfferNote = new TextView(this);
                skOfferNote.setText(existingSkippedOrigCount > 0
                        ? "Converted copies are available. You can safely move the skipped original file(s) to the 30-day Recycle Bin."
                        : "Skipped original file(s) moved to the 30-day Recycle Bin. Converted copies are kept.");
                skOfferNote.setTextColor(0xFF1E3A8A);
                skOfferNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                skOfferNote.setPadding(0, dp(8), 0, dp(4));
                skipCard.addView(skOfferNote);

                String skipDelLabel = existingSkippedOrigCount > 0
                        ? "Move Skipped Originals to Recycle Bin (" + existingSkippedOrigCount + ")"
                        : "Skipped Originals Moved to Recycle Bin ✓";
                Button deleteSkippedBtn = createStyledButton(skipDelLabel, BTN_DANGER_RED, BTN_DANGER_RED_PRESSED, Color.WHITE);
                deleteSkippedBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                deleteSkippedBtn.setEnabled(existingSkippedOrigCount > 0);
                deleteSkippedBtn.setOnClickListener(v -> {
                    List<ProcessedRecord> deletableSkipped = new ArrayList<>();
                    if (skippedOriginalRecords != null) {
                        for (ProcessedRecord sr : skippedOriginalRecords) {
                            if (sr != null && isOriginalRecordExisting(sr) && isNewRecordExisting(sr)) {
                                deletableSkipped.add(sr);
                            }
                        }
                    }
                    if (deletableSkipped.isEmpty()) return;
                    new AlertDialog.Builder(this)
                            .setTitle("Delete Skipped Originals")
                            .setMessage("Move " + deletableSkipped.size() + " skipped original file(s) to the Recycle Bin? Their converted files are already saved and will be kept.")
                            .setPositiveButton("Move to Bin", (d, w) -> deleteOriginalRecordsWithFallback(deletableSkipped, refreshThisCompletion))
                            .setNegativeButton("Keep", null)
                            .show();
                });
                skipCard.addView(deleteSkippedBtn, createMatchWrapParams(dp(4)));
            }
        }

        boolean showSkipCardAboveActions = skipCard != null && records.isEmpty() && (existingSkippedOrigCount > 0 || deletedSkippedOrigCount > 0);
        if (showSkipCardAboveActions) {
            content.addView(skipCard, createMatchWrapParams(dp(12)));
        }

        if (!(records.isEmpty() && (existingSkippedOrigCount > 0 || deletedSkippedOrigCount > 0))) {
            String deleteBtnLabel;
            if (existingOrigCount > 0) {
                deleteBtnLabel = "Move Originals to Recycle Bin (" + existingOrigCount + ")";
            } else if (deletedOrigCount > 0) {
                deleteBtnLabel = "Originals Moved to Recycle Bin ✓";
            } else {
                deleteBtnLabel = "No Originals to Move";
            }
            Button deleteOrigBtn = createStyledButton(deleteBtnLabel, BTN_DANGER_RED, BTN_DANGER_RED_PRESSED, Color.WHITE);
            deleteOrigBtn.setEnabled(existingOrigCount > 0);
            deleteOrigBtn.setOnClickListener(v -> {
                List<ProcessedRecord> existingList = new ArrayList<>();
                for (ProcessedRecord r : records) {
                    if (isOriginalRecordExisting(r)) existingList.add(r);
                }
                if (existingList.isEmpty()) return;
                new AlertDialog.Builder(this)
                        .setTitle("Move Originals to Recycle Bin")
                        .setMessage("Move " + existingList.size() + " original file(s) to the Recycle Bin? They will be kept for 30 days before permanent removal.")
                        .setPositiveButton("Move to Bin", (d, w) -> deleteOriginalRecordsWithFallback(existingList, refreshThisCompletion))
                        .setNegativeButton("Keep", null)
                        .show();
            });
            content.addView(deleteOrigBtn, createButtonLayoutParams());

            String moveBtnLabel;
            if (movableNewCount > 0) {
                moveBtnLabel = "Move New to Original Location & Replace (" + movableNewCount + ")";
            } else if (movedNewCount > 0) {
                moveBtnLabel = "Moved to Original Location ✓";
            } else {
                moveBtnLabel = "Move to Original Location (No Folder Path)";
            }
            Button moveReplaceBtn = createStyledButton(moveBtnLabel, BTN_ADV_PURPLE, BTN_ADV_PURPLE_PRESSED, Color.WHITE);
            moveReplaceBtn.setEnabled(movableNewCount > 0);
            moveReplaceBtn.setOnClickListener(v -> {
                List<ProcessedRecord> movableList = new ArrayList<>();
                for (ProcessedRecord r : records) {
                    if (isNewRecordExisting(r) && canMoveToOriginalFolder(r) && !r.movedToOriginal) {
                        movableList.add(r);
                    }
                }
                if (movableList.isEmpty()) return;
                new AlertDialog.Builder(this)
                        .setTitle("Move & Replace Originals")
                        .setMessage("Move " + movableList.size() + " new compressed file(s) to their original folder(s) and move the originals to the 30-day Recycle Bin?")
                        .setPositiveButton("Move & Replace", (d, w) -> moveNewRecordsToOriginalAndReplace(movableList, refreshThisCompletion))
                        .setNegativeButton("Cancel", null)
                        .show();
            });
            content.addView(moveReplaceBtn, createButtonLayoutParams());
        }

        // Neat 2-column row for secondary folder / history actions
        LinearLayout quickRow = new LinearLayout(this);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        Button openFolderBtn = createStyledButton("Open Save Folder", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
        openFolderBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        openFolderBtn.setOnClickListener(v -> openFolder(targetOpenDir, false));
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        leftLp.rightMargin = dp(5);
        quickRow.addView(openFolderBtn, leftLp);

        Button historyBtn = createStyledButton("Manage History", BTN_BASIC_INDIGO, BTN_BASIC_INDIGO_PRESSED, Color.WHITE);
        historyBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        historyBtn.setOnClickListener(v -> showHistoryScreen(1));
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        rightLp.leftMargin = dp(5);
        quickRow.addView(historyBtn, rightLp);
        content.addView(quickRow, createMatchWrapParams(dp(10)));

        Button doneBtn = createStyledButton("Done", BTN_PRIMARY_BLUE, BTN_PRIMARY_BLUE_PRESSED, Color.WHITE);
        doneBtn.setOnClickListener(v -> onDone.run());
        content.addView(doneBtn, createButtonLayoutParams());

        if (errorItems != null && !errorItems.isEmpty()) {
            LinearLayout errCard = new LinearLayout(this);
            errCard.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable eBg = new GradientDrawable();
            eBg.setCornerRadius(dp(12));
            eBg.setColor(0xFFFEF2F2);
            eBg.setStroke(dp(1), 0xFFFCA5A5);
            errCard.setBackground(eBg);
            errCard.setPadding(dp(14), dp(14), dp(14), dp(14));

            TextView errHeader = new TextView(this);
            errHeader.setText("Errors / Warnings (" + errorItems.size() + ")");
            errHeader.setTextColor(0xFF991B1B);
            errHeader.setTypeface(null, Typeface.BOLD);
            errHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            errCard.addView(errHeader);

            StringBuilder errSb = new StringBuilder();
            for (int eIdx = 0; eIdx < errorItems.size(); eIdx++) {
                if (eIdx > 0) errSb.append("\n");
                errSb.append("• ").append(errorItems.get(eIdx));
            }
            TextView errBody = new TextView(this);
            errBody.setText(errSb.toString());
            errBody.setTextColor(0xFF7F1D1D);
            errBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            errBody.setSingleLine(false);
            errBody.setTextIsSelectable(true);
            errBody.setPadding(0, dp(6), 0, 0);
            errCard.addView(errBody);

            content.addView(errCard, createMatchWrapParams(dp(16)));
        }

        if (skipCard != null && !showSkipCardAboveActions) {
            content.addView(skipCard, createMatchWrapParams(dp(16)));
        }

        setContentView(screen);
    }

    private String buildScaleFilter(int maxSide) {
        return buildScaleFilter(maxSide, 0, 0);
    }

    private static int videoMaxResToLongEdge(int maxRes) {
        if (maxRes <= 0) return 0;
        if (maxRes <= 480) return 854;
        if (maxRes == 720) return 1280;
        if (maxRes == 1080) return 1920;
        return maxRes;
    }

    private String buildScaleFilter(int maxSide, int srcW, int srcH) {
        if (maxSide <= 0) return "";
        boolean hasOddDims = (srcW > 0 && (srcW & 1) != 0) || (srcH > 0 && (srcH & 1) != 0);
        if (!hasOddDims && srcW > 0 && srcH > 0 && Math.max(srcW, srcH) <= maxSide) {
            return ""; // already within target resolution and even-sized; skip CPU scaling completely
        }
        return " -vf \"scale='if(gte(iw,ih),trunc(min(" + maxSide + ",iw)/2)*2,-2)':'if(lt(iw,ih),trunc(min(" + maxSide + ",ih)/2)*2,-2)':flags=fast_bilinear\"";
    }

    private String buildSafeEvenScaleFilter(int maxSide, int srcW, int srcH) {
        if (maxSide > 0 && !(srcW > 0 && srcH > 0 && Math.max(srcW, srcH) <= maxSide)) {
            return " -vf \"scale='if(gte(iw,ih),trunc(min(" + maxSide + ",iw)/2)*2,-2)':'if(lt(iw,ih),trunc(min(" + maxSide + ",ih)/2)*2,-2)':flags=fast_bilinear,format=yuv420p\"";
        }
        return " -vf \"scale=trunc(iw/2)*2:trunc(ih/2)*2:flags=fast_bilinear,format=yuv420p\"";
    }

    private File compressImageWithPreset(
            File inputFile,
            long originalSize,
            File outDir,
            String baseName,
            String origExt,
            String origName,
            int currentFileNum,
            int totalFiles,
            File logDir,
            Preset preset,
            boolean preserveMeta,
            long origLastModifiedMs,
            ProgressCallback reporter
    ) {
        String fmt = preset.imageFormat != null ? preset.imageFormat : IMG_FMT_WEBP_JPG;
        String scaleArg = buildScaleFilter(preset.imageMaxRes);

        String tmpExt;
        String codecArgs;
        if (IMG_FMT_JPG.equals(fmt)) {
            tmpExt = ".jpg";
            int qscale = Math.max(2, Math.min(31, Math.round((100 - preset.imageQuality) * 29f / 99f) + 2));
            codecArgs = "-c:v mjpeg -q:v " + qscale;
        } else if (IMG_FMT_PNG.equals(fmt)) {
            tmpExt = ".png";
            codecArgs = "-c:v png";
        } else {
            tmpExt = ".webp";
            codecArgs = "-c:v libwebp -q:v " + preset.imageQuality + " -compression_level 6";
        }

        MetadataSplicer.ExtractedMeta srcMeta = preserveMeta ? MetadataSplicer.extract(inputFile) : null;
        boolean useNoAutoRotate = preserveMeta && !IMG_FMT_PNG.equals(fmt) && srcMeta != null && srcMeta.hasExif();

        File tempImg = new File(outDir, ".tmp_img_" + System.currentTimeMillis() + tmpExt);
        String metaArg = preserveMeta ? " -map_metadata 0" : "";
        String usedMetaArg = metaArg;
        String noAutoRotateArg = useNoAutoRotate ? "-noautorotate " : "";
        String cmd = "-y -hide_banner -loglevel error " + noAutoRotateArg + "-i \"" + escapeQuotes(inputFile.getAbsolutePath()) + "\""
                + scaleArg + metaArg + " " + codecArgs + " \""
                + escapeQuotes(tempImg.getAbsolutePath()) + "\"";

        if (reporter != null) {
            reporter.onUpdate(0.2, "Compressing image " + currentFileNum + " of " + totalFiles + "...", true);
        }

        FFmpegKitConfig.enableStatisticsCallback(statistics -> {
            if (reporter != null) {
                reporter.onUpdate(0.6, "Compressing image " + currentFileNum + " of " + totalFiles + "...", true);
            }
        });

        FFmpegSession session = executeTrackedFfmpeg(cmd, tempImg);
        if (isPaused || isStopRequested) {
            tempImg.delete();
            FFmpegKitConfig.enableStatisticsCallback(null);
            return null;
        }
        if ((session == null || !ReturnCode.isSuccess(session.getReturnCode()) || !tempImg.exists() || tempImg.length() == 0) && IMG_FMT_JPG.equals(fmt)) {
            // Custom JPG presets need yuvj420p fallback for RGBA PNGs or 10-bit/non-full-range HEIC inputs
            tempImg.delete();
            String jpgFallbackCmd = "-y -hide_banner -loglevel error " + (useNoAutoRotate ? "-noautorotate " : "")
                    + "-i \"" + escapeQuotes(inputFile.getAbsolutePath()) + "\""
                    + scaleArg + metaArg + " -pix_fmt yuvj420p " + codecArgs + " \""
                    + escapeQuotes(tempImg.getAbsolutePath()) + "\"";
            session = executeTrackedFfmpeg(jpgFallbackCmd, tempImg);
            if (isPaused || isStopRequested) {
                tempImg.delete();
                FFmpegKitConfig.enableStatisticsCallback(null);
                return null;
            }
        }
        if ((session == null || !ReturnCode.isSuccess(session.getReturnCode()) || !tempImg.exists() || tempImg.length() == 0) && preserveMeta) {
            tempImg.delete();
            useNoAutoRotate = false;
            usedMetaArg = "";
            String jpgPixArg = IMG_FMT_JPG.equals(fmt) ? "-pix_fmt yuvj420p " : "";
            String fallbackCmd = "-y -hide_banner -loglevel error -i \"" + escapeQuotes(inputFile.getAbsolutePath()) + "\""
                    + scaleArg + " " + jpgPixArg + codecArgs + " \""
                    + escapeQuotes(tempImg.getAbsolutePath()) + "\"";
            session = executeTrackedFfmpeg(fallbackCmd, tempImg);
            if (isPaused || isStopRequested) {
                tempImg.delete();
                FFmpegKitConfig.enableStatisticsCallback(null);
                return null;
            }
        }

        boolean splicedOk = false;
        if (session != null && ReturnCode.isSuccess(session.getReturnCode()) && tempImg.exists() && tempImg.length() > 0 && preserveMeta) {
            splicedOk = MetadataSplicer.spliceInto(tempImg, srcMeta);
            if (useNoAutoRotate && !splicedOk) {
                // Splice failed verification: re-encode with autorotate so image is never left sideways
                tempImg.delete();
                useNoAutoRotate = false;
                String jpgPixArg = IMG_FMT_JPG.equals(fmt) ? "-pix_fmt yuvj420p " : "";
                String rotateFallbackCmd = "-y -hide_banner -loglevel error -i \"" + escapeQuotes(inputFile.getAbsolutePath()) + "\""
                        + scaleArg + metaArg + " " + jpgPixArg + codecArgs + " \""
                        + escapeQuotes(tempImg.getAbsolutePath()) + "\"";
                session = executeTrackedFfmpeg(rotateFallbackCmd, tempImg);
                if (isPaused || isStopRequested) {
                    tempImg.delete();
                    FFmpegKitConfig.enableStatisticsCallback(null);
                    return null;
                }
            }
        }
        FFmpegKitConfig.enableStatisticsCallback(null);

        if (isPaused || isStopRequested) {
            tempImg.delete();
            return null;
        }
        if (session == null || !ReturnCode.isSuccess(session.getReturnCode()) || !tempImg.exists() || tempImg.length() == 0) {
            tempImg.delete();
            appendErrorLog(logDir, origName, session != null ? session.getLogsAsString() : "Image compression failed");
            return null;
        }

        if (!IMG_FMT_PNG.equals(fmt) && isImageFileStillHogOrMiniHog(tempImg, tmpExt)) {
            int[] retryQuals = new int[]{72, 62, 55};
            int[] retryMaxSides = new int[]{preset.imageMaxRes, 1920, 1600};
            for (int ri = 0; ri < retryQuals.length; ri++) {
                int rq = Math.min(preset.imageQuality, retryQuals[ri]);
                int rs = retryMaxSides[ri];
                if (preset.imageMaxRes > 0 && (rs <= 0 || rs > preset.imageMaxRes)) {
                    rs = preset.imageMaxRes; // never upscale above a custom preset's max side
                }
                if (rq == preset.imageQuality && rs == preset.imageMaxRes) continue;
                String rScale = buildScaleFilter(rs);
                String rCodecArgs;
                if (IMG_FMT_JPG.equals(fmt)) {
                    int qs = Math.max(2, Math.min(31, Math.round((100 - rq) * 29f / 99f) + 2));
                    rCodecArgs = "-pix_fmt yuvj420p -c:v mjpeg -q:v " + qs;
                } else {
                    rCodecArgs = "-c:v libwebp -q:v " + rq + " -compression_level 6";
                }
                File retryTemp = new File(outDir, ".tmp_img_r_" + System.currentTimeMillis() + tmpExt);
                if (reporter != null) {
                    reporter.onUpdate(0.75, "Image still large — tightening quality (Q" + rq + (rs > 0 ? ", " + rs + "px" : "") + ")...", true);
                }
                String rCmd = "-y -hide_banner -loglevel error " + (useNoAutoRotate ? "-noautorotate " : "")
                        + "-i \"" + escapeQuotes(inputFile.getAbsolutePath()) + "\""
                        + rScale + usedMetaArg + " " + rCodecArgs + " \"" + escapeQuotes(retryTemp.getAbsolutePath()) + "\"";
                FFmpegSession rSession = executeTrackedFfmpeg(rCmd, retryTemp);
                if (isPaused || isStopRequested) {
                    retryTemp.delete();
                    tempImg.delete();
                    return null;
                }
                if (rSession != null && ReturnCode.isSuccess(rSession.getReturnCode()) && retryTemp.exists() && retryTemp.length() > 0 && retryTemp.length() < tempImg.length()) {
                    tempImg.delete();
                    tempImg = retryTemp;
                    if (preserveMeta) {
                        splicedOk = MetadataSplicer.spliceInto(tempImg, srcMeta);
                        if (useNoAutoRotate && !splicedOk) {
                            // Never leave a retried photo sideways if EXIF splice verification failed
                            File rotFixTemp = new File(outDir, ".tmp_img_rr_" + System.currentTimeMillis() + tmpExt);
                            String rotFixCmd = "-y -hide_banner -loglevel error -i \"" + escapeQuotes(inputFile.getAbsolutePath()) + "\""
                                    + rScale + usedMetaArg + " " + rCodecArgs + " \"" + escapeQuotes(rotFixTemp.getAbsolutePath()) + "\"";
                            FFmpegSession rotFixSession = executeTrackedFfmpeg(rotFixCmd, rotFixTemp);
                            if (isPaused || isStopRequested) {
                                rotFixTemp.delete();
                                tempImg.delete();
                                return null;
                            }
                            if (rotFixSession != null && ReturnCode.isSuccess(rotFixSession.getReturnCode()) && rotFixTemp.exists() && rotFixTemp.length() > 0) {
                                tempImg.delete();
                                tempImg = rotFixTemp;
                                useNoAutoRotate = false;
                            } else {
                                rotFixTemp.delete();
                            }
                        }
                    }
                    if (!isImageFileStillHogOrMiniHog(tempImg, tmpExt)) {
                        break;
                    }
                } else {
                    retryTemp.delete();
                }
            }
        }
        if (IMG_FMT_PNG.equals(fmt) && isImageFileStillHogOrMiniHog(tempImg, ".png")) {
            appendErrorLog(logDir, origName, "Image stayed large as lossless PNG (" + formatSizeMb(tempImg.length()) + "). Consider WebP/JPG preset to keep below 8 MB / 0.5 MB/MP.");
        }

        long outSize = tempImg.length();

        boolean isFakeWebp = isFakeWebpName(baseName, origExt);
        String cleanBase = stripFakeWebpSuffix(baseName, origExt);
        boolean skipSizeGuard = IMG_FMT_PNG.equals(fmt) || (isFakeWebp && IMG_FMT_JPG.equals(fmt));

        if (!skipSizeGuard && originalSize > 0 && outSize >= originalSize) {
            if (!isImageFileStillHogOrMiniHog(inputFile, origExt)) {
                tempImg.delete();
                String keepExt = (origExt != null && !origExt.isEmpty()) ? origExt : ".jpg";
                File keepDest = getUniqueOutputFile(outDir, baseName, keepExt);
                if (copyFile(inputFile, keepDest)) {
                    if (preserveMeta && origLastModifiedMs > 0) {
                        applyFileTimestamp(keepDest, origLastModifiedMs);
                    }
                    return keepDest;
                }
                return null;
            }
        }

        File finalOut;
        if (IMG_FMT_WEBP_JPG.equals(fmt)) {
            finalOut = getUniqueOutputFile(outDir, cleanBase, "_webp.jpg");
        } else if (IMG_FMT_WEBP.equals(fmt)) {
            finalOut = getUniqueOutputFile(outDir, cleanBase, ".webp");
        } else if (IMG_FMT_PNG.equals(fmt)) {
            finalOut = getUniqueOutputFile(outDir, cleanBase, ".png");
        } else {
            finalOut = getUniqueOutputFile(outDir, cleanBase, ".jpg");
        }

        boolean moved = moveOrCopyFile(tempImg, finalOut);
        if (!moved) {
            tempImg.delete();
            appendErrorLog(logDir, origName, "Failed to finalize image output " + finalOut.getName());
            return null;
        }
        if (preserveMeta) {
            if (!splicedOk && IMG_FMT_JPG.equals(fmt)) {
                copyExifTags(inputFile, finalOut);
            }
            if (origLastModifiedMs > 0) {
                applyFileTimestamp(finalOut, origLastModifiedMs);
            }
        }
        return finalOut;
    }

    private static class ConvertedMatch {
        final String itemId;
        final String newPath;
        final String newName;
        final long newSize;
        final VideoProbeInfo probedOutput;

        ConvertedMatch(String itemId, String newPath, String newName, long newSize) {
            this(itemId, newPath, newName, newSize, null);
        }

        ConvertedMatch(String itemId, String newPath, String newName, long newSize, VideoProbeInfo probedOutput) {
            this.itemId = itemId;
            this.newPath = newPath;
            this.newName = newName;
            this.newSize = newSize;
            this.probedOutput = probedOutput;
        }
    }

    private static class ConvertedHistoryIndex {
        final Set<String> outputKeys = new HashSet<>();
        final Map<String, ConvertedMatch> sourceToDestMatches = new HashMap<>();
    }

    private static String normalizeDirKey(String path) {
        if (path == null) return "";
        String norm = path.trim().replace('\\', '/').toLowerCase(Locale.US);
        while (norm.length() > 1 && norm.endsWith("/")) {
            norm = norm.substring(0, norm.length() - 1);
        }
        return norm;
    }

    private ConvertedHistoryIndex loadConvertedHistoryIndex() {
        ConvertedHistoryIndex index = new ConvertedHistoryIndex();
        JSONArray arr = loadHistoryArray();
        for (int b = 0; b < arr.length(); b++) {
            JSONObject batch = arr.optJSONObject(b);
            if (batch == null) continue;
            JSONArray itemsArr = batch.optJSONArray("items");
            if (itemsArr == null) continue;
            for (int j = 0; j < itemsArr.length(); j++) {
                JSONObject obj = itemsArr.optJSONObject(j);
                if (obj == null) continue;
                String np = obj.optString("newPath", "");
                long ns = obj.optLong("newSize", 0L);
                if (!np.isEmpty() && ns > 0) {
                    index.outputKeys.add(np.toLowerCase(Locale.US).replace('\\', '/') + "|" + ns);
                }
                if (np.isEmpty()) continue;
                File newFile = new File(np);
                if (!newFile.exists() || newFile.length() <= 0) {
                    continue;
                }
                File newParent = newFile.getParentFile();
                if (newParent == null) continue;
                String destDirKey = normalizeDirKey(newParent.getAbsolutePath());
                if (destDirKey.isEmpty()) continue;

                long origSize = obj.optLong("origSize", 0L);
                if (origSize <= 0) continue;

                String itemId = obj.optString("itemId", "");
                String nn = obj.optString("newName", newFile.getName());
                if (nn == null || nn.isEmpty()) nn = newFile.getName();
                ConvertedMatch match = new ConvertedMatch(itemId, np, nn, newFile.length());

                String op = obj.optString("origPath", "");
                if (!op.isEmpty()) {
                    String pk = "p:" + op.trim().replace('\\', '/').toLowerCase(Locale.US) + "|" + origSize + "|" + destDirKey;
                    if (!index.sourceToDestMatches.containsKey(pk)) {
                        index.sourceToDestMatches.put(pk, match);
                    }
                }
                String ou = obj.optString("origUri", "");
                if (!ou.isEmpty()) {
                    String uk = "u:" + ou.trim().toLowerCase(Locale.US) + "|" + origSize + "|" + destDirKey;
                    if (!index.sourceToDestMatches.containsKey(uk)) {
                        index.sourceToDestMatches.put(uk, match);
                    }
                }
                String on = obj.optString("origName", "");
                if (!on.isEmpty()) {
                    String nk = "n:" + on.trim().toLowerCase(Locale.US) + "|" + origSize + "|" + destDirKey;
                    if (!index.sourceToDestMatches.containsKey(nk)) {
                        index.sourceToDestMatches.put(nk, match);
                    }
                }
            }
        }
        return index;
    }

    private boolean isAlreadyOutputFile(
            String path,
            String fileName,
            long fileSize,
            MediaType mediaType,
            File saveBaseDir,
            ConvertedHistoryIndex index
    ) {
        if (path != null && !path.isEmpty()) {
            String pLow = path.toLowerCase(Locale.US).replace('\\', '/');
            if (pLow.contains("/compressed-bat/")) return true;
            String defLow = normalizeDirKey(getDefaultCompressedDir().getAbsolutePath());
            if (!defLow.isEmpty() && pLow.startsWith(defLow + "/")) return true;
            if (saveBaseDir != null) {
                String saveLow = normalizeDirKey(saveBaseDir.getAbsolutePath());
                if (!saveLow.isEmpty() && pLow.startsWith(saveLow + "/")) return true;
            }
            if (fileSize > 0 && index != null && index.outputKeys.contains(pLow + "|" + fileSize)) {
                return true;
            }
        }
        if (mediaType == MediaType.IMAGE && fileName != null) {
            String nLow = fileName.toLowerCase(Locale.US);
            if (nLow.endsWith("_webp.jpg") || nLow.endsWith(".webp.jpg")) {
                return true;
            }
        }
        return false;
    }

    private ConvertedMatch findConvertedOutputMatch(
            String path,
            String uriStr,
            String fileName,
            long fileSize,
            MediaType mediaType,
            File outDir,
            ConvertedHistoryIndex index
    ) {
        if (fileSize <= 0 || outDir == null) {
            return null;
        }
        String destDirKey = normalizeDirKey(outDir.getAbsolutePath());
        if (destDirKey.isEmpty()) return null;

        ConvertedMatch match = null;
        if (index != null && !index.sourceToDestMatches.isEmpty()) {
            if (path != null && !path.isEmpty()) {
                String pk = "p:" + path.trim().replace('\\', '/').toLowerCase(Locale.US) + "|" + fileSize + "|" + destDirKey;
                match = index.sourceToDestMatches.get(pk);
            }
            if (match == null && uriStr != null && !uriStr.isEmpty()) {
                String uk = "u:" + uriStr.trim().toLowerCase(Locale.US) + "|" + fileSize + "|" + destDirKey;
                match = index.sourceToDestMatches.get(uk);
            }
            if (match == null && fileName != null && !fileName.isEmpty()) {
                String nk = "n:" + fileName.trim().toLowerCase(Locale.US) + "|" + fileSize + "|" + destDirKey;
                match = index.sourceToDestMatches.get(nk);
            }
            if (match != null) {
                File outF = new File(match.newPath);
                if (!outF.exists() || outF.length() <= 0) {
                    match = null;
                }
            }
        }
        // Fallback: check the actual destination folder on disk so files converted before (or outside the 200-item history) are never re-encoded
        if (match == null && fileName != null && !fileName.isEmpty() && outDir.exists() && outDir.isDirectory()) {
            String srcNorm = (path != null) ? path.trim().replace('\\', '/').toLowerCase(Locale.US) : "";
            String origExt = getExtensionLower(fileName);
            String baseName = stripExtension(fileName);
            String cleanBase = (mediaType == MediaType.IMAGE) ? stripFakeWebpSuffix(baseName, origExt) : baseName;
            String[] candidateExts = (mediaType == MediaType.VIDEO)
                    ? new String[]{".mp4"}
                    : new String[]{".webp", ".jpg", ".jpeg", ".png"};
            for (String cExt : candidateExts) {
                File cand = new File(outDir, cleanBase + cExt);
                if (!cand.exists() || !cand.isFile() || cand.length() <= 0) continue;
                String candNorm = cand.getAbsolutePath().trim().replace('\\', '/').toLowerCase(Locale.US);
                if (!srcNorm.isEmpty() && srcNorm.equals(candNorm)) continue;
                VideoProbeInfo cp = null;
                if (mediaType == MediaType.VIDEO) {
                    cp = probeVideo(cand, cand.length());
                    boolean isConvertedOut = (cp != null && cp.hasConvertedTag) || cand.length() < fileSize;
                    if (!isConvertedOut) continue;
                } else {
                    if (cand.length() >= fileSize && !".png".equals(cExt)) continue;
                }
                match = new ConvertedMatch("", cand.getAbsolutePath(), cand.getName(), cand.length(), cp);
                break;
            }
            if (match == null && mediaType == MediaType.IMAGE) {
                File cand = new File(outDir, cleanBase + "_webp.jpg");
                if (cand.exists() && cand.isFile() && cand.length() > 0) {
                    String candNorm = cand.getAbsolutePath().trim().replace('\\', '/').toLowerCase(Locale.US);
                    if (srcNorm.isEmpty() || !srcNorm.equals(candNorm)) {
                        match = new ConvertedMatch("", cand.getAbsolutePath(), cand.getName(), cand.length());
                    }
                }
            }
        }
        return match;
    }

    private void addSkippedOriginalRecordIfAbsent(
            List<ProcessedRecord> target,
            MediaItem item,
            String origName,
            String resolvedOrigPath,
            long fileSize,
            ConvertedMatch match
    ) {
        if (target == null || match == null || match.newPath == null || match.newPath.isEmpty()) return;
        File newFile = new File(match.newPath);
        if (!newFile.exists() || newFile.length() <= 0) return;

        String op = resolvedOrigPath != null ? resolvedOrigPath.trim() : "";
        String ou = (item != null && item.uri != null) ? item.uri.toString().trim() : "";
        if (!op.isEmpty() && op.equalsIgnoreCase(match.newPath.trim())) return;
        if (op.isEmpty() && ou.isEmpty()) return;

        for (ProcessedRecord existing : target) {
            if (!op.isEmpty() && op.equalsIgnoreCase(existing.origPath)) return;
            if (!ou.isEmpty() && ou.equalsIgnoreCase(existing.origUri)) return;
        }

        ProcessedRecord rec = new ProcessedRecord();
        rec.itemId = (match.itemId != null && !match.itemId.isEmpty())
                ? match.itemId
                : ("skipped_" + System.currentTimeMillis() + "_" + Math.abs((op + "|" + ou + "|" + origName).hashCode()));
        rec.origName = origName;
        rec.origPath = op;
        rec.origUri = ou;
        rec.origSize = fileSize;
        rec.origDeleted = false;
        rec.newName = (match.newName != null && !match.newName.isEmpty()) ? match.newName : newFile.getName();
        rec.newPath = match.newPath;
        rec.newSize = newFile.length();
        rec.movedToOriginal = false;
        target.add(rec);
    }

    private VideoProbeInfo probeVideoFromSaf(Context ctx, Uri safUri, long fileSize) {
        VideoProbeInfo info = new VideoProbeInfo();
        if (ctx == null || safUri == null) {
            info.probeFailed = true;
            info.probeError = "missing SAF uri";
            return info;
        }
        try {
            String safParam = FFmpegKitConfig.getSafParameterForRead(ctx, safUri);
            if (safParam == null || safParam.isEmpty()) {
                info.probeFailed = true;
                info.probeError = "empty SAF parameter";
                return info;
            }
            return probeVideoPath(safParam, fileSize);
        } catch (Throwable t) {
            info.probeFailed = true;
            info.probeError = t.getMessage() != null ? t.getMessage() : "SAF probe failed";
            return info;
        }
    }

    private VideoProbeInfo probeVideo(File file, long fileSize) {
        if (file == null) {
            VideoProbeInfo info = new VideoProbeInfo();
            info.probeFailed = true;
            info.probeError = "null video file";
            return info;
        }
        return probeVideoPath(file.getAbsolutePath(), fileSize);
    }

    private VideoProbeInfo probeVideoPath(String pathOrSaf, long fileSize) {
        VideoProbeInfo info = new VideoProbeInfo();
        try {
            MediaInformationSession session = FFprobeKit.getMediaInformation(pathOrSaf);
            if (session == null || session.getMediaInformation() == null) {
                info.probeFailed = true;
                info.probeError = session != null && session.getFailStackTrace() != null
                        ? session.getFailStackTrace()
                        : "ffprobe returned no info";
                return info;
            }
            MediaInformation mi = session.getMediaInformation();
            if (mi.getDuration() != null) {
                try {
                    info.durationMs = (long) (Double.parseDouble(mi.getDuration()) * 1000.0);
                } catch (Exception ignored) {
                }
            }
            if (mi.getBitrate() != null) {
                try {
                    info.formatBitrateBps = Long.parseLong(mi.getBitrate());
                } catch (Exception ignored) {
                }
            }
            JSONObject tags = mi.getTags();
            if (tags != null) {
                String sc = tags.optString(TAG_SC_CONVERTED, "");
                if ("1".equals(sc.trim())) {
                    info.hasConvertedTag = true;
                }
                String ct = tags.optString("creation_time", "");
                if (!ct.isEmpty()) {
                    long parsed = parseIsoTimestampMs(ct);
                    if (parsed > 0) info.creationTimeMs = parsed;
                }
            }
            if (mi.getStreams() != null) {
                for (StreamInformation s : mi.getStreams()) {
                    if (info.creationTimeMs <= 0 && s.getTags() != null) {
                        String sct = s.getTags().optString("creation_time", "");
                        if (!sct.isEmpty()) {
                            long parsed = parseIsoTimestampMs(sct);
                            if (parsed > 0) info.creationTimeMs = parsed;
                        }
                    }
                    String type = s.getType() != null ? s.getType().toLowerCase(Locale.US) : "";
                    if ("video".equals(type)) {
                        info.hasVideo = true;
                        if (info.videoCodec.isEmpty() && s.getCodec() != null) {
                            info.videoCodec = s.getCodec().toLowerCase(Locale.US);
                        }
                        if (info.streamBitrateBps <= 0 && s.getBitrate() != null) {
                            try {
                                info.streamBitrateBps = Long.parseLong(s.getBitrate());
                            } catch (Exception ignored) {
                            }
                        }
                        JSONObject props = s.getAllProperties();
                        if (props != null) {
                            if (info.width <= 0) info.width = props.optInt("width", 0);
                            if (info.height <= 0) info.height = props.optInt("height", 0);
                            if (info.fps <= 0.0) {
                                double parsedFps = parseFrameRate(props.optString("avg_frame_rate", ""));
                                if (parsedFps <= 0.0) {
                                    parsedFps = parseFrameRate(props.optString("r_frame_rate", ""));
                                }
                                if (parsedFps > 0.0) info.fps = parsedFps;
                            }
                        }
                    } else if ("audio".equals(type)) {
                        info.hasAudio = true;
                        if (info.audioCodec.isEmpty() && s.getCodec() != null) {
                            info.audioCodec = s.getCodec().toLowerCase(Locale.US);
                        }
                        if (info.audioBitrateBps <= 0 && s.getBitrate() != null) {
                            try {
                                info.audioBitrateBps = Long.parseLong(s.getBitrate());
                            } catch (Exception ignored) {
                            }
                        }
                    }
                }
            }
            long realBps = Math.max(info.streamBitrateBps, info.formatBitrateBps);
            if (info.durationMs > 0 && fileSize > 0) {
                long calcBps = (fileSize * 8L * 1000L) / info.durationMs;
                if (calcBps > realBps) {
                    realBps = calcBps;
                }
            }
            info.realBitrateBps = realBps;
        } catch (Exception e) {
            info.probeFailed = true;
            info.probeError = e.getMessage() != null ? e.getMessage() : "probe error";
        }
        return info;
    }

    private double computeVideoMbPerMin(long fileSizeBytes, long durationMs, long realBitrateBps) {
        if (durationMs <= 0) return 0.0;
        double durMin = (durationMs / 1000.0) / 60.0;
        if (durMin <= 0.0) return 0.0;
        double bySize = (fileSizeBytes / 1048576.0) / durMin;
        double byBps = realBitrateBps > 0 ? ((realBitrateBps * 60.0 / 8.0) / 1048576.0) : 0.0;
        return Math.max(bySize, byBps);
    }

    private double parseFrameRate(String raw) {
        if (raw == null) return 0.0;
        String s = raw.trim();
        if (s.isEmpty() || "0/0".equals(s) || "N/A".equalsIgnoreCase(s)) return 0.0;
        try {
            int slash = s.indexOf('/');
            if (slash > 0) {
                double num = Double.parseDouble(s.substring(0, slash).trim());
                double den = Double.parseDouble(s.substring(slash + 1).trim());
                if (den > 0.0 && num > 0.0) return num / den;
                return 0.0;
            }
            double val = Double.parseDouble(s);
            return val > 0.0 ? val : 0.0;
        } catch (Exception ignored) {
            return 0.0;
        }
    }

    private int computeSmartMaxRes(int configuredMaxRes, int srcW, int srcH, double srcFps, long targetBitrateBps) {
        int cap = configuredMaxRes;
        int longEdge = Math.max(srcW, srcH);
        if (longEdge <= 0) {
            if (targetBitrateBps < 750_000L && (cap == 0 || cap > 854)) return 854;
            if (targetBitrateBps <= 1_600_000L && (cap == 0 || cap > 1280)) return 1280;
            return cap;
        }
        int smart = 0;
        if (targetBitrateBps < 750_000L && longEdge > 854) {
            smart = 854;
        } else if (longEdge > 1280 && (targetBitrateBps <= 1_600_000L || (srcFps >= 50.0 && targetBitrateBps <= 1_950_000L))) {
            smart = 1280;
        } else if (longEdge > 1920 && targetBitrateBps < 4_500_000L) {
            smart = 1920;
        }
        if (smart > 0 && (cap == 0 || cap > smart)) {
            cap = smart;
        }
        return cap;
    }

    private double measureVideoSsim(
            File inputFile,
            Context appCtx,
            Uri safSourceUri,
            File outFile,
            long durationMs,
            int outW,
            int outH
    ) {
        if (outFile == null || !outFile.exists() || outFile.length() <= 0) return -1.0;
        if (durationMs < 3000L || outW <= 0 || outH <= 0) return -1.0;
        double durSec = durationMs / 1000.0;
        double clipSec = 1.0;
        double[] offsets;
        if (durSec < 12.0) {
            offsets = new double[]{Math.max(0.2, (durSec - clipSec) * 0.5)};
        } else {
            // Check mid-clip first; stop immediately if clearly sharp (>= 0.88) to cut SSIM time in half
            offsets = new double[]{
                    Math.max(0.2, (durSec - clipSec) * 0.50),
                    Math.max(0.2, durSec * 0.25)
            };
        }
        String outQuoted = "\"" + escapeQuotes(outFile.getAbsolutePath()) + "\"";
        String filter = "[0:v]fps=5,scale=" + outW + ":" + outH + ":flags=fast_bilinear,format=yuv420p,setsar=1,setpts=PTS-STARTPTS[ref];"
                + "[1:v]fps=5,format=yuv420p,setsar=1,setpts=PTS-STARTPTS[dist];"
                + "[ref][dist]ssim";
        double sum = 0.0;
        int count = 0;
        for (int oi = 0; oi < offsets.length; oi++) {
            double ss = offsets[oi];
            if (isPaused || isStopRequested) break;
            String ssStr = String.format(Locale.US, "%.2f", ss);
            String tStr = String.format(Locale.US, "%.1f", clipSec);
            double last = -1.0;
            for (int attempt = 0; attempt < 2 && last < 0.0; attempt++) {
                if (isPaused || isStopRequested) break;
                String origIn = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
                if (origIn == null) break;
                String hwDec = (attempt == 0) ? "-hwaccel mediacodec " : "";
                String cmd = "-hide_banner -loglevel info -threads 0 " + hwDec + "-ss " + ssStr + " -t " + tStr
                        + " -i " + origIn
                        + " " + hwDec + "-ss " + ssStr + " -t " + tStr
                        + " -i " + outQuoted
                        + " -an -sn -lavfi \"" + filter + "\" -f null -";
                try {
                    FFmpegSession s = FFmpegKit.execute(cmd);
                    if (s != null) {
                        String logs = s.getAllLogsAsString();
                        if (logs != null && !logs.isEmpty()) {
                            Matcher m = SSIM_PATTERN.matcher(logs);
                            while (m.find()) {
                                try {
                                    double v = Double.parseDouble(m.group(1));
                                    if (v >= 0.0 && v <= 1.0) last = v;
                                } catch (Exception ignored) {
                                }
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }
            if (last >= 0.0) {
                sum += last;
                count++;
                if (oi == 0 && last >= 0.88) {
                    break;
                }
            }
        }
        return count > 0 ? (sum / count) : -1.0;
    }

    private boolean isImageFileStillHogOrMiniHog(File file, String extLower) {
        if (file == null || !file.exists() || file.length() <= 0) return false;
        double sizeMB = file.length() / (1024.0 * 1024.0);
        String ext = extLower != null ? extLower.toLowerCase(Locale.US) : "";
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
        int w = opts.outWidth;
        int h = opts.outHeight;
        if (w > 0 && h > 0) {
            double mp = (w * (double) h) / 1_000_000.0;
            double sev = sizeMB / mp;
            if ((".bmp".equals(ext) || ".tif".equals(ext) || ".tiff".equals(ext)) && sizeMB >= 2.0) sev = Math.max(sev, 2.0);
            if (".png".equals(ext) && sizeMB >= 8.0) sev = Math.max(sev, 1.5);
            return sev >= 0.5;
        }
        return (sizeMB / 10.0) >= 0.5;
    }

    private boolean isExistingOutputStillHog(File file, MediaType mediaType, VideoProbeInfo knownProbe) {
        if (file == null || !file.exists() || file.length() <= 0) return false;
        if (mediaType == MediaType.IMAGE) {
            return isImageFileStillHogOrMiniHog(file, getExtensionLower(file.getName()));
        }
        VideoProbeInfo p = knownProbe != null ? knownProbe : probeVideo(file, file.length());
        if (p == null || p.probeFailed || p.durationMs <= 0) return false;
        return computeVideoMbPerMin(file.length(), p.durationMs, p.realBitrateBps) >= VID_MINIHOG_MB_PER_MIN;
    }

    private PreCheckResult checkMediaBeforeConversion(
            File file,
            long fileSize,
            String ext,
            MediaType mediaType,
            VideoProbeInfo probe
    ) {
        if (fileSize <= 0) {
            return new PreCheckResult("BROKEN", "EMPTY FILE (0 bytes)", probe);
        }
        double sizeMB = fileSize / (1024.0 * 1024.0);
        if (mediaType == MediaType.IMAGE) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
            int w = opts.outWidth;
            int h = opts.outHeight;
            if (w > 0 && h > 0) {
                double mp = (w * (double) h) / 1_000_000.0;
                double mbPerMp = sizeMB / mp;
                double sev = mbPerMp / 1.0;
                if ((".bmp".equals(ext) || ".tif".equals(ext) || ".tiff".equals(ext)) && sizeMB >= 2.0) {
                    sev = Math.max(sev, 2.0);
                }
                if (".png".equals(ext) && sizeMB >= 8.0) {
                    sev = Math.max(sev, 1.5);
                }
                String detail = String.format(Locale.US, "%.2f MB/MP (%.1fMP)", mbPerMp, mp);
                if (sev >= 1.0) return new PreCheckResult("HOG", detail, probe);
                if (sev >= 0.5) return new PreCheckResult("MINIHOG", detail, probe);
                return new PreCheckResult("OK", detail, probe);
            } else {
                String magic = detectImageMagic(file);
                if (magic == null) {
                    return new PreCheckResult("BROKEN", "NOT AN IMAGE (bad magic)", probe);
                }
                double sev = sizeMB / 10.0;
                String detail = String.format(Locale.US, "%.1f MB (%s not decoded)", sizeMB, magic);
                if (sev >= 1.0) return new PreCheckResult("HOG", detail, probe);
                if (sev >= 0.5) return new PreCheckResult("MINIHOG", detail, probe);
                return new PreCheckResult("OK", detail, probe);
            }
        }

        // VIDEO criteria matching VideoHogDetector
        if (probe == null || probe.probeFailed) {
            return new PreCheckResult("BROKEN", "PROBE ERROR", probe);
        }
        if (!probe.hasVideo && !probe.hasAudio) {
            return new PreCheckResult("BROKEN", "NO STREAMS (corrupt)", probe);
        }
        if (!probe.hasVideo) {
            return new PreCheckResult("BROKEN", "AUDIO-ONLY (no video stream)", probe);
        }
        double durSec = probe.durationMs / 1000.0;
        if (durSec <= 0) {
            return new PreCheckResult("BROKEN", "NO DURATION (corrupt header)", probe);
        }

        double mbPerMin = sizeMB / (durSec / 60.0);
        if (probe.realBitrateBps > 0) {
            double fromBps = (probe.realBitrateBps * 60.0 / 8.0) / 1048576.0;
            if (fromBps > mbPerMin) mbPerMin = fromBps;
        }

        // Structure sanity check (when format reports a bitrate)
        if (probe.formatBitrateBps > 0 && fileSize > 0) {
            double declaredBytes = (probe.formatBitrateBps / 8.0) * durSec;
            double ratio = declaredBytes / (double) fileSize;
            if (ratio < 0.25 || ratio > 4.0) {
                return new PreCheckResult(
                        "SUSPECT",
                        String.format(Locale.US, "index mismatch (declared %.1f MB vs %.1f MB)", declaredBytes / (1024.0 * 1024.0), sizeMB),
                        probe
                );
            }
        }

        // Low-bitrate decode & black-video check (matches VideoHogDetector: < 5 MB/min & > 60s)
        if (mbPerMin < VID_SUSPICIOUS_MB_PER_MIN && durSec > 60.0) {
            PreCheckResult dec = runVideoDecodeCheck(file, durSec, probe);
            if ("BROKEN".equals(dec.status) || "SUSPECT".equals(dec.status)) {
                return dec;
            }
        }

        String detail = String.format(Locale.US, "%.1f MB/min", mbPerMin);
        if (mbPerMin >= VID_HOG_MB_PER_MIN) return new PreCheckResult("HOG", detail, probe);
        if (mbPerMin >= VID_MINIHOG_MB_PER_MIN) return new PreCheckResult("MINIHOG", detail, probe);
        return new PreCheckResult("OK", detail, probe);
    }

    private String detectImageMagic(File file) {
        try (InputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[16];
            int read = in.read(buf);
            if (read < 4) return null;
            int b0 = buf[0] & 0xFF, b1 = buf[1] & 0xFF, b2 = buf[2] & 0xFF, b3 = buf[3] & 0xFF;
            if (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47) return "PNG";
            if (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF) return "JPG";
            if (b0 == 0x47 && b1 == 0x49 && b2 == 0x46 && b3 == 0x38) return "GIF";
            if (b0 == 0x42 && b1 == 0x4D) return "BMP";
            if (read >= 12 && b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46) {
                String sub = new String(buf, 8, 4, StandardCharsets.US_ASCII);
                if ("WEBP".equals(sub)) return "WEBP";
            }
            if (read >= 12 && buf[4] == 'f' && buf[5] == 't' && buf[6] == 'y' && buf[7] == 'p') {
                String brand = new String(buf, 8, 4, StandardCharsets.US_ASCII);
                if (brand.startsWith("hei")) return "HEIC";
                if (brand.startsWith("avi")) return "AVIF";
                if (brand.startsWith("mif")) return "HEIF";
            }
            if ((b0 == 0x49 && b1 == 0x49 && b2 == 0x2A && b3 == 0x00)
                    || (b0 == 0x4D && b1 == 0x4D && b2 == 0x00 && b3 == 0x2A)) return "TIFF";
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isLumaFilterSupported() {
        if (lumaFilterAvailable != null) return lumaFilterAvailable;
        try {
            FFmpegSession s = FFmpegKit.execute("-hide_banner -v error -f lavfi -i color=black:s=64x64:r=10:d=1 -vf fps=1,signalstats,metadata=mode=print:file=- -f null -");
            String logs = s != null ? s.getAllLogsAsString() : "";
            lumaFilterAvailable = ReturnCode.isSuccess(s != null ? s.getReturnCode() : null)
                    && logs != null && logs.contains("lavfi.signalstats.YAVG=");
        } catch (Throwable ignored) {
            lumaFilterAvailable = false;
        }
        return lumaFilterAvailable;
    }

    private PreCheckResult runVideoDecodeCheck(File file, double durSec, VideoProbeInfo probe) {
        boolean useLuma = isLumaFilterSupported();
        List<int[]> points = new ArrayList<>(); // {seekSec, lenSec, soft(0/1)}
        if (durSec > 120.0) {
            int tail = Math.max(1, (int) Math.floor(durSec - DECODE_TAIL_SEC));
            int mid = Math.max(1, (int) Math.floor(durSec * 0.9));
            points.add(new int[]{2, 1, 0});
            points.add(new int[]{tail, DECODE_TAIL_SEC, 0});
            points.add(new int[]{mid, 1, 1});
        } else {
            points.add(new int[]{0, 1, 0});
        }

        int blackPoints = 0;
        int sampledPoints = 0;
        double lumaSumAll = 0.0;
        int lumaCountAll = 0;
        boolean timedOut = false;

        for (int[] pt : points) {
            int seek = pt[0], len = pt[1];
            boolean soft = pt[2] == 1;
            int timeoutMs = soft ? 1500 : 2500;
            String cmd = "-hide_banner -v error -err_detect ignore_err "
                    + (seek > 0 ? "-ss " + seek + " " : "")
                    + "-t " + len + " -i \"" + escapeQuotes(file.getAbsolutePath()) + "\" "
                    + (useLuma ? "-vf fps=1,signalstats,metadata=mode=print:file=- " : "")
                    + "-f null -";

            String[] res = executeWithTimeout(cmd, timeoutMs);
            if ("TIMEOUT".equals(res[0]) && !soft) {
                res = executeWithTimeout(cmd, 4500);
            }
            if ("TIMEOUT".equals(res[0])) {
                if (soft) continue;
                timedOut = true;
                break;
            }
            String logs = res[1] != null ? res[1] : "";
            if (useLuma && logs.contains("YAVG=")) {
                double ptSum = 0.0;
                int ptN = 0;
                Matcher m = YAVG_PATTERN.matcher(logs);
                while (m.find()) {
                    try {
                        ptSum += Double.parseDouble(m.group(1));
                        ptN++;
                    } catch (Exception ignored) {
                    }
                }
                if (ptN > 0) {
                    sampledPoints++;
                    lumaSumAll += ptSum;
                    lumaCountAll += ptN;
                    if ((ptSum / ptN) <= LUMA_BLACK_MAX) blackPoints++;
                }
            }
            String fatal = findFirstFatalDecodeError(logs, useLuma);
            if (fatal != null) {
                return new PreCheckResult("BROKEN", "CORRUPT at " + seek + "s: " + fatal, probe);
            }
        }
        if (timedOut) {
            return new PreCheckResult("SUSPECT", "decode timeout during integrity check", probe);
        }
        if (sampledPoints >= 2 && blackPoints == sampledPoints && lumaCountAll > 0) {
            double avg = lumaSumAll / lumaCountAll;
            return new PreCheckResult("BROKEN", String.format(Locale.US, "black video (avg luma %.1f)", avg), probe);
        }
        return new PreCheckResult("OK", "", probe);
    }

    private String[] executeWithTimeout(String cmd, int timeoutMs) {
        final CountDownLatch latch = new CountDownLatch(1);
        final String[] out = new String[]{"DONE", ""};
        final FFmpegSession session = FFmpegKit.executeAsync(cmd, completed -> {
            if (completed != null) {
                String logs = completed.getAllLogsAsString();
                out[1] = logs != null ? logs : "";
            }
            latch.countDown();
        });
        try {
            boolean done = latch.await(timeoutMs, TimeUnit.MILLISECONDS);
            if (!done) {
                out[0] = "TIMEOUT";
                if (session != null) {
                    FFmpegKit.cancel(session.getSessionId());
                }
            }
        } catch (InterruptedException ignored) {
            out[0] = "TIMEOUT";
        }
        return out;
    }

    private String findFirstFatalDecodeError(String errText, boolean filterNoise) {
        if (errText == null || errText.trim().isEmpty()) return null;
        for (String raw : errText.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            String low = line.toLowerCase(Locale.US);
            if (low.contains("lavfi.signalstats.")) continue;
            boolean benign = false;
            for (String bp : BENIGN_ERR_PATTERNS) {
                if (low.contains(bp)) {
                    benign = true;
                    break;
                }
            }
            if (benign) continue;
            if (filterNoise) {
                boolean fn = false;
                for (String fp : FILTER_NOISE_PATTERNS) {
                    if (low.contains(fp)) {
                        fn = true;
                        break;
                    }
                }
                if (fn) continue;
            }
            return line.replaceFirst("^\\[[^\\]]+\\]\\s*", "").trim();
        }
        return null;
    }

    private String buildVideoInputQuoted(File inputFile, Context appCtx, Uri safSourceUri) {
        if (safSourceUri != null && appCtx != null) {
            String freshSaf = FFmpegKitConfig.getSafParameterForRead(appCtx, safSourceUri);
            if (freshSaf != null && !freshSaf.isEmpty()) {
                return "\"" + escapeQuotes(freshSaf) + "\"";
            }
        }
        if (inputFile != null) {
            return "\"" + escapeQuotes(inputFile.getAbsolutePath()) + "\"";
        }
        return null;
    }

    private static class VideoRecipe {
        final String codec;
        final int maxRes;
        final long bitrateBps;
        final boolean useCbr;
        double projectedMbPerMin = -1.0;
        double avgSsim = -1.0;
        boolean ok = false;

        VideoRecipe(String codec, int maxRes, long bitrateBps, boolean useCbr) {
            this.codec = codec;
            this.maxRes = maxRes;
            this.bitrateBps = bitrateBps;
            this.useCbr = useCbr;
        }
    }

    private double[] pickStratifiedRandomOffsetsSec(double durSec, double clipSec) {
        double maxEnd = Math.max(0.5, durSec - clipSec - 0.5);
        double[][] bands = new double[][]{
                {durSec * 0.10, durSec * 0.35 - clipSec},
                {durSec * 0.40, durSec * 0.65 - clipSec},
                {durSec * 0.70, durSec * 0.90 - clipSec}
        };
        double[] offsets = new double[3];
        for (int i = 0; i < 3; i++) {
            double lo = Math.max(0.2, Math.min(maxEnd, bands[i][0]));
            double hi = Math.max(lo, Math.min(maxEnd, bands[i][1]));
            offsets[i] = lo + Math.random() * Math.max(0.0, hi - lo);
        }
        return offsets;
    }

    private void evaluateVideoRecipeOnClips(
            VideoRecipe recipe,
            double[] offsetsSec,
            double clipSec,
            File inputFile,
            Context appCtx,
            Uri safSourceUri,
            File outDir,
            long audioBudgetBps,
            int srcW,
            int srcH
    ) {
        recipe.ok = false;
        recipe.projectedMbPerMin = -1.0;
        recipe.avgSsim = -1.0;
        long maxrateBps = Math.max(recipe.bitrateBps + 100_000L, Math.round(recipe.bitrateBps * 1.12));
        long bufsizeBps = Math.max(recipe.bitrateBps * 2L, maxrateBps * 2L);
        String brArgs = (recipe.useCbr ? "-bitrate_mode cbr " : "")
                + "-b:v " + (recipe.bitrateBps / 1000L) + "k"
                + " -maxrate " + (maxrateBps / 1000L) + "k"
                + " -bufsize " + (bufsizeBps / 1000L) + "k";
        String scaleArg = buildScaleFilter(recipe.maxRes, srcW, srcH);
        long totalBytes = 0L;
        int encCount = 0;
        double ssimSum = 0.0;
        int ssimCount = 0;
        int refW = 0;
        int refH = 0;
        for (int i = 0; i < offsetsSec.length; i++) {
            if (isPaused || isStopRequested) return;
            String origIn = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
            if (origIn == null) return;
            File clipOut = new File(outDir, ".tmp_pre_" + System.currentTimeMillis() + "_" + i + ".mp4");
            String ssStr = String.format(Locale.US, "%.2f", offsetsSec[i]);
            String tStr = String.format(Locale.US, "%.1f", clipSec);
            String encCmd = "-y -hide_banner -loglevel error -threads 0 -hwaccel mediacodec -ss " + ssStr + " -t " + tStr
                    + " -i " + origIn + scaleArg
                    + " -an -sn -c:v " + recipe.codec + " " + brArgs
                    + " \"" + escapeQuotes(clipOut.getAbsolutePath()) + "\"";
            try {
                FFmpegSession es = executeTrackedFfmpeg(encCmd, clipOut);
                if (isPaused || isStopRequested) {
                    clipOut.delete();
                    return;
                }
                if (es == null || !ReturnCode.isSuccess(es.getReturnCode()) || !clipOut.exists() || clipOut.length() <= 0) {
                    clipOut.delete();
                    String swOrigIn = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
                    if (swOrigIn == null) return;
                    String swEncCmd = "-y -hide_banner -loglevel error -threads 0 -ss " + ssStr + " -t " + tStr
                            + " -i " + swOrigIn + scaleArg
                            + " -an -sn -c:v " + recipe.codec + " " + brArgs
                            + " \"" + escapeQuotes(clipOut.getAbsolutePath()) + "\"";
                    es = executeTrackedFfmpeg(swEncCmd, clipOut);
                    if (isPaused || isStopRequested) {
                        clipOut.delete();
                        return;
                    }
                    if (es == null || !ReturnCode.isSuccess(es.getReturnCode()) || !clipOut.exists() || clipOut.length() <= 0) {
                        clipOut.delete();
                        return;
                    }
                }
                totalBytes += clipOut.length();
                encCount++;
                if (refW <= 0 || refH <= 0) {
                    VideoProbeInfo cp = probeVideo(clipOut, clipOut.length());
                    if (cp != null && cp.width > 0 && cp.height > 0) {
                        refW = cp.width;
                        refH = cp.height;
                    } else if (srcW > 0 && srcH > 0) {
                        refW = srcW;
                        refH = srcH;
                    }
                }
                if (refW > 0 && refH > 0) {
                    String flt = "[0:v]fps=5,scale=" + refW + ":" + refH + ":flags=fast_bilinear,format=yuv420p,setsar=1,setpts=PTS-STARTPTS[ref];"
                            + "[1:v]fps=5,format=yuv420p,setsar=1,setpts=PTS-STARTPTS[dist];[ref][dist]ssim";
                    double last = -1.0;
                    for (int attempt = 0; attempt < 2 && last < 0.0; attempt++) {
                        if (isPaused || isStopRequested) break;
                        String ssimIn = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
                        if (ssimIn == null) break;
                        String hwDec = (attempt == 0) ? "-hwaccel mediacodec " : "";
                        String ssimCmd = "-hide_banner -loglevel info -threads 0 " + hwDec + "-ss " + ssStr + " -t " + tStr
                                + " -i " + ssimIn
                                + " " + hwDec + "-i \"" + escapeQuotes(clipOut.getAbsolutePath()) + "\""
                                + " -an -sn -lavfi \"" + flt + "\" -f null -";
                        FFmpegSession ss = FFmpegKit.execute(ssimCmd);
                        if (ss != null) {
                            String logs = ss.getAllLogsAsString();
                            if (logs != null && !logs.isEmpty()) {
                                Matcher m = SSIM_PATTERN.matcher(logs);
                                while (m.find()) {
                                    try {
                                        double v = Double.parseDouble(m.group(1));
                                        if (v >= 0.0 && v <= 1.0) last = v;
                                    } catch (Exception ignored) {
                                    }
                                }
                            }
                        }
                    }
                    if (last >= 0.0) {
                        ssimSum += last;
                        ssimCount++;
                    }
                }
            } catch (Exception ignored) {
                clipOut.delete();
                return;
            } finally {
                if (clipOut.exists()) clipOut.delete();
            }
        }
        if (encCount <= 0) return;
        double testedSec = encCount * clipSec;
        double videoMbPerMin = (totalBytes / 1048576.0) / (testedSec / 60.0);
        double audioMbPerMin = (audioBudgetBps * 60.0 / 8.0) / 1048576.0;
        recipe.projectedMbPerMin = videoMbPerMin + audioMbPerMin;
        recipe.avgSsim = ssimCount > 0 ? (ssimSum / ssimCount) : -1.0;
        recipe.ok = true;
    }

    private VideoRecipe selectBestRecipeViaPrecheck(
            File inputFile,
            Context appCtx,
            Uri safSourceUri,
            File outDir,
            long totalDurationMs,
            long audioBudgetBps,
            int srcW,
            int srcH,
            String primaryCodec,
            String backupHwCodec,
            int initialMaxRes,
            long initialBitrateBps,
            ProgressCallback reporter
    ) {
        double durSec = totalDurationMs / 1000.0;
        if (durSec < 45.0) return null;
        if (reporter != null) {
            reporter.onUpdate(0.02, "Testing...", true);
        }
        double clipSec = 2.0;
        double[] offsets = pickStratifiedRandomOffsetsSec(durSec, clipSec);

        VideoRecipe r1 = new VideoRecipe(primaryCodec, initialMaxRes, initialBitrateBps, false);
        evaluateVideoRecipeOnClips(r1, offsets, clipSec, inputFile, appCtx, safSourceUri, outDir, audioBudgetBps, srcW, srcH);
        if (isPaused || isStopRequested) return null;
        if (r1.ok && r1.projectedMbPerMin < VID_MINIHOG_MB_PER_MIN && (r1.avgSsim < 0.0 || r1.avgSsim >= VID_TARGET_SSIM)) {
            return r1;
        }

        List<VideoRecipe> tested = new ArrayList<>();
        if (r1.ok) tested.add(r1);

        long stepBitrate = initialBitrateBps;
        if (r1.ok && r1.projectedMbPerMin >= VID_MINIHOG_MB_PER_MIN) {
            stepBitrate = Math.max(MIN_VIDEO_BITRATE_BPS, Math.min((long) (initialBitrateBps * 0.78), Math.round(initialBitrateBps * (12.0 / r1.projectedMbPerMin))));
            int capRes = stepBitrate < 750_000L ? 854 : 1280;
            int r2Res = (initialMaxRes == 0 || initialMaxRes > capRes) ? capRes : initialMaxRes;
            VideoRecipe r2 = new VideoRecipe(primaryCodec, r2Res, stepBitrate, true);
            evaluateVideoRecipeOnClips(r2, offsets, clipSec, inputFile, appCtx, safSourceUri, outDir, audioBudgetBps, srcW, srcH);
            if (isPaused || isStopRequested) return null;
            if (r2.ok) {
                if (r2.projectedMbPerMin < VID_MINIHOG_MB_PER_MIN && (r2.avgSsim < 0.0 || r2.avgSsim >= VID_TARGET_SSIM)) {
                    return r2;
                }
                tested.add(r2);
            }
        } else if (r1.ok && r1.avgSsim >= 0.0 && r1.avgSsim < VID_TARGET_SSIM && (initialMaxRes == 0 || initialMaxRes > 1280)) {
            VideoRecipe r3 = new VideoRecipe(primaryCodec, 1280, initialBitrateBps, false);
            evaluateVideoRecipeOnClips(r3, offsets, clipSec, inputFile, appCtx, safSourceUri, outDir, audioBudgetBps, srcW, srcH);
            if (isPaused || isStopRequested) return null;
            if (r3.ok) {
                if (r3.projectedMbPerMin < VID_MINIHOG_MB_PER_MIN && (r3.avgSsim < 0.0 || r3.avgSsim >= VID_TARGET_SSIM)) {
                    return r3;
                }
                tested.add(r3);
            }
        }

        if (backupHwCodec != null && !backupHwCodec.equals(primaryCodec)) {
            int altRes = (initialMaxRes == 0 || initialMaxRes > 1280) ? 1280 : initialMaxRes;
            boolean altCbr = r1.ok && r1.projectedMbPerMin >= VID_MINIHOG_MB_PER_MIN;
            VideoRecipe r4 = new VideoRecipe(backupHwCodec, altRes, stepBitrate, altCbr);
            evaluateVideoRecipeOnClips(r4, offsets, clipSec, inputFile, appCtx, safSourceUri, outDir, audioBudgetBps, srcW, srcH);
            if (isPaused || isStopRequested) return null;
            if (r4.ok) {
                if (r4.projectedMbPerMin < VID_MINIHOG_MB_PER_MIN && (r4.avgSsim < 0.0 || r4.avgSsim >= VID_TARGET_SSIM)) {
                    return r4;
                }
                tested.add(r4);
            }
        }

        if (tested.isEmpty()) return null;
        // Prefer best under-15 MB/min recipe with SSIM >= 0.80; else lowest MB/min recipe
        VideoRecipe bestUnderCap = null;
        VideoRecipe lowestSize = tested.get(0);
        for (VideoRecipe cand : tested) {
            if (cand.projectedMbPerMin < lowestSize.projectedMbPerMin) lowestSize = cand;
            if (cand.projectedMbPerMin < VID_MINIHOG_MB_PER_MIN) {
                if (bestUnderCap == null || cand.avgSsim > bestUnderCap.avgSsim) {
                    bestUnderCap = cand;
                }
            }
        }
        return bestUnderCap != null ? bestUnderCap : lowestSize;
    }

    private String formatSpeedSuffix(double frac, long passStartMs, long totalDurationMs) {
        if (totalDurationMs <= 0 || passStartMs <= 0 || frac < 0.04) return "";
        long elapsedMs = System.currentTimeMillis() - passStartMs;
        if (elapsedMs < 2000L) return "";
        double spd = (frac * (double) totalDurationMs) / (double) elapsedMs;
        if (Double.isNaN(spd) || Double.isInfinite(spd) || spd <= 0.01 || spd > 200.0) return "";
        if (spd < 1.0) return String.format(Locale.US, " • %.2fx", spd);
        return String.format(Locale.US, " • %.1fx", spd);
    }

    /**
     * Instant container remux (-c:v copy) for non-MP4 videos already under 15 MB/min.
     * Copies streams cleanly into MP4 without re-encoding; returns null if container/codec is incompatible.
     */
    private File remuxVideoToMp4(
            File inputFile,
            Context appCtx,
            Uri safSourceUri,
            File outDir,
            long totalDurationMs,
            String fullMetaArg,
            String simpleMetaArg,
            String minTagArg,
            boolean preserveMeta,
            ProgressCallback reporter
    ) {
        if (totalDurationMs <= 0) return null;
        File tempRemux = new File(outDir, ".tmp_remux_" + System.currentTimeMillis() + ".mp4");
        String outQuoted = "\"" + escapeQuotes(tempRemux.getAbsolutePath()) + "\"";
        String[] audioModes = new String[]{"-c:a copy", "-c:a aac -b:a 128k"};
        String metaArg = preserveMeta ? fullMetaArg : minTagArg;
        boolean remuxOk = false;

        if (reporter != null) {
            reporter.onUpdate(0.15, "Already small (< 15 MB/min) — instant remux to MP4...", true);
        }

        for (int i = 0; i < audioModes.length && !remuxOk; i++) {
            if (isPaused || isStopRequested) {
                tempRemux.delete();
                return null;
            }
            tempRemux.delete();
            String inQ = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
            if (inQ == null) return null;
            String useMeta = (i == 0) ? metaArg : (preserveMeta ? simpleMetaArg : minTagArg);
            String cmd = "-y -hide_banner -loglevel error -fflags +genpts -i " + inQ
                    + useMeta + " -movflags +faststart -c:v copy " + audioModes[i] + " " + outQuoted;
            FFmpegSession s = executeTrackedFfmpeg(cmd, tempRemux);
            if (isPaused || isStopRequested) {
                tempRemux.delete();
                return null;
            }
            remuxOk = s != null && ReturnCode.isSuccess(s.getReturnCode()) && tempRemux.exists() && tempRemux.length() > 0;
        }
        if (!remuxOk) {
            tempRemux.delete();
            return null;
        }
        VideoProbeInfo rp = probeVideo(tempRemux, tempRemux.length());
        long rDur = rp != null ? rp.durationMs : 0L;
        long maxLossMs = Math.max(2000L, Math.round(totalDurationMs * 0.02));
        if (rDur <= 0 || (totalDurationMs - rDur) > maxLossMs) {
            tempRemux.delete();
            return null;
        }
        double rMbPerMin = computeVideoMbPerMin(tempRemux.length(), rDur, rp != null ? rp.realBitrateBps : 0L);
        if (rMbPerMin >= VID_MINIHOG_MB_PER_MIN) {
            tempRemux.delete();
            return null;
        }
        return tempRemux;
    }

    /**
     * Fast stream-copy tag splice after Media3 hardware transcode so original metadata and sc_converted=1 stay intact.
     * Falls back safely to the untagged Media3 output if splicing fails.
     */
    private File spliceMedia3Tags(File media3Out, File inputFile, Context appCtx, Uri safSourceUri, File outDir, boolean preserveMeta) {
        if (media3Out == null || !media3Out.exists() || media3Out.length() <= 0) return media3Out;
        File tagged = new File(outDir, ".tmp_m3tag_" + System.currentTimeMillis() + ".mp4");
        String m3Q = "\"" + escapeQuotes(media3Out.getAbsolutePath()) + "\"";
        String outQ = "\"" + escapeQuotes(tagged.getAbsolutePath()) + "\"";
        String cmd;
        if (preserveMeta) {
            String origQ = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
            if (origQ != null) {
                cmd = "-y -hide_banner -loglevel error -i " + m3Q + " -i " + origQ
                        + " -map 0 -map_metadata 1 -c copy -movflags +use_metadata_tags -metadata " + TAG_SC_CONVERTED + "=1 " + outQ;
            } else {
                cmd = "-y -hide_banner -loglevel error -i " + m3Q
                        + " -map 0 -c copy -movflags +use_metadata_tags -metadata " + TAG_SC_CONVERTED + "=1 " + outQ;
            }
        } else {
            cmd = "-y -hide_banner -loglevel error -i " + m3Q
                    + " -map 0 -c copy -movflags +use_metadata_tags -metadata " + TAG_SC_CONVERTED + "=1 " + outQ;
        }
        FFmpegSession s = executeTrackedFfmpeg(cmd, tagged);
        if (s != null && ReturnCode.isSuccess(s.getReturnCode()) && tagged.exists() && tagged.length() > 0) {
            media3Out.delete();
            return tagged;
        }
        tagged.delete();
        if (preserveMeta) {
            // Fallback: still stamp sc_converted=1 even if source metadata copy failed
            String minCmd = "-y -hide_banner -loglevel error -i " + m3Q
                    + " -map 0 -c copy -movflags +use_metadata_tags -metadata " + TAG_SC_CONVERTED + "=1 " + outQ;
            FFmpegSession s2 = executeTrackedFfmpeg(minCmd, tagged);
            if (s2 != null && ReturnCode.isSuccess(s2.getReturnCode()) && tagged.exists() && tagged.length() > 0) {
                media3Out.delete();
                return tagged;
            }
            tagged.delete();
        }
        return media3Out;
    }

    private File compressVideoWithGuard(
            File inputFile,
            Context appCtx,
            Uri safSourceUri,
            long originalSize,
            File outDir,
            String baseName,
            String origExt,
            String origName,
            int currentFileNum,
            int totalFiles,
            File logDir,
            Preset preset,
            boolean preserveMeta,
            long origLastModifiedMs,
            VideoProbeInfo preProbe,
            boolean[] outTruncated,
            boolean[] outKeptOriginal,
            String[] outMethod,
            String[] outNotice,
            long[] outEncodeMs,
            ProgressCallback reporter,
            NoticeCallback noticeCallback
    ) {
        if (inputFile == null && (safSourceUri == null || appCtx == null)) {
            appendErrorLog(logDir, origName, "No readable source path or SAF URI for video compression.");
            return null;
        }
        VideoProbeInfo probe = preProbe != null
                ? preProbe
                : (safSourceUri != null ? probeVideoFromSaf(appCtx, safSourceUri, originalSize) : probeVideo(inputFile, originalSize));
        long totalDurationMs = probe != null ? probe.durationMs : 0L;
        long sourceVideoBitrate = probe != null ? probe.realBitrateBps : 0L;

        long targetBitrate = Math.max(MIN_VIDEO_BITRATE_BPS, preset.videoBitrateKbps * 1000L);
        if (sourceVideoBitrate > 0 && sourceVideoBitrate <= targetBitrate) {
            targetBitrate = Math.max(MIN_VIDEO_BITRATE_BPS, (long) (sourceVideoBitrate * 0.75));
        }

        // Strict non-hog / non-minihog ceiling (< 15.0 MB/min total = video + audio + container overhead)
        boolean forceAacForBudget = probe != null && probe.hasAudio
                && AUDIO_COPY.equals(preset.audioMode)
                && (probe.audioBitrateBps <= 0 || probe.audioBitrateBps > 192_000L);
        long safeTotalBps = (long) Math.floor((VID_SAFE_TARGET_MB_PER_MIN * 1048576.0 * 8.0) / 60.0);
        long audioBudgetBps = (probe != null && probe.hasAudio)
                ? ((forceAacForBudget || AUDIO_AAC.equals(preset.audioMode)) ? 144_000L : (Math.min(192_000L, probe.audioBitrateBps) + 24_000L))
                : 24_000L;
        long maxNonHogVideoBps = Math.max(MIN_VIDEO_BITRATE_BPS, safeTotalBps - audioBudgetBps);
        if (targetBitrate > maxNonHogVideoBps) {
            if (reporter != null) {
                reporter.onUpdate(0.02, "Capping bitrate to " + (maxNonHogVideoBps / 1000L) + "k to keep output below 15 MB/min...", false);
            }
            targetBitrate = maxNonHogVideoBps;
        }

        long maxrateBps = Math.max(targetBitrate + 120_000L, Math.round(targetBitrate * 1.12));
        long bufsizeBps = Math.max(targetBitrate * 2L, maxrateBps * 2L);
        String bitrateArg = (targetBitrate / 1000L) + "k";
        String rateControlArgs = "-b:v " + bitrateArg + " -maxrate " + (maxrateBps / 1000L) + "k -bufsize " + (bufsizeBps / 1000L) + "k";
        String cbrRateControlArgs = "-bitrate_mode cbr " + rateControlArgs;
        String primaryCodec = CODEC_H264.equals(preset.videoCodec) ? CODEC_H264 : CODEC_HEVC;
        String backupHwCodec = CODEC_HEVC.equals(primaryCodec) ? CODEC_H264 : CODEC_HEVC;
        int srcW = probe != null ? probe.width : 0;
        int srcH = probe != null ? probe.height : 0;
        double srcFps = probe != null ? probe.fps : 0.0;
        int configuredLongEdge = videoMaxResToLongEdge(preset.videoMaxRes);
        int effectiveMaxRes = computeSmartMaxRes(configuredLongEdge, srcW, srcH, srcFps, targetBitrate);
        if (effectiveMaxRes > 0 && (configuredLongEdge == 0 || effectiveMaxRes < configuredLongEdge) && reporter != null) {
            String capLbl = effectiveMaxRes <= 854 ? "480p" : (effectiveMaxRes <= 1280 ? "720p" : "1080p");
            reporter.onUpdate(0.02, "Smart downscale to " + capLbl + " for sharper quality under 15 MB/min...", false);
        }
        String scaleArg = buildScaleFilter(effectiveMaxRes, srcW, srcH);
        String audioArg = (forceAacForBudget || AUDIO_AAC.equals(preset.audioMode)) ? "-c:a aac -b:a 128k" : "-c:a copy";
        String fullMetaArg = preserveMeta
                ? " -map_metadata 0 -map_chapters 0 -movflags +use_metadata_tags -metadata " + TAG_SC_CONVERTED + "=1"
                : " -movflags +use_metadata_tags -metadata " + TAG_SC_CONVERTED + "=1";
        String simpleMetaArg = " -map_metadata 0 -movflags +use_metadata_tags -metadata " + TAG_SC_CONVERTED + "=1";
        String minTagArg = " -movflags +use_metadata_tags -metadata " + TAG_SC_CONVERTED + "=1";

        // Instant container remux (-c:v copy) if video is already small (< 15 MB/min) and just needs an MP4 container
        double origMbPerMinEarly = totalDurationMs > 0 ? computeVideoMbPerMin(originalSize, totalDurationMs, sourceVideoBitrate) : 0.0;
        if (totalDurationMs > 0 && origMbPerMinEarly > 0.0 && origMbPerMinEarly < VID_MINIHOG_MB_PER_MIN
                && origExt != null && !origExt.isEmpty() && !".mp4".equalsIgnoreCase(origExt)) {
            long remuxStartMs = System.currentTimeMillis();
            File remuxed = remuxVideoToMp4(inputFile, appCtx, safSourceUri, outDir, totalDurationMs,
                    fullMetaArg, simpleMetaArg, minTagArg, preserveMeta, reporter);
            long remuxDurMs = Math.max(1L, System.currentTimeMillis() - remuxStartMs);
            if (isPaused || isStopRequested) {
                if (remuxed != null) remuxed.delete();
                return null;
            }
            if (remuxed != null && remuxed.exists() && remuxed.length() > 0) {
                File finalRemux = getUniqueOutputFile(outDir, baseName, ".mp4");
                if (moveOrCopyFile(remuxed, finalRemux)) {
                    if (preserveMeta && origLastModifiedMs > 0) {
                        applyFileTimestamp(finalRemux, origLastModifiedMs);
                    }
                    if (reporter != null) {
                        reporter.onUpdate(1.0, String.format(Locale.US, "Instant remuxed to MP4 (%.1f MB/min, zero quality loss)", origMbPerMinEarly), false);
                    }
                    if (outMethod != null && outMethod.length > 0) {
                        outMethod[0] = "Instant Remux (MP4)";
                    }
                    if (outEncodeMs != null && outEncodeMs.length > 0) {
                        outEncodeMs[0] = remuxDurMs;
                    }
                    return finalRemux;
                }
                remuxed.delete();
            }
        }

        boolean useCbrOnPass1 = false;
        boolean m3BloatedRetry = false;
        VideoProbeInfo m3CachedProbe = null;

        File tempMp4 = new File(outDir, ".tmp_vid_" + System.currentTimeMillis() + ".mp4");
        String outQuoted = "\"" + escapeQuotes(tempMp4.getAbsolutePath()) + "\"";

        long lastBadBytes = 0L;
        double lastBadMbPerMin = 0.0;
        String lastCodecTried = primaryCodec;
        boolean ok = false;
        double outMbPerMin = 0.0;
        boolean bloated = false;
        FFmpegSession session = null;
        final double[] maxVidFrac = new double[]{0.02};
        final String[] activeEngineLabel = new String[]{""};
        final long[] passTimerStartMs = new long[]{System.currentTimeMillis()};
        long winningEncodeMs = 0L;
        final long finalDurationForSpeed = totalDurationMs;
        String codecShort = CODEC_H264.equals(primaryCodec) ? "H.264" : "HEVC";
        String backupShort = CODEC_H264.equals(backupHwCodec) ? "H.264" : "HEVC";

        // Primary fast path: run Media3 Transformer zero-copy hardware pipeline directly (skipping pre-flight test);
        // mandatory post-encode duration, < 15 MB/min, and SSIM checks always run afterward.
        boolean tryMedia3 = Media3VideoEngine.isEligibleForMedia3(
                origExt, probe != null ? probe.videoCodec : "", srcW, srcH, totalDurationMs);
        if (tryMedia3) {
            boolean isSmallAacSource = probe != null && probe.hasAudio
                    && probe.audioCodec != null && probe.audioCodec.contains("aac")
                    && probe.audioBitrateBps > 0 && probe.audioBitrateBps <= 192_000L;
            boolean forceAacForM3 = (probe == null || probe.hasAudio) && !isSmallAacSource && (forceAacForBudget || AUDIO_AAC.equals(preset.audioMode));
            long m3TotalEncodeMs = 0L;
            long m3TryBitrate = targetBitrate;
            int m3TryMaxRes = effectiveMaxRes;
            String m3LastAttempt = "";
            int m3LastReqKbps = 0;

            for (int m3Pass = 0; m3Pass < 2; m3Pass++) {
                boolean isTightPass = (m3Pass == 1);
                activeEngineLabel[0] = isTightPass ? "Media3 GPU (tight)" : "Media3 GPU";
                maxVidFrac[0] = 0.02;
                long m3StartMs = System.currentTimeMillis();
                passTimerStartMs[0] = m3StartMs;
                if (reporter != null) {
                    String msg = isTightPass
                            ? "Compressing video " + currentFileNum + " of " + totalFiles + " (2%) • " + activeEngineLabel[0]
                            : "Compressing video " + currentFileNum + " of " + totalFiles + " (2%) • " + activeEngineLabel[0];
                    reporter.onUpdate(0.02, msg, false);
                }
                Media3VideoEngine.Result m3Res = Media3VideoEngine.transcode(
                        appCtx,
                        inputFile,
                        safSourceUri,
                        tempMp4,
                        primaryCodec,
                        m3TryMaxRes,
                        m3TryBitrate,
                        useCbrOnPass1,
                        forceAacForM3,
                        srcW,
                        srcH,
                        isTightPass,
                        frac -> {
                            if (reporter == null) return;
                            double clamped = Math.max(maxVidFrac[0], Math.min(0.98, frac));
                            maxVidFrac[0] = clamped;
                            int pct = (int) Math.round(clamped * 100.0);
                            String spdTxt = formatSpeedSuffix(clamped, passTimerStartMs[0], finalDurationForSpeed);
                            reporter.onUpdate(clamped, "Compressing video " + currentFileNum + " of " + totalFiles + " (" + pct + "%) • " + activeEngineLabel[0] + spdTxt, false);
                        },
                        () -> isPaused || isStopRequested
                );
                m3TotalEncodeMs += Math.max(1L, System.currentTimeMillis() - m3StartMs);
                m3LastAttempt = (m3Res.attemptUsed != null && !m3Res.attemptUsed.isEmpty()) ? m3Res.attemptUsed : "";
                m3LastReqKbps = m3Res.requestedBitrateBps > 0 ? (m3Res.requestedBitrateBps / 1000) : (int) (m3TryBitrate / 1000L);
                if (m3Res.cancelled || isPaused || isStopRequested) {
                    tempMp4.delete();
                    return null;
                }
                if (m3Res.ok && tempMp4.exists() && tempMp4.length() > 0) {
                    File taggedM3 = spliceMedia3Tags(tempMp4, inputFile, appCtx, safSourceUri, outDir, preserveMeta);
                    if (taggedM3 != null && taggedM3 != tempMp4) {
                        if (!moveOrCopyFile(taggedM3, tempMp4)) {
                            taggedM3.delete();
                        }
                    }
                    VideoProbeInfo m3Probe = probeVideo(tempMp4, tempMp4.length());
                    long m3DurMs = m3Probe != null ? m3Probe.durationMs : 0L;
                    long maxLossMs = Math.max(2000L, Math.round(totalDurationMs * 0.02));
                    boolean m3Trunc = (totalDurationMs > 0 && (m3DurMs <= 0 || (totalDurationMs - m3DurMs) > maxLossMs));
                    double m3MbPerMin = (!m3Trunc && m3DurMs > 0) ? computeVideoMbPerMin(tempMp4.length(), m3DurMs, m3Probe != null ? m3Probe.realBitrateBps : 0L) : 0.0;
                    boolean m3Bloated = (originalSize > 0 && tempMp4.length() >= originalSize) || (m3DurMs > 0 && m3MbPerMin >= VID_MINIHOG_MB_PER_MIN);
                    if (!m3Trunc && !m3Bloated) {
                        ok = true;
                        m3CachedProbe = m3Probe;
                        outMbPerMin = m3MbPerMin;
                        bloated = false;
                        lastCodecTried = primaryCodec;
                        winningEncodeMs = m3TotalEncodeMs;
                        if (outMethod != null && outMethod.length > 0) {
                            outMethod[0] = isTightPass ? "Media3 GPU (tight)" : "Media3 GPU";
                        }
                        if (outEncodeMs != null && outEncodeMs.length > 0) {
                            outEncodeMs[0] = winningEncodeMs;
                        }
                        break;
                    }

                    m3BloatedRetry = m3Bloated;
                    double m3BySize = m3DurMs > 0 ? (tempMp4.length() / 1048576.0) / ((m3DurMs / 1000.0) / 60.0) : 0.0;
                    double m3ByHdr = (m3Probe != null && m3Probe.streamBitrateBps > 0) ? ((m3Probe.streamBitrateBps * 60.0 / 8.0) / 1048576.0) : 0.0;
                    if (m3Bloated) {
                        lastBadBytes = tempMp4.length();
                        lastBadMbPerMin = m3MbPerMin;
                        long scaledTight = m3MbPerMin > 0.0
                                ? Math.round(m3TryBitrate * (10.5 / m3MbPerMin))
                                : (long) (m3TryBitrate * 0.72);
                        long nextBitrate = Math.max(MIN_VIDEO_BITRATE_BPS, Math.min((long) (m3TryBitrate * 0.72), scaledTight));
                        int nextMaxRes = nextBitrate < 750_000L ? 854 : 1280;
                        if (m3Pass == 0 && !m3Trunc) {
                            // Try one tighter Media3 GPU pass (720p/480p + proportional CBR cap) before falling back to FFmpeg.
                            m3TryBitrate = nextBitrate;
                            if (m3TryMaxRes == 0 || m3TryMaxRes > nextMaxRes) {
                                m3TryMaxRes = nextMaxRes;
                            }
                            tempMp4.delete();
                            if (reporter != null) {
                                reporter.onUpdate(0.02, String.format(Locale.US, "Media3 output was %.1f MB/min — retrying tighter Media3 pass (%dk)...", m3MbPerMin, m3TryBitrate / 1000L), false);
                            }
                            continue;
                        }
                        if (m3MbPerMin >= VID_MINIHOG_MB_PER_MIN || (originalSize > 0 && tempMp4.length() >= originalSize)) {
                            targetBitrate = nextBitrate;
                            maxrateBps = Math.max(targetBitrate + 100_000L, Math.round(targetBitrate * 1.1));
                            bufsizeBps = Math.max(targetBitrate * 2L, maxrateBps * 2L);
                            bitrateArg = (targetBitrate / 1000L) + "k";
                            rateControlArgs = "-b:v " + bitrateArg + " -maxrate " + (maxrateBps / 1000L) + "k -bufsize " + (bufsizeBps / 1000L) + "k";
                            cbrRateControlArgs = "-bitrate_mode cbr " + rateControlArgs;
                            useCbrOnPass1 = true;
                            if (effectiveMaxRes == 0 || effectiveMaxRes > nextMaxRes) {
                                effectiveMaxRes = nextMaxRes;
                                scaleArg = buildScaleFilter(effectiveMaxRes, srcW, srcH);
                            }
                        }
                    }
                    String attTag = m3LastAttempt.isEmpty() ? "" : (" [" + m3LastAttempt + "]");
                    String m3Reason = m3Trunc
                            ? ("Media3 → FFmpeg" + attTag + ": output was truncated (missing frames/duration)")
                            : String.format(Locale.US, "Media3 → FFmpeg%s: %.1f MB/min (file %.2f MB, size %.1f / hdr %.1f, req %dk) — retrying tighter cap",
                                    attTag, m3MbPerMin, tempMp4.length() / 1048576.0, m3BySize, m3ByHdr, m3LastReqKbps);
                    appendErrorLog(logDir, origName, m3Reason);
                    if (outNotice != null && outNotice.length > 0) {
                        outNotice[0] = m3Reason;
                    }
                    if (noticeCallback != null) {
                        noticeCallback.onNotice(m3Reason);
                    }
                    tempMp4.delete();
                    maxVidFrac[0] = 0.02;
                    if (reporter != null) {
                        reporter.onUpdate(0.02, "Media3 output needs tighter cap — falling back to FFmpeg...", false);
                    }
                    break;
                } else {
                    String rawErr = (m3Res.error != null && !m3Res.error.trim().isEmpty())
                            ? m3Res.error.trim().replace('\r', ' ').replace('\n', ' ')
                            : "unsupported format or hardware encoder error";
                    if (rawErr.length() > 220) {
                        rawErr = rawErr.substring(0, 217) + "...";
                    }
                    String attTag = m3LastAttempt.isEmpty() ? "" : (" [" + m3LastAttempt + "]");
                    String m3SkipReason = "Media3 → FFmpeg" + attTag + ": " + rawErr;
                    appendErrorLog(logDir, origName, m3SkipReason);
                    if (outNotice != null && outNotice.length > 0) {
                        outNotice[0] = m3SkipReason;
                    }
                    if (noticeCallback != null) {
                        noticeCallback.onNotice(m3SkipReason);
                    }
                    tempMp4.delete();
                    maxVidFrac[0] = 0.02;
                    if (reporter != null) {
                        reporter.onUpdate(0.02, "Media3 unavailable for this clip — falling back to FFmpeg...", false);
                    }
                    break;
                }
            }
        }

        final long finalDuration = totalDurationMs;
        if (!ok) {
            m3CachedProbe = null;
            // Only run pre-flight testing on the FFmpeg path (skipped before Media3 GPU for maximum speed).
            if (totalDurationMs >= 45_000L && !m3BloatedRetry) {
                VideoRecipe picked = selectBestRecipeViaPrecheck(
                        inputFile, appCtx, safSourceUri, outDir, totalDurationMs, audioBudgetBps,
                        srcW, srcH, primaryCodec, backupHwCodec, effectiveMaxRes, targetBitrate, reporter
                );
                if (isPaused || isStopRequested) {
                    return null;
                }
                if (picked != null && picked.ok) {
                    primaryCodec = picked.codec;
                    backupHwCodec = CODEC_HEVC.equals(primaryCodec) ? CODEC_H264 : CODEC_HEVC;
                    lastCodecTried = primaryCodec;
                    effectiveMaxRes = picked.maxRes;
                    scaleArg = buildScaleFilter(effectiveMaxRes, srcW, srcH);
                    targetBitrate = picked.bitrateBps;
                    maxrateBps = Math.max(targetBitrate + 100_000L, Math.round(targetBitrate * 1.12));
                    bufsizeBps = Math.max(targetBitrate * 2L, maxrateBps * 2L);
                    bitrateArg = (targetBitrate / 1000L) + "k";
                    rateControlArgs = "-b:v " + bitrateArg + " -maxrate " + (maxrateBps / 1000L) + "k -bufsize " + (bufsizeBps / 1000L) + "k";
                    cbrRateControlArgs = "-bitrate_mode cbr " + rateControlArgs;
                    useCbrOnPass1 = picked.useCbr;
                    if (reporter != null) {
                        String resLbl = effectiveMaxRes <= 0 ? "Original" : (effectiveMaxRes <= 854 ? "480p" : (effectiveMaxRes <= 1280 ? "720p" : "1080p"));
                        String ssimLbl = picked.avgSsim >= 0.0 ? String.format(Locale.US, ", SSIM %.2f", picked.avgSsim) : "";
                        reporter.onUpdate(0.02, String.format(Locale.US,
                                "Picked %s %s (est. %.1f MB/min%s) — encoding once...",
                                resLbl, bitrateArg, picked.projectedMbPerMin, ssimLbl), false);
                    }
                }
            }
            codecShort = CODEC_H264.equals(primaryCodec) ? "H.264" : "HEVC";
            backupShort = CODEC_H264.equals(backupHwCodec) ? "H.264" : "HEVC";

            FFmpegKitConfig.enableStatisticsCallback(statistics -> {
                if (reporter == null) return;
                String eng = activeEngineLabel[0].isEmpty() ? "FFmpeg" : activeEngineLabel[0];
                if (finalDuration > 0) {
                    double frac = ((double) statistics.getTime()) / (double) finalDuration;
                    if (frac < maxVidFrac[0]) frac = maxVidFrac[0];
                    if (frac > 0.98) frac = 0.98;
                    maxVidFrac[0] = frac;
                    int pct = (int) Math.round(frac * 100.0);
                    String spdTxt = formatSpeedSuffix(frac, passTimerStartMs[0], finalDuration);
                    reporter.onUpdate(frac, "Compressing video " + currentFileNum + " of " + totalFiles + " (" + pct + "%) • " + eng + spdTxt, false);
                } else {
                    reporter.onUpdate(0.5, "Compressing video " + currentFileNum + " of " + totalFiles + " • " + eng, true);
                }
            });

            String pass1In = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
            if (pass1In == null) {
                FFmpegKitConfig.enableStatisticsCallback(null);
                appendErrorLog(logDir, origName, "Could not open video input descriptor.");
                return null;
            }

            // Pass 1: best-effort hardware decode (-hwaccel mediacodec) + winning recipe + strict non-hog cap
            activeEngineLabel[0] = "FFmpeg HW " + codecShort;
            passTimerStartMs[0] = System.currentTimeMillis();
            String pass1RcArgs = useCbrOnPass1 ? cbrRateControlArgs : rateControlArgs;
            String basePrefix = "-y -hide_banner -loglevel error -hwaccel mediacodec -fflags +genpts -i " + pass1In + scaleArg;
            session = executeTrackedFfmpeg(basePrefix + fullMetaArg + " -c:v " + primaryCodec + " " + pass1RcArgs + " " + audioArg + " " + outQuoted, tempMp4);
            if (isPaused || isStopRequested) {
                tempMp4.delete();
                FFmpegKitConfig.enableStatisticsCallback(null);
                return null;
            }
            ok = session != null && ReturnCode.isSuccess(session.getReturnCode()) && tempMp4.exists() && tempMp4.length() > 0;
            if (ok) {
                winningEncodeMs = Math.max(1L, System.currentTimeMillis() - passTimerStartMs[0]);
            }

            // Pass 1b: retry with software decode if hardware decode didn't support this file
            if (!ok) {
                tempMp4.delete();
                maxVidFrac[0] = 0.02;
                activeEngineLabel[0] = "FFmpeg CPU dec " + codecShort;
                passTimerStartMs[0] = System.currentTimeMillis();
                String swDecIn = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
                if (swDecIn != null) {
                    basePrefix = "-y -hide_banner -loglevel error -fflags +genpts -i " + swDecIn + scaleArg;
                    session = executeTrackedFfmpeg(basePrefix + fullMetaArg + " -c:v " + primaryCodec + " " + pass1RcArgs + " " + audioArg + " " + outQuoted, tempMp4);
                    if (isPaused || isStopRequested) {
                        tempMp4.delete();
                        FFmpegKitConfig.enableStatisticsCallback(null);
                        return null;
                    }
                    ok = session != null && ReturnCode.isSuccess(session.getReturnCode()) && tempMp4.exists() && tempMp4.length() > 0;
                    if (ok) {
                        winningEncodeMs = Math.max(1L, System.currentTimeMillis() - passTimerStartMs[0]);
                    }
                }
            }

            outMbPerMin = ok && totalDurationMs > 0 ? computeVideoMbPerMin(tempMp4.length(), totalDurationMs, 0L) : 0.0;
            bloated = ok && ((originalSize > 0 && tempMp4.length() >= originalSize) || (totalDurationMs > 0 && outMbPerMin >= VID_MINIHOG_MB_PER_MIN));
            if (bloated) {
                lastBadBytes = tempMp4.length();
                lastBadMbPerMin = outMbPerMin;
                if (outMbPerMin >= VID_MINIHOG_MB_PER_MIN) {
                    targetBitrate = Math.max(MIN_VIDEO_BITRATE_BPS, Math.min((long) (targetBitrate * 0.78), Math.round(targetBitrate * (12.0 / outMbPerMin))));
                    maxrateBps = Math.max(targetBitrate + 100_000L, Math.round(targetBitrate * 1.1));
                    bufsizeBps = Math.max(targetBitrate * 2L, maxrateBps * 2L);
                    bitrateArg = (targetBitrate / 1000L) + "k";
                    rateControlArgs = "-b:v " + bitrateArg + " -maxrate " + (maxrateBps / 1000L) + "k -bufsize " + (bufsizeBps / 1000L) + "k";
                    cbrRateControlArgs = "-bitrate_mode cbr " + rateControlArgs;
                    int retryMaxRes = targetBitrate < 750_000L ? 854 : 1280;
                    if (effectiveMaxRes == 0 || effectiveMaxRes > retryMaxRes) {
                        effectiveMaxRes = retryMaxRes;
                        scaleArg = buildScaleFilter(effectiveMaxRes, srcW, srcH);
                    }
                }
            }
        }
        String basePrefix = "";

        // Pass 1c: explicit even-dimension + yuv420p retry if primary CPU-decode failed (fixes legacy msvideo1/pal8/rgb & odd-sized AVIs)
        if (!ok) {
            tempMp4.delete();
            maxVidFrac[0] = 0.02;
            activeEngineLabel[0] = "FFmpeg safe " + codecShort;
            passTimerStartMs[0] = System.currentTimeMillis();
            String safeIn = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
            if (safeIn != null) {
                String safeScale = buildSafeEvenScaleFilter(effectiveMaxRes, srcW, srcH);
                basePrefix = "-y -hide_banner -loglevel error -fflags +genpts -i " + safeIn + safeScale;
                session = executeTrackedFfmpeg(basePrefix + fullMetaArg + " -c:v " + primaryCodec + " " + rateControlArgs + " " + audioArg + " " + outQuoted, tempMp4);
                if (isPaused || isStopRequested) {
                    tempMp4.delete();
                    FFmpegKitConfig.enableStatisticsCallback(null);
                    return null;
                }
                ok = session != null && ReturnCode.isSuccess(session.getReturnCode()) && tempMp4.exists() && tempMp4.length() > 0;
                if (ok) {
                    winningEncodeMs = Math.max(1L, System.currentTimeMillis() - passTimerStartMs[0]);
                }
                outMbPerMin = ok && totalDurationMs > 0 ? computeVideoMbPerMin(tempMp4.length(), totalDurationMs, 0L) : 0.0;
                bloated = ok && ((originalSize > 0 && tempMp4.length() >= originalSize) || (totalDurationMs > 0 && outMbPerMin >= VID_MINIHOG_MB_PER_MIN));
                if (bloated) {
                    lastBadBytes = tempMp4.length();
                    lastBadMbPerMin = outMbPerMin;
                }
            }
        }

        // Pass 2: audio compatibility retry if copy failed
        if ((!ok) && !forceAacForBudget && AUDIO_COPY.equals(preset.audioMode)) {
            tempMp4.delete();
            maxVidFrac[0] = 0.02;
            activeEngineLabel[0] = "FFmpeg CPU dec " + codecShort;
            passTimerStartMs[0] = System.currentTimeMillis();
            String pIn = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
            if (pIn != null) {
                basePrefix = "-y -hide_banner -loglevel error -fflags +genpts -i " + pIn + scaleArg;
                session = executeTrackedFfmpeg(basePrefix + fullMetaArg + " -c:v " + primaryCodec + " " + rateControlArgs + " -c:a aac -b:a 128k " + outQuoted, tempMp4);
                if (isPaused || isStopRequested) {
                    tempMp4.delete();
                    FFmpegKitConfig.enableStatisticsCallback(null);
                    return null;
                }
                ok = session != null && ReturnCode.isSuccess(session.getReturnCode()) && tempMp4.exists() && tempMp4.length() > 0;
                if (ok) {
                    winningEncodeMs = Math.max(1L, System.currentTimeMillis() - passTimerStartMs[0]);
                }
                outMbPerMin = ok && totalDurationMs > 0 ? computeVideoMbPerMin(tempMp4.length(), totalDurationMs, 0L) : 0.0;
                bloated = ok && ((originalSize > 0 && tempMp4.length() >= originalSize) || (totalDurationMs > 0 && outMbPerMin >= VID_MINIHOG_MB_PER_MIN));
                if (bloated) {
                    lastBadBytes = tempMp4.length();
                    lastBadMbPerMin = outMbPerMin;
                }
            }
        }

        // Pass 3: simpler tag copy retry (-map_metadata 0) when previous pass failed
        if ((!ok) && preserveMeta) {
            tempMp4.delete();
            maxVidFrac[0] = 0.02;
            String pIn = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
            if (pIn != null) {
                passTimerStartMs[0] = System.currentTimeMillis();
                basePrefix = "-y -hide_banner -loglevel error -fflags +genpts -i " + pIn + scaleArg;
                session = executeTrackedFfmpeg(basePrefix + simpleMetaArg + " -c:v " + primaryCodec + " " + rateControlArgs + " -c:a aac -b:a 128k " + outQuoted, tempMp4);
                if (isPaused || isStopRequested) {
                    tempMp4.delete();
                    FFmpegKitConfig.enableStatisticsCallback(null);
                    return null;
                }
                ok = session != null && ReturnCode.isSuccess(session.getReturnCode()) && tempMp4.exists() && tempMp4.length() > 0;
                if (ok) {
                    winningEncodeMs = Math.max(1L, System.currentTimeMillis() - passTimerStartMs[0]);
                }
                outMbPerMin = ok && totalDurationMs > 0 ? computeVideoMbPerMin(tempMp4.length(), totalDurationMs, 0L) : 0.0;
                bloated = ok && ((originalSize > 0 && tempMp4.length() >= originalSize) || (totalDurationMs > 0 && outMbPerMin >= VID_MINIHOG_MB_PER_MIN));
                if (bloated) {
                    lastBadBytes = tempMp4.length();
                    lastBadMbPerMin = outMbPerMin;
                }
            }
        }

        // Pass 4: strict CBR retry if primary hardware encoder exceeded 15 MB/min or original size
        if (bloated) {
            tempMp4.delete();
            maxVidFrac[0] = 0.02;
            activeEngineLabel[0] = "FFmpeg CBR " + codecShort;
            passTimerStartMs[0] = System.currentTimeMillis();
            if (reporter != null) {
                reporter.onUpdate(0.02, "Output too large (" + String.format(Locale.US, "%.1f MB/min", lastBadMbPerMin) + ") — retrying strict CBR " + bitrateArg + "...", false);
            }
            String pIn = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
            if (pIn != null) {
                basePrefix = "-y -hide_banner -loglevel error -fflags +genpts -i " + pIn + scaleArg;
                session = executeTrackedFfmpeg(basePrefix + (preserveMeta ? simpleMetaArg : minTagArg) + " -c:v " + primaryCodec + " " + cbrRateControlArgs + " -c:a aac -b:a 128k " + outQuoted, tempMp4);
                if (isPaused || isStopRequested) {
                    tempMp4.delete();
                    FFmpegKitConfig.enableStatisticsCallback(null);
                    return null;
                }
                ok = session != null && ReturnCode.isSuccess(session.getReturnCode()) && tempMp4.exists() && tempMp4.length() > 0;
                if (ok) {
                    winningEncodeMs = Math.max(1L, System.currentTimeMillis() - passTimerStartMs[0]);
                }
                outMbPerMin = ok && totalDurationMs > 0 ? computeVideoMbPerMin(tempMp4.length(), totalDurationMs, 0L) : 0.0;
                bloated = ok && ((originalSize > 0 && tempMp4.length() >= originalSize) || (totalDurationMs > 0 && outMbPerMin >= VID_MINIHOG_MB_PER_MIN));
                if (bloated) {
                    lastBadBytes = tempMp4.length();
                    lastBadMbPerMin = outMbPerMin;
                }
            }
        }

        // Pass 5: backup hardware encoder (HEVC <-> H.264) if failed or still >= 15 MB/min / original size
        if (!ok || bloated) {
            tempMp4.delete();
            maxVidFrac[0] = 0.02;
            lastCodecTried = backupHwCodec;
            activeEngineLabel[0] = "FFmpeg " + backupShort + " HW";
            passTimerStartMs[0] = System.currentTimeMillis();
            if (reporter != null) {
                reporter.onUpdate(0.02, "Trying backup " + backupShort + " hardware encoder (" + bitrateArg + ")...", false);
            }
            String pIn = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
            if (pIn != null) {
                basePrefix = "-y -hide_banner -loglevel error -fflags +genpts -i " + pIn + scaleArg;
                session = executeTrackedFfmpeg(basePrefix + (preserveMeta ? simpleMetaArg : minTagArg) + " -c:v " + backupHwCodec + " " + rateControlArgs + " -c:a aac -b:a 128k " + outQuoted, tempMp4);
                if (isPaused || isStopRequested) {
                    tempMp4.delete();
                    FFmpegKitConfig.enableStatisticsCallback(null);
                    return null;
                }
                ok = session != null && ReturnCode.isSuccess(session.getReturnCode()) && tempMp4.exists() && tempMp4.length() > 0;
                if (ok) {
                    winningEncodeMs = Math.max(1L, System.currentTimeMillis() - passTimerStartMs[0]);
                }
                outMbPerMin = ok && totalDurationMs > 0 ? computeVideoMbPerMin(tempMp4.length(), totalDurationMs, 0L) : 0.0;
                bloated = ok && ((originalSize > 0 && tempMp4.length() >= originalSize) || (totalDurationMs > 0 && outMbPerMin >= VID_MINIHOG_MB_PER_MIN));
                if (bloated) {
                    lastBadBytes = tempMp4.length();
                    lastBadMbPerMin = outMbPerMin;
                }
            }
        }

        // Pass 6: constrained software mpeg4 (yuv420p + maxrate/bufsize) if hardware failed or still >= 15 MB/min
        if (!ok || bloated) {
            tempMp4.delete();
            maxVidFrac[0] = 0.02;
            lastCodecTried = CODEC_MPEG4_FALLBACK;
            activeEngineLabel[0] = "FFmpeg SW mpeg4";
            passTimerStartMs[0] = System.currentTimeMillis();
            long swBitrate = Math.max(MIN_VIDEO_BITRATE_BPS, Math.min(targetBitrate, 1_500_000L));
            String swRateArgs = "-b:v " + (swBitrate / 1000L) + "k -maxrate " + ((swBitrate * 11L / 10L) / 1000L) + "k -bufsize " + ((swBitrate * 2L) / 1000L) + "k";
            int swMaxRes = (effectiveMaxRes > 0 && effectiveMaxRes <= 1280) ? effectiveMaxRes : 1280;
            String swScale = buildSafeEvenScaleFilter(swMaxRes, srcW, srcH);
            if (reporter != null) {
                reporter.onUpdate(0.02, "Trying backup software encoder (720p, " + (swBitrate / 1000L) + "k)...", false);
            }
            String pIn = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
            if (pIn != null) {
                basePrefix = "-y -hide_banner -loglevel error -fflags +genpts -i " + pIn + swScale;
                session = executeTrackedFfmpeg(basePrefix + (preserveMeta ? simpleMetaArg : minTagArg) + " -c:v " + CODEC_MPEG4_FALLBACK + " " + swRateArgs + " -qmin 2 -qmax 31 -c:a aac -b:a 128k " + outQuoted, tempMp4);
                if (isPaused || isStopRequested) {
                    tempMp4.delete();
                    FFmpegKitConfig.enableStatisticsCallback(null);
                    return null;
                }
                ok = session != null && ReturnCode.isSuccess(session.getReturnCode()) && tempMp4.exists() && tempMp4.length() > 0;
                if (ok) {
                    winningEncodeMs = Math.max(1L, System.currentTimeMillis() - passTimerStartMs[0]);
                }
                outMbPerMin = ok && totalDurationMs > 0 ? computeVideoMbPerMin(tempMp4.length(), totalDurationMs, 0L) : 0.0;
                bloated = ok && ((originalSize > 0 && tempMp4.length() >= originalSize) || (totalDurationMs > 0 && outMbPerMin >= VID_MINIHOG_MB_PER_MIN));
                if (bloated) {
                    lastBadBytes = tempMp4.length();
                    lastBadMbPerMin = outMbPerMin;
                }
            }
        }

        // Pass 7: last resort without optional metadata copy flags if everything failed
        if (!ok && preserveMeta) {
            tempMp4.delete();
            maxVidFrac[0] = 0.02;
            lastCodecTried = primaryCodec;
            String pIn = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
            if (pIn != null) {
                passTimerStartMs[0] = System.currentTimeMillis();
                String lastScale = buildSafeEvenScaleFilter(effectiveMaxRes, srcW, srcH);
                basePrefix = "-y -hide_banner -loglevel error -fflags +genpts -i " + pIn + lastScale;
                session = executeTrackedFfmpeg(basePrefix + minTagArg + " -c:v " + primaryCodec + " " + rateControlArgs + " -c:a aac -b:a 128k " + outQuoted, tempMp4);
                if (isPaused || isStopRequested) {
                    tempMp4.delete();
                    FFmpegKitConfig.enableStatisticsCallback(null);
                    return null;
                }
                ok = session != null && ReturnCode.isSuccess(session.getReturnCode()) && tempMp4.exists() && tempMp4.length() > 0;
                if (ok) {
                    winningEncodeMs = Math.max(1L, System.currentTimeMillis() - passTimerStartMs[0]);
                }
                outMbPerMin = ok && totalDurationMs > 0 ? computeVideoMbPerMin(tempMp4.length(), totalDurationMs, 0L) : 0.0;
                bloated = ok && ((originalSize > 0 && tempMp4.length() >= originalSize) || (totalDurationMs > 0 && outMbPerMin >= VID_MINIHOG_MB_PER_MIN));
                if (bloated) {
                    lastBadBytes = tempMp4.length();
                    lastBadMbPerMin = outMbPerMin;
                }
            }
        }

        FFmpegKitConfig.enableStatisticsCallback(null);
        if (winningEncodeMs > 0L && outEncodeMs != null && outEncodeMs.length > 0) {
            outEncodeMs[0] = winningEncodeMs;
        }

        if (isPaused || isStopRequested) {
            tempMp4.delete();
            return null;
        }
        if (!ok && lastBadBytes <= 0) {
            tempMp4.delete();
            appendErrorLog(logDir, origName, session != null ? session.getLogsAsString() : "Video compression failed");
            return null;
        }

        // Safety check: verify converted video duration, strict non-hog threshold, AND sampled SSIM quality before accepting output
        if (ok && !bloated && totalDurationMs > 0) {
            VideoProbeInfo outProbe = (m3CachedProbe != null) ? m3CachedProbe : probeVideo(tempMp4, tempMp4.length());
            long outDurMs = outProbe != null ? outProbe.durationMs : 0L;
            long maxLossMs = Math.max(2000L, Math.round(totalDurationMs * 0.02));
            if (outDurMs <= 0 || (totalDurationMs - outDurMs) > maxLossMs) {
                tempMp4.delete();
                String outTxt = outDurMs > 0 ? formatDurationShort(outDurMs) : "unknown";
                String origTxt = formatDurationShort(totalDurationMs);
                appendErrorLog(logDir, origName, "TRUNCATED (deleted converted file, kept original): " + outTxt + " vs " + origTxt);
                if (outTruncated != null && outTruncated.length > 0) {
                    outTruncated[0] = true;
                }
                return null;
            }
            double finalMbPerMin = computeVideoMbPerMin(tempMp4.length(), outDurMs, outProbe != null ? outProbe.realBitrateBps : 0L);
            if (finalMbPerMin >= VID_MINIHOG_MB_PER_MIN) {
                lastBadBytes = tempMp4.length();
                lastBadMbPerMin = finalMbPerMin;
                bloated = true;
            } else if (outProbe != null && outProbe.width > 0 && outProbe.height > 0 && totalDurationMs >= 3000L) {
                if (reporter != null) {
                    reporter.onUpdate(0.99, "Checking video quality...", false);
                }
                double bestSsim = measureVideoSsim(inputFile, appCtx, safSourceUri, tempMp4, outDurMs, outProbe.width, outProbe.height);
                if (isPaused || isStopRequested) {
                    tempMp4.delete();
                    return null;
                }
                if (bestSsim >= 0.0 && bestSsim < VID_TARGET_SSIM) {
                    File bestFile = new File(outDir, ".tmp_best_" + System.currentTimeMillis() + ".mp4");
                    if (!copyFile(tempMp4, bestFile)) {
                        bestFile = null;
                    }
                    double bestMbPerMin = finalMbPerMin;
                    int bestLongEdge = Math.max(outProbe.width, outProbe.height);
                    String rescueScale720 = buildScaleFilter(1280);
                    String[] rescueCodecs = (bestLongEdge > 1280)
                            ? new String[]{lastCodecTried, backupHwCodec}
                            : new String[]{backupHwCodec};
                    for (int ri = 0; ri < rescueCodecs.length && bestSsim < VID_TARGET_SSIM; ri++) {
                        // Stop after 1 rescue pass if we already reached the acceptable 80% fallback floor
                        if (ri > 0 && bestSsim >= VID_MIN_SSIM) break;
                        String rc = rescueCodecs[ri];
                        if (rc == null || rc.isEmpty()) continue;
                        if (bestLongEdge <= 1280 && rc.equals(lastCodecTried)) continue;
                        if (isPaused || isStopRequested) break;
                        tempMp4.delete();
                        String rescueMsg = String.format(Locale.US,
                                "Quality low (SSIM %.2f) — retrying 720p for sharper output at same low size...", bestSsim);
                        if (outNotice != null && outNotice.length > 0) {
                            outNotice[0] = (outNotice[0] == null || outNotice[0].isEmpty())
                                    ? rescueMsg
                                    : (outNotice[0] + "\n" + rescueMsg);
                            if (noticeCallback != null) {
                                noticeCallback.onNotice(outNotice[0]);
                            }
                        }
                        if (reporter != null) {
                            reporter.onUpdate(0.05, rescueMsg, false);
                        }
                        String rIn = buildVideoInputQuoted(inputFile, appCtx, safSourceUri);
                        if (rIn == null) continue;
                        String rPrefix = "-y -hide_banner -loglevel error -fflags +genpts -i " + rIn + rescueScale720;
                        String rAudio = "-c:a aac -b:a 128k";
                        FFmpegSession rs = executeTrackedFfmpeg(
                                rPrefix + (preserveMeta ? simpleMetaArg : minTagArg) + " -c:v " + rc + " " + rateControlArgs + " " + rAudio + " " + outQuoted,
                                tempMp4);
                        if (isPaused || isStopRequested) break;
                        boolean rOk = rs != null && ReturnCode.isSuccess(rs.getReturnCode()) && tempMp4.exists() && tempMp4.length() > 0;
                        if (!rOk) continue;
                        if (originalSize > 0 && tempMp4.length() >= originalSize) continue;
                        VideoProbeInfo rProbe = probeVideo(tempMp4, tempMp4.length());
                        long rDurMs = rProbe != null ? rProbe.durationMs : 0L;
                        if (rDurMs <= 0 || (totalDurationMs - rDurMs) > maxLossMs) continue;
                        double rMbPerMin = computeVideoMbPerMin(tempMp4.length(), rDurMs, rProbe != null ? rProbe.realBitrateBps : 0L);
                        if (rMbPerMin >= VID_MINIHOG_MB_PER_MIN) continue;
                        if (rProbe == null || rProbe.width <= 0 || rProbe.height <= 0) continue;
                        double rSsim = measureVideoSsim(inputFile, appCtx, safSourceUri, tempMp4, rDurMs, rProbe.width, rProbe.height);
                        if (rSsim > bestSsim) {
                            bestSsim = rSsim;
                            bestMbPerMin = rMbPerMin;
                            lastCodecTried = rc;
                            if (bestFile == null) {
                                bestFile = new File(outDir, ".tmp_best_" + System.currentTimeMillis() + ".mp4");
                            }
                            if (bestFile.exists()) bestFile.delete();
                            if (!tempMp4.renameTo(bestFile)) {
                                copyFile(tempMp4, bestFile);
                                tempMp4.delete();
                            }
                        }
                    }
                    if (isPaused || isStopRequested) {
                        tempMp4.delete();
                        if (bestFile != null && bestFile.exists()) bestFile.delete();
                        return null;
                    }
                    if (bestSsim < VID_MIN_SSIM) {
                        tempMp4.delete();
                        if (bestFile != null && bestFile.exists()) bestFile.delete();
                        appendErrorLog(logDir, origName,
                                String.format(Locale.US,
                                        "LOW QUALITY (SSIM %.3f < %.2f even at 720p, %.1f MB/min, target %s, last codec %s) — rejected output; original untouched",
                                        bestSsim, VID_MIN_SSIM, bestMbPerMin, bitrateArg, lastCodecTried));
                        return null;
                    }
                    if (bestSsim < VID_TARGET_SSIM) {
                        appendErrorLog(logDir, origName,
                                String.format(Locale.US,
                                        "ACCEPTED AT FALLBACK QUALITY (SSIM %.3f >= %.2f minimum, %.1f MB/min, target %s, codec %s)",
                                        bestSsim, VID_MIN_SSIM, bestMbPerMin, bitrateArg, lastCodecTried));
                    }
                    if (bestFile != null && bestFile.exists()) {
                        tempMp4.delete();
                        if (!bestFile.renameTo(tempMp4)) {
                            copyFile(bestFile, tempMp4);
                            bestFile.delete();
                        }
                    }
                }
            }
        }

        if ((!ok && lastBadBytes > 0) || bloated) {
            long finalAttemptBytes = Math.max(tempMp4.length(), lastBadBytes);
            tempMp4.delete();
            double origMbPerMin = computeVideoMbPerMin(originalSize, totalDurationMs, sourceVideoBitrate);
            // Never save a HOG / MINIHOG output file (or copy a HOG original into Compressed/) as a fake success!
            if (totalDurationMs > 0 && origMbPerMin >= VID_MINIHOG_MB_PER_MIN) {
                appendErrorLog(logDir, origName,
                        String.format(Locale.US,
                                "STILL HOG/MINIHOG — rejected output (%.1f MB/min, %s vs original %s / %.1f MB/min, target %s, last codec %s)",
                                lastBadMbPerMin, formatSizeMb(finalAttemptBytes), formatSizeMb(originalSize), origMbPerMin, bitrateArg, lastCodecTried));
                return null;
            }
            appendErrorLog(logDir, origName,
                    "KEPT ORIGINAL (already OK < 15 MB/min; output " + formatSizeMb(finalAttemptBytes)
                            + " >= original " + formatSizeMb(originalSize)
                            + ", target " + bitrateArg
                            + ", last codec " + lastCodecTried + ")");
            String keepExt = (origExt != null && !origExt.isEmpty()) ? origExt : ".mp4";
            File keepDest = getUniqueOutputFile(outDir, baseName, keepExt);
            boolean copiedOk = false;
            if (inputFile != null) {
                copiedOk = copyFile(inputFile, keepDest);
            } else if (safSourceUri != null && appCtx != null) {
                try (InputStream in = appCtx.getContentResolver().openInputStream(safSourceUri);
                     OutputStream out = new FileOutputStream(keepDest)) {
                    if (in != null) {
                        byte[] buf = new byte[64 * 1024];
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            out.write(buf, 0, n);
                        }
                        out.flush();
                        copiedOk = keepDest.exists() && keepDest.length() > 0;
                    }
                } catch (Exception ignored) {
                    copiedOk = false;
                }
                if (!copiedOk && keepDest.exists()) {
                    keepDest.delete();
                }
            }
            if (copiedOk) {
                if (preserveMeta && origLastModifiedMs > 0) {
                    applyFileTimestamp(keepDest, origLastModifiedMs);
                }
                if (outKeptOriginal != null && outKeptOriginal.length > 0) {
                    outKeptOriginal[0] = true;
                }
                if (outMethod != null && outMethod.length > 0) {
                    outMethod[0] = "Kept Original";
                }
                return keepDest;
            }
            return null;
        }

        File finalOut = getUniqueOutputFile(outDir, baseName, ".mp4");
        boolean moved = moveOrCopyFile(tempMp4, finalOut);
        if (!moved) {
            tempMp4.delete();
            appendErrorLog(logDir, origName, "Failed to finalize output " + finalOut.getName());
            return null;
        }
        if (preserveMeta && origLastModifiedMs > 0) {
            applyFileTimestamp(finalOut, origLastModifiedMs);
        }
        if (outMethod != null && outMethod.length > 0 && (outMethod[0] == null || outMethod[0].isEmpty())) {
            outMethod[0] = !activeEngineLabel[0].isEmpty() ? activeEngineLabel[0] : "FFmpeg";
        }
        return finalOut;
    }

    private long queryOriginalLastModifiedMs(MediaItem item, String resolvedOrigPath) {
        try {
            if (item.sourceFile != null && item.sourceFile.exists()) {
                long t = item.sourceFile.lastModified();
                if (t > 946684800000L) return t;
            }
            if (resolvedOrigPath != null && !resolvedOrigPath.isEmpty()) {
                File f = new File(resolvedOrigPath);
                if (f.exists()) {
                    long t = f.lastModified();
                    if (t > 946684800000L) return t;
                }
            }
            if (item.uri != null && "content".equalsIgnoreCase(item.uri.getScheme())) {
                // Query each column individually so one unsupported column never breaks the entire query
                long t = queryUriTimestampColumnMs(item.uri, DocumentsContract.Document.COLUMN_LAST_MODIFIED, false);
                if (t > 946684800000L) return t;
                t = queryUriTimestampColumnMs(item.uri, MediaStore.MediaColumns.DATE_MODIFIED, true);
                if (t > 946684800000L) return t;
                t = queryUriTimestampColumnMs(item.uri, MediaStore.MediaColumns.DATE_TAKEN, false);
                if (t > 946684800000L) return t;
            }
            if (resolvedOrigPath != null && !resolvedOrigPath.isEmpty()) {
                long t = queryMediaStoreTimestampByPath(resolvedOrigPath);
                if (t > 946684800000L) return t;
            }
        } catch (Exception ignored) {
        }
        return 0L;
    }

    private long queryMediaStoreTimestampByPath(String absPath) {
        if (absPath == null || absPath.isEmpty()) return 0L;
        try {
            Uri uri = MediaStore.Files.getContentUri("external");
            String[] cols = new String[]{MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.DATE_TAKEN};
            try (Cursor c = getContentResolver().query(uri, cols, MediaStore.MediaColumns.DATA + "=?", new String[]{absPath}, null)) {
                if (c != null && c.moveToFirst()) {
                    int modIdx = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED);
                    if (modIdx >= 0 && !c.isNull(modIdx)) {
                        long v = c.getLong(modIdx);
                        if (v > 0) return v < 10_000_000_000L ? v * 1000L : v;
                    }
                    int takenIdx = c.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN);
                    if (takenIdx >= 0 && !c.isNull(takenIdx)) {
                        long v = c.getLong(takenIdx);
                        if (v > 946684800000L) return v;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return 0L;
    }

    private long queryUriTimestampColumnMs(Uri uri, String columnName, boolean isSeconds) {
        try (Cursor c = getContentResolver().query(uri, new String[]{columnName}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(columnName);
                if (idx >= 0 && !c.isNull(idx)) {
                    long val = c.getLong(idx);
                    if (val > 0) {
                        return isSeconds && val < 10_000_000_000L ? val * 1000L : val;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return 0L;
    }

    private long extractVideoMetadataDateMs(File inputFile, Context appCtx, Uri safUri) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            if (inputFile != null && inputFile.exists()) {
                mmr.setDataSource(inputFile.getAbsolutePath());
            } else if (safUri != null && appCtx != null) {
                mmr.setDataSource(appCtx, safUri);
            } else {
                return 0L;
            }
            String dateStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE);
            if (dateStr != null && !dateStr.trim().isEmpty()) {
                return parseIsoTimestampMs(dateStr);
            }
        } catch (Throwable ignored) {
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
        return 0L;
    }

    private long extractDateFromFileNameMs(String fileName) {
        if (fileName == null || fileName.isEmpty()) return 0L;
        try {
            Matcher m = Pattern.compile("(20\\d{2})[-_]?([01]\\d)[-_]?([0-3]\\d)[-_T ]?([0-2]\\d)[-_:]?([0-5]\\d)[-_:]?([0-5]\\d)").matcher(fileName);
            if (m.find()) {
                int year = Integer.parseInt(m.group(1));
                int month = Integer.parseInt(m.group(2));
                int day = Integer.parseInt(m.group(3));
                int hour = Integer.parseInt(m.group(4));
                int min = Integer.parseInt(m.group(5));
                int sec = Integer.parseInt(m.group(6));
                if (month >= 1 && month <= 12 && day >= 1 && day <= 31 && hour <= 23 && min <= 59 && sec <= 59) {
                    Calendar cal = Calendar.getInstance();
                    cal.set(year, month - 1, day, hour, min, sec);
                    cal.set(Calendar.MILLISECOND, 0);
                    long t = cal.getTimeInMillis();
                    long nowPlusDay = System.currentTimeMillis() + 86_400_000L;
                    if (t > 1_104_537_600_000L && t <= nowPlusDay) {
                        return t;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return 0L;
    }

    private long extractExifTimestampMs(File file) {
        if (file == null || !file.exists()) return 0L;
        try {
            ExifInterface exif = new ExifInterface(file.getAbsolutePath());
            String[] dateTags = new String[]{
                    ExifInterface.TAG_DATETIME_ORIGINAL,
                    ExifInterface.TAG_DATETIME_DIGITIZED,
                    ExifInterface.TAG_DATETIME
            };
            String[] formats = new String[]{
                    "yyyy:MM:dd HH:mm:ss",
                    "yyyy-MM-dd HH:mm:ss"
            };
            for (String tag : dateTags) {
                String val = exif.getAttribute(tag);
                if (val == null || val.trim().isEmpty()) continue;
                String clean = val.trim();
                for (String fmt : formats) {
                    try {
                        SimpleDateFormat sdf = new SimpleDateFormat(fmt, Locale.US);
                        Date d = sdf.parse(clean);
                        if (d != null && d.getTime() > 946684800000L) {
                            return d.getTime();
                        }
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return 0L;
    }

    private long parseIsoTimestampMs(String raw) {
        if (raw == null) return 0L;
        String clean = raw.trim();
        if (clean.isEmpty()) return 0L;
        // Strip fractional seconds if present (e.g. 2024-05-01T12:34:56.000000Z or 20240501T123456.000Z)
        String normalized = clean.replaceAll("\\.\\d+", "");
        String[] patterns = new String[]{
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ssX",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyyMMdd'T'HHmmss'Z'",
                "yyyyMMdd'T'HHmmssX",
                "yyyyMMdd'T'HHmmss",
                "yyyy:MM:dd HH:mm:ss"
        };
        for (String p : patterns) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(p, Locale.US);
                if (p.contains("'Z'") || p.equals("yyyy-MM-dd'T'HH:mm:ss") || p.equals("yyyyMMdd'T'HHmmss")) {
                    sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
                }
                Date d = sdf.parse(normalized);
                if (d != null && d.getTime() > 946684800000L) {
                    return d.getTime();
                }
            } catch (Exception ignored) {
            }
        }
        return 0L;
    }

    private boolean applyFileTimestamp(File file, long lastModifiedMs) {
        if (file == null || lastModifiedMs <= 0 || !file.exists()) return false;
        boolean ok = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                Files.setLastModifiedTime(file.toPath(), FileTime.fromMillis(lastModifiedMs));
                ok = Math.abs(file.lastModified() - lastModifiedMs) < 5000L;
            } catch (Throwable ignored) {
            }
        }
        if (!ok) {
            try {
                file.setLastModified(lastModifiedMs);
                ok = Math.abs(file.lastModified() - lastModifiedMs) < 5000L;
            } catch (Throwable ignored) {
            }
        }
        return ok;
    }

    private void scanAndSyncTimestamp(Context ctx, File file, long lastModifiedMs) {
        if (ctx == null || file == null || !file.exists()) return;
        final Context appCtx = ctx.getApplicationContext();
        if (lastModifiedMs > 0) {
            applyFileTimestamp(file, lastModifiedMs);
        }
        MediaScannerConnection.scanFile(appCtx, new String[]{file.getAbsolutePath()}, null, (path, uri) -> {
            if (lastModifiedMs <= 0) return;
            try {
                File f = new File(path != null ? path : file.getAbsolutePath());
                if (f.exists() && Math.abs(f.lastModified() - lastModifiedMs) >= 5000L) {
                    applyFileTimestamp(f, lastModifiedMs);
                }
            } catch (Throwable ignored) {
            }
            if (uri != null) {
                try {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.MediaColumns.DATE_MODIFIED, lastModifiedMs / 1000L);
                    cv.put(MediaStore.MediaColumns.DATE_TAKEN, lastModifiedMs);
                    appCtx.getContentResolver().update(uri, cv, null, null);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private void copyExifTags(File src, File dst) {
        if (src == null || dst == null || !src.exists() || !dst.exists()) return;
        try {
            ExifInterface srcExif = new ExifInterface(src.getAbsolutePath());
            ExifInterface dstExif = new ExifInterface(dst.getAbsolutePath());
            // Skip TAG_ORIENTATION because FFmpeg already applies rotation to output pixels
            String[] tags = new String[]{
                    ExifInterface.TAG_DATETIME,
                    ExifInterface.TAG_DATETIME_ORIGINAL,
                    ExifInterface.TAG_DATETIME_DIGITIZED,
                    ExifInterface.TAG_SUBSEC_TIME,
                    ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
                    ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
                    ExifInterface.TAG_MAKE,
                    ExifInterface.TAG_MODEL,
                    ExifInterface.TAG_SOFTWARE,
                    ExifInterface.TAG_ARTIST,
                    ExifInterface.TAG_COPYRIGHT,
                    ExifInterface.TAG_IMAGE_DESCRIPTION,
                    ExifInterface.TAG_USER_COMMENT,
                    ExifInterface.TAG_GPS_LATITUDE,
                    ExifInterface.TAG_GPS_LATITUDE_REF,
                    ExifInterface.TAG_GPS_LONGITUDE,
                    ExifInterface.TAG_GPS_LONGITUDE_REF,
                    ExifInterface.TAG_GPS_ALTITUDE,
                    ExifInterface.TAG_GPS_ALTITUDE_REF,
                    ExifInterface.TAG_GPS_TIMESTAMP,
                    ExifInterface.TAG_GPS_DATESTAMP,
                    ExifInterface.TAG_GPS_PROCESSING_METHOD,
                    ExifInterface.TAG_EXPOSURE_TIME,
                    ExifInterface.TAG_F_NUMBER,
                    ExifInterface.TAG_ISO_SPEED_RATINGS,
                    ExifInterface.TAG_FLASH,
                    ExifInterface.TAG_FOCAL_LENGTH,
                    ExifInterface.TAG_WHITE_BALANCE
            };
            boolean anyCopied = false;
            for (String tag : tags) {
                try {
                    String value = srcExif.getAttribute(tag);
                    if (value != null) {
                        dstExif.setAttribute(tag, value);
                        anyCopied = true;
                    }
                } catch (Exception ignored) {
                }
            }
            if (anyCopied) {
                dstExif.saveAttributes();
            }
        } catch (Exception ignored) {
        }
    }

    private JSONArray loadHistoryArray() {
        try {
            return new JSONArray(prefs().getString(KEY_HISTORY, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private void saveHistoryArray(JSONArray arr) {
        prefs().edit().putString(KEY_HISTORY, arr.toString()).apply();
    }

    private void recordHistoryEntry(
            String batchId,
            long timeMs,
            String presetName,
            int succeeded,
            int total,
            long origBytes,
            long outBytes,
            String destPath,
            List<ProcessedRecord> records
    ) {
        try {
            JSONArray arr = loadHistoryArray();

            JSONObject entry = new JSONObject();
            entry.put("id", batchId);
            entry.put("time", timeMs);
            entry.put("preset", presetName);
            entry.put("succeeded", succeeded);
            entry.put("total", total);
            entry.put("origBytes", origBytes);
            entry.put("outBytes", outBytes);
            entry.put("destPath", destPath);

            JSONArray itemsJson = new JSONArray();
            if (records != null) {
                for (ProcessedRecord r : records) {
                    itemsJson.put(r.toJson());
                }
            }
            entry.put("items", itemsJson);

            JSONArray updated = new JSONArray();
            updated.put(entry);
            for (int i = 0; i < arr.length() && i < MAX_HISTORY_ENTRIES - 1; i++) {
                updated.put(arr.get(i));
            }
            saveHistoryArray(updated);
        } catch (Exception ignored) {
        }
    }

    private void markHistoryOriginalsDeleted(Set<String> itemIds) {
        if (itemIds == null || itemIds.isEmpty()) return;
        try {
            JSONArray arr = loadHistoryArray();
            for (int b = 0; b < arr.length(); b++) {
                JSONObject batch = arr.optJSONObject(b);
                if (batch == null) continue;
                JSONArray itemsArr = batch.optJSONArray("items");
                if (itemsArr == null) continue;
                for (int j = 0; j < itemsArr.length(); j++) {
                    JSONObject itemObj = itemsArr.optJSONObject(j);
                    if (itemObj == null) continue;
                    String id = itemObj.optString("itemId", b + "_" + j);
                    if (itemIds.contains(id)) {
                        itemObj.put("origDeleted", true);
                    }
                }
            }
            saveHistoryArray(arr);
        } catch (Exception ignored) {
        }
    }

    private void markHistoryItemsMoved(Map<String, String> newPathById) {
        if (newPathById == null || newPathById.isEmpty()) return;
        try {
            JSONArray arr = loadHistoryArray();
            for (int b = 0; b < arr.length(); b++) {
                JSONObject batch = arr.optJSONObject(b);
                if (batch == null) continue;
                JSONArray itemsArr = batch.optJSONArray("items");
                if (itemsArr == null) continue;
                for (int j = 0; j < itemsArr.length(); j++) {
                    JSONObject itemObj = itemsArr.optJSONObject(j);
                    if (itemObj == null) continue;
                    String id = itemObj.optString("itemId", b + "_" + j);
                    String updatedPath = newPathById.get(id);
                    if (updatedPath != null) {
                        itemObj.put("newPath", updatedPath);
                        itemObj.put("newName", new File(updatedPath).getName());
                        itemObj.put("origDeleted", true);
                        itemObj.put("movedToOriginal", true);
                    }
                }
            }
            saveHistoryArray(arr);
        } catch (Exception ignored) {
        }
    }

    private boolean isOriginalRecordExisting(ProcessedRecord rec) {
        if (rec == null || rec.origDeleted) return false;
        if (rec.origPath != null && !rec.origPath.isEmpty()) {
            return new File(rec.origPath).exists();
        }
        return rec.origUri != null && !rec.origUri.isEmpty();
    }

    private boolean isNewRecordExisting(ProcessedRecord rec) {
        return rec != null && rec.newPath != null && !rec.newPath.isEmpty() && new File(rec.newPath).exists();
    }

    private boolean canMoveToOriginalFolder(ProcessedRecord rec) {
        if (rec == null || rec.origPath == null || rec.origPath.isEmpty()) return false;
        File origParent = new File(rec.origPath).getParentFile();
        return origParent != null && origParent.exists() && origParent.isDirectory();
    }

    private final Object recycleLock = new Object();

    private File getRecycleBinDir() {
        File dir = new File(getDefaultCompressedDir(), ".RecycleBin");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        File nomedia = new File(dir, ".nomedia");
        if (!nomedia.exists()) {
            try {
                nomedia.createNewFile();
            } catch (Exception ignored) {
            }
        }
        return dir;
    }

    private JSONArray loadRecycleBinArray() {
        try {
            return new JSONArray(prefs().getString(KEY_RECYCLE_BIN, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private void saveRecycleBinArray(JSONArray arr) {
        prefs().edit().putString(KEY_RECYCLE_BIN, arr.toString()).apply();
    }

    private int getRecycleBinCount() {
        return loadActiveRecycleEntries().size();
    }

    private List<RecycleEntry> loadActiveRecycleEntries() {
        List<RecycleEntry> list = new ArrayList<>();
        synchronized (recycleLock) {
            JSONArray arr = loadRecycleBinArray();
            long now = System.currentTimeMillis();
            for (int i = 0; i < arr.length(); i++) {
                RecycleEntry entry = RecycleEntry.fromJson(arr.optJSONObject(i));
                if (entry.trashedPath.isEmpty()) continue;
                File tf = new File(entry.trashedPath);
                if (!tf.exists()) continue;
                if (entry.deletedAt > 0 && (now - entry.deletedAt) >= RECYCLE_RETENTION_MS) continue;
                list.add(entry);
            }
        }
        return list;
    }

    private void purgeExpiredRecycleBin() {
        synchronized (recycleLock) {
            JSONArray arr = loadRecycleBinArray();
            if (arr.length() == 0) return;
            long now = System.currentTimeMillis();
            JSONArray kept = new JSONArray();
            boolean changed = false;

            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) {
                    changed = true;
                    continue;
                }
                RecycleEntry entry = RecycleEntry.fromJson(obj);
                File tf = entry.trashedPath.isEmpty() ? null : new File(entry.trashedPath);
                if (tf == null || !tf.exists()) {
                    changed = true;
                    continue;
                }
                if (entry.deletedAt > 0 && (now - entry.deletedAt) >= RECYCLE_RETENTION_MS) {
                    tf.delete();
                    changed = true;
                    continue;
                }
                kept.put(obj);
            }

            if (changed) {
                saveRecycleBinArray(kept);
            }
        }
    }

    private boolean moveLocalFileToRecycleBin(
            File srcFile,
            String origPath,
            String origName,
            boolean isOriginal,
            String historyItemId,
            JSONArray binArr,
            int seqIndex
    ) {
        if (srcFile == null || !srcFile.exists()) return false;
        File binDir = getRecycleBinDir();
        long now = System.currentTimeMillis();
        long size = srcFile.length();
        String safeName = sanitizeFolderName(origName != null && !origName.isEmpty() ? origName : srcFile.getName());
        if (safeName.isEmpty()) safeName = "file";
        String base = stripExtension(safeName);
        String ext = getExtensionLower(safeName);
        File dest = getUniqueOutputFile(binDir, "bin_" + now + "_" + seqIndex + "_" + base, ext);

        if (!moveOrCopyFile(srcFile, dest) || !dest.exists()) {
            return false;
        }

        MediaScannerConnection.scanFile(this, new String[]{srcFile.getAbsolutePath()}, null, null);

        RecycleEntry entry = new RecycleEntry();
        entry.trashId = "trash_" + now + "_" + seqIndex;
        entry.historyItemId = historyItemId != null ? historyItemId : "";
        entry.isOriginal = isOriginal;
        entry.origName = origName != null && !origName.isEmpty() ? origName : srcFile.getName();
        entry.origPath = origPath != null && !origPath.isEmpty() ? origPath : srcFile.getAbsolutePath();
        entry.trashedPath = dest.getAbsolutePath();
        entry.sizeBytes = size;
        entry.deletedAt = now;
        binArr.put(entry.toJson());
        return true;
    }

    private boolean copyFileToRecycleBinEntry(
            File srcFile,
            String origPath,
            String origName,
            boolean isOriginal,
            String historyItemId,
            JSONArray binArr,
            int seqIndex
    ) {
        if (srcFile == null || !srcFile.exists()) return false;
        File binDir = getRecycleBinDir();
        long now = System.currentTimeMillis();
        long size = srcFile.length();
        String safeName = sanitizeFolderName(origName != null && !origName.isEmpty() ? origName : srcFile.getName());
        if (safeName.isEmpty()) safeName = "file";
        String base = stripExtension(safeName);
        String ext = getExtensionLower(safeName);
        File dest = getUniqueOutputFile(binDir, "bin_" + now + "_" + seqIndex + "_" + base, ext);
        if (!copyFile(srcFile, dest) || !dest.exists() || dest.length() <= 0) {
            if (dest.exists()) dest.delete();
            return false;
        }
        RecycleEntry entry = new RecycleEntry();
        entry.trashId = "trash_" + now + "_" + seqIndex;
        entry.historyItemId = historyItemId != null ? historyItemId : "";
        entry.isOriginal = isOriginal;
        entry.origName = origName != null && !origName.isEmpty() ? origName : srcFile.getName();
        entry.origPath = origPath != null && !origPath.isEmpty() ? origPath : srcFile.getAbsolutePath();
        entry.trashedPath = dest.getAbsolutePath();
        entry.sizeBytes = size;
        entry.deletedAt = now;
        binArr.put(entry.toJson());
        return true;
    }

    private boolean moveCopyToRecycleBinAndDeleteOrig(
            File origFile,
            File targetCopyFile,
            String origPath,
            String origName,
            String historyItemId,
            JSONArray binArr,
            int seqIndex
    ) {
        File binSource = (origFile != null && origFile.exists()) ? origFile : targetCopyFile;
        if (binSource == null || !binSource.exists()) return false;
        File binDir = getRecycleBinDir();
        long now = System.currentTimeMillis();
        long size = binSource.length();
        String safeName = sanitizeFolderName(origName != null && !origName.isEmpty() ? origName : binSource.getName());
        if (safeName.isEmpty()) safeName = "file";
        String base = stripExtension(safeName);
        String ext = getExtensionLower(safeName);
        File binDest = getUniqueOutputFile(binDir, "bin_" + now + "_" + seqIndex + "_" + base, ext);
        if (!copyFile(binSource, binDest) || !binDest.exists() || binDest.length() <= 0) {
            if (binDest.exists()) binDest.delete();
            return false;
        }
        if (origFile == null || !origFile.exists() || !origFile.delete()) {
            binDest.delete();
            return false;
        }
        MediaScannerConnection.scanFile(this, new String[]{origFile.getAbsolutePath()}, null, null);
        RecycleEntry entry = new RecycleEntry();
        entry.trashId = "trash_" + now + "_" + seqIndex;
        entry.historyItemId = historyItemId != null ? historyItemId : "";
        entry.isOriginal = true;
        entry.origName = origName != null && !origName.isEmpty() ? origName : origFile.getName();
        entry.origPath = origPath != null && !origPath.isEmpty() ? origPath : origFile.getAbsolutePath();
        entry.trashedPath = binDest.getAbsolutePath();
        entry.sizeBytes = size;
        entry.deletedAt = now;
        binArr.put(entry.toJson());
        return true;
    }

    private boolean copyUriToFile(Context ctx, Uri srcUri, File dst) {
        if (ctx == null || srcUri == null || dst == null) return false;
        try (InputStream in = ctx.getContentResolver().openInputStream(srcUri);
             OutputStream out = new FileOutputStream(dst)) {
            if (in == null) return false;
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.flush();
            return dst.exists() && dst.length() > 0;
        } catch (Exception ignored) {
            if (dst.exists()) dst.delete();
            return false;
        }
    }

    private void unmarkHistoryOriginalsRestored(Set<String> itemIds) {
        if (itemIds == null || itemIds.isEmpty()) return;
        try {
            JSONArray arr = loadHistoryArray();
            for (int b = 0; b < arr.length(); b++) {
                JSONObject batch = arr.optJSONObject(b);
                if (batch == null) continue;
                JSONArray itemsArr = batch.optJSONArray("items");
                if (itemsArr == null) continue;
                for (int j = 0; j < itemsArr.length(); j++) {
                    JSONObject itemObj = itemsArr.optJSONObject(j);
                    if (itemObj == null) continue;
                    String id = itemObj.optString("itemId", b + "_" + j);
                    if (itemIds.contains(id)) {
                        itemObj.put("origDeleted", false);
                    }
                }
            }
            saveHistoryArray(arr);
        } catch (Exception ignored) {
        }
    }

    private void deleteOriginalRecordsWithFallback(List<ProcessedRecord> records, Runnable onComplete) {
        ProgressDialog waitDlg = new ProgressDialog(this);
        waitDlg.setTitle("Super Compressor");
        waitDlg.setMessage("Moving files to 30-day Recycle Bin...");
        waitDlg.setIndeterminate(true);
        waitDlg.setCancelable(false);
        waitDlg.show();

        new Thread(() -> {
            Set<String> movedIds = new HashSet<>();
            ArrayList<Uri> remainingMediaUris = new ArrayList<>();
            ArrayList<ProcessedRecord> remainingMediaRecords = new ArrayList<>();

            synchronized (recycleLock) {
                JSONArray binArr = loadRecycleBinArray();
                int seq = 0;
                for (ProcessedRecord rec : records) {
                    boolean moved = false;
                    if (rec.origPath != null && !rec.origPath.isEmpty()) {
                        File f = new File(rec.origPath);
                        if (!f.exists()) {
                            moved = true;
                        } else if (moveLocalFileToRecycleBin(f, f.getAbsolutePath(), rec.origName, true, rec.itemId, binArr, seq++)) {
                            moved = true;
                        }
                    }
                    if (!moved && rec.origUri != null && !rec.origUri.isEmpty()) {
                        Uri u = Uri.parse(rec.origUri);
                        if ("media".equals(u.getAuthority()) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            remainingMediaUris.add(u);
                            remainingMediaRecords.add(rec);
                        } else {
                            try {
                                if (DocumentsContract.deleteDocument(getContentResolver(), u)) {
                                    moved = true;
                                }
                            } catch (Exception ignored) {
                            }
                        }
                    }
                    if (moved) {
                        rec.origDeleted = true;
                        movedIds.add(rec.itemId);
                    }
                }
                saveRecycleBinArray(binArr);
            }

            markHistoryOriginalsDeleted(movedIds);
            final int movedCount = movedIds.size();

            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && waitDlg.isShowing()) {
                    waitDlg.dismiss();
                }

                if (!remainingMediaUris.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    try {
                        pendingTrashRecords = remainingMediaRecords;
                        pendingTrashCompleteCallback = onComplete;
                        PendingIntent trashIntent = MediaStore.createTrashRequest(getContentResolver(), remainingMediaUris, true);
                        startIntentSenderForResult(trashIntent.getIntentSender(), REQ_TRASH, null, 0, 0, 0);
                        return;
                    } catch (Exception ignored) {
                        pendingTrashRecords = null;
                        pendingTrashCompleteCallback = null;
                    }
                }

                if (movedCount > 0) {
                    Toast.makeText(this, "Moved " + movedCount + " original file(s) to Recycle Bin (kept 30 days).", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "Could not move selected original file(s) to Recycle Bin.", Toast.LENGTH_SHORT).show();
                }
                if (onComplete != null) onComplete.run();
            });
        }).start();
    }

    private void moveNewRecordsToRecycleBin(List<ProcessedRecord> records, Runnable onComplete) {
        ProgressDialog waitDlg = new ProgressDialog(this);
        waitDlg.setTitle("Super Compressor");
        waitDlg.setMessage("Moving compressed files to 30-day Recycle Bin...");
        waitDlg.setIndeterminate(true);
        waitDlg.setCancelable(false);
        waitDlg.show();

        new Thread(() -> {
            int count = 0;
            synchronized (recycleLock) {
                JSONArray binArr = loadRecycleBinArray();
                int seq = 0;
                for (ProcessedRecord r : records) {
                    if (r.newPath != null && !r.newPath.isEmpty()) {
                        File nf = new File(r.newPath);
                        if (nf.exists() && moveLocalFileToRecycleBin(nf, nf.getAbsolutePath(), r.newName, false, r.itemId, binArr, seq++)) {
                            count++;
                        }
                    }
                }
                saveRecycleBinArray(binArr);
            }

            final int movedCount = count;
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && waitDlg.isShowing()) {
                    waitDlg.dismiss();
                }
                Toast.makeText(this, "Moved " + movedCount + " file(s) to Recycle Bin (kept 30 days).", Toast.LENGTH_LONG).show();
                if (onComplete != null) onComplete.run();
            });
        }).start();
    }

    private void restoreRecycleEntries(List<RecycleEntry> entries, Runnable onComplete) {
        ProgressDialog waitDlg = new ProgressDialog(this);
        waitDlg.setTitle("Super Compressor");
        waitDlg.setMessage("Restoring file(s)...");
        waitDlg.setIndeterminate(true);
        waitDlg.setCancelable(false);
        waitDlg.show();

        new Thread(() -> {
            Set<String> restoredTrashIds = new HashSet<>();
            Set<String> restoredHistoryIds = new HashSet<>();
            int restoredCount = 0;

            for (RecycleEntry entry : entries) {
                File src = new File(entry.trashedPath);
                if (!src.exists()) {
                    restoredTrashIds.add(entry.trashId);
                    continue;
                }
                File origFile = (entry.origPath != null && !entry.origPath.isEmpty())
                        ? new File(entry.origPath)
                        : new File(ensureSaveBaseDir(), entry.origName);
                File destDir = origFile.getParentFile();
                if (destDir == null) destDir = ensureSaveBaseDir();
                if (!destDir.exists()) destDir.mkdirs();

                File target = getUniqueOutputFile(destDir, stripExtension(origFile.getName()), getExtensionLower(origFile.getName()));
                if (moveOrCopyFile(src, target) && target.exists()) {
                    MediaScannerConnection.scanFile(this, new String[]{target.getAbsolutePath()}, null, null);
                    restoredTrashIds.add(entry.trashId);
                    if (entry.isOriginal && entry.historyItemId != null && !entry.historyItemId.isEmpty()) {
                        restoredHistoryIds.add(entry.historyItemId);
                    }
                    restoredCount++;
                }
            }

            synchronized (recycleLock) {
                JSONArray arr = loadRecycleBinArray();
                JSONArray remaining = new JSONArray();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject obj = arr.optJSONObject(i);
                    if (obj == null) continue;
                    String tid = obj.optString("trashId", "");
                    if (!restoredTrashIds.contains(tid)) {
                        remaining.put(obj);
                    }
                }
                saveRecycleBinArray(remaining);
            }

            unmarkHistoryOriginalsRestored(restoredHistoryIds);
            final int finalCount = restoredCount;

            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && waitDlg.isShowing()) {
                    waitDlg.dismiss();
                }
                Toast.makeText(this, "Restored " + finalCount + " file(s).", Toast.LENGTH_SHORT).show();
                if (onComplete != null) onComplete.run();
            });
        }).start();
    }

    private void permanentlyDeleteRecycleEntries(List<RecycleEntry> entries, boolean deleteAll, Runnable onComplete) {
        ProgressDialog waitDlg = new ProgressDialog(this);
        waitDlg.setTitle("Super Compressor");
        waitDlg.setMessage("Deleting permanently...");
        waitDlg.setIndeterminate(true);
        waitDlg.setCancelable(false);
        waitDlg.show();

        new Thread(() -> {
            Set<String> targetIds = new HashSet<>();
            for (RecycleEntry e : entries) {
                targetIds.add(e.trashId);
            }
            int deletedCount = 0;

            synchronized (recycleLock) {
                JSONArray arr = loadRecycleBinArray();
                JSONArray remaining = new JSONArray();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject obj = arr.optJSONObject(i);
                    if (obj == null) continue;
                    RecycleEntry e = RecycleEntry.fromJson(obj);
                    if (deleteAll || targetIds.contains(e.trashId)) {
                        if (!e.trashedPath.isEmpty()) {
                            File tf = new File(e.trashedPath);
                            if (!tf.exists() || tf.delete()) {
                                deletedCount++;
                            }
                        }
                    } else {
                        remaining.put(obj);
                    }
                }
                saveRecycleBinArray(deleteAll ? new JSONArray() : remaining);
            }

            final int finalCount = deletedCount;
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && waitDlg.isShowing()) {
                    waitDlg.dismiss();
                }
                Toast.makeText(this, "Permanently deleted " + finalCount + " file(s).", Toast.LENGTH_SHORT).show();
                if (onComplete != null) onComplete.run();
            });
        }).start();
    }

    private void moveNewRecordsToOriginalAndReplace(List<ProcessedRecord> records, Runnable onComplete) {
        ProgressDialog waitDlg = new ProgressDialog(this);
        waitDlg.setTitle("Super Compressor");
        waitDlg.setMessage("Moving compressed files to original folder(s)...");
        waitDlg.setIndeterminate(true);
        waitDlg.setCancelable(false);
        waitDlg.show();

        new Thread(() -> {
            Map<String, String> movedMap = new HashMap<>();
            int failed = 0;

            synchronized (recycleLock) {
                JSONArray binArr = loadRecycleBinArray();
                int seq = 0;

                for (ProcessedRecord rec : records) {
                    if (!isNewRecordExisting(rec) || !canMoveToOriginalFolder(rec)) {
                        failed++;
                        continue;
                    }

                    File newFile = new File(rec.newPath);
                    File origFile = new File(rec.origPath);
                    File origParent = origFile.getParentFile();
                    if (origParent == null || !origParent.exists()) {
                        failed++;
                        continue;
                    }

                    if (newFile.getParentFile() != null
                            && newFile.getParentFile().getAbsolutePath().equals(origParent.getAbsolutePath())) {
                        if (!newFile.getAbsolutePath().equals(origFile.getAbsolutePath()) && origFile.exists()) {
                            moveLocalFileToRecycleBin(origFile, origFile.getAbsolutePath(), rec.origName, true, rec.itemId, binArr, seq++);
                        }
                        rec.origDeleted = true;
                        rec.movedToOriginal = true;
                        movedMap.put(rec.itemId, newFile.getAbsolutePath());
                        continue;
                    }

                    long preserveTime = origFile.exists() ? origFile.lastModified() : newFile.lastModified();

                    // Safe 3-step replace: stage into original folder before moving original to Recycle Bin
                    File staged = new File(origParent, ".tmp_move_" + System.currentTimeMillis() + "_" + newFile.getName());
                    if (!copyFile(newFile, staged) || !staged.exists() || staged.length() == 0) {
                        staged.delete();
                        failed++;
                        continue;
                    }

                    if (origFile.exists()) {
                        if (!moveLocalFileToRecycleBin(origFile, origFile.getAbsolutePath(), rec.origName, true, rec.itemId, binArr, seq++)) {
                            staged.delete();
                            failed++;
                            continue;
                        }
                    }

                    String desiredName = newFile.getName();
                    String desiredBase = stripExtension(desiredName);
                    String desiredExt = getExtensionLower(desiredName);
                    File finalDest = getUniqueOutputFile(origParent, desiredBase, desiredExt);

                    if (!moveOrCopyFile(staged, finalDest) || !finalDest.exists() || finalDest.length() == 0) {
                        staged.delete();
                        failed++;
                        continue;
                    }

                    long tsToSync = isPreserveMetadataEnabled() ? preserveTime : 0L;
                    if (tsToSync > 0) {
                        applyFileTimestamp(finalDest, tsToSync);
                    }

                    newFile.delete();
                    MediaScannerConnection.scanFile(
                            this,
                            new String[]{newFile.getAbsolutePath()},
                            null,
                            null
                    );
                    scanAndSyncTimestamp(this, finalDest, tsToSync);

                    rec.newPath = finalDest.getAbsolutePath();
                    rec.newName = finalDest.getName();
                    rec.origDeleted = true;
                    rec.movedToOriginal = true;
                    movedMap.put(rec.itemId, finalDest.getAbsolutePath());
                }
                saveRecycleBinArray(binArr);
            }

            markHistoryItemsMoved(movedMap);
            final int movedCount = movedMap.size();
            final int failedCount = failed;

            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && waitDlg.isShowing()) {
                    waitDlg.dismiss();
                }
                String msg = "Moved & replaced " + movedCount + " file(s). Originals kept in Recycle Bin for 30d."
                        + (failedCount > 0 ? " (" + failedCount + " skipped)" : "");
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                if (onComplete != null) onComplete.run();
            });
        }).start();
    }

    private void exportSettingsToUri(Uri uri) {
        try {
            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put(KEY_DEFAULT_PRESET, new JSONObject(prefs().getString(KEY_DEFAULT_PRESET, Preset.createBalancedDefault().toJson().toString())));
            root.put(KEY_CUSTOM_PRESETS, new JSONArray(prefs().getString(KEY_CUSTOM_PRESETS, "[]")));
            String customPath = prefs().getString(KEY_CUSTOM_SAVE_PATH, "");
            root.put(KEY_CUSTOM_SAVE_PATH, customPath);
            root.put(KEY_AUTO_START_SHARE, isAutoStartOnShare());
            root.put(KEY_PRESERVE_METADATA, isPreserveMetadataEnabled());
            root.put(KEY_DELETE_ORIGINAL_DEFAULT, isDeleteOriginalDefault());
            root.put(KEY_CREATE_PARENT_FOLDER, isCreateParentFolderEnabled());
            root.put(KEY_AUTO_NOMEDIA, isAutoNoMediaEnabled());
            root.put(KEY_CHECK_BEFORE_CONVERT, isCheckBeforeConvertEnabled());

            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out != null) {
                    out.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
                }
            }
            Toast.makeText(this, "Settings backup exported.", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Export failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void importSettingsFromUri(Uri uri) {
        try {
            StringBuilder sb = new StringBuilder();
            try (InputStream in = getContentResolver().openInputStream(uri);
                 BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }
            JSONObject root = new JSONObject(sb.toString());
            SharedPreferences.Editor ed = prefs().edit();
            if (root.has(KEY_DEFAULT_PRESET)) {
                Preset p = Preset.fromJson(root.getJSONObject(KEY_DEFAULT_PRESET));
                ed.putString(KEY_DEFAULT_PRESET, p.toJson().toString());
                activePreset = p;
            }
            if (root.has(KEY_CUSTOM_PRESETS)) {
                JSONArray rawArr = root.getJSONArray(KEY_CUSTOM_PRESETS);
                JSONArray cleanArr = new JSONArray();
                Set<String> seenNames = new HashSet<>();
                for (int i = 0; i < rawArr.length(); i++) {
                    JSONObject obj = rawArr.optJSONObject(i);
                    if (obj != null) {
                        Preset cp = Preset.fromJson(obj);
                        String key = cp.name.toLowerCase(Locale.US);
                        if (!isBuiltInPresetName(cp.name) && seenNames.add(key)) {
                            cleanArr.put(cp.toJson());
                        }
                    }
                }
                ed.putString(KEY_CUSTOM_PRESETS, cleanArr.toString());
            }
            if (root.has(KEY_CUSTOM_SAVE_PATH)) {
                String cp = root.optString(KEY_CUSTOM_SAVE_PATH, "");
                if (cp.isEmpty()) ed.remove(KEY_CUSTOM_SAVE_PATH);
                else ed.putString(KEY_CUSTOM_SAVE_PATH, cp);
            }
            if (root.has(KEY_AUTO_START_SHARE)) {
                ed.putBoolean(KEY_AUTO_START_SHARE, root.optBoolean(KEY_AUTO_START_SHARE, false));
            }
            if (root.has(KEY_PRESERVE_METADATA)) {
                ed.putBoolean(KEY_PRESERVE_METADATA, root.optBoolean(KEY_PRESERVE_METADATA, true));
            }
            if (root.has(KEY_DELETE_ORIGINAL_DEFAULT)) {
                ed.putBoolean(KEY_DELETE_ORIGINAL_DEFAULT, root.optBoolean(KEY_DELETE_ORIGINAL_DEFAULT, false));
            }
            if (root.has(KEY_CREATE_PARENT_FOLDER)) {
                ed.putBoolean(KEY_CREATE_PARENT_FOLDER, root.optBoolean(KEY_CREATE_PARENT_FOLDER, false));
            }
            if (root.has(KEY_AUTO_NOMEDIA)) {
                ed.putBoolean(KEY_AUTO_NOMEDIA, root.optBoolean(KEY_AUTO_NOMEDIA, true));
            }
            if (root.has(KEY_CHECK_BEFORE_CONVERT)) {
                ed.putBoolean(KEY_CHECK_BEFORE_CONVERT, root.optBoolean(KEY_CHECK_BEFORE_CONVERT, true));
            }
            ed.apply();
            if (mainAutoStartSwitch != null) {
                mainAutoStartSwitch.setChecked(isAutoStartOnShare());
            }
            updateMainConfigSummary();
            if (isOnSettingsScreen) {
                showSettingsScreen();
            }
            Toast.makeText(this, "Settings restored successfully.", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Import failed: invalid backup file.", Toast.LENGTH_LONG).show();
        }
    }

    private void openFolder(File folder, boolean finishAfter) {
        if (!folder.exists()) {
            folder.mkdirs();
        }

        String relPath = formatRelativePathForDocuments(folder);
        Uri fileUri = Uri.fromFile(folder);
        PackageManager pm = getPackageManager();
        boolean opened = false;

        Intent docIntent = null;
        try {
            Uri docUri = DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:" + relPath
            );
            docIntent = new Intent(Intent.ACTION_VIEW);
            docIntent.setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR);
            docIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {
        }

        // Prioritize "resource/folder" (supported by MiXplorer, Solid Explorer, Total Commander, X-plore, Amaze, etc.)
        Intent folderIntent = new Intent(Intent.ACTION_VIEW);
        folderIntent.setDataAndType(fileUri, "resource/folder");
        folderIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        List<ResolveInfo> thirdPartyHandlers = pm.queryIntentActivities(folderIntent, PackageManager.MATCH_DEFAULT_ONLY);
        ArrayList<Intent> extraTargets = new ArrayList<>();

        // Explicitly ensure installed MiXplorer variants are offered even if ROM restricts implicit matches
        String[] mixPackages = new String[]{"com.mixplorer", "com.mixplorer.silver", "com.mixplorer.beta"};
        Set<String> alreadyMatchedPkgs = new HashSet<>();
        if (thirdPartyHandlers != null) {
            for (ResolveInfo ri : thirdPartyHandlers) {
                if (ri != null && ri.activityInfo != null && ri.activityInfo.packageName != null) {
                    alreadyMatchedPkgs.add(ri.activityInfo.packageName);
                }
            }
        }
        for (String pkg : mixPackages) {
            if (!alreadyMatchedPkgs.contains(pkg) && isPackageInstalled(pm, pkg)) {
                Intent mixIntent = new Intent(Intent.ACTION_VIEW);
                mixIntent.setDataAndType(fileUri, "resource/folder");
                mixIntent.setPackage(pkg);
                mixIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                extraTargets.add(mixIntent);
            }
        }

        if ((thirdPartyHandlers != null && !thirdPartyHandlers.isEmpty()) || !extraTargets.isEmpty()) {
            try {
                if (docIntent != null && docIntent.resolveActivity(pm) != null) {
                    extraTargets.add(docIntent);
                }
                Intent chooser = Intent.createChooser(folderIntent, "Open Folder");
                if (!extraTargets.isEmpty()) {
                    chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, extraTargets.toArray(new Intent[0]));
                }
                startActivity(chooser);
                opened = true;
            } catch (Exception ignored) {
            }
        }

        if (!opened && docIntent != null) {
            try {
                startActivity(Intent.createChooser(docIntent, "Open Folder"));
                opened = true;
            } catch (Exception ignored) {
            }
        }

        if (!opened) {
            try {
                startActivity(Intent.createChooser(folderIntent, "Open Folder"));
                opened = true;
            } catch (Exception ignored) {
            }
        }

        if (!opened) {
            Toast.makeText(this, "Saved to " + formatRelativePathForDisplay(folder), Toast.LENGTH_LONG).show();
        }

        if (finishAfter) {
            finish();
        }
    }

    private boolean isPackageInstalled(PackageManager pm, String packageName) {
        try {
            pm.getPackageInfo(packageName, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private String formatRelativePathForDocuments(File folder) {
        String rootPath = Environment.getExternalStorageDirectory().getAbsolutePath();
        String folderPath = folder.getAbsolutePath();
        if (folderPath.startsWith(rootPath + "/")) {
            return folderPath.substring(rootPath.length() + 1);
        }
        return "DCIM/Compressed";
    }

    private String formatRelativePathForDisplay(File folder) {
        String rootPath = Environment.getExternalStorageDirectory().getAbsolutePath();
        String folderPath = folder.getAbsolutePath();
        if (folderPath.equals(rootPath)) return "/";
        if (folderPath.startsWith(rootPath + "/")) {
            return folderPath.substring(rootPath.length() + 1);
        }
        return folderPath;
    }

    private File getUniqueOutputFile(File outDir, String baseName, String extensionWithDot) {
        File candidate = new File(outDir, baseName + extensionWithDot);
        int counter = 1;
        while (candidate.exists()) {
            candidate = new File(outDir, baseName + "_" + counter + extensionWithDot);
            counter++;
        }
        return candidate;
    }

    private MediaType detectMediaType(String fileName, String mimeType) {
        String ext = getExtensionLower(fileName);
        if (VIDEO_EXTENSIONS.contains(ext)) {
            return MediaType.VIDEO;
        }
        if (IMAGE_EXTENSIONS.contains(ext)) {
            return MediaType.IMAGE;
        }
        if (mimeType != null) {
            String lowerMime = mimeType.toLowerCase(Locale.US);
            if (lowerMime.startsWith("video/") || "application/mp2t".equals(lowerMime)) {
                return MediaType.VIDEO;
            }
            if (lowerMime.startsWith("image/")) {
                return MediaType.IMAGE;
            }
        }
        return MediaType.UNSUPPORTED;
    }

    private String getMimeTypeSafe(Uri uri) {
        try {
            return getContentResolver().getType(uri);
        } catch (Exception e) {
            return null;
        }
    }

    private String extractParentFolderFromUri(Uri uri) {
        String realPath = getRealPathFromURI(uri);
        if (realPath != null) {
            File parent = new File(realPath).getParentFile();
            if (parent != null) {
                String parentName = sanitizeFolderName(parent.getName());
                if (!parentName.isEmpty()
                        && !"0".equals(parentName)
                        && !"emulated".equalsIgnoreCase(parentName)
                        && !"Compressed".equalsIgnoreCase(parentName)) {
                    return parentName;
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && "content".equals(uri.getScheme())) {
            try (Cursor cursor = getContentResolver().query(
                    uri,
                    new String[]{MediaStore.MediaColumns.RELATIVE_PATH},
                    null,
                    null,
                    null
            )) {
                if (cursor != null && cursor.moveToFirst()) {
                    int idx = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH);
                    if (idx >= 0) {
                        String rel = cursor.getString(idx);
                        if (rel != null) {
                            while (rel.endsWith("/")) {
                                rel = rel.substring(0, rel.length() - 1);
                            }
                            int slash = rel.lastIndexOf('/');
                            String folder = slash >= 0 ? rel.substring(slash + 1) : rel;
                            folder = sanitizeFolderName(folder);
                            if (!folder.isEmpty() && !"Compressed".equalsIgnoreCase(folder)) {
                                return folder;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }

        return "";
    }

    private String sanitizeFolderName(String raw) {
        if (raw == null) return "";
        String cleaned = raw.replace('/', '_').replace('\\', '_').trim();
        if (".".equals(cleaned) || "..".equals(cleaned)) return "";
        return cleaned;
    }

    private String getRealPathFromURI(Uri uri) {
        if (uri == null) return null;

        if ("file".equalsIgnoreCase(uri.getScheme())) {
            return uri.getPath();
        }

        if ("com.android.externalstorage.documents".equals(uri.getAuthority())) {
            try {
                String docId = DocumentsContract.isTreeUri(uri) && !DocumentsContract.isDocumentUri(this, uri)
                        ? DocumentsContract.getTreeDocumentId(uri)
                        : DocumentsContract.getDocumentId(uri);
                String[] parts = docId.split(":", 2);
                if (parts.length == 2) {
                    if ("primary".equalsIgnoreCase(parts[0])) {
                        return Environment.getExternalStorageDirectory().getAbsolutePath() + "/" + parts[1];
                    }
                    File sdCandidate = new File("/storage/" + parts[0] + "/" + parts[1]);
                    if (sdCandidate.exists()) {
                        return sdCandidate.getAbsolutePath();
                    }
                }
            } catch (Exception ignored) {
            }
        }

        if ("com.android.providers.media.documents".equals(uri.getAuthority())) {
            try {
                String docId = DocumentsContract.getDocumentId(uri);
                String[] parts = docId.split(":", 2);
                if (parts.length == 2) {
                    Uri contentUri = null;
                    if ("image".equals(parts[0])) {
                        contentUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                    } else if ("video".equals(parts[0])) {
                        contentUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
                    } else if ("audio".equals(parts[0])) {
                        contentUri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                    }
                    if (contentUri != null) {
                        try (Cursor cursor = getContentResolver().query(
                                contentUri,
                                new String[]{MediaStore.MediaColumns.DATA},
                                "_id=?",
                                new String[]{parts[1]},
                                null
                        )) {
                            if (cursor != null && cursor.moveToFirst()) {
                                int index = cursor.getColumnIndex(MediaStore.MediaColumns.DATA);
                                if (index >= 0) {
                                    String path = cursor.getString(index);
                                    if (path != null && !path.isEmpty()) {
                                        return path;
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }

        if ("content".equalsIgnoreCase(uri.getScheme())) {
            try (Cursor cursor = getContentResolver().query(
                    uri,
                    new String[]{MediaStore.MediaColumns.DATA},
                    null,
                    null,
                    null
            )) {
                if (cursor != null && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndex(MediaStore.MediaColumns.DATA);
                    if (index >= 0) {
                        String path = cursor.getString(index);
                        if (path != null && !path.isEmpty()) {
                            return path;
                        }
                    }
                }
            } catch (Exception ignored) {
            }

            // Resolve third-party file manager content URIs (e.g. MiXplorer content://com.mixplorer.file/508!/Folder)
            String resolvedFromPath = resolvePathFromContentUriPath(uri);
            if (resolvedFromPath != null) {
                return resolvedFromPath;
            }
        }
        return null;
    }

    private String resolvePathFromContentUriPath(Uri uri) {
        String raw = uri.getPath();
        if (raw == null || raw.isEmpty()) return null;

        List<String> candidates = new ArrayList<>();
        candidates.add(raw);
        try {
            String decoded = URLDecoder.decode(raw, "UTF-8");
            if (!decoded.equals(raw)) {
                candidates.add(decoded);
            }
        } catch (Exception ignored) {
        }

        List<File> roots = new ArrayList<>();
        File primary = Environment.getExternalStorageDirectory();
        if (primary != null) roots.add(primary);
        File storageDir = new File("/storage");
        File[] volumes = storageDir.listFiles();
        if (volumes != null) {
            for (File v : volumes) {
                if (v.isDirectory() && !"self".equals(v.getName()) && !"emulated".equals(v.getName())) {
                    roots.add(v);
                }
            }
        }

        for (String p : candidates) {
            File direct = new File(p);
            if (direct.exists()) return direct.getAbsolutePath();

            int storageIdx = p.indexOf("/storage/");
            if (storageIdx >= 0) {
                File f = new File(p.substring(storageIdx));
                if (f.exists()) return f.getAbsolutePath();
            }

            int sdIdx = p.indexOf("/sdcard/");
            if (sdIdx >= 0 && primary != null) {
                String rel = p.substring(sdIdx + "/sdcard/".length());
                File f = new File(primary, rel);
                if (f.exists()) return f.getAbsolutePath();
            }

            // MiXplorer pattern: /<id>!/<relative-or-storage-path>
            int bangIdx = p.indexOf("!/");
            if (bangIdx >= 0 && bangIdx + 2 <= p.length()) {
                String afterBang = p.substring(bangIdx + 2);
                File underStorage = new File("/storage/" + afterBang);
                if (underStorage.exists()) return underStorage.getAbsolutePath();
                for (File root : roots) {
                    File f = new File(root, afterBang);
                    if (f.exists()) return f.getAbsolutePath();
                }
            }

            // Progressive leading-segment stripping for FileProvider prefixes (/external_files/..., /root/..., /508/...)
            String trimmed = p.startsWith("/") ? p.substring(1) : p;
            String cur = trimmed;
            for (int depth = 0; depth < 4 && !cur.isEmpty(); depth++) {
                for (File root : roots) {
                    File f = new File(root, cur);
                    if (f.exists()) return f.getAbsolutePath();
                }
                int slash = cur.indexOf('/');
                if (slash < 0 || slash + 1 >= cur.length()) break;
                cur = cur.substring(slash + 1);
            }
        }
        return null;
    }

    private String getFileName(Uri uri) {
        if (uri == null) return null;
        String result = null;
        if (uri.getScheme() != null && "content".equals(uri.getScheme())) {
            try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (index >= 0) result = cursor.getString(index);
                }
            } catch (Exception ignored) {
            }
        }
        if (result == null && uri.getPath() != null) {
            result = uri.getPath();
            int cut = result.lastIndexOf('/');
            if (cut != -1) result = result.substring(cut + 1);
        }
        return result;
    }

    private String getExtensionLower(String fileName) {
        if (fileName == null) return "";
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) return "";
        return fileName.substring(dot).toLowerCase(Locale.US);
    }

    private String stripBinPrefix(String fileName) {
        if (fileName == null || fileName.isEmpty()) return fileName;
        String cleaned = fileName.trim();
        // Android Gallery / MediaStore trash prefix: .trashed-1765432100-IMG_1234.jpg
        String noTrashed = cleaned.replaceFirst("(?i)^\\.trashed-\\d+-", "");
        if (!noTrashed.isEmpty()) cleaned = noTrashed;
        // Super Compressor Recycle Bin prefix: bin_1765432100000_0_IMG_1234.jpg
        String noBinFull = cleaned.replaceFirst("(?i)^bin_\\d+_\\d+_", "");
        if (!noBinFull.equals(cleaned) && !noBinFull.isEmpty()) {
            cleaned = noBinFull;
        } else {
            String noBinSimple = cleaned.replaceFirst("(?i)^bin_", "");
            if (!noBinSimple.equals(cleaned) && !noBinSimple.isEmpty()) {
                cleaned = noBinSimple;
            }
        }
        // Guard against stripping down to just an extension like ".mp4"
        if (cleaned.startsWith(".") && cleaned.indexOf('.', 1) < 0) {
            return fileName;
        }
        return cleaned.isEmpty() ? fileName : cleaned;
    }

    private String stripExtension(String fileName) {
        if (fileName == null) return "";
        int dot = fileName.lastIndexOf('.');
        if (dot > 0) return fileName.substring(0, dot);
        return fileName;
    }

    private boolean isFakeWebpName(String baseName, String origExt) {
        if (baseName == null || baseName.length() <= 5) return false;
        String ext = origExt != null ? origExt.toLowerCase(Locale.US) : "";
        if (!".jpg".equals(ext) && !".jpeg".equals(ext)) return false;
        String lower = baseName.toLowerCase(Locale.US);
        return lower.endsWith("_webp") || lower.endsWith(".webp");
    }

    private String stripFakeWebpSuffix(String baseName, String origExt) {
        if (baseName == null || baseName.isEmpty()) return baseName;
        String ext = origExt != null ? origExt.toLowerCase(Locale.US) : "";
        if (!".jpg".equals(ext) && !".jpeg".equals(ext) && !".webp".equals(ext)) return baseName;
        String cleaned = baseName;
        while (cleaned.length() > 5) {
            String lower = cleaned.toLowerCase(Locale.US);
            if (lower.endsWith("_webp") || lower.endsWith(".webp")) {
                cleaned = cleaned.substring(0, cleaned.length() - 5);
            } else {
                break;
            }
        }
        return cleaned;
    }

    private String copyToCache(Uri uri, String ext) {
        String suffix = (ext != null && !ext.isEmpty()) ? ext : "";
        File tempFile = new File(getCacheDir(), "temp_input_" + System.currentTimeMillis() + suffix);
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(tempFile)) {
            if (in == null) return null;
            byte[] buffer = new byte[8192];
            int len;
            while ((len = in.read(buffer)) > 0) {
                out.write(buffer, 0, len);
            }
            return tempFile.getAbsolutePath();
        } catch (Exception e) {
            tempFile.delete();
            return null;
        }
    }

    private boolean moveOrCopyFile(File src, File dst) {
        long srcTime = src != null && src.exists() ? src.lastModified() : 0L;
        if (src.renameTo(dst)) {
            return true;
        }
        if (copyFile(src, dst)) {
            if (srcTime > 0) {
                applyFileTimestamp(dst, srcTime);
            }
            src.delete();
            return true;
        }
        return false;
    }

    private boolean copyFile(File src, File dst) {
        try (InputStream in = new FileInputStream(src);
             OutputStream out = new FileOutputStream(dst)) {
            byte[] buffer = new byte[8192];
            int len;
            while ((len = in.read(buffer)) > 0) {
                out.write(buffer, 0, len);
            }
            return true;
        } catch (Exception e) {
            dst.delete();
            return false;
        }
    }

    private String filterHarmlessFfmpegLogs(String logs) {
        if (logs == null || logs.trim().isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String line : logs.split("\\r?\\n")) {
            String low = line.toLowerCase(Locale.US);
            boolean skip = false;
            for (String pat : HARMLESS_FFMPEG_LOG_PATTERNS) {
                if (low.contains(pat)) {
                    skip = true;
                    break;
                }
            }
            if (!skip && !line.trim().isEmpty()) {
                sb.append(line).append('\n');
            }
        }
        String filtered = sb.toString().trim();
        return filtered.isEmpty() ? logs.trim() : filtered;
    }

    private void appendErrorLog(File dir, String origName, String logs) {
        try {
            File errorFile = new File(dir, "error_log.txt");
            String cleanLogs = filterHarmlessFfmpegLogs(logs);
            try (FileOutputStream fos = new FileOutputStream(errorFile, true)) {
                fos.write(("\n--- Error on " + origName + " ---\n").getBytes());
                if (!cleanLogs.isEmpty()) {
                    fos.write(cleanLogs.getBytes());
                    fos.write('\n');
                }
            }
        } catch (Exception ignored) {
        }
    }

    private String escapeQuotes(String path) {
        return path.replace("\"", "\\\"");
    }
}
