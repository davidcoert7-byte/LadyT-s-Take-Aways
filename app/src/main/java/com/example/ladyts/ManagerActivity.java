package com.example.ladyts;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.MediaStore;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ManagerActivity extends AppCompatActivity {

    public static final String PREF_ORDERS = "pref_ladyts_orders";
    private static final String KEY_ORDERS_JSON = "key_orders_json";
    private static final String KEY_LAST_ORDER_NUM = "key_last_order_num";
    private static final String CLOUD_URL = "https://lady-ts-takeaways-default-rtdb.firebaseio.com/orders.json";
    private static final int REQUEST_FILE_CHOOSER = 2002;
    private static final int REQUEST_PERMISSIONS = 1002;

    private ValueCallback<Uri[]> uploadMessage;
    private Uri cameraImageUri;
    private WebView webView;

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_manager);

        webView = findViewById(R.id.managerWebView);
        webView.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setAllowUniversalAccessFromFileURLs(true);
        settings.setGeolocationEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);

        webView.clearCache(true);
        webView.clearHistory();

        requestAppPermissions();
        checkBatteryOptimizations();
        try {
            Intent serviceIntent = new Intent(this, LadyTsForegroundService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent);
            } else {
                startService(serviceIntent);
            }
        } catch (Exception ignored) {}

        webView.addJavascriptInterface(new Object() {
            @JavascriptInterface
            @SuppressWarnings("unused")
            public void exitManager() {
                runOnUiThread(() -> finish());
            }

            @JavascriptInterface
            @SuppressWarnings("unused")
            public String fetchCloudData(String urlString) {
                try {
                    URL url = new URL(urlString);
                    HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("GET");
                    conn.setConnectTimeout(6000);
                    conn.setReadTimeout(6000);
                    int code = conn.getResponseCode();
                    if (code >= 200 && code < 300) {
                        java.io.InputStream is = conn.getInputStream();
                        java.util.Scanner s = new java.util.Scanner(is, "UTF-8").useDelimiter("\\A");
                        String result = s.hasNext() ? s.next() : "";
                        is.close();
                        conn.disconnect();
                        return result;
                    }
                    conn.disconnect();
                } catch (Exception e) {
                    android.util.Log.e("ManagerActivity", "fetchCloudData error", e);
                }
                return null;
            }

            @JavascriptInterface
            @SuppressWarnings("unused")
            public void triggerLoudAlarm() {
                runOnUiThread(() -> triggerAlarmInternal());
            }

            @JavascriptInterface
            @SuppressWarnings("unused")
            public void stopLoudAlarm() {
                runOnUiThread(() -> stopAlarmInternal());
            }

            @JavascriptInterface
            @SuppressWarnings("unused")
            public void clearLauncherBadges() {
                runOnUiThread(() -> clearNotificationsInternal());
            }

            @JavascriptInterface
            @SuppressWarnings("unused")
            public void saveVideoToGallery(String videoBase64, String fileName) {
                new Thread(() -> {
                    try {
                        byte[] videoBytes;
                        if (videoBase64.contains(",")) {
                            videoBytes = android.util.Base64.decode(videoBase64.split(",")[1], android.util.Base64.DEFAULT);
                        } else {
                            videoBytes = android.util.Base64.decode(videoBase64, android.util.Base64.DEFAULT);
                        }

                        String saveName = fileName.endsWith(".mp4") ? fileName : (fileName.replaceAll("\\.[^.]+$", "") + ".mp4");

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            android.content.ContentValues values = new android.content.ContentValues();
                            values.put(MediaStore.Video.Media.DISPLAY_NAME, saveName);
                            values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
                            values.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/LadyT_LiveVideos");

                            Uri uri = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
                            if (uri != null) {
                                OutputStream os = getContentResolver().openOutputStream(uri);
                                if (os != null) {
                                    os.write(videoBytes);
                                    os.close();
                                }
                            }
                        } else {
                            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "LadyT_LiveVideos");
                            if (!dir.exists()) dir.mkdirs();
                            File file = new File(dir, saveName);
                            java.io.FileOutputStream fos = new java.io.FileOutputStream(file);
                            fos.write(videoBytes);
                            fos.close();
                            sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(file)));
                        }

                        final int fileSizeKb = videoBytes.length / 1024;
                        runOnUiThread(() -> Toast.makeText(ManagerActivity.this, "🎬 Live Video saved to Phone Gallery (" + fileSizeKb + " KB)!", Toast.LENGTH_LONG).show());
                    } catch (Exception e) {
                        android.util.Log.e("ManagerActivity", "Failed to save video to gallery", e);
                    }
                }).start();
            }

            private boolean convertWebMToMp4(File inFile, File outFile) {
                android.media.MediaExtractor extractor = null;
                android.media.MediaMuxer muxer = null;
                try {
                    extractor = new android.media.MediaExtractor();
                    extractor.setDataSource(inFile.getAbsolutePath());
                    int trackCount = extractor.getTrackCount();

                    muxer = new android.media.MediaMuxer(outFile.getAbsolutePath(), android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                    int[] indexMap = new int[trackCount];
                    int bufferSize = 1024 * 1024;

                    for (int i = 0; i < trackCount; i++) {
                        android.media.MediaFormat format = extractor.getTrackFormat(i);
                        int newTrackIndex = muxer.addTrack(format);
                        indexMap[i] = newTrackIndex;
                        int maxBuf = format.containsKey(android.media.MediaFormat.KEY_MAX_INPUT_SIZE) 
                            ? format.getInteger(android.media.MediaFormat.KEY_MAX_INPUT_SIZE) : 512 * 1024;
                        if (maxBuf > bufferSize) bufferSize = maxBuf;
                    }

                    muxer.start();
                    java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(bufferSize);
                    android.media.MediaCodec.BufferInfo bufferInfo = new android.media.MediaCodec.BufferInfo();

                    for (int i = 0; i < trackCount; i++) {
                        extractor.selectTrack(i);
                        while (true) {
                            bufferInfo.offset = 0;
                            bufferInfo.size = extractor.readSampleData(buffer, 0);
                            if (bufferInfo.size < 0) break;
                            bufferInfo.presentationTimeUs = extractor.getSampleTime();
                            bufferInfo.flags = extractor.getSampleFlags();
                            muxer.writeSampleData(indexMap[i], buffer, bufferInfo);
                            extractor.advance();
                        }
                        extractor.unselectTrack(i);
                    }
                    return true;
                } catch (Exception e) {
                    android.util.Log.e("ManagerActivity", "Muxer conversion error", e);
                    return false;
                } finally {
                    try {
                        if (muxer != null) {
                            muxer.stop();
                            muxer.release();
                        }
                        if (extractor != null) {
                            extractor.release();
                        }
                    } catch (Exception ignored) {}
                }
            }
        }, "AndroidApp");

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> request.grant(request.getResources()));
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                callback.invoke(origin, true, false);
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback, FileChooserParams fileChooserParams) {
                if (uploadMessage != null) {
                    uploadMessage.onReceiveValue(null);
                }
                uploadMessage = filePathCallback;

                boolean isAudio = false;
                if (fileChooserParams != null && fileChooserParams.getAcceptTypes() != null) {
                    for (String accept : fileChooserParams.getAcceptTypes()) {
                        if (accept != null && accept.toLowerCase().contains("audio")) {
                            isAudio = true;
                            break;
                        }
                    }
                }

                Intent contentSelectionIntent = new Intent(Intent.ACTION_GET_CONTENT);
                contentSelectionIntent.addCategory(Intent.CATEGORY_OPENABLE);
                contentSelectionIntent.setType(isAudio ? "audio/*" : "*/*");

                Intent chooserIntent = new Intent(Intent.ACTION_CHOOSER);
                chooserIntent.putExtra(Intent.EXTRA_INTENT, contentSelectionIntent);
                chooserIntent.putExtra(Intent.EXTRA_TITLE, isAudio ? "Select Ringtone / Audio" : "Select File or Photo");

                if (!isAudio) {
                    Intent takePictureIntent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                    cameraImageUri = null;
                    try {
                        File photoFile = File.createTempFile("photo_", ".jpg", getExternalFilesDir(Environment.DIRECTORY_PICTURES));
                        cameraImageUri = Uri.fromFile(photoFile);
                        takePictureIntent.putExtra(MediaStore.EXTRA_OUTPUT, cameraImageUri);
                    } catch (Exception e) {
                        cameraImageUri = null;
                    }
                    if (cameraImageUri != null) {
                        chooserIntent.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{takePictureIntent});
                    }
                }

                try {
                    startActivityForResult(chooserIntent, REQUEST_FILE_CHOOSER);
                } catch (ActivityNotFoundException e) {
                    uploadMessage = null;
                    Toast.makeText(ManagerActivity.this, "Cannot open file chooser", Toast.LENGTH_LONG).show();
                    return false;
                }
                return true;
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                WebView.HitTestResult result = view.getHitTestResult();
                String data = result.getExtra();
                if (data != null && !data.isEmpty()) {
                    openExternalUrl(data);
                    return true;
                }
                return false;
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (url.startsWith("whatsapp") || url.contains("api.whatsapp.com") || url.contains("wa.me") || url.startsWith("tel:") || url.contains("google.com/maps")) {
                    openExternalUrl(url);
                    return true;
                }
                return false;
            }
        });

        try {
            android.webkit.WebStorage.getInstance().deleteAllData();
        } catch (Exception ignored) {}

        webView.loadUrl("file:///android_asset/manager.html?v=" + System.currentTimeMillis());
    }

    private void requestAppPermissions() {
        List<String> permissions = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.CAMERA);
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.RECORD_AUDIO);
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE);
            }
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.READ_MEDIA_IMAGES);
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.READ_MEDIA_VIDEO);
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.READ_MEDIA_AUDIO);
            }
        }
        if (!permissions.isEmpty()) {
            ActivityCompat.requestPermissions(this, permissions.toArray(new String[0]), REQUEST_PERMISSIONS);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_FILE_CHOOSER) {
            if (uploadMessage == null) return;
            Uri[] results;
            if (resultCode == RESULT_OK) {
                if (data == null || data.getData() == null) {
                    results = cameraImageUri != null ? new Uri[]{cameraImageUri} : null;
                } else {
                    String dataString = data.getDataString();
                    results = dataString != null ? new Uri[]{Uri.parse(dataString)} : null;
                }
            } else {
                results = null;
            }
            uploadMessage.onReceiveValue(results);
            uploadMessage = null;
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        stopAlarmInternal();
        clearNotificationsInternal();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
            webView.resumeTimers();
        }
        stopAlarmInternal();
        clearNotificationsInternal();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (webView != null) {
            webView.evaluateJavascript("if(typeof endManagerLiveStream === 'function') endManagerLiveStream();", null);
            webView.onPause();
            webView.pauseTimers();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (webView != null) {
            webView.evaluateJavascript("if(typeof endManagerLiveStream === 'function') endManagerLiveStream();", null);
            webView.onPause();
        }
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.evaluateJavascript("if(typeof endManagerLiveStream === 'function') endManagerLiveStream();", null);
            webView.destroy();
        }
        super.onDestroy();
    }

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        clearNotificationsInternal();
    }

    private void checkBatteryOptimizations() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                    @SuppressLint("BatteryLife")
                    Intent intent = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                    intent.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(intent);
                }
            } catch (Exception ignored) {}
        }
    }

    private void clearNotificationsInternal() {
        try {
            android.app.NotificationManager notificationManager = (android.app.NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (notificationManager != null) {
                notificationManager.cancel(2002);
                notificationManager.cancelAll();
            }
        } catch (Exception ignored) {}
    }

    @SuppressWarnings("deprecation")
    private void triggerAlarmInternal() {
        try {
            Vibrator vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 800, 400, 800}, -1));
                } else {
                    vibrator.vibrate(new long[]{0, 800, 400, 800}, -1);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void stopAlarmInternal() {
        try {
            Vibrator vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator != null) {
                vibrator.cancel();
            }
            Uri alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            if (alarmUri == null) alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            android.media.Ringtone r = RingtoneManager.getRingtone(getApplicationContext(), alarmUri);
            if (r != null && r.isPlaying()) {
                r.stop();
            }
        } catch (Exception ignored) {}
    }

    private void openExternalUrl(String url) {
        if (url == null || url.isEmpty()) return;
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Could not open link", Toast.LENGTH_SHORT).show();
        }
    }

    @SuppressWarnings("unused")
    public static String getNextSequentialOrderId(Context context) {
        int lastNum = context.getSharedPreferences(PREF_ORDERS, MODE_PRIVATE).getInt(KEY_LAST_ORDER_NUM, -1) + 1;
        context.getSharedPreferences(PREF_ORDERS, MODE_PRIVATE)
                .edit()
                .putInt(KEY_LAST_ORDER_NUM, lastNum)
                .apply();
        return String.format(Locale.getDefault(), "#%03d", lastNum);
    }

    @SuppressWarnings("unused")
    public static void saveOrderToStore(Context context, String orderJsonString) {
        try {
            JSONObject newOrder = new JSONObject(orderJsonString);
            if (newOrder.optString("customer", "").trim().isEmpty()) {
                return;
            }
            if (!newOrder.has("id") || newOrder.optString("id").startsWith("#10") || newOrder.optString("id").startsWith("0")) {
                newOrder.put("id", getNextSequentialOrderId(context));
            }
            if (!newOrder.has("date")) {
                String today = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date());
                newOrder.put("date", today);
            }
            if (!newOrder.has("status")) {
                newOrder.put("status", "NEW");
            }

            String existing = context.getSharedPreferences(PREF_ORDERS, MODE_PRIVATE).getString(KEY_ORDERS_JSON, "[]");
            JSONArray array = new JSONArray(existing);

            JSONArray updatedArray = new JSONArray();
            updatedArray.put(newOrder);
            for (int i = 0; i < array.length(); i++) {
                updatedArray.put(array.getJSONObject(i));
            }

            context.getSharedPreferences(PREF_ORDERS, MODE_PRIVATE)
                    .edit()
                    .putString(KEY_ORDERS_JSON, updatedArray.toString())
                    .apply();

            pushOrderToCloudApi(newOrder);
        } catch (Exception e) {
            android.util.Log.e("ManagerActivity", "Error saving order", e);
        }
    }

    private static void pushOrderToCloudApi(JSONObject order) {
        new Thread(() -> {
            try {
                String key = order.optString("firebase_key", "");
                URL url;
                if (key.isEmpty()) {
                    url = new URL(CLOUD_URL);
                } else {
                    url = new URL("https://lady-ts-takeaways-default-rtdb.firebaseio.com/orders/" + key + ".json");
                }
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod(key.isEmpty() ? "POST" : "PATCH");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                conn.setDoInput(true);
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(8000);

                OutputStream os = conn.getOutputStream();
                os.write(order.toString().getBytes(StandardCharsets.UTF_8));
                os.close();

                int responseCode = conn.getResponseCode();
                if (responseCode == HttpURLConnection.HTTP_OK || responseCode == HttpURLConnection.HTTP_CREATED) {
                    if (key.isEmpty()) {
                        try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(conn.getInputStream()))) {
                            StringBuilder sb = new StringBuilder();
                            String line;
                            while ((line = reader.readLine()) != null) {
                                sb.append(line);
                            }
                            JSONObject resp = new JSONObject(sb.toString());
                            String pushKey = resp.optString("name", "");
                            if (!pushKey.isEmpty()) {
                                order.put("firebase_key", pushKey);
                            }
                        }
                    }
                }
                conn.disconnect();
            } catch (Exception e) {
                android.util.Log.e("ManagerActivity", "Failed to push order to Firebase cloud", e);
            }
        }).start();
    }

    private final android.os.Handler bgHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable bgRunnable;
    private int lastKnownOrderCount = -1;

    private void startBackgroundOrderChecker() {
        bgRunnable = new Runnable() {
            @Override
            public void run() {
                new Thread(() -> {
                    try {
                        URL url = new URL(CLOUD_URL);
                        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                        conn.setRequestMethod("GET");
                        conn.setConnectTimeout(6000);
                        conn.setReadTimeout(6000);
                        java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = reader.readLine()) != null) sb.append(line);
                        reader.close();
                        conn.disconnect();

                        String json = sb.toString();
                        if (json != null && !json.equals("null")) {
                            JSONObject obj = new JSONObject(json);
                            int count = obj.length();
                            if (lastKnownOrderCount != -1 && count > lastKnownOrderCount) {
                                runOnUiThread(() -> {
                                    triggerAlarmInternal();
                                    showSystemNotification("🔔 New Order Received!", "A customer just placed a new order!");
                                });
                            }
                            lastKnownOrderCount = count;
                        }
                    } catch (Exception ignored) {}
                }).start();
                bgHandler.postDelayed(this, 8000);
            }
        };
        bgHandler.postDelayed(bgRunnable, 8000);
    }

    private void showSystemNotification(String title, String message) {
        try {
            android.app.NotificationManager notificationManager = (android.app.NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            String channelId = "ladyts_manager_alerts_v2";
            Uri soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            if (soundUri == null) {
                soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                android.app.NotificationChannel channel = new android.app.NotificationChannel(
                    channelId, "Manager Urgent Order Alerts", android.app.NotificationManager.IMPORTANCE_HIGH
                );
                channel.setDescription("Loud incoming order alerts for Lady T");
                channel.enableVibration(true);
                channel.setVibrationPattern(new long[]{0, 1000, 500, 1000, 500, 1000});
                channel.setShowBadge(true);

                android.media.AudioAttributes audioAttributes = new android.media.AudioAttributes.Builder()
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .build();
                channel.setSound(soundUri, audioAttributes);
                if (notificationManager != null) {
                    notificationManager.createNotificationChannel(channel);
                }
            }

            Intent intent = new Intent(this, ManagerActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            android.app.PendingIntent pendingIntent = android.app.PendingIntent.getActivity(
                this, 0, intent, android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE
            );

            int unseenCount = lastKnownOrderCount > 0 ? lastKnownOrderCount : 1;
            androidx.core.app.NotificationCompat.Builder builder = new androidx.core.app.NotificationCompat.Builder(this, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(title)
                .setContentText(message)
                .setSound(soundUri)
                .setVibrate(new long[]{0, 1000, 500, 1000, 500, 1000})
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_MAX)
                .setCategory(androidx.core.app.NotificationCompat.CATEGORY_ALARM)
                .setContentIntent(pendingIntent)
                .setNumber(unseenCount)
                .setBadgeIconType(androidx.core.app.NotificationCompat.BADGE_ICON_SMALL)
                .setAutoCancel(true);

            if (notificationManager != null) {
                notificationManager.notify((int) System.currentTimeMillis(), builder.build());
            }
        } catch (Exception ignored) {}
    }

}