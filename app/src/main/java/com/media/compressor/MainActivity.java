package com.media.compressor;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StrictMode;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.widget.Toast;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.FFprobeKit;
import com.arthenica.ffmpegkit.MediaInformationSession;
import com.arthenica.ffmpegkit.ReturnCode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;

public class MainActivity extends Activity {
    
    private ProgressDialog progressDialog;
    private NotificationManager notificationManager;
    private Notification.Builder notificationBuilder;
    private static final int NOTIFY_ID = 1;
    private static final String CHANNEL_ID = "CompressorChannel";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        StrictMode.VmPolicy.Builder builder = new StrictMode.VmPolicy.Builder();
        StrictMode.setVmPolicy(builder.build());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
            Toast.makeText(this, "Please allow storage access, then try again.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }

        File dir = new File(Environment.getExternalStorageDirectory(), "DCIM/Compressed");
        if (!dir.exists()) dir.mkdirs();

        Intent intent = getIntent();
        String action = intent.getAction();
        String type = intent.getType();

        if (Intent.ACTION_MAIN.equals(action)) {
            String camPath = Environment.getExternalStorageDirectory() + "/DCIM/Camera";
            Intent openFolder = new Intent(Intent.ACTION_VIEW);
            openFolder.setDataAndType(Uri.parse("file://" + camPath), "resource/folder");
            openFolder.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(Intent.createChooser(openFolder, "Open Camera Folder"));
            } catch (Exception e) {
                openFolder.setDataAndType(Uri.parse("file://" + camPath), "*/*");
                try {
                    startActivity(Intent.createChooser(openFolder, "Open Camera Folder"));
                } catch (Exception e2) {
                    Toast.makeText(this, "No file manager found.", Toast.LENGTH_SHORT).show();
                }
            }
            finish();
            return; 
        }

