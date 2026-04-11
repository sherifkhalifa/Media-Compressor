package com.dicom.converter;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StrictMode;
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

        // 1. Check for proper storage permissions
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
            Toast.makeText(this, "Please toggle the switch to allow access, then try again.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        // 2. Setup the output directory
        File dir = new File(Environment.getExternalStorageDirectory(), "Movies/Scans");
        if (!dir.exists()) dir.mkdirs();

        Intent intent = getIntent();
        String action = intent.getAction();
        String type = intent.getType();

        // 3. Tapping the App Icon opens the WhatsApp folder
        if (Intent.ACTION_MAIN.equals(action)) {
            String waPath = Environment.getExternalStorageDirectory() + "/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video";
            Intent openFolder = new Intent(Intent.ACTION_VIEW);
            openFolder.setDataAndType(Uri.parse("file://" + waPath), "resource/folder");
            openFolder.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(Intent.createChooser(openFolder, "Open WhatsApp Folder"));
            } catch (Exception e) {
                openFolder.setDataAndType(Uri.parse("file://" + waPath), "*/*");
                try {
                    startActivity(Intent.createChooser(openFolder, "Open WhatsApp Folder"));
                } catch (Exception e2) {
                    Toast.makeText(this, "No file manager found.", Toast.LENGTH_SHORT).show();
                }
            }
            finish();
            return; 
        }

        // 4. Catching files from the Share Menu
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

        Toast.makeText(this, "Converting " + urisToProcess.size() + " file(s)...", Toast.LENGTH_LONG).show();
        
        // 5. The Conversion Engine
        new Thread(() -> {
            String lastOutputPath = "";
            boolean hasError = false;
            
            for (Uri uri : urisToProcess) {
                // Bypass Android security by copying to private cache first
                String inputPath = copyToCache(uri);
                if (inputPath == null) {
                    hasError = true;
                    continue;
                }

                String outPath = dir.getAbsolutePath() + "/scan_" + System.currentTimeMillis() + ".mp4";
                lastOutputPath = outPath;
                
                // Run FFmpeg on the secure local copy
                String cmd = "-y -i \"" + inputPath + "\" -c:v libx264 -g 1 -bf 0 -profile:v baseline -level 3.0 -tune fastdecode -pix_fmt yuv420p -an \"" + outPath + "\"";
                FFmpegSession session = FFmpegKit.execute(cmd);
                
                // Check if FFmpeg actually succeeded
                if (!ReturnCode.isSuccess(session.getReturnCode())) {
                    hasError = true;
                    try {
                        File errorFile = new File(dir, "error_log.txt");
                        FileOutputStream fos = new FileOutputStream(errorFile);
                        fos.write(session.getLogsAsString().getBytes());
                        fos.close();
                    } catch (Exception e) {}
                }
                
                // Delete the temporary file
                new File(inputPath).delete();
            }
            
            final String finalOutPath = lastOutputPath;
            final boolean finalError = hasError;
            
            // 6. Report back to the user
            runOnUiThread(() -> {
                if (finalError) {
                    Toast.makeText(this, "Error! Check error_log.txt in Movies/Scans", Toast.LENGTH_LONG).show();
                    finish();
                    return;
                }
                
                Toast.makeText(this, "Done! Saved to Movies/Scans", Toast.LENGTH_SHORT).show();
                Intent openIntent = new Intent(Intent.ACTION_VIEW);
                if (urisToProcess.size() == 1) {
                    openIntent.setDataAndType(Uri.parse("file://" + finalOutPath), "video/mp4");
                } else {
                    openIntent.setDataAndType(Uri.parse("file://" + dir.getAbsolutePath()), "*/*");
                }
                try {
                    startActivity(Intent.createChooser(openIntent, "Open scan with..."));
                } catch (Exception e) {}
                finish(); 
            });
        }).start();
    }

    // Helper function to pull the file into internal memory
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
}
