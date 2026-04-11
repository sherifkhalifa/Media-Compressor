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
import com.arthenica.ffmpegkit.FFmpegKitConfig;
import java.io.File;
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
            Toast.makeText(this, "Allow access, then try again.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        File dir = new File(Environment.getExternalStorageDirectory(), "Movies/Scans");
        if (!dir.exists()) dir.mkdirs();

        Intent intent = getIntent();
        String action = intent.getAction();
        String type = intent.getType();

        // --- NEW LOGIC: DID THE USER TAP THE APP ICON? ---
        if (Intent.ACTION_MAIN.equals(action)) {
            String waPath = Environment.getExternalStorageDirectory() + "/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video";
            Intent openFolder = new Intent(Intent.ACTION_VIEW);
            
            // "resource/folder" specifically targets file manager apps
            openFolder.setDataAndType(Uri.parse("file://" + waPath), "resource/folder");
            openFolder.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            
            try {
                startActivity(Intent.createChooser(openFolder, "Open WhatsApp Folder"));
            } catch (Exception e) {
                // Fallback just in case "resource/folder" isn't recognized by your specific file manager
                openFolder.setDataAndType(Uri.parse("file://" + waPath), "*/*");
                try {
                    startActivity(Intent.createChooser(openFolder, "Open WhatsApp Folder"));
                } catch (Exception e2) {
                    Toast.makeText(this, "No file manager found to open folder.", Toast.LENGTH_SHORT).show();
                }
            }
            finish();
            return; // Stop the code here so FFmpeg doesn't run
        }
        // --------------------------------------------------

        // --- OLD LOGIC: DID THE USER SHARE A FILE? ---
        ArrayList<Uri> urisToProcess = new ArrayList<>();

        if (Intent.ACTION_SEND.equals(action) && type != null && type.startsWith("video/")) {
            Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (uri != null) urisToProcess.add(uri);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action) && type != null && type.startsWith("video/")) {
            ArrayList<Uri> uris = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (uris != null) urisToProcess.addAll(uris);
        }

        if (urisToProcess.isEmpty()) {
            finish();
            return;
        }

        Toast.makeText(this, "Converting " + urisToProcess.size() + " scan(s)...", Toast.LENGTH_LONG).show();
        
        new Thread(() -> {
            String lastOutputPath = "";
            for (Uri uri : urisToProcess) {
                String inputSafPath = FFmpegKitConfig.getSafParameterForRead(this, uri);
                String outPath = dir.getAbsolutePath() + "/scan_" + System.currentTimeMillis() + ".mp4";
                lastOutputPath = outPath;
                
                String cmd = "-y -i " + inputSafPath + " -c:v libx264 -g 1 -bf 0 -profile:v baseline -level 3.0 -tune fastdecode -pix_fmt yuv420p -an " + outPath;
                FFmpegKit.execute(cmd);
            }
            
            final String finalOutPath = lastOutputPath;
            runOnUiThread(() -> {
                Toast.makeText(this, "Done! Saved to Movies/Scans", Toast.LENGTH_SHORT).show();
                Intent openIntent = new Intent(Intent.ACTION_VIEW);
                
                if (urisToProcess.size() == 1) {
                    openIntent.setDataAndType(Uri.parse("file://" + finalOutPath), "video/mp4");
                } else {
                    openIntent.setDataAndType(Uri.parse("file://" + dir.getAbsolutePath()), "*/*");
                }
                
                try {
                    startActivity(Intent.createChooser(openIntent, "Open with..."));
                } catch (Exception e) {}
                
                finish(); 
            });
        }).start();
    }
}
