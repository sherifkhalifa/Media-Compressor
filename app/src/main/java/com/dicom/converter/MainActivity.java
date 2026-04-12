package com.media.compressor;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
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
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        StrictMode.VmPolicy.Builder builder = new StrictMode.VmPolicy.Builder();
        StrictMode.setVmPolicy(builder.build());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
            Toast.makeText(this, "Please allow access, then try again.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        // 1. Setup the new DCIM/Compressed directory
        File dir = new File(Environment.getExternalStorageDirectory(), "DCIM/Compressed");
        if (!dir.exists()) dir.mkdirs();

        Intent intent = getIntent();
        String action = intent.getAction();
        String type = intent.getType();

        // 2. Open DCIM/Camera when tapping the app icon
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

        Toast.makeText(this, "Compressing " + urisToProcess.size() + " file(s)...", Toast.LENGTH_LONG).show();
        
        new Thread(() -> {
            boolean hasError = false;
            ArrayList<Uri> successfulUris = new ArrayList<>();
            
            for (Uri uri : urisToProcess) {
                String inputPath = copyToCache(uri);
                if (inputPath == null) {
                    hasError = true;
                    continue;
                }

                // 3. Determine if Video or Image
                String mime = getContentResolver().getType(uri);
                boolean isVideo = mime != null && mime.startsWith("video");
                
                // 4. Extract Original File Name
                String origName = getFileName(uri);
                String baseName = "compressed_" + System.currentTimeMillis();
                if (origName != null) {
                    int dot = origName.lastIndexOf(".");
                    if (dot > 0) baseName = origName.substring(0, dot);
                    else baseName = origName;
                }

                String outPath = dir.getAbsolutePath() + "/" + baseName + (isVideo ? ".mp4" : ".webp");
                String cmd;
                
                // 5. The Smart Engine Routing
                if (isVideo) {
                    // Uses hardware HEVC encoding to compress video, keeps original audio
                    cmd = "-y -i \"" + inputPath + "\" -c:v hevc_mediacodec -b:v 3M -c:a copy \"" + outPath + "\"";
                } else {
                    // Compresses Images to WebP at 80% quality
                    cmd = "-y -i \"" + inputPath + "\" -c:v libwebp -q:v 80 \"" + outPath + "\"";
                }

                FFmpegSession session = FFmpegKit.execute(cmd);
                
                if (!ReturnCode.isSuccess(session.getReturnCode())) {
                    hasError = true;
                    try {
                        File errorFile = new File(dir, "error_log.txt");
                        FileOutputStream fos = new FileOutputStream(errorFile);
                        fos.write(session.getLogsAsString().getBytes());
                        fos.close();
                    } catch (Exception e) {}
                } else {
                    // If successful, flag the original file to be sent to the Trash
                    successfulUris.add(uri);
                }
                
                new File(inputPath).delete();
            }
            
            final boolean finalError = hasError;
            
            runOnUiThread(() -> {
                if (finalError) {
                    Toast.makeText(this, "Completed with some errors. Check error_log.txt in DCIM/Compressed", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "Success! Saved to DCIM/Compressed", Toast.LENGTH_SHORT).show();
                }
                
                // 6. The 30-Day Trash Request
                if (!successfulUris.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    try {
                        PendingIntent trashIntent = MediaStore.createTrashRequest(getContentResolver(), successfulUris, true);
                        startIntentSenderForResult(trashIntent.getIntentSender(), 123, null, 0, 0, 0);
                    } catch (Exception e) {
                        finish(); // Failsafe if the URI doesn't support trashing (e.g., from a strange file manager)
                    }
                } else {
                    finish();
                }
            });
        }).start();
    }

    // Helper to get the original file name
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

    // This closes the app automatically after you tap "Allow" on the trash popup
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 123) {
            finish();
        }
    }
}
