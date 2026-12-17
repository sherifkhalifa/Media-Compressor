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
    private static final int REQ_PICK_FOLDER = 202;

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
        final String displayName;
        final String mimeType;
        final MediaType mediaType;
        final String parentFolder;

        MediaItem(Uri uri, String displayName, String mimeType, MediaType mediaType, String parentFolder) {
            this.uri = uri;
            this.displayName = displayName;
            this.mimeType = mimeType;
            this.mediaType = mediaType;
            this.parentFolder = parentFolder;
        }
    }

    private ProgressDialog progressDialog;
    private NotificationManager notificationManager;
    private Notification.Builder notificationBuilder;

    private final ArrayList<Uri> queuedFolderUris = new ArrayList<>();
    private final ArrayList<String> queuedFolderNames = new ArrayList<>();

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

        Button pickFolderBtn = createMenuButton("Pick Folder(s)");
        pickFolderBtn.setOnClickListener(v -> {
            if (!ensureStorageReadyForAction()) return;
            launchFolderPicker();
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

    private void launchFolderPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_PICK_FOLDER);
        } catch (Exception e) {
            Toast.makeText(this, "No folder picker available on this device.", Toast.LENGTH_SHORT).show();
        }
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
            return;
        }

        if (requestCode == REQ_PICK_FOLDER) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) {
                if (!queuedFolderUris.isEmpty()) {
                    showFolderQueueDialog();
                }
                return;
            }

            Uri treeUri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(
                        treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                );
            } catch (Exception ignored) {
            }

            if (!queuedFolderUris.contains(treeUri)) {
                queuedFolderUris.add(treeUri);
                String rootDocId = DocumentsContract.getTreeDocumentId(treeUri);
                String folderName = getTreeFolderName(treeUri, rootDocId);
                queuedFolderNames.add(folderName);
            }

            showFolderQueueDialog();
        }
    }

    private void showFolderQueueDialog() {
        if (isFinishing() || isDestroyed()) return;

        StringBuilder msg = new StringBuilder();
        for (String name : queuedFolderNames) {
            msg.append("• ").append(name).append("\n");
        }
        msg.append("\nSubfolders will be scanned recursively (skipping DCIM/Compressed).");

        new AlertDialog.Builder(this)
                .setTitle("Queued Folders (" + queuedFolderUris.size() + ")")
                .setMessage(msg.toString())
                .setPositiveButton("Start Compressing", (dialog, which) -> scanQueuedFoldersAndCompress())
                .setNeutralButton("Add Another Folder", (dialog, which) -> launchFolderPicker())
                .setNegativeButton("Cancel", (dialog, which) -> {
                    queuedFolderUris.clear();
                    queuedFolderNames.clear();
                })
                .setCancelable(false)
                .show();
    }

    private void scanQueuedFoldersAndCompress() {
        final ArrayList<Uri> treesToScan = new ArrayList<>(queuedFolderUris);
        final ArrayList<String> treeNames = new ArrayList<>(queuedFolderNames);
        queuedFolderUris.clear();
        queuedFolderNames.clear();

        if (treesToScan.isEmpty()) return;

        ProgressDialog scanDialog = new ProgressDialog(this);
        scanDialog.setTitle("Super Compressor");
        scanDialog.setMessage("Scanning selected folders...");
        scanDialog.setIndeterminate(true);
        scanDialog.setCancelable(false);
        scanDialog.show();

        new Thread(() -> {
            ArrayList<MediaItem> foundItems = new ArrayList<>();
            Set<String> seenUris = new HashSet<>();

            for (int i = 0; i < treesToScan.size(); i++) {
                Uri treeUri = treesToScan.get(i);
                String rootFolderName = sanitizeFolderName(treeNames.get(i));
                try {
                    String rootDocId = DocumentsContract.getTreeDocumentId(treeUri);
                    scanTreeRecursive(treeUri, rootDocId, rootFolderName, foundItems, seenUris);
                } catch (Exception ignored) {
                }
            }

            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && scanDialog.isShowing()) {
                    scanDialog.dismiss();
                }
                if (foundItems.isEmpty()) {
                    Toast.makeText(MainActivity.this, "No supported media files found in selected folder(s).", Toast.LENGTH_LONG).show();
                    return;
                }
                startCompression(foundItems, false);
            });
        }).start();
    }

    private void scanTreeRecursive(
            Uri treeUri,
            String parentDocId,
            String selectedFolderName,
            List<MediaItem> outItems,
            Set<String> seenUris
    ) {
        if (isCompressedFolderDocId(parentDocId)) {
            return;
        }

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
                    if (!isCompressedFolderDocId(docId)) {
                        scanTreeRecursive(treeUri, docId, selectedFolderName, outItems, seenUris);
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

    private boolean isUnderDcim(String docId) {
        String rel = docPathPart(docId).toLowerCase(Locale.US);
        return rel.equals("dcim") || rel.startsWith("dcim/");
    }

    private boolean isCompressedFolderDocId(String docId) {
        if (docId == null) return false;
        String rel = docPathPart(docId).toLowerCase(Locale.US);
        return rel.equals("dcim/compressed")
                || rel.startsWith("dcim/compressed/")
                || rel.endsWith("/dcim/compressed");
    }

    private String docPathPart(String docId) {
        int colon = docId.indexOf(':');
        return colon >= 0 && colon + 1 < docId.length() ? docId.substring(colon + 1) : docId;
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
            ArrayList<Uri> successfulUris = new ArrayList<>();
            Set<String> destinationPaths = new LinkedHashSet<>();
            int totalFiles = items.size();

            for (int i = 0; i < totalFiles; i++) {
                MediaItem item = items.get(i);
                int currentFileNum = i + 1;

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

                String origName = item.displayName != null ? item.displayName : getFileName(item.uri);
                String ext = getExtensionLower(origName);
                String inputPath = copyToCache(item.uri, ext);
                if (inputPath == null) {
                    hasError = true;
                    continue;
                }

                File inputFile = new File(inputPath);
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
                boolean itemSuccess = false;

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
                    successfulUris.add(item.uri);
                    destinationPaths.add(outDir.getAbsolutePath());
                } else {
                    hasError = true;
                }

                inputFile.delete();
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

                if (!successfulUris.isEmpty()) {
                    promptDeleteOrTrashOriginals(successfulUris);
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
            // Source is already <= 3 Mbps: cap bitrate below source to prevent file inflation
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

        // Fallback if stream-copy audio fails inside .mp4 container (common on some .ts streams)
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

        // "Don't grow bigger" guard: keep original instead of saving a larger or equal file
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

    private void promptDeleteOrTrashOriginals(ArrayList<Uri> successfulUris) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ArrayList<Uri> mediaStoreUris = new ArrayList<>();
            for (Uri u : successfulUris) {
                if ("media".equals(u.getAuthority())) {
                    mediaStoreUris.add(u);
                }
            }
            if (mediaStoreUris.size() == successfulUris.size()) {
                try {
                    PendingIntent trashIntent = MediaStore.createTrashRequest(getContentResolver(), mediaStoreUris, true);
                    startIntentSenderForResult(trashIntent.getIntentSender(), REQ_TRASH, null, 0, 0, 0);
                    return;
                } catch (Exception ignored) {
                }
            }
        }

        showPermanentDeleteDialog(successfulUris);
    }

    private void showPermanentDeleteDialog(ArrayList<Uri> successfulUris) {
        if (isFinishing() || isDestroyed()) return;

        new AlertDialog.Builder(MainActivity.this)
                .setTitle("Original Files")
                .setMessage("Do you want to delete the original file(s) now?")
                .setPositiveButton("Delete", (dialog, which) -> {
                    for (Uri u : successfulUris) {
                        deleteUriFile(u);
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

    private void deleteUriFile(Uri u) {
        String realPath = getRealPathFromURI(u);
        if (realPath != null) {
            File f = new File(realPath);
            if (f.exists() && f.delete()) {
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

        String rel = docPathPart(rootDocId);
        int slash = rel.lastIndexOf('/');
        String fallback = slash >= 0 ? rel.substring(slash + 1) : rel;
        fallback = sanitizeFolderName(fallback);
        return fallback.isEmpty() ? "Folder" : fallback;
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
