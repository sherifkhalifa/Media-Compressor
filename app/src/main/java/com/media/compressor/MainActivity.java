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
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.ExifInterface;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StrictMode;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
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
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {

    private static final int REQ_NOTIFICATIONS = 101;
    private static final int REQ_STORAGE_LEGACY = 102;
    private static final int REQ_TRASH = 123;
    private static final int REQ_PICK_FILES = 201;
    private static final int REQ_PICK_SINGLE_FOLDER_SAF = 202;
    private static final int REQ_EXPORT_BACKUP = 301;
    private static final int REQ_IMPORT_BACKUP = 302;

    private static final int NOTIFY_ID = 1;
    private static final String CHANNEL_ID = "CompressorChannel";

    private static final String PREFS_NAME = "super_compressor_prefs";
    private static final String KEY_DEFAULT_PRESET = "default_preset_json";
    private static final String KEY_CUSTOM_PRESETS = "custom_presets_json";
    private static final String KEY_CUSTOM_SAVE_PATH = "custom_save_path";
    private static final String KEY_AUTO_START_SHARE = "auto_start_share";
    private static final String KEY_PRESERVE_METADATA = "preserve_metadata";
    private static final String KEY_DELETE_ORIGINAL_DEFAULT = "delete_original_default";
    private static final String KEY_CREATE_PARENT_FOLDER = "create_parent_folder";
    private static final String KEY_AUTO_NOMEDIA = "auto_create_nomedia";
    private static final String KEY_HISTORY = "compression_history_json";
    private static final String KEY_RECYCLE_BIN = "recycle_bin_json";
    private static final int MAX_HISTORY_ENTRIES = 200;
    private static final long RECYCLE_RETENTION_DAYS = 30L;
    private static final long RECYCLE_RETENTION_MS = RECYCLE_RETENTION_DAYS * 24L * 60L * 60L * 1000L;

    private static final long MIN_VIDEO_BITRATE_BPS = 350_000L;

    private static final String CODEC_HEVC = "hevc_mediacodec";
    private static final String CODEC_H264 = "h264_mediacodec";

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
    private static final int BTN_DANGER_RED = 0xFFC62828;
    private static final int BTN_DANGER_RED_PRESSED = 0xFF8E0000;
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

    private NotificationManager notificationManager;
    private Notification.Builder notificationBuilder;

    private ProgressBar progressFileBar;
    private ProgressBar progressTotalBar;
    private TextView progressFileTitleView;
    private TextView progressFileStageView;
    private TextView progressTotalLabelView;
    private TextView progressEtaView;

    private Preset activePreset;
    private boolean isProcessing = false;
    private List<ProcessedRecord> pendingTrashRecords;
    private Runnable pendingTrashCompleteCallback;

    private Runnable currentBackAction;
    private boolean isOnLauncherScreen = false;
    private boolean isOnSettingsScreen = false;

    private Button permissionButton;
    private TextView statusText;
    private TextView activeConfigText;
    private TextView mainSaveFolderLabel;
    private Switch mainAutoStartSwitch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        StrictMode.VmPolicy.Builder builder = new StrictMode.VmPolicy.Builder();
        StrictMode.setVmPolicy(builder.build());

        activePreset = loadDefaultPreset();

        requestNotificationPermissionIfNeeded();
        ensureSaveBaseDir();
        new Thread(this::purgeExpiredRecycleBin).start();

        Intent intent = getIntent();
        String action = intent != null ? intent.getAction() : null;

        if (Intent.ACTION_SEND.equals(action) || Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            if (!hasStoragePermission()) {
                requestStoragePermission(true);
                return;
            }
            handleShareIntent(intent);
            return;
        }

        buildLauncherMenu();
    }

    @Override
    public void onBackPressed() {
        if (currentBackAction != null) {
            currentBackAction.run();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onResume() {
        super.onResume();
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
        List<Preset> list = loadCustomPresets();
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).name.equalsIgnoreCase(preset.name)) {
                list.set(i, preset.copy());
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            list.add(preset.copy());
        }
        saveCustomPresets(list);
    }

    private File getDefaultCompressedDir() {
        return new File(Environment.getExternalStorageDirectory(), "DCIM/Compressed");
    }

    private File ensureSaveBaseDir() {
        String custom = prefs().getString(KEY_CUSTOM_SAVE_PATH, null);
        File dir = (custom != null && !custom.trim().isEmpty())
                ? new File(custom.trim())
                : getDefaultCompressedDir();
        if (!dir.exists()) {
            if (!dir.mkdirs()) {
                dir = getDefaultCompressedDir();
                if (!dir.exists()) dir.mkdirs();
            }
        }
        return dir;
    }

    private void setCustomSavePath(String path) {
        if (path == null || path.trim().isEmpty()) {
            prefs().edit().remove(KEY_CUSTOM_SAVE_PATH).commit();
        } else {
            prefs().edit().putString(KEY_CUSTOM_SAVE_PATH, path.trim()).commit();
        }
        updateMainConfigSummary();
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
                .commit();
        updateMainConfigSummary();
    }

    // --- SCREEN 1: MAIN MENU ---
    private void buildLauncherMenu() {
        setTitle("Super Compressor");
        currentBackAction = null;
        isOnLauncherScreen = true;
        isOnSettingsScreen = false;

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = dp(20);
        root.setPadding(pad, dp(16), pad, dp(24));

        activeConfigText = new TextView(this);
        activeConfigText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        activeConfigText.setGravity(Gravity.CENTER);
        activeConfigText.setPadding(0, dp(4), 0, dp(14));
        root.addView(activeConfigText);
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

    private void updateMainConfigSummary() {
        File saveDir = ensureSaveBaseDir();
        String relSave = formatRelativePathForDisplay(saveDir);
        boolean keepParent = isCreateParentFolderEnabled();
        if (mainSaveFolderLabel != null) {
            mainSaveFolderLabel.setText("Save to: " + relSave + (keepParent ? "/<ParentFolder>/" : "/"));
        }
        if (activeConfigText == null || activePreset == null) return;
        String shareMode = isAutoStartOnShare() ? "Auto-start ON" : "1-tap Confirm";
        String metaMode = isPreserveMetadataEnabled() ? "ON" : "OFF";
        String delMode = isDeleteOriginalDefault() ? "ON (30d Bin)" : "OFF";
        activeConfigText.setText(
                "Active Preset: " + activePreset.name + "\n"
                        + describePresetFull(activePreset) + "\n"
                        + "Save Folder: " + relSave + "  |  Share: " + shareMode + "\n"
                        + "Preserve Tags: " + metaMode + "  |  Delete Originals: " + delMode
        );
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
        TextView label = new TextView(this);
        label.setText("Save to: " + relPath + (createParentFolder ? "/<ParentFolder>/" : "/"));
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

        presetGroup.setOnCheckedChangeListener((group, checkedId) -> {
            View v = group.findViewById(checkedId);
            if (v == null || !(v.getTag() instanceof Integer)) return;
            int idx = (Integer) v.getTag();
            if (idx < 0 || idx >= allPresets.size()) return;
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
        });

        fmtGroup.setOnCheckedChangeListener((group, checkedId) -> {
            View v = group.findViewById(checkedId);
            if (v == null || !(v.getTag() instanceof Integer)) return;
            int idx = (Integer) v.getTag();
            if (idx >= 0 && idx < fmtValues.length) {
                working.imageFormat = fmtValues[idx];
            }
        });

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(1, dp(12)));
        content.addView(spacer);

        Button useBtn = createStyledButton("Use This Preset", BTN_SUCCESS_GREEN, BTN_SUCCESS_GREEN_PRESSED, Color.WHITE);
        useBtn.setOnClickListener(v -> {
            if (onChosen != null) onChosen.onSelected(working);
        });
        content.addView(useBtn, createButtonLayoutParams());

        Button saveDefaultBtn = createStyledButton("Save as Default", BTN_BASIC_INDIGO, BTN_BASIC_INDIGO_PRESSED, Color.WHITE);
        saveDefaultBtn.setOnClickListener(v -> {
            saveDefaultPreset(working);
            Toast.makeText(this, "Saved \"" + working.name + "\" as default.", Toast.LENGTH_SHORT).show();
        });
        content.addView(saveDefaultBtn, createButtonLayoutParams());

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
        final int[] resVals = new int[]{0, 1080, 720};
        final String[] resLabels = new String[]{
                "Original resolution (Keep source dimensions)",
                "Cap at 1080p",
                "Cap at 720p"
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
        final int[] imgResVals = new int[]{0, 2048, 1280};
        final String[] imgResLabels = new String[]{
                "Original dimensions",
                "Max 2048px longest side",
                "Max 1280px longest side"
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
            if (onChosen != null) onChosen.onSelected(working);
        });
        content.addView(applyBtn, createButtonLayoutParams());

        Button saveNamedBtn = createStyledButton("Save as Named Preset", BTN_ADV_PURPLE, BTN_ADV_PURPLE_PRESSED, Color.WHITE);
        saveNamedBtn.setOnClickListener(v -> {
            EditText nameInput = new EditText(this);
            nameInput.setHint("My Custom Preset");
            new AlertDialog.Builder(this)
                    .setTitle("Save Named Preset")
                    .setView(nameInput)
                    .setPositiveButton("Save", (d, w) -> {
                        String n = nameInput.getText().toString().trim();
                        if (n.isEmpty()) n = "Custom Preset";
                        working.name = n;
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

        Button useBtn = createStyledButton("Use Current Folder as Save Location", BTN_SUCCESS_GREEN, BTN_SUCCESS_GREEN_PRESSED, Color.WHITE);
        useBtn.setOnClickListener(v -> {
            setCustomSavePath(currentDirHolder[0].getAbsolutePath());
            Toast.makeText(this, "Save location set to " + formatRelativePathForDisplay(currentDirHolder[0]), Toast.LENGTH_SHORT).show();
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
                        setCustomSavePath(sub.getAbsolutePath());
                        Toast.makeText(this, "Using folder: " + formatRelativePathForDisplay(sub), Toast.LENGTH_SHORT).show();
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
                    setCustomSavePath(target.getAbsolutePath());
                    String msg = exactMatchHolder[0] != null
                            ? "Using existing folder: " + formatRelativePathForDisplay(target)
                            : "Created & using: " + formatRelativePathForDisplay(target);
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
                    activePreset = chosen;
                    showSettingsScreen();
                },
                this::showSettingsScreen
        ));
        content.addView(basicPresetsBtn, createButtonLayoutParams());

        Button advPresetsBtn = createStyledButton("Advanced Presets", BTN_ADV_PURPLE, BTN_ADV_PURPLE_PRESSED, Color.WHITE);
        advPresetsBtn.setOnClickListener(v -> showAdvancedPresetScreen(
                activePreset,
                chosen -> {
                    activePreset = chosen;
                    showSettingsScreen();
                },
                this::showSettingsScreen
        ));
        content.addView(advPresetsBtn, createButtonLayoutParams());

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
        metaCard.addView(preserveMetaCheck, createMatchWrapParams(dp(4)));

        TextView metaNote = new TextView(this);
        metaNote.setText("Default: ON. Losslessly splices original image metadata blocks (JPEG APP1 EXIF/XMP, APP2 ICC, APP13, COM; PNG chunks with CRC check; WebP EXIF/XMP/ICCP + VP8X), copies video tags & chapters, and restores original Date Modified.");
        metaNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        metaNote.setTextColor(0xFF166534);
        metaNote.setSingleLine(false);
        metaCard.addView(metaNote, createMatchWrapParams(0));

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
        delCard.addView(deleteOrigSwitch, createMatchWrapParams(dp(4)));

        TextView delNote = new TextView(this);
        delNote.setText("Deleted originals go to the 30-day Recycle Bin (History → Recycle Bin tab) where you can restore them anytime before automatic removal.");
        delNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        delNote.setTextColor(0xFF991B1B);
        delNote.setSingleLine(false);
        delCard.addView(delNote, createMatchWrapParams(0));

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

        // 4. Backup & Restore
        content.addView(makeSectionTitle("Backup & Restore"));

        TextView backupDesc = new TextView(this);
        backupDesc.setText("Export your default preset, custom saved presets, dates/tags setting, delete originals default, folder options (.nomedia & parent folder), share auto-start toggle, and save location to a JSON file—or restore them from a previous backup.");
        backupDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        backupDesc.setSingleLine(false);
        backupDesc.setPadding(0, 0, 0, dp(10));
        content.addView(backupDesc);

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
                .setMessage("Restore default preset, keep dates & tags ON, turn delete originals default OFF, turn create parent folder OFF, turn auto-create .nomedia ON, turn Auto-start on Share OFF, and reset the save folder to DCIM/Compressed? (Custom saved presets and history are kept.)")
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

        content.addView(aboutCard, createMatchWrapParams(dp(14)));

        setContentView(screen);
    }

    // --- SCREEN 8: SHARE CONFIRMATION (SEPARATE WINDOW) ---
    private void showShareConfirmationScreen(ArrayList<MediaItem> items, Preset batchPreset) {
        showShareConfirmationScreen(items, batchPreset, isDeleteOriginalDefault(), isCreateParentFolderEnabled());
    }

    private void showShareConfirmationScreen(ArrayList<MediaItem> items, Preset batchPreset, boolean deleteOrigInitial) {
        showShareConfirmationScreen(items, batchPreset, deleteOrigInitial, isCreateParentFolderEnabled());
    }

    private void showShareConfirmationScreen(ArrayList<MediaItem> items, Preset batchPreset, boolean deleteOrigInitial, boolean createParentInitial) {
        LinearLayout content = new LinearLayout(this);
        LinearLayout screen = createSubScreenBase("Share to Super Compressor", this::finish, content);

        final boolean[] deleteOrigHolder = new boolean[]{deleteOrigInitial};
        final boolean[] createParentHolder = new boolean[]{createParentInitial};
        final TextView[] shareSaveLabelRef = new TextView[]{null};

        int vidCount = 0;
        int imgCount = 0;
        for (MediaItem m : items) {
            if (m.mediaType == MediaType.VIDEO) vidCount++;
            else if (m.mediaType == MediaType.IMAGE) imgCount++;
        }

        TextView filesHeader = new TextView(this);
        filesHeader.setText("Ready to compress " + items.size() + " file(s): " + vidCount + " video(s), " + imgCount + " image(s)");
        filesHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        filesHeader.setTypeface(Typeface.DEFAULT_BOLD);
        filesHeader.setSingleLine(false);
        filesHeader.setPadding(0, dp(4), 0, dp(8));
        content.addView(filesHeader);

        TextView detailsView = new TextView(this);
        detailsView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        detailsView.setSingleLine(false);
        detailsView.setPadding(0, 0, 0, dp(10));
        detailsView.setText("Preset: " + batchPreset.name + "\n" + describePresetFull(batchPreset));
        content.addView(detailsView);

        // Save Folder display + Change / Subfolder right on Share window
        LinearLayout saveCard = buildSaveFolderCard(
                createParentHolder[0],
                false,
                shareSaveLabelRef,
                () -> showSaveLocationScreen(() -> showShareConfirmationScreen(items, batchPreset, deleteOrigHolder[0], createParentHolder[0])),
                () -> showCreateSubfolderDialog(
                        getDefaultCompressedDir(),
                        () -> showShareConfirmationScreen(items, batchPreset, deleteOrigHolder[0], createParentHolder[0])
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

        Button compressBtn = createStyledButton("Compress Now", BTN_SUCCESS_GREEN, BTN_SUCCESS_GREEN_PRESSED, Color.WHITE);
        compressBtn.setOnClickListener(v -> {
            setAutoStartOnShare(autoStartSwitch.isChecked());
            if (deleteOrigHolder[0]) {
                new AlertDialog.Builder(this)
                        .setTitle("Confirm Delete Originals")
                        .setMessage("After compression succeeds, " + items.size() + " original file(s) will be moved to the 30-day Recycle Bin (History → Recycle Bin). Start now?")
                        .setPositiveButton("Confirm & Start", (d, w) -> startCompression(items, batchPreset, true, true, createParentHolder[0]))
                        .setNegativeButton("Cancel", null)
                        .show();
            } else {
                startCompression(items, batchPreset, true, false, createParentHolder[0]);
            }
        });
        content.addView(compressBtn, createButtonLayoutParams());

        Button basicPresetBtn = createStyledButton("Basic Presets", BTN_BASIC_INDIGO, BTN_BASIC_INDIGO_PRESSED, Color.WHITE);
        basicPresetBtn.setOnClickListener(v -> showBasicPresetScreen(
                batchPreset,
                chosen -> showShareConfirmationScreen(items, chosen, deleteOrigHolder[0], createParentHolder[0]),
                () -> showShareConfirmationScreen(items, batchPreset, deleteOrigHolder[0], createParentHolder[0])
        ));
        content.addView(basicPresetBtn, createButtonLayoutParams());

        Button advPresetBtn = createStyledButton("Advanced Presets", BTN_ADV_PURPLE, BTN_ADV_PURPLE_PRESSED, Color.WHITE);
        advPresetBtn.setOnClickListener(v -> showAdvancedPresetScreen(
                batchPreset,
                chosen -> showShareConfirmationScreen(items, chosen, deleteOrigHolder[0], createParentHolder[0]),
                () -> showShareConfirmationScreen(items, batchPreset, deleteOrigHolder[0], createParentHolder[0])
        ));
        content.addView(advPresetBtn, createButtonLayoutParams());

        Button cancelBtn = createStyledButton("Cancel", BTN_SLATE, BTN_SLATE_PRESSED, Color.WHITE);
        cancelBtn.setOnClickListener(v -> finish());
        content.addView(cancelBtn, createButtonLayoutParams());

        setContentView(screen);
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

        if (rawUris.isEmpty()) {
            Toast.makeText(this, "No supported photo, video, or .ts files found.", Toast.LENGTH_SHORT).show();
            finish();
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
                    finish();
                    return;
                }

                if (isAutoStartOnShare()) {
                    if (isDeleteOriginalDefault()) {
                        new AlertDialog.Builder(this)
                                .setTitle("Confirm Delete Originals")
                                .setMessage("Delete originals is enabled by default. After compressing " + items.size() + " file(s), originals will be moved to the 30-day Recycle Bin. Start now?")
                                .setPositiveButton("Confirm & Start", (d, w) -> startCompression(items, activePreset, true, true))
                                .setNeutralButton("Review Options", (d, w) -> showShareConfirmationScreen(items, activePreset.copy(), true))
                                .setNegativeButton("Cancel", (d, w) -> finish())
                                .setOnCancelListener(d -> finish())
                                .show();
                    } else {
                        startCompression(items, activePreset, true, false);
                    }
                } else {
                    showShareConfirmationScreen(items, activePreset.copy(), isDeleteOriginalDefault());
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
                    deletedIds.add(r.itemId);
                }
                markHistoryOriginalsDeleted(deletedIds);
                Toast.makeText(this, "Original file(s) moved to trash.", Toast.LENGTH_SHORT).show();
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
        setTitle("Compressing Media");
        currentBackAction = () -> Toast.makeText(this, "Compression in progress. Please wait...", Toast.LENGTH_SHORT).show();

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));

        TextView title = new TextView(this);
        title.setText("Compressing Media...");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, 0, 0, dp(4));
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Preset: " + presetName + "  •  " + totalFiles + " file(s)");
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setPadding(0, 0, 0, dp(18));
        root.addView(sub);

        // Card 1: Current File Progress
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

        progressFileStageView = new TextView(this);
        progressFileStageView.setText("Starting...");
        progressFileStageView.setTextColor(0xFF334155);
        progressFileStageView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        progressFileStageView.setPadding(0, dp(4), 0, dp(8));
        fileCard.addView(progressFileStageView);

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
        progressEtaView.setText("Elapsed: 0s  •  Estimating time remaining...");
        progressEtaView.setTextColor(0xFF166534);
        progressEtaView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        progressEtaView.setTypeface(Typeface.DEFAULT_BOLD);
        progressEtaView.setSingleLine(false);
        totalCard.addView(progressEtaView);

        root.addView(totalCard, createMatchWrapParams(dp(12)));

        scroll.addView(root);
        outer.addView(scroll);
        setContentView(outer);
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
        if (isProcessing || items == null || items.isEmpty()) return;
        isProcessing = true;

        final Preset preset = presetUsed != null ? presetUsed.copy() : Preset.createBalancedDefault();
        final boolean preserveMeta = isPreserveMetadataEnabled();
        final File saveBaseDir = ensureSaveBaseDir();
        final int totalFiles = items.size();

        showCompressionProgressScreen(preset.name, totalFiles);

        notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Compression Progress",
                    NotificationManager.IMPORTANCE_LOW
            );
            notificationManager.createNotificationChannel(channel);
            notificationBuilder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            notificationBuilder = new Notification.Builder(this);
        }

        notificationBuilder.setContentTitle("Super Compressor")
                .setContentText("Preparing " + totalFiles + " file(s)...")
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setOngoing(true)
                .setProgress(1000, 0, false);
        notificationManager.notify(NOTIFY_ID, notificationBuilder.build());

        final long batchStartMs = System.currentTimeMillis();
        final double[] maxTotalFractionSeen = new double[]{0.0};
        final int[] completedFilesHolder = new int[]{0};
        final double[] currentFileFracHolder = new double[]{0.0};
        final boolean[] currentFileIndetHolder = new boolean[]{false};
        final String[] currentFileTitleHolder = new String[]{"Preparing..."};
        final String[] currentFileStageHolder = new String[]{"Starting..."};
        final double[] totalWeightHolder = new double[]{Math.max(1, totalFiles)};
        final double[] completedWeightHolder = new double[]{0.0};
        final double[] currentWeightHolder = new double[]{1.0};
        final long[] lastUiPushMs = new long[]{0L};

        final Handler uiHandler = new Handler(Looper.getMainLooper());
        final Runnable pushUiSnapshot = () -> {
            if (!isProcessing || isFinishing() || isDestroyed()) return;
            double totalFrac = (completedWeightHolder[0] + currentFileFracHolder[0] * currentWeightHolder[0]) / totalWeightHolder[0];
            if (totalFrac < maxTotalFractionSeen[0]) {
                totalFrac = maxTotalFractionSeen[0];
            }
            if (totalFrac > 1.0) totalFrac = 1.0;
            maxTotalFractionSeen[0] = totalFrac;

            int filePermille = (int) Math.round(Math.max(0.0, Math.min(1.0, currentFileFracHolder[0])) * 1000.0);
            int totalPermille = (int) Math.round(totalFrac * 1000.0);
            int totalPct = (int) Math.round(totalFrac * 100.0);

            long elapsedMs = System.currentTimeMillis() - batchStartMs;
            String etaPart;
            if ((totalFrac >= 0.02 && elapsedMs >= 1500) || completedFilesHolder[0] >= 1) {
                if (totalFrac > 0.005) {
                    long remMs = (long) (elapsedMs * ((1.0 - totalFrac) / totalFrac));
                    etaPart = "Est. remaining: ~" + formatDurationShort(remMs);
                } else {
                    etaPart = "Estimating time remaining...";
                }
            } else {
                etaPart = "Estimating time remaining...";
            }

            if (progressFileTitleView != null) {
                progressFileTitleView.setText(currentFileTitleHolder[0]);
            }
            if (progressFileStageView != null) {
                progressFileStageView.setText(currentFileStageHolder[0]);
            }
            if (progressFileBar != null) {
                progressFileBar.setIndeterminate(currentFileIndetHolder[0]);
                if (!currentFileIndetHolder[0]) {
                    progressFileBar.setProgress(filePermille);
                }
            }
            if (progressTotalLabelView != null) {
                progressTotalLabelView.setText("Total Progress: " + totalPct + "%  (" + completedFilesHolder[0] + " / " + totalFiles + " files)");
            }
            if (progressTotalBar != null) {
                progressTotalBar.setProgress(totalPermille);
            }
            if (progressEtaView != null) {
                progressEtaView.setText("Elapsed: " + formatDurationShort(elapsedMs) + "  •  " + etaPart);
            }

            if (notificationManager != null && notificationBuilder != null) {
                notificationBuilder
                        .setContentTitle("Super Compressor (" + totalPct + "%)")
                        .setContentText(currentFileStageHolder[0] + " • " + etaPart)
                        .setProgress(1000, totalPermille, false);
                notificationManager.notify(NOTIFY_ID, notificationBuilder.build());
            }
        };

        final Runnable etaTicker = new Runnable() {
            @Override
            public void run() {
                if (!isProcessing || isFinishing() || isDestroyed()) return;
                pushUiSnapshot.run();
                uiHandler.postDelayed(this, 1000L);
            }
        };
        uiHandler.postDelayed(etaTicker, 1000L);

        new Thread(() -> {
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
            Set<String> destinationPaths = new LinkedHashSet<>();
            long totalOriginalBytes = 0;
            long totalOutputBytes = 0;
            final String batchId = "batch_" + batchStartMs;

            for (int i = 0; i < totalFiles; i++) {
                final MediaItem item = items.get(i);
                final int currentFileNum = i + 1;
                final double thisWeight = itemWeights[i];
                final String origName = item.displayName != null ? item.displayName : getFileName(item.uri);
                final String ext = getExtensionLower(origName);

                currentWeightHolder[0] = thisWeight;
                currentFileTitleHolder[0] = "File " + currentFileNum + " of " + totalFiles + ": " + origName;
                currentFileFracHolder[0] = 0.0;
                currentFileIndetHolder[0] = false;
                currentFileStageHolder[0] = "Preparing...";
                uiHandler.post(pushUiSnapshot);

                File inputFile;
                boolean deleteTempInputAfter = false;
                String resolvedOrigPath = item.sourceFile != null
                        ? item.sourceFile.getAbsolutePath()
                        : getRealPathFromURI(item.uri);
                long origLastModifiedMs = queryOriginalLastModifiedMs(item, resolvedOrigPath);

                if (item.sourceFile != null && item.sourceFile.exists()) {
                    inputFile = item.sourceFile;
                } else {
                    currentFileStageHolder[0] = "Copying file to cache...";
                    currentFileIndetHolder[0] = true;
                    uiHandler.post(pushUiSnapshot);

                    String inputPath = copyToCache(item.uri, ext);
                    if (inputPath == null) {
                        hasError = true;
                        completedWeightHolder[0] += thisWeight;
                        completedFilesHolder[0] = currentFileNum;
                        continue;
                    }
                    inputFile = new File(inputPath);
                    if (preserveMeta && origLastModifiedMs > 0) {
                        applyFileTimestamp(inputFile, origLastModifiedMs);
                    }
                    deleteTempInputAfter = true;
                }

                long originalSize = inputFile.length();
                String baseName = stripExtension(origName);
                if (baseName.isEmpty()) {
                    baseName = "compressed_" + System.currentTimeMillis();
                }

                File outDir = saveBaseDir;
                if (createParentFolder
                        && item.parentFolder != null
                        && !item.parentFolder.isEmpty()
                        && !item.parentFolder.equalsIgnoreCase(saveBaseDir.getName())) {
                    outDir = new File(saveBaseDir, item.parentFolder);
                }
                if (!outDir.exists()) {
                    outDir.mkdirs();
                }
                ensureNoMediaFile(outDir);

                final double baseFileFrac = deleteTempInputAfter ? 0.10 : 0.0;
                final ProgressCallback fileReporter = (rawFrac, stage, indeterminate) -> {
                    double mapped = baseFileFrac + (Math.max(0.0, Math.min(1.0, rawFrac)) * (1.0 - baseFileFrac));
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
                if (item.mediaType == MediaType.VIDEO) {
                    outFile = compressVideoWithGuard(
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
                } else {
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
                }

                if (outFile != null && outFile.exists() && outFile.length() > 0) {
                    if (preserveMeta && origLastModifiedMs > 0) {
                        applyFileTimestamp(outFile, origLastModifiedMs);
                    }
                    MediaScannerConnection.scanFile(this, new String[]{outFile.getAbsolutePath()}, null, null);
                    long outputBytes = outFile.length();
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
                    createdRecords.add(rec);

                    destinationPaths.add(outDir.getAbsolutePath());
                    totalOriginalBytes += originalSize;
                    totalOutputBytes += outputBytes;
                } else {
                    hasError = true;
                }

                if (deleteTempInputAfter) {
                    inputFile.delete();
                }

                completedWeightHolder[0] += thisWeight;
                completedFilesHolder[0] = currentFileNum;
                currentFileFracHolder[0] = 1.0;
                currentFileIndetHolder[0] = false;
                currentFileStageHolder[0] = "Finished " + origName;
                uiHandler.post(pushUiSnapshot);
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

            int autoTrashed = 0;
            if (deleteOriginalsToBin && !createdRecords.isEmpty()) {
                Set<String> movedIds = new HashSet<>();
                synchronized (recycleLock) {
                    JSONArray binArr = loadRecycleBinArray();
                    int seq = 0;
                    for (ProcessedRecord rec : createdRecords) {
                        if (rec.origPath == null || rec.origPath.isEmpty()) continue;
                        File origF = new File(rec.origPath);
                        if (!origF.exists()) continue;
                        if (rec.newPath != null && origF.getAbsolutePath().equalsIgnoreCase(rec.newPath)) {
                            continue;
                        }
                        if (moveLocalFileToRecycleBin(origF, origF.getAbsolutePath(), rec.origName, true, rec.itemId, binArr, seq++)) {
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
                autoTrashed = movedIds.size();
            }

            final boolean finalError = hasError;
            final long finalOrigBytes = totalOriginalBytes;
            final long finalOutBytes = totalOutputBytes;
            final int finalAutoTrashed = autoTrashed;

            runOnUiThread(() -> {
                isProcessing = false;
                uiHandler.removeCallbacks(etaTicker);
                if (notificationManager != null) {
                    notificationManager.cancel(NOTIFY_ID);
                }

                if (createdRecords.isEmpty()) {
                    Toast.makeText(this, "No files succeeded. Check error_log.txt", Toast.LENGTH_LONG).show();
                    if (finishAfter) {
                        finish();
                    } else {
                        buildLauncherMenu();
                    }
                    return;
                }

                showCompletionScreen(
                        createdRecords,
                        totalFiles,
                        finalOrigBytes,
                        finalOutBytes,
                        targetOpenDir,
                        finalError,
                        finishAfter,
                        finalAutoTrashed
                );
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
        Runnable onDone = finishOnDone ? this::finish : this::buildLauncherMenu;
        LinearLayout content = new LinearLayout(this);
        LinearLayout screen = createSubScreenBase("Compression Complete", onDone, content);

        long diffBytes = totalOrigBytes - totalOutBytes;
        int savedPct = totalOrigBytes > 0
                ? (int) Math.round((diffBytes * 100.0) / totalOrigBytes)
                : 0;
        String savedLine = diffBytes >= 0
                ? "Saved space: " + formatSizeMb(diffBytes) + " (" + savedPct + "% saved)"
                : "Size change: +" + formatSizeMb(-diffBytes) + " (" + Math.abs(savedPct) + "% larger)";
        String binLine = autoTrashedCount > 0
                ? "\nMoved to 30-day Recycle Bin: " + autoTrashedCount + " original file(s)"
                : "";

        LinearLayout summaryCard = new LinearLayout(this);
        summaryCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sBg = new GradientDrawable();
        sBg.setCornerRadius(dp(12));
        sBg.setColor(hadError ? 0xFFFFFBEB : 0xFFF0FDF4);
        sBg.setStroke(dp(1), hadError ? 0xFFF59E0B : BTN_SUCCESS_GREEN);
        summaryCard.setBackground(sBg);
        summaryCard.setPadding(dp(14), dp(14), dp(14), dp(14));

        TextView summaryTv = new TextView(this);
        summaryTv.setText(String.format(
                Locale.getDefault(),
                "%s\nCompressed: %d of %d file(s)\nSize: %s → %s\n%s%s\nSaved to: %s",
                hadError ? "Completed with some errors (check error_log.txt)" : "All files compressed successfully!",
                records.size(),
                totalAttempted,
                formatSizeMb(totalOrigBytes),
                formatSizeMb(totalOutBytes),
                savedLine,
                binLine,
                formatRelativePathForDisplay(targetOpenDir)
        ));
        summaryTv.setTextColor(0xFF0F172A);
        summaryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        summaryTv.setSingleLine(false);
        summaryCard.addView(summaryTv);
        content.addView(summaryCard, createMatchWrapParams(dp(16)));

        int existingOrigCount = 0;
        int movableNewCount = 0;
        for (ProcessedRecord r : records) {
            if (isOriginalRecordExisting(r)) existingOrigCount++;
            if (isNewRecordExisting(r) && canMoveToOriginalFolder(r) && !r.movedToOriginal) movableNewCount++;
        }

        Button deleteOrigBtn = createStyledButton(
                existingOrigCount > 0
                        ? "Move Originals to Recycle Bin (" + existingOrigCount + ")"
                        : "Originals Moved to Recycle Bin ✓",
                BTN_DANGER_RED,
                BTN_DANGER_RED_PRESSED,
                Color.WHITE
        );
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
                    .setPositiveButton("Move to Bin", (d, w) -> deleteOriginalRecordsWithFallback(existingList, () ->
                            showCompletionScreen(records, totalAttempted, totalOrigBytes, totalOutBytes, targetOpenDir, hadError, finishOnDone, autoTrashedCount)
                    ))
                    .setNegativeButton("Keep", null)
                    .show();
        });
        content.addView(deleteOrigBtn, createButtonLayoutParams());

        Button moveReplaceBtn = createStyledButton(
                movableNewCount > 0
                        ? "Move New to Original Location & Replace (" + movableNewCount + ")"
                        : "Moved to Original Location ✓",
                BTN_ADV_PURPLE,
                BTN_ADV_PURPLE_PRESSED,
                Color.WHITE
        );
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
                    .setPositiveButton("Move & Replace", (d, w) -> moveNewRecordsToOriginalAndReplace(movableList, () ->
                            showCompletionScreen(records, totalAttempted, totalOrigBytes, totalOutBytes, targetOpenDir, hadError, finishOnDone, autoTrashedCount)
                    ))
                    .setNegativeButton("Cancel", null)
                    .show();
        });
        content.addView(moveReplaceBtn, createButtonLayoutParams());

        Button openFolderBtn = createStyledButton("Open Save Folder", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
        openFolderBtn.setOnClickListener(v -> openFolder(targetOpenDir, false));
        content.addView(openFolderBtn, createButtonLayoutParams());

        Button historyBtn = createStyledButton("Manage Files in History", BTN_BASIC_INDIGO, BTN_BASIC_INDIGO_PRESSED, Color.WHITE);
        historyBtn.setOnClickListener(v -> showHistoryScreen(1));
        content.addView(historyBtn, createButtonLayoutParams());

        Button doneBtn = createStyledButton("Done", BTN_PRIMARY_BLUE, BTN_PRIMARY_BLUE_PRESSED, Color.WHITE);
        doneBtn.setOnClickListener(v -> onDone.run());
        content.addView(doneBtn, createButtonLayoutParams());

        setContentView(screen);
    }

    private String buildScaleFilter(int maxSide) {
        if (maxSide <= 0) return "";
        return " -vf \"scale='if(gte(iw,ih),min(" + maxSide + ",iw),-2)':'if(lt(iw,ih),min(" + maxSide + ",ih),-2)'\"";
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
        String noAutoRotateArg = useNoAutoRotate ? "-noautorotate " : "";
        String cmd = "-y " + noAutoRotateArg + "-i \"" + escapeQuotes(inputFile.getAbsolutePath()) + "\""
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

        FFmpegSession session = FFmpegKit.execute(cmd);
        if ((!ReturnCode.isSuccess(session.getReturnCode()) || !tempImg.exists() || tempImg.length() == 0) && preserveMeta) {
            tempImg.delete();
            useNoAutoRotate = false;
            String fallbackCmd = "-y -i \"" + escapeQuotes(inputFile.getAbsolutePath()) + "\""
                    + scaleArg + " " + codecArgs + " \""
                    + escapeQuotes(tempImg.getAbsolutePath()) + "\"";
            session = FFmpegKit.execute(fallbackCmd);
        }

        boolean splicedOk = false;
        if (ReturnCode.isSuccess(session.getReturnCode()) && tempImg.exists() && tempImg.length() > 0 && preserveMeta) {
            splicedOk = MetadataSplicer.spliceInto(tempImg, srcMeta);
            if (useNoAutoRotate && !splicedOk) {
                // Splice failed verification: re-encode with autorotate so image is never left sideways
                tempImg.delete();
                useNoAutoRotate = false;
                String rotateFallbackCmd = "-y -i \"" + escapeQuotes(inputFile.getAbsolutePath()) + "\""
                        + scaleArg + metaArg + " " + codecArgs + " \""
                        + escapeQuotes(tempImg.getAbsolutePath()) + "\"";
                session = FFmpegKit.execute(rotateFallbackCmd);
            }
        }
        FFmpegKitConfig.enableStatisticsCallback(null);

        if (!ReturnCode.isSuccess(session.getReturnCode()) || !tempImg.exists() || tempImg.length() == 0) {
            tempImg.delete();
            appendErrorLog(logDir, origName, session != null ? session.getLogsAsString() : "Image compression failed");
            return null;
        }

        long outSize = tempImg.length();

        boolean isFakeWebp = isFakeWebpName(baseName, origExt);
        String cleanBase = stripFakeWebpSuffix(baseName, origExt);
        boolean skipSizeGuard = IMG_FMT_PNG.equals(fmt) || (isFakeWebp && IMG_FMT_JPG.equals(fmt));

        if (!skipSizeGuard && originalSize > 0 && outSize >= originalSize) {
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

    private File compressVideoWithGuard(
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
        long totalDurationMs = 0;
        long sourceVideoBitrate = 0;

        if (reporter != null) {
            reporter.onUpdate(0.02, "Inspecting video " + currentFileNum + " of " + totalFiles + "...", true);
        }

        MediaInformationSession infoSession = FFprobeKit.getMediaInformation(inputFile.getAbsolutePath());
        if (infoSession != null && infoSession.getMediaInformation() != null) {
            MediaInformation info = infoSession.getMediaInformation();
            if (info.getDuration() != null) {
                try {
                    totalDurationMs = (long) (Double.parseDouble(info.getDuration()) * 1000.0);
                } catch (Exception ignored) {
                }
            }
            if (info.getStreams() != null) {
                for (StreamInformation stream : info.getStreams()) {
                    if ("video".equalsIgnoreCase(stream.getType()) && stream.getBitrate() != null) {
                        try {
                            sourceVideoBitrate = Long.parseLong(stream.getBitrate());
                            break;
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
            if (sourceVideoBitrate <= 0 && info.getBitrate() != null) {
                try {
                    sourceVideoBitrate = Long.parseLong(info.getBitrate());
                } catch (Exception ignored) {
                }
            }
        }

        if (sourceVideoBitrate <= 0 && totalDurationMs > 0 && originalSize > 0) {
            sourceVideoBitrate = (originalSize * 8L * 1000L) / totalDurationMs;
        }

        long targetBitrate = Math.max(MIN_VIDEO_BITRATE_BPS, preset.videoBitrateKbps * 1000L);
        if (sourceVideoBitrate > 0 && sourceVideoBitrate <= targetBitrate) {
            targetBitrate = Math.max(MIN_VIDEO_BITRATE_BPS, (long) (sourceVideoBitrate * 0.75));
        }

        String bitrateArg = (targetBitrate / 1000L) + "k";
        String codec = CODEC_H264.equals(preset.videoCodec) ? CODEC_H264 : CODEC_HEVC;
        String scaleArg = buildScaleFilter(preset.videoMaxRes);
        String audioArg = AUDIO_AAC.equals(preset.audioMode) ? "-c:a aac -b:a 128k" : "-c:a copy";
        String metaArg = preserveMeta ? " -map_metadata 0 -map_metadata:s:v? 0:s:v? -map_metadata:s:a? 0:s:a? -map_chapters 0 -movflags +use_metadata_tags" : "";

        File tempMp4 = new File(outDir, ".tmp_vid_" + System.currentTimeMillis() + ".mp4");

        final long finalDuration = totalDurationMs;
        final double[] maxVidFrac = new double[]{0.02};
        FFmpegKitConfig.enableStatisticsCallback(statistics -> {
            if (reporter == null) return;
            if (finalDuration > 0) {
                double frac = ((double) statistics.getTime()) / (double) finalDuration;
                if (frac < maxVidFrac[0]) frac = maxVidFrac[0];
                if (frac > 0.98) frac = 0.98;
                maxVidFrac[0] = frac;
                int pct = (int) Math.round(frac * 100.0);
                reporter.onUpdate(frac, "Compressing video " + currentFileNum + " of " + totalFiles + " (" + pct + "%)", false);
            } else {
                reporter.onUpdate(0.5, "Compressing video " + currentFileNum + " of " + totalFiles + "...", true);
            }
        });

        String cmd = "-y -fflags +genpts -i \"" + escapeQuotes(inputFile.getAbsolutePath()) + "\""
                + scaleArg + metaArg + " -c:v " + codec + " -b:v " + bitrateArg + " " + audioArg + " \""
                + escapeQuotes(tempMp4.getAbsolutePath()) + "\"";

        FFmpegSession session = FFmpegKit.execute(cmd);

        if (!ReturnCode.isSuccess(session.getReturnCode()) && AUDIO_COPY.equals(preset.audioMode)) {
            tempMp4.delete();
            maxVidFrac[0] = 0.02;
            String audioFallbackCmd = "-y -fflags +genpts -i \"" + escapeQuotes(inputFile.getAbsolutePath()) + "\""
                    + scaleArg + metaArg + " -c:v " + codec + " -b:v " + bitrateArg + " -c:a aac -b:a 128k \""
                    + escapeQuotes(tempMp4.getAbsolutePath()) + "\"";
            session = FFmpegKit.execute(audioFallbackCmd);
        }

        if ((!ReturnCode.isSuccess(session.getReturnCode()) || !tempMp4.exists() || tempMp4.length() == 0) && preserveMeta) {
            tempMp4.delete();
            maxVidFrac[0] = 0.02;
            String noMetaAudio = AUDIO_COPY.equals(preset.audioMode) ? "-c:a aac -b:a 128k" : audioArg;
            String noMetaCmd = "-y -fflags +genpts -i \"" + escapeQuotes(inputFile.getAbsolutePath()) + "\""
                    + scaleArg + " -c:v " + codec + " -b:v " + bitrateArg + " " + noMetaAudio + " \""
                    + escapeQuotes(tempMp4.getAbsolutePath()) + "\"";
            session = FFmpegKit.execute(noMetaCmd);
        }

        FFmpegKitConfig.enableStatisticsCallback(null);

        if (!ReturnCode.isSuccess(session.getReturnCode()) || !tempMp4.exists() || tempMp4.length() == 0) {
            tempMp4.delete();
            appendErrorLog(logDir, origName, session != null ? session.getLogsAsString() : "Video compression failed");
            return null;
        }

        if (originalSize > 0 && tempMp4.length() >= originalSize) {
            tempMp4.delete();
            String keepExt = (origExt != null && !origExt.isEmpty()) ? origExt : ".mp4";
            File keepDest = getUniqueOutputFile(outDir, baseName, keepExt);
            if (copyFile(inputFile, keepDest)) {
                if (preserveMeta && origLastModifiedMs > 0) {
                    applyFileTimestamp(keepDest, origLastModifiedMs);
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
        return finalOut;
    }

    private long queryOriginalLastModifiedMs(MediaItem item, String resolvedOrigPath) {
        try {
            if (item.sourceFile != null && item.sourceFile.exists()) {
                long t = item.sourceFile.lastModified();
                if (t > 0) return t;
            }
            if (resolvedOrigPath != null && !resolvedOrigPath.isEmpty()) {
                File f = new File(resolvedOrigPath);
                if (f.exists()) {
                    long t = f.lastModified();
                    if (t > 0) return t;
                }
            }
            if (item.uri != null && "content".equalsIgnoreCase(item.uri.getScheme())) {
                try (Cursor c = getContentResolver().query(
                        item.uri,
                        new String[]{DocumentsContract.Document.COLUMN_LAST_MODIFIED},
                        null,
                        null,
                        null
                )) {
                    if (c != null && c.moveToFirst()) {
                        int idx = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
                        if (idx >= 0 && !c.isNull(idx)) {
                            long val = c.getLong(idx);
                            if (val > 0) return val;
                        }
                    }
                } catch (Exception ignored) {
                }

                try (Cursor c = getContentResolver().query(
                        item.uri,
                        new String[]{MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_MODIFIED},
                        null,
                        null,
                        null
                )) {
                    if (c != null && c.moveToFirst()) {
                        int takenIdx = c.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN);
                        if (takenIdx >= 0 && !c.isNull(takenIdx)) {
                            long takenMs = c.getLong(takenIdx);
                            if (takenMs > 0) return takenMs;
                        }
                        int modIdx = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED);
                        if (modIdx >= 0 && !c.isNull(modIdx)) {
                            long modSec = c.getLong(modIdx);
                            if (modSec > 0) return modSec * 1000L;
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
        return 0L;
    }

    private void applyFileTimestamp(File file, long lastModifiedMs) {
        if (file == null || lastModifiedMs <= 0 || !file.exists()) return;
        try {
            file.setLastModified(lastModifiedMs);
        } catch (Exception ignored) {
        }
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

                    if (isPreserveMetadataEnabled() && preserveTime > 0) {
                        applyFileTimestamp(finalDest, preserveTime);
                    }

                    newFile.delete();
                    MediaScannerConnection.scanFile(
                            this,
                            new String[]{newFile.getAbsolutePath(), finalDest.getAbsolutePath()},
                            null,
                            null
                    );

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
                ed.putString(KEY_CUSTOM_PRESETS, root.getJSONArray(KEY_CUSTOM_PRESETS).toString());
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
        if (src.renameTo(dst)) {
            return true;
        }
        if (copyFile(src, dst)) {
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

    private void appendErrorLog(File dir, String origName, String logs) {
        try {
            File errorFile = new File(dir, "error_log.txt");
            try (FileOutputStream fos = new FileOutputStream(errorFile, true)) {
                fos.write(("\n--- Error on " + origName + " ---\n").getBytes());
                if (logs != null) {
                    fos.write(logs.getBytes());
                }
            }
        } catch (Exception ignored) {
        }
    }

    private String escapeQuotes(String path) {
        return path.replace("\"", "\\\"");
    }
}
