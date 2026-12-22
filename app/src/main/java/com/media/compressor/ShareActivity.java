package com.media.compressor;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import java.util.ArrayList;

/**
 * Lightweight invisible trampoline that receives ACTION_SEND / ACTION_SEND_MULTIPLE
 * and immediately forwards it into MainActivity's dedicated task so Super Compressor
 * never gets embedded inside Gallery / File Manager windows in Recents.
 */
public class ShareActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Intent incoming = getIntent();
        if (incoming != null) {
            String action = incoming.getAction();
            if (Intent.ACTION_SEND.equals(action) || Intent.ACTION_SEND_MULTIPLE.equals(action)) {
                Intent forward = new Intent(this, MainActivity.class);
                forward.setAction(action);
                if (incoming.getType() != null) {
                    forward.setType(incoming.getType());
                }
                if (incoming.getExtras() != null) {
                    forward.putExtras(incoming.getExtras());
                }
                ClipData clip = incoming.getClipData();
                if (clip != null) {
                    forward.setClipData(clip);
                } else {
                    // Build ClipData so read URI grants cleanly survive trampoline hop
                    if (Intent.ACTION_SEND.equals(action)) {
                        Uri u = incoming.getParcelableExtra(Intent.EXTRA_STREAM);
                        if (u != null) {
                            forward.setClipData(ClipData.newRawUri("shared", u));
                        }
                    } else {
                        ArrayList<Uri> uris = incoming.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
                        if (uris != null && !uris.isEmpty()) {
                            ClipData built = null;
                            for (Uri u : uris) {
                                if (u == null) continue;
                                if (built == null) {
                                    built = ClipData.newRawUri("shared", u);
                                } else {
                                    built.addItem(new ClipData.Item(u));
                                }
                            }
                            if (built != null) {
                                forward.setClipData(built);
                            }
                        }
                    }
                }
                // Preserve read permission grant from caller into MainActivity
                int readFlag = incoming.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION;
                forward.addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK
                                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                                | Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | readFlag
                );
                forward.putExtra(MainActivity.EXTRA_FROM_SHARE_TRAMPOLINE, true);
                startActivity(forward);
            }
        }

        finish();
        overridePendingTransition(0, 0);
    }
}
