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
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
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
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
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
    private static final String KEY_HISTORY = "compression_history_json";
    private static final int MAX_HISTORY_ENTRIES = 200;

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
            p.preserveParentFolder = true;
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

    private interface PresetCallback {
        void onSelected(Preset preset);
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

    private ProgressDialog progressDialog;
    private NotificationManager notificationManager;
    private Notification.Builder notificationBuilder;

    private Preset activePreset;
    private File pendingDestinationDir;
    private boolean pendingFinishAfterOpen = false;
    private boolean isProcessing = false;

    private Runnable currentBackAction;
    private boolean isOnLauncherScreen = false;

    private Button permissionButton;
    private TextView statusText;
    private TextView activeConfigText;
    private Switch mainAutoStartSwitch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        StrictMode.VmPolicy.Builder builder = new StrictMode.VmPolicy.Builder();
        StrictMode.setVmPolicy(builder.build());

        activePreset = loadDefaultPreset();

        requestNotificationPermissionIfNeeded();
        ensureSaveBaseDir();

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
            prefs().edit().remove(KEY_CUSTOM_SAVE_PATH).apply();
        } else {
            prefs().edit().putString(KEY_CUSTOM_SAVE_PATH, path.trim()).apply();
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

    private void resetAllToDefaults() {
        Preset def = Preset.createBalancedDefault();
        activePreset = def.copy();
        prefs().edit()
                .putString(KEY_DEFAULT_PRESET, def.toJson().toString())
                .remove(KEY_CUSTOM_SAVE_PATH)
                .putBoolean(KEY_AUTO_START_SHARE, false)
                .apply();
        updateMainConfigSummary();
    }

    // --- SCREEN 1: MAIN MENU ---
    private void buildLauncherMenu() {
        setTitle("Super Compressor");
        currentBackAction = null;
        isOnLauncherScreen = true;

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
        root.addView(autoStartCard, createMatchWrapParams(dp(12)));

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

        Button basicPresetsBtn = createStyledButton("Basic Presets", BTN_BASIC_INDIGO, BTN_BASIC_INDIGO_PRESSED, Color.WHITE);
        basicPresetsBtn.setOnClickListener(v -> showBasicPresetScreen(
                activePreset,
                chosen -> {
                    activePreset = chosen;
                    buildLauncherMenu();
                },
                this::buildLauncherMenu
        ));
        root.addView(basicPresetsBtn, createButtonLayoutParams());

        Button advPresetsBtn = createStyledButton("Advanced Presets", BTN_ADV_PURPLE, BTN_ADV_PURPLE_PRESSED, Color.WHITE);
        advPresetsBtn.setOnClickListener(v -> showAdvancedPresetScreen(
                activePreset,
                chosen -> {
                    activePreset = chosen;
                    buildLauncherMenu();
                },
                this::buildLauncherMenu
        ));
        root.addView(advPresetsBtn, createButtonLayoutParams());

        Button saveLocationBtn = createStyledButton("Change Save Location", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
        saveLocationBtn.setOnClickListener(v -> {
            if (!ensureStorageReadyForAction()) return;
            showSaveLocationScreen(this::buildLauncherMenu);
        });
        root.addView(saveLocationBtn, createButtonLayoutParams());

        Button historyBtn = createStyledButton("Compression History", BTN_SLATE, BTN_SLATE_PRESSED, Color.WHITE);
        historyBtn.setOnClickListener(v -> showHistoryScreen());
        root.addView(historyBtn, createButtonLayoutParams());

        Button backupBtn = createStyledButton("Backup / Restore Settings", BTN_SLATE, BTN_SLATE_PRESSED, Color.WHITE);
        backupBtn.setOnClickListener(v -> showBackupRestoreScreen());
        root.addView(backupBtn, createButtonLayoutParams());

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
        if (activeConfigText == null || activePreset == null) return;
        File saveDir = ensureSaveBaseDir();
        String relSave = formatRelativePathForDisplay(saveDir);
        String shareMode = isAutoStartOnShare() ? "Auto-start ON" : "1-tap Confirm";
        activeConfigText.setText(
                "Active Preset: " + activePreset.name + "\n"
                        + describePresetFull(activePreset) + "\n"
                        + "Save Folder: " + relSave + "  |  Share: " + shareMode
        );
    }

    private LinearLayout createSubScreenBase(String screenTitle, Runnable onBack, LinearLayout outContentHost) {
        isOnLauncherScreen = false;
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
        preserveFolderCb.setText("Save into <ParentFolder> subfolder");
        preserveFolderCb.setSingleLine(false);
        preserveFolderCb.setChecked(working.preserveParentFolder);
        preserveFolderCb.setPadding(0, dp(10), 0, dp(12));
        preserveFolderCb.setOnCheckedChangeListener((b, checked) -> working.preserveParentFolder = checked);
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

    // --- SCREEN 6: COMPRESSION HISTORY (SEPARATE WINDOW) ---
    private void showHistoryScreen() {
        LinearLayout content = new LinearLayout(this);
        LinearLayout screen = createSubScreenBase("Compression History", this::buildLauncherMenu, content);

        JSONArray arr;
        try {
            arr = new JSONArray(prefs().getString(KEY_HISTORY, "[]"));
        } catch (Exception e) {
            arr = new JSONArray();
        }

        if (arr.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText("No compression history yet.");
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            empty.setPadding(0, dp(16), 0, dp(16));
            content.addView(empty);
        } else {
            Button clearBtn = createStyledButton("Clear All History", BTN_DANGER_RED, BTN_DANGER_RED_PRESSED, Color.WHITE);
            clearBtn.setOnClickListener(v -> {
                prefs().edit().remove(KEY_HISTORY).apply();
                Toast.makeText(this, "History cleared.", Toast.LENGTH_SHORT).show();
                showHistoryScreen();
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

                double origMb = origB / (1024.0 * 1024.0);
                double outMb = outB / (1024.0 * 1024.0);
                int savedPct = origB > 0 ? (int) Math.round(((origB - outB) * 100.0) / origB) : 0;

                TextView card = new TextView(this);
                card.setText(String.format(
                        Locale.getDefault(),
                        "%s  •  %d/%d file(s)\nPreset: %s\n%.2f MB → %.2f MB (%d%% saved)\nFolder: %s",
                        sdf.format(new Date(time)),
                        ok,
                        tot,
                        preset,
                        origMb,
                        outMb,
                        savedPct,
                        dest
                ));
                card.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                card.setSingleLine(false);
                card.setPadding(dp(8), dp(10), dp(8), dp(4));
                content.addView(card);

                if (!dest.isEmpty()) {
                    Button openBtn = createStyledButton("Open Folder", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
                    openBtn.setOnClickListener(v -> openFolder(new File(dest), false));
                    content.addView(openBtn, createButtonLayoutParams());
                }
            }
        }

        setContentView(screen);
    }

    // --- SCREEN 7: BACKUP / RESTORE SETTINGS (SEPARATE WINDOW) ---
    private void showBackupRestoreScreen() {
        LinearLayout content = new LinearLayout(this);
        LinearLayout screen = createSubScreenBase("Backup / Restore Settings", this::buildLauncherMenu, content);

        TextView desc = new TextView(this);
        desc.setText("Export your default preset, custom saved presets, share auto-start toggle, and save location to a JSON file—or restore them from a previous backup.");
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        desc.setSingleLine(false);
        desc.setPadding(0, dp(8), 0, dp(18));
        content.addView(desc);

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

        setContentView(screen);
    }

    // --- SCREEN 8: SHARE CONFIRMATION (SEPARATE WINDOW) ---
    private void showShareConfirmationScreen(ArrayList<MediaItem> items, Preset batchPreset) {
        LinearLayout content = new LinearLayout(this);
        LinearLayout screen = createSubScreenBase("Share to Super Compressor", this::finish, content);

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
        filesHeader.setPadding(0, dp(4), 0, dp(12));
        content.addView(filesHeader);

        TextView detailsView = new TextView(this);
        detailsView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        detailsView.setSingleLine(false);
        detailsView.setPadding(0, 0, 0, dp(12));
        String savePath = formatRelativePathForDisplay(ensureSaveBaseDir());
        detailsView.setText(
                "Preset: " + batchPreset.name + "\n"
                        + describePresetFull(batchPreset) + "\n\n"
                        + "Save to: " + savePath + (batchPreset.preserveParentFolder ? "/<ParentFolder>/" : "/")
        );
        content.addView(detailsView);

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
            startCompression(items, batchPreset, true);
        });
        content.addView(compressBtn, createButtonLayoutParams());

        Button basicPresetBtn = createStyledButton("Basic Presets", BTN_BASIC_INDIGO, BTN_BASIC_INDIGO_PRESSED, Color.WHITE);
        basicPresetBtn.setOnClickListener(v -> showBasicPresetScreen(
                batchPreset,
                chosen -> showShareConfirmationScreen(items, chosen),
                () -> showShareConfirmationScreen(items, batchPreset)
        ));
        content.addView(basicPresetBtn, createButtonLayoutParams());

        Button advPresetBtn = createStyledButton("Advanced Presets", BTN_ADV_PURPLE, BTN_ADV_PURPLE_PRESSED, Color.WHITE);
        advPresetBtn.setOnClickListener(v -> showAdvancedPresetScreen(
                batchPreset,
                chosen -> showShareConfirmationScreen(items, chosen),
                () -> showShareConfirmationScreen(items, batchPreset)
        ));
        content.addView(advPresetBtn, createButtonLayoutParams());

        Button changeSaveBtn = createStyledButton("Change Save Location", BTN_TEAL, BTN_TEAL_PRESSED, Color.WHITE);
        changeSaveBtn.setOnClickListener(v -> showSaveLocationScreen(
                () -> showShareConfirmationScreen(items, batchPreset)
        ));
        content.addView(changeSaveBtn, createButtonLayoutParams());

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
                startCompression(foundItems, activePreset, false);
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
                startCompression(foundItems, activePreset, false);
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

        if (Intent.ACTION_SEND.equals(action)) {
            Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (uri != null) rawUris.add(uri);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            ArrayList<Uri> uris = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (uris != null) rawUris.addAll(uris);
        }

        if (rawUris.isEmpty() && intent.getClipData() != null) {
            ClipData clip = intent.getClipData();
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null) rawUris.add(uri);
            }
        }

        ArrayList<MediaItem> items = buildMediaItemsFromUris(rawUris);
        if (items.isEmpty()) {
            Toast.makeText(this, "No supported photo, video, or .ts files found.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        if (isAutoStartOnShare()) {
            startCompression(items, activePreset, true);
        } else {
            showShareConfirmationScreen(items, activePreset.copy());
        }
    }

    private ArrayList<MediaItem> buildMediaItemsFromUris(List<Uri> uris) {
        ArrayList<MediaItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Uri uri : uris) {
            if (uri == null) continue;
            String key = uri.toString();
            if (!seen.add(key)) continue;

            String name = getFileName(uri);
            String mime = getMimeTypeSafe(uri);
            MediaType type = detectMediaType(name, mime);
            if (type != MediaType.UNSUPPORTED) {
                String parentFolder = extractParentFolderFromUri(uri);
                items.add(new MediaItem(uri, name, mime, type, parentFolder));
            }
        }
        return items;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQ_TRASH) {
            openPendingDestination();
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
            startCompression(items, activePreset, false);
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

    private void startCompression(List<MediaItem> items, Preset presetUsed, boolean finishAfter) {
        if (isProcessing) return;
        isProcessing = true;

        final Preset preset = presetUsed != null ? presetUsed.copy() : Preset.createBalancedDefault();
        final File saveBaseDir = ensureSaveBaseDir();

        progressDialog = new ProgressDialog(this);
        progressDialog.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progressDialog.setTitle("Super Compressor");
        progressDialog.setMessage("Preparing files...");
        progressDialog.setMax(100);
        progressDialog.setCancelable(false);
        progressDialog.show();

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
                .setContentText("Preparing files...")
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setOngoing(true)
                .setProgress(100, 0, true);
        notificationManager.notify(NOTIFY_ID, notificationBuilder.build());

        new Thread(() -> {
            boolean hasError = false;
            ArrayList<MediaItem> successfulItems = new ArrayList<>();
            Set<String> destinationPaths = new LinkedHashSet<>();
            int totalFiles = items.size();
            long totalOriginalBytes = 0;
            long totalOutputBytes = 0;

            for (int i = 0; i < totalFiles; i++) {
                MediaItem item = items.get(i);
                int currentFileNum = i + 1;

                String origName = item.displayName != null ? item.displayName : getFileName(item.uri);
                String ext = getExtensionLower(origName);

                File inputFile;
                boolean deleteTempInputAfter = false;

                if (item.sourceFile != null && item.sourceFile.exists()) {
                    inputFile = item.sourceFile;
                } else {
                    runOnUiThread(() -> {
                        if (!isFinishing() && !isDestroyed() && progressDialog != null) {
                            progressDialog.setIndeterminate(false);
                            progressDialog.setProgress(0);
                            progressDialog.setMessage("Copying file " + currentFileNum + " of " + totalFiles + "...");
                        }
                        notificationBuilder.setContentText("Copying file " + currentFileNum + " of " + totalFiles + "...")
                                .setProgress(100, 0, true);
                        notificationManager.notify(NOTIFY_ID, notificationBuilder.build());
                    });

                    String inputPath = copyToCache(item.uri, ext);
                    if (inputPath == null) {
                        hasError = true;
                        continue;
                    }
                    inputFile = new File(inputPath);
                    deleteTempInputAfter = true;
                }

                long originalSize = inputFile.length();
                String baseName = stripExtension(origName);
                if (baseName.isEmpty()) {
                    baseName = "compressed_" + System.currentTimeMillis();
                }

                File outDir = saveBaseDir;
                if (preset.preserveParentFolder
                        && item.parentFolder != null
                        && !item.parentFolder.isEmpty()
                        && !item.parentFolder.equalsIgnoreCase(saveBaseDir.getName())) {
                    outDir = new File(saveBaseDir, item.parentFolder);
                }
                if (!outDir.exists()) {
                    outDir.mkdirs();
                }

                long outputBytes;
                if (item.mediaType == MediaType.VIDEO) {
                    outputBytes = compressVideoWithGuard(
                            inputFile,
                            originalSize,
                            outDir,
                            baseName,
                            ext,
                            origName,
                            currentFileNum,
                            totalFiles,
                            saveBaseDir,
                            preset
                    );
                } else {
                    outputBytes = compressImageWithPreset(
                            inputFile,
                            originalSize,
                            outDir,
                            baseName,
                            ext,
                            origName,
                            currentFileNum,
                            totalFiles,
                            saveBaseDir,
                            preset
                    );
                }

                if (outputBytes > 0) {
                    successfulItems.add(item);
                    destinationPaths.add(outDir.getAbsolutePath());
                    totalOriginalBytes += originalSize;
                    totalOutputBytes += outputBytes;
                } else {
                    hasError = true;
                }

                if (deleteTempInputAfter) {
                    inputFile.delete();
                }
            }

            final File targetOpenDir = destinationPaths.size() == 1
                    ? new File(destinationPaths.iterator().next())
                    : saveBaseDir;

            if (!successfulItems.isEmpty()) {
                recordHistoryEntry(
                        preset.name,
                        successfulItems.size(),
                        totalFiles,
                        totalOriginalBytes,
                        totalOutputBytes,
                        targetOpenDir.getAbsolutePath()
                );
            }

            final boolean finalError = hasError;

            runOnUiThread(() -> {
                isProcessing = false;
                if (!isFinishing() && !isDestroyed() && progressDialog != null && progressDialog.isShowing()) {
                    progressDialog.dismiss();
                }
                if (notificationManager != null) {
                    notificationManager.cancel(NOTIFY_ID);
                }

                if (finalError) {
                    Toast.makeText(this, "Completed with errors. Check error_log.txt", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "Success! Saved to " + formatRelativePathForDisplay(targetOpenDir), Toast.LENGTH_SHORT).show();
                }

                pendingDestinationDir = targetOpenDir;
                pendingFinishAfterOpen = finishAfter;

                if (!successfulItems.isEmpty()) {
                    promptDeleteOrTrashOriginals(successfulItems);
                } else {
                    openPendingDestination();
                }
            });
        }).start();
    }

    private String buildScaleFilter(int maxSide) {
        if (maxSide <= 0) return "";
        return " -vf \"scale='if(gte(iw,ih),min(" + maxSide + ",iw),-2)':'if(lt(iw,ih),min(" + maxSide + ",ih),-2)'\"";
    }

    private long compressImageWithPreset(
            File inputFile,
            long originalSize,
            File outDir,
            String baseName,
            String origExt,
            String origName,
            int currentFileNum,
            int totalFiles,
            File logDir,
            Preset preset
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

        File tempImg = new File(outDir, ".tmp_img_" + System.currentTimeMillis() + tmpExt);
        String cmd = "-y -i \"" + escapeQuotes(inputFile.getAbsolutePath()) + "\""
                + scaleArg + " " + codecArgs + " \""
                + escapeQuotes(tempImg.getAbsolutePath()) + "\"";

        FFmpegKitConfig.enableStatisticsCallback(statistics -> runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed() && progressDialog != null) {
                progressDialog.setIndeterminate(true);
                progressDialog.setMessage("Compressing image " + currentFileNum + " of " + totalFiles + "...");
            }
            notificationBuilder.setContentText("Compressing image " + currentFileNum + " of " + totalFiles + "...")
                    .setProgress(100, 0, true);
            notificationManager.notify(NOTIFY_ID, notificationBuilder.build());
        }));

        FFmpegSession session = FFmpegKit.execute(cmd);
        FFmpegKitConfig.enableStatisticsCallback(null);

        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed() && progressDialog != null) {
                progressDialog.setIndeterminate(false);
            }
        });

        if (!ReturnCode.isSuccess(session.getReturnCode()) || !tempImg.exists() || tempImg.length() == 0) {
            tempImg.delete();
            appendErrorLog(logDir, origName, session != null ? session.getLogsAsString() : "Image compression failed");
            return -1;
        }

        long outSize = tempImg.length();

        if (!IMG_FMT_PNG.equals(fmt) && originalSize > 0 && outSize >= originalSize) {
            tempImg.delete();
            String keepExt = (origExt != null && !origExt.isEmpty()) ? origExt : ".jpg";
            File keepDest = getUniqueOutputFile(outDir, baseName, keepExt);
            if (copyFile(inputFile, keepDest)) {
                return keepDest.length();
            }
            return -1;
        }

        File finalOut;
        if (IMG_FMT_WEBP_JPG.equals(fmt)) {
            finalOut = getUniqueOutputFile(outDir, baseName, "_webp.jpg");
        } else if (IMG_FMT_WEBP.equals(fmt)) {
            finalOut = getUniqueOutputFile(outDir, baseName, ".webp");
        } else if (IMG_FMT_PNG.equals(fmt)) {
            finalOut = getUniqueOutputFile(outDir, baseName, ".png");
        } else {
            finalOut = getUniqueOutputFile(outDir, baseName, ".jpg");
        }

        boolean moved = moveOrCopyFile(tempImg, finalOut);
        if (!moved) {
            tempImg.delete();
            appendErrorLog(logDir, origName, "Failed to finalize image output " + finalOut.getName());
            return -1;
        }
        return finalOut.length();
    }

    private long compressVideoWithGuard(
            File inputFile,
            long originalSize,
            File outDir,
            String baseName,
            String origExt,
            String origName,
            int currentFileNum,
            int totalFiles,
            File logDir,
            Preset preset
    ) {
        long totalDurationMs = 0;
        long sourceVideoBitrate = 0;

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

        File tempMp4 = new File(outDir, ".tmp_vid_" + System.currentTimeMillis() + ".mp4");

        final long finalDuration = totalDurationMs;
        FFmpegKitConfig.enableStatisticsCallback(statistics -> {
            if (finalDuration > 0) {
                int percent = (int) (((float) statistics.getTime() / finalDuration) * 100);
                if (percent > 100) percent = 100;
                if (percent < 0) percent = 0;
                final int p = percent;

                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed() && progressDialog != null) {
                        progressDialog.setIndeterminate(false);
                        progressDialog.setProgress(p);
                        progressDialog.setMessage("Compressing video " + currentFileNum + " of " + totalFiles + " (" + p + "%)");
                    }
                    notificationBuilder.setContentText("Compressing video " + currentFileNum + " of " + totalFiles + " (" + p + "%)")
                            .setProgress(100, p, false);
                    notificationManager.notify(NOTIFY_ID, notificationBuilder.build());
                });
            } else {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed() && progressDialog != null) {
                        progressDialog.setIndeterminate(true);
                        progressDialog.setMessage("Compressing video " + currentFileNum + " of " + totalFiles + "...");
                    }
                    notificationBuilder.setContentText("Compressing video " + currentFileNum + " of " + totalFiles + "...")
                            .setProgress(100, 0, true);
                    notificationManager.notify(NOTIFY_ID, notificationBuilder.build());
                });
            }
        });

        String cmd = "-y -fflags +genpts -i \"" + escapeQuotes(inputFile.getAbsolutePath()) + "\""
                + scaleArg + " -c:v " + codec + " -b:v " + bitrateArg + " " + audioArg + " \""
                + escapeQuotes(tempMp4.getAbsolutePath()) + "\"";

        FFmpegSession session = FFmpegKit.execute(cmd);

        if (!ReturnCode.isSuccess(session.getReturnCode()) && AUDIO_COPY.equals(preset.audioMode)) {
            tempMp4.delete();
            String audioFallbackCmd = "-y -fflags +genpts -i \"" + escapeQuotes(inputFile.getAbsolutePath()) + "\""
                    + scaleArg + " -c:v " + codec + " -b:v " + bitrateArg + " -c:a aac -b:a 128k \""
                    + escapeQuotes(tempMp4.getAbsolutePath()) + "\"";
            session = FFmpegKit.execute(audioFallbackCmd);
        }

        FFmpegKitConfig.enableStatisticsCallback(null);

        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed() && progressDialog != null) {
                progressDialog.setIndeterminate(false);
            }
        });

        if (!ReturnCode.isSuccess(session.getReturnCode()) || !tempMp4.exists() || tempMp4.length() == 0) {
            tempMp4.delete();
            appendErrorLog(logDir, origName, session != null ? session.getLogsAsString() : "Video compression failed");
            return -1;
        }

        if (originalSize > 0 && tempMp4.length() >= originalSize) {
            tempMp4.delete();
            String keepExt = (origExt != null && !origExt.isEmpty()) ? origExt : ".mp4";
            File keepDest = getUniqueOutputFile(outDir, baseName, keepExt);
            if (copyFile(inputFile, keepDest)) {
                return keepDest.length();
            }
            return -1;
        }

        File finalOut = getUniqueOutputFile(outDir, baseName, ".mp4");
        boolean moved = moveOrCopyFile(tempMp4, finalOut);
        if (!moved) {
            tempMp4.delete();
            appendErrorLog(logDir, origName, "Failed to finalize output " + finalOut.getName());
            return -1;
        }
        return finalOut.length();
    }

    private void recordHistoryEntry(
            String presetName,
            int succeeded,
            int total,
            long origBytes,
            long outBytes,
            String destPath
    ) {
        try {
            String raw = prefs().getString(KEY_HISTORY, "[]");
            JSONArray arr = new JSONArray(raw);

            JSONObject entry = new JSONObject();
            entry.put("time", System.currentTimeMillis());
            entry.put("preset", presetName);
            entry.put("succeeded", succeeded);
            entry.put("total", total);
            entry.put("origBytes", origBytes);
            entry.put("outBytes", outBytes);
            entry.put("destPath", destPath);

            JSONArray updated = new JSONArray();
            updated.put(entry);
            for (int i = 0; i < arr.length() && i < MAX_HISTORY_ENTRIES - 1; i++) {
                updated.put(arr.get(i));
            }
            prefs().edit().putString(KEY_HISTORY, updated.toString()).apply();
        } catch (Exception ignored) {
        }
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
            ed.apply();
            if (mainAutoStartSwitch != null) {
                mainAutoStartSwitch.setChecked(isAutoStartOnShare());
            }
            updateMainConfigSummary();
            Toast.makeText(this, "Settings restored successfully.", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Import failed: invalid backup file.", Toast.LENGTH_LONG).show();
        }
    }

    private void promptDeleteOrTrashOriginals(ArrayList<MediaItem> successfulItems) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ArrayList<Uri> mediaStoreUris = new ArrayList<>();
            for (MediaItem item : successfulItems) {
                if (item.uri != null && "media".equals(item.uri.getAuthority())) {
                    mediaStoreUris.add(item.uri);
                }
            }
            if (!mediaStoreUris.isEmpty() && mediaStoreUris.size() == successfulItems.size()) {
                try {
                    PendingIntent trashIntent = MediaStore.createTrashRequest(getContentResolver(), mediaStoreUris, true);
                    startIntentSenderForResult(trashIntent.getIntentSender(), REQ_TRASH, null, 0, 0, 0);
                    return;
                } catch (Exception ignored) {
                }
            }
        }

        showPermanentDeleteDialog(successfulItems);
    }

    private void showPermanentDeleteDialog(ArrayList<MediaItem> successfulItems) {
        if (isFinishing() || isDestroyed()) return;

        new AlertDialog.Builder(MainActivity.this)
                .setTitle("Original Files")
                .setMessage("Do you want to delete the original file(s) now?")
                .setPositiveButton("Delete", (dialog, which) -> {
                    for (MediaItem item : successfulItems) {
                        deleteMediaItemFile(item);
                    }
                    Toast.makeText(MainActivity.this, "Original file(s) deleted.", Toast.LENGTH_SHORT).show();
                    openPendingDestination();
                })
                .setNegativeButton("Keep", (dialog, which) -> {
                    Toast.makeText(MainActivity.this, "Original file(s) kept safely.", Toast.LENGTH_SHORT).show();
                    openPendingDestination();
                })
                .setOnCancelListener(dialog -> openPendingDestination())
                .setIcon(android.R.drawable.ic_dialog_alert)
                .show();
    }

    private void deleteMediaItemFile(MediaItem item) {
        if (item.sourceFile != null) {
            String path = item.sourceFile.getAbsolutePath();
            if (item.sourceFile.delete()) {
                MediaScannerConnection.scanFile(this, new String[]{path}, null, null);
            }
            return;
        }

        Uri u = item.uri;
        if (u == null) return;
        String realPath = getRealPathFromURI(u);
        if (realPath != null) {
            File f = new File(realPath);
            if (f.exists() && f.delete()) {
                MediaScannerConnection.scanFile(this, new String[]{realPath}, null, null);
                return;
            }
        }
        try {
            DocumentsContract.deleteDocument(getContentResolver(), u);
        } catch (Exception ignored) {
        }
    }

    private void openPendingDestination() {
        File dir = pendingDestinationDir != null ? pendingDestinationDir : ensureSaveBaseDir();
        boolean finishAfter = pendingFinishAfterOpen;
        pendingDestinationDir = null;
        pendingFinishAfterOpen = false;
        openFolder(dir, finishAfter);
    }

    private void openFolder(File folder, boolean finishAfter) {
        if (!folder.exists()) {
            folder.mkdirs();
        }

        String relPath = formatRelativePathForDocuments(folder);
        String folderPath = folder.getAbsolutePath();
        boolean opened = false;

        try {
            Uri docUri = DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:" + relPath
            );
            Intent docIntent = new Intent(Intent.ACTION_VIEW);
            docIntent.setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR);
            docIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(docIntent);
            opened = true;
        } catch (Exception ignored) {
        }

        if (!opened) {
            try {
                Intent folderIntent = new Intent(Intent.ACTION_VIEW);
                folderIntent.setDataAndType(Uri.parse("file://" + folderPath), "resource/folder");
                folderIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(Intent.createChooser(folderIntent, "Open Compressed Folder"));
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

        if ("file".equals(uri.getScheme())) {
            return uri.getPath();
        }

        if ("com.android.externalstorage.documents".equals(uri.getAuthority())) {
            try {
                String docId = DocumentsContract.getDocumentId(uri);
                String[] parts = docId.split(":", 2);
                if (parts.length == 2 && "primary".equalsIgnoreCase(parts[0])) {
                    return Environment.getExternalStorageDirectory().getAbsolutePath() + "/" + parts[1];
                }
            } catch (Exception ignored) {
            }
        }

        if ("content".equals(uri.getScheme())) {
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
