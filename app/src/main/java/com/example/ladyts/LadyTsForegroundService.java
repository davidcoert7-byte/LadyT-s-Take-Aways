package com.example.ladyts;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class LadyTsForegroundService extends Service {

    private static final String CHANNEL_ID = "ladyts_foreground_channel_v5";
    private static final String ALERT_CHANNEL_ID = "ladyts_manager_alerts_v5";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable runnable;
    private int lastOrderCount = -1;
    private PowerManager.WakeLock wakeLock;

    @Override
    public void onCreate() {
        super.onCreate();
        acquireWakeLock();
        createNotificationChannels();
        startForeground(1001, buildForegroundNotification());
        startOrderPolling();
    }

    private void acquireWakeLock() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LadyTs:ManagerServiceWakeLock");
                wakeLock.acquire(10 * 60 * 1000L);
            }
        } catch (Exception ignored) {}
    }

    private void createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                NotificationChannel fgChannel = new NotificationChannel(
                    CHANNEL_ID, "Lady T Background Listener", NotificationManager.IMPORTANCE_LOW
                );
                fgChannel.setShowBadge(false);
                nm.createNotificationChannel(fgChannel);

                NotificationChannel alertChannel = new NotificationChannel(
                    ALERT_CHANNEL_ID, "Lady T Urgent Order Alerts", NotificationManager.IMPORTANCE_HIGH
                );
                alertChannel.enableVibration(true);
                alertChannel.setVibrationPattern(new long[]{0, 800, 400, 800});
                alertChannel.setShowBadge(true);
                Uri alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
                if (alarmUri == null) alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
                AudioAttributes audioAttributes = new AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .build();
                alertChannel.setSound(alarmUri, audioAttributes);
                nm.createNotificationChannel(alertChannel);
            }
        }
    }

    private Notification buildForegroundNotification() {
        Intent intent = new Intent(this, ManagerActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("👑 Lady T Manager Active")
            .setContentText("Listening for live customer orders 24/7...")
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setBadgeIconType(NotificationCompat.BADGE_ICON_NONE)
            .setNumber(0)
            .setOngoing(true)
            .build();
    }

    private void startOrderPolling() {
        runnable = new Runnable() {
            @Override
            public void run() {
                new Thread(() -> {
                    try {
                        URL url = new URL("https://lady-ts-takeaways-default-rtdb.firebaseio.com/orders.json");
                        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                        conn.setRequestMethod("GET");
                        conn.setConnectTimeout(6000);
                        conn.setReadTimeout(6000);
                        BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = r.readLine()) != null) sb.append(line);
                        r.close();
                        conn.disconnect();

                        String json = sb.toString();
                        if (json != null && !json.equals("null")) {
                            JSONObject obj = new JSONObject(json);
                            int count = obj.length();
                            if (lastOrderCount != -1 && count > lastOrderCount) {
                                postOrderAlertNotification(count - lastOrderCount, count);
                            }
                            lastOrderCount = count;
                        }
                    } catch (Exception ignored) {}
                }).start();
                handler.postDelayed(this, 5000);
            }
        };
        handler.postDelayed(runnable, 5000);
    }

    private void postOrderAlertNotification(int newCount, int totalCount) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            Intent intent = new Intent(this, ManagerActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            Uri alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            if (alarmUri == null) alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);

            NotificationCompat.Builder builder = new NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("🔔 " + newCount + " New Order" + (newCount > 1 ? "s" : "") + " Received!")
                .setContentText("Tap to open Lady T Manager and prepare orders.")
                .setSound(alarmUri)
                .setVibrate(new long[]{0, 800, 400, 800})
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setContentIntent(pi)
                .setNumber(newCount)
                .setBadgeIconType(NotificationCompat.BADGE_ICON_SMALL)
                .setAutoCancel(true);

            if (nm != null) {
                nm.notify(2002, builder.build());
            }

            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createWaveform(new long[]{0, 800, 400, 800}, -1));
                } else {
                    v.vibrate(new long[]{0, 800, 400, 800}, -1);
                }
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onDestroy() {
        if (wakeLock != null && wakeLock.isHeld()) {
            try { wakeLock.release(); } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) { return null; }
}