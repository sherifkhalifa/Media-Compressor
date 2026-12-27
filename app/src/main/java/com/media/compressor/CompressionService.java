package com.media.compressor;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/**
 * Keeps media compression active when the screen turns off or the user switches apps
 * by promoting the work to a foreground service with a partial wake lock.
 */
public class CompressionService extends Service {

    public static final String ACTION_START = "com.media.compressor.action.START_SERVICE";
    public static final String ACTION_UPDATE = "com.media.compressor.action.UPDATE_SERVICE";
    public static final String ACTION_STOP = "com.media.compressor.action.STOP_SERVICE";

    public static final String EXTRA_TITLE = "extra_title";
    public static final String EXTRA_TEXT = "extra_text";
    public static final String EXTRA_PROGRESS = "extra_progress";
    public static final String EXTRA_INDETERMINATE = "extra_indeterminate";

    public static final int NOTIFY_ID = 1;
    public static final String CHANNEL_ID = "CompressorChannel";

    private PowerManager.WakeLock wakeLock;
    private NotificationManager notificationManager;
    private boolean isForeground = false;

    public static void startOrUpdate(Context ctx, String title, String text, int permille, boolean indeterminate) {
        if (ctx == null) return;
        Context app = ctx.getApplicationContext();
        Intent i = new Intent(app, CompressionService.class);
        i.setAction(ACTION_UPDATE);
        i.putExtra(EXTRA_TITLE, title);
        i.putExtra(EXTRA_TEXT, text);
        i.putExtra(EXTRA_PROGRESS, permille);
        i.putExtra(EXTRA_INDETERMINATE, indeterminate);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(i);
            } else {
                app.startService(i);
            }
        } catch (Throwable ignored) {
            try {
                app.startService(i);
            } catch (Throwable ignored2) {
            }
        }
    }

    public static void stop(Context ctx) {
        if (ctx == null) return;
        Context app = ctx.getApplicationContext();
        try {
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(NOTIFY_ID);
            }
        } catch (Throwable ignored) {
        }
        try {
            app.stopService(new Intent(app, CompressionService.class));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        ensureChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            releaseWakeLock();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                stopForeground(true);
            }
            isForeground = false;
            stopSelf();
            return START_NOT_STICKY;
        }

        acquireWakeLock();

        String title = intent != null && intent.getStringExtra(EXTRA_TITLE) != null
                ? intent.getStringExtra(EXTRA_TITLE)
                : "Super Compressor";
        String text = intent != null && intent.getStringExtra(EXTRA_TEXT) != null
                ? intent.getStringExtra(EXTRA_TEXT)
                : "Compressing media...";
        int progress = intent != null ? intent.getIntExtra(EXTRA_PROGRESS, 0) : 0;
        boolean indet = intent != null && intent.getBooleanExtra(EXTRA_INDETERMINATE, false);

        Notification notif = buildNotification(title, text, progress, indet);
        if (!isForeground) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIFY_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
                } else {
                    startForeground(NOTIFY_ID, notif);
                }
                isForeground = true;
            } catch (Throwable ignored) {
                if (notificationManager != null) {
                    try { notificationManager.notify(NOTIFY_ID, notif); } catch (Throwable ignored2) {}
                }
            }
        } else if (notificationManager != null) {
            try { notificationManager.notify(NOTIFY_ID, notif); } catch (Throwable ignored) {}
        }

        return START_NOT_STICKY;
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && notificationManager != null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Compression Progress",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setShowBadge(false);
            notificationManager.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification(String title, String text, int permille, boolean indeterminate) {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        openIntent.putExtra(MainActivity.EXTRA_OPEN_PROGRESS, true);

        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            piFlags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent contentPi = PendingIntent.getActivity(this, 0, openIntent, piFlags);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        boolean isComplete = !indeterminate && permille >= 1000;
        builder.setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_stat_compress)
                .setContentIntent(contentPi)
                .setOngoing(!isComplete)
                .setAutoCancel(isComplete)
                .setOnlyAlertOnce(true);

        if (isComplete) {
            builder.setProgress(0, 0, false);
        } else {
            builder.setProgress(1000, Math.max(0, Math.min(1000, permille)), indeterminate);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isComplete) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder.build();
    }

    private void acquireWakeLock() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SuperCompressor::CompressWakeLock");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) {
                // Safety timeout: 6 hours max in case process crashes mid-job
                wakeLock.acquire(6L * 60L * 60L * 1000L);
            }
        } catch (Throwable ignored) {
        }
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onDestroy() {
        releaseWakeLock();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                stopForeground(true);
            }
        } catch (Throwable ignored) {
        }
        try {
            if (notificationManager != null) {
                notificationManager.cancel(NOTIFY_ID);
            }
        } catch (Throwable ignored) {
        }
        isForeground = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