        ArrayList<Uri> urisToProcess = new ArrayList<>();
        if (Intent.ACTION_SEND.equals(action) && type != null && (type.startsWith("video/") || type.startsWith("image/"))) {
            Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (uri != null) urisToProcess.add(uri);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action) && type != null && (type.startsWith("video/") || type.startsWith("image/"))) {
            ArrayList<Uri> uris = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (uris != null) urisToProcess.addAll(uris);
        }

        if (urisToProcess.isEmpty()) {
            finish();
            return;
        }

        progressDialog = new ProgressDialog(this);
        progressDialog.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progressDialog.setTitle("Super Compressor");
        progressDialog.setMessage("Preparing files...");
        progressDialog.setMax(100);
        progressDialog.setCancelable(false);
        progressDialog.show();

        notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Compression Progress", NotificationManager.IMPORTANCE_LOW);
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
            int totalFiles = urisToProcess.size();
            
            for (int i = 0; i < totalFiles; i++) {
                Uri uri = urisToProcess.get(i);
                int currentFileNum = i + 1;
                
                runOnUiThread(() -> {
                    progressDialog.setProgress(0);
                    progressDialog.setMessage("Copying file " + currentFileNum + " of " + totalFiles + "...");
                    notificationBuilder.setContentText("Copying file " + currentFileNum + " of " + totalFiles + "...")
                                       .setProgress(100, 0, true);
                    notificationManager.notify(NOTIFY_ID, notificationBuilder.build());
                });

                String inputPath = copyToCache(uri);
                if (inputPath == null) {
                    hasError = true;
                    continue;
                }

                String mime = getContentResolver().getType(uri);
                boolean isVideo = mime != null && mime.startsWith("video");
                
                String origName = getFileName(uri);
                String baseName = "compressed_" + System.currentTimeMillis();
                if (origName != null) {
                    int dot = origName.lastIndexOf(".");
                    if (dot > 0) baseName = origName.substring(0, dot);
                    else baseName = origName;
                }

                String outPath = dir.getAbsolutePath() + "/" + baseName + (isVideo ? ".mp4" : ".webp");
                String cmd;
                long totalDurationMs = 0;
                
                if (isVideo) {
                    MediaInformationSession infoSession = FFprobeKit.getMediaInformation(inputPath);
                    if (infoSession != null && infoSession.getMediaInformation() != null && infoSession.getMediaInformation().getDuration() != null) {
                        try {
                            totalDurationMs = (long) (Double.parseDouble(infoSession.getMediaInformation().getDuration()) * 1000);
                        } catch (Exception e) {}
                    }
                    cmd = "-y -i \"" + inputPath + "\" -c:v hevc_mediacodec -b:v 3M -c:a copy \"" + outPath + "\"";
                } else {
                    cmd = "-y -i \"" + inputPath + "\" -c:v libwebp -q:v 80 \"" + outPath + "\"";
                }

                final long finalDuration = totalDurationMs;
                
                FFmpegKitConfig.enableStatisticsCallback(statistics -> {
                    if (finalDuration > 0) {
                        int percent = (int) (((float) statistics.getTime() / finalDuration) * 100);
                        if (percent > 100) percent = 100;
                        if (percent < 0) percent = 0;
                        final int p = percent;
                        
                        runOnUiThread(() -> {
                            progressDialog.setProgress(p);
                            progressDialog.setMessage("Compressing video " + currentFileNum + " of " + totalFiles + " (" + p + "%)");
                            notificationBuilder.setContentText("Compressing video " + currentFileNum + " of " + totalFiles + " (" + p + "%)")
                                               .setProgress(100, p, false);
                            notificationManager.notify(NOTIFY_ID, notificationBuilder.build());
                        });
                    } else if (!isVideo) {
                        runOnUiThread(() -> {
                            progressDialog.setIndeterminate(true);
                            progressDialog.setMessage("Compressing image " + currentFileNum + " of " + totalFiles + "...");
                            notificationBuilder.setContentText("Compressing image " + currentFileNum + " of " + totalFiles + "...")
                                               .setProgress(100, 0, true);
                            notificationManager.notify(NOTIFY_ID, notificationBuilder.build());
                        });
                    }
                });

                FFmpegSession session = FFmpegKit.execute(cmd);
                FFmpegKitConfig.enableStatisticsCallback(null);
                
                runOnUiThread(() -> progressDialog.setIndeterminate(false));
                
                if (!ReturnCode.isSuccess(session.getReturnCode())) {
                    hasError = true;
                    try {
                        File errorFile = new File(dir, "error_log.txt");
                        FileOutputStream fos = new FileOutputStream(errorFile, true);
                        fos.write(("\n--- Error on " + origName + " ---\n").getBytes());
                        fos.write(session.getLogsAsString().getBytes());
                        fos.close();
                    } catch (Exception e) {}
                } else {
                    successfulUris.add(uri);
                }
                
                new File(inputPath).delete();
            }
            
            final boolean finalError = hasError;
            
            runOnUiThread(() -> {
                if (progressDialog != null && progressDialog.isShowing()) {
                    progressDialog.dismiss();
                }
                notificationManager.cancel(NOTIFY_ID);

                if (finalError) {
                    Toast.makeText(this, "Completed with errors. Check error_log.txt", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "Success! Saved to DCIM/Compressed", Toast.LENGTH_SHORT).show();
                }
                
                if (!successfulUris.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    try {
                        // Step 1: Try the strict 30-Day Trash Request
                        PendingIntent trashIntent = MediaStore.createTrashRequest(getContentResolver(), successfulUris, true);
                        startIntentSenderForResult(trashIntent.getIntentSender(), 123, null, 0, 0, 0);
                    } catch (Exception e) {
                        // Step 2: Fallback. Ask for confirmation before permanent deletion.
                        new AlertDialog.Builder(MainActivity.this)
                            .setTitle("Permanent Deletion")
                            .setMessage("Could not move original file(s) to Trash.\n\nDo you want to permanently delete them now?")
                            .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface dialog, int which) {
                                    int deletedCount = 0;
                                    for (Uri u : successfulUris) {
                                        String realPath = getRealPathFromURI(u);
                                        if (realPath != null) {
                                            File fileToDelete = new File(realPath);
                                            if (fileToDelete.exists() && fileToDelete.delete()) {
                                                deletedCount++;
                                            }
                                        }
                                    }
                                    if (deletedCount > 0) {
                                        Toast.makeText(MainActivity.this, "Original file(s) permanently deleted.", Toast.LENGTH_SHORT).show();
                                    }
                                    finish(); 
                                }
                            })
                            .setNegativeButton("Keep", new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface dialog, int which) {
                                    Toast.makeText(MainActivity.this, "Original file(s) kept safely.", Toast.LENGTH_SHORT).show();
                                    finish();
                                }
                            })
                            .setOnCancelListener(new DialogInterface.OnCancelListener() {
                                @Override
                                public void onCancel(DialogInterface dialog) {
                                    finish();
                                }
                            })
                            .setIcon(android.R.drawable.ic_dialog_alert)
                            .show();
                    }
                } else {
                    finish();
                }
            });
        }).start();
    }

    private String getRealPathFromURI(Uri uri) {
        String result = null;
        if ("content".equals(uri.getScheme())) {
            try (Cursor cursor = getContentResolver().query(uri, new String[]{MediaStore.MediaColumns.DATA}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA);
                    result = cursor.getString(index);
                }
            } catch (Exception e) { /* Ignore */ }
        } else if ("file".equals(uri.getScheme())) {
            result = uri.getPath();
        }
        return result;
    }

    private String getFileName(Uri uri) {
        String result = null;
        if (uri.getScheme() != null && uri.getScheme().equals("content")) {
            try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (index >= 0) result = cursor.getString(index);
                }
            }
        }
        if (result == null) {
            result = uri.getPath();
            int cut = result.lastIndexOf('/');
            if (cut != -1) result = result.substring(cut + 1);
        }
        return result;
    }

    private String copyToCache(Uri uri) {
        try {
            InputStream in = getContentResolver().openInputStream(uri);
            File tempFile = new File(getCacheDir(), "temp_input_" + System.currentTimeMillis());
            OutputStream out = new FileOutputStream(tempFile);
            byte[] buffer = new byte[4096];
            int len;
            while ((len = in.read(buffer)) > 0) {
                out.write(buffer, 0, len);
            }
            out.close();
            in.close();
            return tempFile.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 123) {
            finish();
        }
    }
}
