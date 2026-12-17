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
import android.content.pm.PackageManager;
import android.database.Cursor;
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
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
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

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {

    private static final int REQ_NOTIFICATIONS = 101;
    private static final int REQ_STORAGE_LEGACY = 102;
    private static final int REQ_TRASH = 123;
    private static final int REQ_PICK_FILES = 201;

    private static final int NOTIFY_ID = 1;
    private static final String CHANNEL_ID = "CompressorChannel";

    private static final long TARGET_VIDEO_BITRATE_BPS = 3_000_000L;
    private static final long MIN_VIDEO_BITRATE_BPS = 350_000L;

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

    private ProgressDialog progressDialog;
    private NotificationManager notificationManager;
    private Notification.Builder notificationBuilder;

    private File pendingDestinationDir;
    private boolean pendingFinishAfterOpen = false;
    private boolean isProcessing = false;

    private Button permissionButton;
    private TextView statusText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        StrictMode.VmPolicy.Builder builder = new StrictMode.VmPolicy.Builder();
        StrictMode.setVmPolicy(builder.build());

        requestNotificationPermissionIfNeeded();
        ensureBaseCompressedDir();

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
    protected void onResume() {
        super.onResume();
        if (permissionButton != null) {
            boolean granted = hasStoragePermission();
            permissionButton.setVisibility(granted ? View.GONE : View.VISIBLE);
            if (statusText != null && !isProcessing) {
                statusText.setText(granted
                        ? "Ready. Outputs save to DCIM/Compressed/<ParentFolder>/"
                        : "Storage permission is required to save compressed files.");
            }
        }
    }

    private void buildLauncherMenu() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = dp(24);
        root.setPadding(pad, dp(36), pad, pad);

        TextView title = new TextView(this);
        title.setText("Super Compressor");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("HEVC video, .ts streams & WebP photo compression");
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, dp(6), 0, dp(24));
        root.addView(subtitle);

        permissionButton = createMenuButton("Grant Storage Permission");
        permissionButton.setOnClickListener(v -> requestStoragePermission(false));
        permissionButton.setVisibility(hasStoragePermission() ? View.GONE : View.VISIBLE);
        root.addView(permissionButton, createButtonLayoutParams());

        Button pickFilesBtn = createMenuButton("Pick Files (Multi-Select)");
        pickFilesBtn.setOnClickListener(v -> {
            if (!ensureStorageReadyForAction()) return;
            launchFilePicker();
        });
        root.addView(pickFilesBtn, createButtonLayoutParams());

        Button pickFolderBtn = createMenuButton("Pick Folder(s) (Multi-Select)");
        pickFolderBtn.setOnClickListener(v -> {
            if (!ensureStorageReadyForAction()) return;
            showMultiSelectFolderBrowser();
        });
        root.addView(pickFolderBtn, createButtonLayoutParams());

        Button openFolderBtn = createMenuButton("Open Compressed Folder");
        openFolderBtn.setOnClickListener(v -> openFolder(ensureBaseCompressedDir(), false));
        root.addView(openFolderBtn, createButtonLayoutParams());

        statusText = new TextView(this);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusText.setGravity(Gravity.CENTER);
        statusText.setPadding(0, dp(20), 0, 0);
        statusText.setText(hasStoragePermission()
                ? "Ready. Outputs save to DCIM/Compressed/<ParentFolder>/"
                : "Storage permission is required to save compressed files.");
        root.addView(statusText);

        scroll.addView(root);
        setContentView(scroll);
    }

    private Button createMenuButton(String label) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        btn.setPadding(dp(16), dp(14), dp(16), dp(14));
        return btn;
    }

    private LinearLayout.LayoutParams createButtonLayoutParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.bottomMargin = dp(12);
        return lp;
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

    private File ensureBaseCompressedDir() {
        File dir = new File(Environment.getExternalStorageDirectory(), "DCIM/Compressed");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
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

    private void showMultiSelectFolderBrowser() {
        if (isFinishing() || isDestroyed()) return;

        final File storageRoot = Environment.getExternalStorageDirectory();
        final File compressedDir = ensureBaseCompressedDir();
        final File[] currentDirHolder = new File[]{storageRoot};
        final Set<String> selectedPaths = new LinkedHashSet<>();

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(16), dp(12), dp(16), dp(4));

        TextView pathHeader = new TextView(this);
        pathHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        pathHeader.setPadding(dp(4), 0, dp(4), dp(8));
        container.addView(pathHeader);

        TextView hintView = new TextView(this);
        hintView.setText("Check one or more folders. Tap a folder name to open it.");
        hintView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hintView.setPadding(dp(4), 0, dp(4), dp(10));
        container.addView(hintView);

        ScrollView scrollView = new ScrollView(this);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(360)
        );
        scrollView.setLayoutParams(scrollLp);

        LinearLayout listLayout = new LinearLayout(this);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(listLayout);
        container.addView(scrollView);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Select Folder(s) (0)")
                .setView(container)
                .setPositiveButton("Compress Selected", (d, w) -> {
                    if (!selectedPaths.isEmpty()) {
                        scanSelectedFoldersAndCompress(new ArrayList<>(selectedPaths));
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();

        final Runnable refreshList = new Runnable() {
            @Override
            public void run() {
                File cur = currentDirHolder[0];
                String rootAbs = storageRoot.getAbsolutePath();
                String curAbs = cur.getAbsolutePath();
                String relDisplay = curAbs.equals(rootAbs)
                        ? "/"
                        : curAbs.substring(Math.min(rootAbs.length(), curAbs.length()));
                pathHeader.setText("Location: " + relDisplay);

                dialog.setTitle("Select Folder(s) (" + selectedPaths.size() + ")");
                Button posBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                if (posBtn != null) {
                    posBtn.setEnabled(!selectedPaths.isEmpty());
                    posBtn.setText(selectedPaths.isEmpty()
                            ? "Compress Selected"
                            : "Compress (" + selectedPaths.size() + ")");
                }

                listLayout.removeAllViews();

                if (!curAbs.equals(rootAbs) && cur.getParentFile() != null) {
                    TextView upRow = new TextView(MainActivity.this);
                    upRow.setText(".. (Up to parent folder)");
                    upRow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                    upRow.setPadding(dp(8), dp(12), dp(8), dp(12));
                    upRow.setOnClickListener(v -> {
                        currentDirHolder[0] = cur.getParentFile();
                        this.run();
                    });
                    listLayout.addView(upRow);
                }

                File[] children = cur.listFiles();
                if (children == null) {
                    TextView empty = new TextView(MainActivity.this);
                    empty.setText("Unable to list this directory.");
                    empty.setPadding(dp(8), dp(12), dp(8), dp(12));
                    listLayout.addView(empty);
                    return;
                }

                ArrayList<File> subDirs = new ArrayList<>();
                for (File f : children) {
                    if (f.isDirectory() && !f.getName().startsWith(".") && !isCompressedDirectory(f, compressedDir)) {
                        subDirs.add(f);
                    }
                }
                subDirs.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));

                if (subDirs.isEmpty()) {
                    TextView none = new TextView(MainActivity.this);
                    none.setText("(No subfolders here)");
                    none.setPadding(dp(8), dp(12), dp(8), dp(12));
                    listLayout.addView(none);
                    return;
                }

                for (File sub : subDirs) {
                    LinearLayout row = new LinearLayout(MainActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(4), dp(6), dp(4), dp(6));

                    CheckBox cb = new CheckBox(MainActivity.this);
                    String subPath = sub.getAbsolutePath();
                    cb.setChecked(selectedPaths.contains(subPath));
                    cb.setOnCheckedChangeListener((buttonView, isChecked) -> {
                        if (isChecked) {
                            selectedPaths.add(subPath);
                        } else {
                            selectedPaths.remove(subPath);
                        }
                        dialog.setTitle("Select Folder(s) (" + selectedPaths.size() + ")");
                        Button pBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                        if (pBtn != null) {
                            pBtn.setEnabled(!selectedPaths.isEmpty());
                            pBtn.setText(selectedPaths.isEmpty()
                                    ? "Compress Selected"
                                    : "Compress (" + selectedPaths.size() + ")");
                        }
                    });
                    row.addView(cb);

                    TextView label = new TextView(MainActivity.this);
                    label.setText(sub.getName() + "/");
                    label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                    label.setPadding(dp(8), dp(8), dp(8), dp(8));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            0,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            1.0f
                    );
                    label.setLayoutParams(lp);
                    label.setOnClickListener(v -> {
                        currentDirHolder[0] = sub;
                        this.run();
                    });
                    row.addView(label);

                    listLayout.addView(row);
                }
            }
        };

        dialog.show();
        refreshList.run();
    }

    private void scanSelectedFoldersAndCompress(List<String> folderPaths) {
        if (folderPaths.isEmpty()) return;

        ProgressDialog scanDialog = new ProgressDialog(this);
        scanDialog.setTitle("Super Compressor");
        scanDialog.setMessage("Scanning selected folders...");
        scanDialog.setIndeterminate(true);
        scanDialog.setCancelable(false);
        scanDialog.show();

        File compressedDir = ensureBaseCompressedDir();

        new Thread(() -> {
            ArrayList<MediaItem> foundItems = new ArrayList<>();
            Set<String> seenFiles = new HashSet<>();

            for (String path : folderPaths) {
                File folder = new File(path);
                if (!folder.exists() || !folder.isDirectory() || isCompressedDirectory(folder, compressedDir)) {
                    continue;
                }
                String parentFolderName = sanitizeFolderName(folder.getName());
                scanDirectoryRecursive(folder, parentFolderName, compressedDir, foundItems, seenFiles);
            }

            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && scanDialog.isShowing()) {
                    scanDialog.dismiss();
                }
                if (foundItems.isEmpty()) {
                    Toast.makeText(MainActivity.this, "No supported photo, video, or .ts files found.", Toast.LENGTH_LONG).show();
                    return;
                }
                startCompression(foundItems, false);
            });
        }).start();
    }

    private void scanDirectoryRecursive(
            File dir,
            String selectedFolderName,
            File compressedDir,
            List<MediaItem> outItems,
            Set<String> seenFiles
    ) {
        if (isCompressedDirectory(dir, compressedDir)) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) return;

        Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));

        for (File child : children) {
            if (child.getName().startsWith(".")) continue;
            if (child.isDirectory()) {
                scanDirectoryRecursive(child, selectedFolderName, compressedDir, outItems, seenFiles);
            } else if (child.isFile()) {
                MediaType type = detectMediaType(child.getName(), null);
                if (type != MediaType.UNSUPPORTED && seenFiles.add(child.getAbsolutePath())) {
                    outItems.add(new MediaItem(child, type, selectedFolderName));
                }
            }
        }
    }

    private boolean isCompressedDirectory(File dir, File compressedDir) {
        String p = dir.getAbsolutePath().toLowerCase(Locale.US);
        String c = compressedDir.getAbsolutePath().toLowerCase(Locale.US);
        return p.equals(c) || p.startsWith(c + "/") || p.endsWith("/dcim/compressed");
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

        startCompression(items, true);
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
            startCompression(items, false);
        }
    }

    private void startCompression(List<MediaItem> items, boolean finishAfter) {
        if (isProcessing) return;
        isProcessing = true;

        File baseCompressedDir = ensureBaseCompressedDir();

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

                File outDir = baseCompressedDir;
                if (item.parentFolder != null && !item.parentFolder.isEmpty()
                        && !"Compressed".equalsIgnoreCase(item.parentFolder)) {
                    outDir = new File(baseCompressedDir, item.parentFolder);
                }
                if (!outDir.exists()) {
                    outDir.mkdirs();
                }

                boolean isVideo = item.mediaType == MediaType.VIDEO;
                boolean itemSuccess;

                if (isVideo) {
                    itemSuccess = compressVideoWithGuard(
                            inputFile,
                            originalSize,
                            outDir,
                            baseName,
                            ext,
                            origName,
                            currentFileNum,
                            totalFiles,
                            baseCompressedDir
                    );
                } else {
                    itemSuccess = compressImageToWebpJpg(
                            inputFile,
                            outDir,
                            baseName,
                            origName,
                            currentFileNum,
                            totalFiles,
                            baseCompressedDir
                    );
                }

                if (itemSuccess) {
                    successfulItems.add(item);
                    destinationPaths.add(outDir.getAbsolutePath());
                } else {
                    hasError = true;
                }

                if (deleteTempInputAfter) {
                    inputFile.delete();
                }
            }

            final File targetOpenDir;
            if (destinationPaths.size() == 1) {
                targetOpenDir = new File(destinationPaths.iterator().next());
            } else {
                targetOpenDir = baseCompressedDir;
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
                    Toast.makeText(this, "Success! Saved to " + formatRelativeDisplay(targetOpenDir), Toast.LENGTH_SHORT).show();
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

    private boolean compressImageToWebpJpg(
            File inputFile,
            File outDir,
            String baseName,
            String origName,
            int currentFileNum,
            int totalFiles,
            File logDir
    ) {
        File tempWebp = new File(outDir, ".tmp_img_" + System.currentTimeMillis() + ".webp");
        String cmd = "-y -i \"" + escapeQuotes(inputFile.getAbsolutePath())
                + "\" -c:v libwebp -q:v 84 -compression_level 6 \""
                + escapeQuotes(tempWebp.getAbsolutePath()) + "\"";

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

        if (!ReturnCode.isSuccess(session.getReturnCode()) || !tempWebp.exists() || tempWebp.length() == 0) {
            tempWebp.delete();
            appendErrorLog(logDir, origName, session != null ? session.getLogsAsString() : "Image compression failed");
            return false;
        }

        File finalOut = getUniqueImageOutputFile(outDir, baseName);
        boolean moved = moveOrCopyFile(tempWebp, finalOut);
        if (!moved) {
            tempWebp.delete();
            appendErrorLog(logDir, origName, "Failed to rename temporary .webp output to " + finalOut.getName());
            return false;
        }
        return true;
    }

    private boolean compressVideoWithGuard(
            File inputFile,
            long originalSize,
            File outDir,
            String baseName,
            String origExt,
            String origName,
            int currentFileNum,
            int totalFiles,
            File logDir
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

        long targetBitrate = TARGET_VIDEO_BITRATE_BPS;
        if (sourceVideoBitrate > 0 && sourceVideoBitrate <= TARGET_VIDEO_BITRATE_BPS) {
            targetBitrate = Math.max(MIN_VIDEO_BITRATE_BPS, (long) (sourceVideoBitrate * 0.75));
        }

        String bitrateArg = (targetBitrate / 1000L) + "k";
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

        String cmd = "-y -fflags +genpts -i \"" + escapeQuotes(inputFile.getAbsolutePath())
                + "\" -c:v hevc_mediacodec -b:v " + bitrateArg + " -c:a copy \""
                + escapeQuotes(tempMp4.getAbsolutePath()) + "\"";

        FFmpegSession session = FFmpegKit.execute(cmd);

        if (!ReturnCode.isSuccess(session.getReturnCode())) {
            tempMp4.delete();
            String audioFallbackCmd = "-y -fflags +genpts -i \"" + escapeQuotes(inputFile.getAbsolutePath())
                    + "\" -c:v hevc_mediacodec -b:v " + bitrateArg + " -c:a aac -b:a 128k \""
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
            return false;
        }

        if (originalSize > 0 && tempMp4.length() >= originalSize) {
            tempMp4.delete();
            String keepExt = (origExt != null && !origExt.isEmpty()) ? origExt : ".mp4";
            File keepDest = getUniqueOutputFile(outDir, baseName, keepExt);
            return copyFile(inputFile, keepDest);
        }

        File finalOut = getUniqueOutputFile(outDir, baseName, ".mp4");
        boolean moved = moveOrCopyFile(tempMp4, finalOut);
        if (!moved) {
            tempMp4.delete();
            appendErrorLog(logDir, origName, "Failed to finalize output " + finalOut.getName());
            return false;
        }
        return true;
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
        File dir = pendingDestinationDir != null ? pendingDestinationDir : ensureBaseCompressedDir();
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
            Toast.makeText(this, "Saved to " + relPath, Toast.LENGTH_LONG).show();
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

    private String formatRelativeDisplay(File folder) {
        return formatRelativePathForDocuments(folder);
    }

    private File getUniqueImageOutputFile(File outDir, String baseName) {
        File candidate = new File(outDir, baseName + "_webp.jpg");
        int counter = 1;
        while (candidate.exists()) {
            candidate = new File(outDir, baseName + "_" + counter + "_webp.jpg");
            counter++;
        }
        return candidate;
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
