package com.kirdev.pulsedeckpanel.legacy;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;

import org.json.JSONObject;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

public final class LegacyBackgroundService extends Service {
    private static final int NOTIFICATION_ID = 47;
    private static final String ACTION_STOP = "com.kirdev.pulsedeckpanel.legacy.STOP_BACKGROUND";
    private static final String ACTION_COMMAND = "com.kirdev.pulsedeckpanel.legacy.BACKGROUND_COMMAND";

    // While the screen with the panel is visible it owns the connection; the service only shows status.
    private static volatile boolean activityVisible;

    private final Handler handler = new Handler();
    private volatile boolean destroyed;
    private volatile boolean connected;
    // Callbacks of a closed connection carry an older number and are ignored.
    private volatile int connectionId;
    private String activeName = "PulseDeck Panel";
    private String trackTitle;
    private String trackArtist;
    private String token;
    private String fingerprint;
    private String host;
    private int port;
    private OkHttpClient client;
    private volatile WebSocket socket;
    private int retryCount;

    private final Runnable reconnect = this::connect;

    public static void start(Context context) {
        Intent intent = new Intent(context, LegacyBackgroundService.class);
        context.startService(intent);
    }

    static void setActivityVisible(boolean visible) {
        activityVisible = visible;
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, LegacyBackgroundService.class));
    }

    @Override public void onCreate() {
        super.onCreate();
        startForeground(NOTIFICATION_ID, notification("Приложение работает"));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && ACTION_COMMAND.equals(intent.getAction())) {
            String action = intent.getStringExtra("action");
            if (socket != null && action != null) {
                try {
                    socket.send(new JSONObject().put("type", "command").put("action", action).toString());
                } catch (org.json.JSONException e) {
                    android.util.Log.e("LegacyBackground", "Could not send player command", e);
                }
            }
        } else {
            sync();
        }
        return START_STICKY;
    }

    private void sync() {
        LegacyPairingStore.PairedPc pc = new LegacyPairingStore(this).active();
        if (pc == null) {
            stopSelf();
            return;
        }
        // Another computer may have been chosen: always start over.
        disconnect();
        activeName = pc.name;
        connect();
        updateNotification();
    }

    private void disconnect() {
        connectionId++;
        handler.removeCallbacks(reconnect);
        if (socket != null) socket.close(1000, "background connection stopped");
        socket = null;
        releaseClient();
        connected = false;
        trackTitle = null;
        trackArtist = null;
        retryCount = 0;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    private void connect() {
        if (destroyed || activityVisible || socket != null) return;
        final int id = connectionId;
        LegacyPairingStore.PairedPc pc = new LegacyPairingStore(this).active();
        if (pc == null) {
            stopSelf();
            return;
        }
        try {
            token = LegacySecureTransport.decryptToken(pc.encryptedToken);
            if (token == null) throw new IllegalStateException("Сохранённый ключ недоступен");
            host = pc.host;
            port = pc.port;
            fingerprint = pc.fingerprint;
            activeName = pc.name;
            LegacySecureTransport.PinTrust trust = new LegacySecureTransport.PinTrust(fingerprint);
            releaseClient();
            client = LegacySecureTransport.client(trust);
            Request request = new Request.Builder()
                    .url("wss://" + host + ":" + port + "/api/v1/display")
                    .header("Authorization", "Bearer " + token).build();
            socket = client.newWebSocket(request, new WebSocketListener() {
                @Override public void onOpen(WebSocket webSocket, Response response) {
                    if (id != connectionId) return;
                    connected = true;
                    retryCount = 0;
                    webSocket.send(subscription());
                    webSocket.send(sourceCommand());
                    handler.post(() -> updateNotification());
                }

                @Override public void onMessage(WebSocket webSocket, String text) {
                    if (id != connectionId) return;
                    try {
                        JSONObject message = new JSONObject(text);
                        if ("hello".equals(message.optString("type"))) {
                            activeName = message.optString("name", activeName);
                        } else if ("media".equals(message.optString("type"))) {
                            JSONObject media = message.optJSONObject("session");
                            trackTitle = media == null ? null : media.optString("title", "");
                            trackArtist = media == null ? null : media.optString("artist", "");
                        }
                        handler.post(() -> updateNotification());
                    } catch (org.json.JSONException e) {
                        android.util.Log.w("LegacyBackground", "Ignored invalid background message", e);
                    }
                }

                @Override public void onFailure(WebSocket webSocket, Throwable error, Response response) {
                    if (id != connectionId) return;
                    connected = false;
                    socket = null;
                    scheduleReconnect();
                }

                @Override public void onClosed(WebSocket webSocket, int code, String reason) {
                    if (id != connectionId) return;
                    connected = false;
                    socket = null;
                    scheduleReconnect();
                }
            });
        } catch (Exception e) {
            android.util.Log.e("LegacyBackground", "Could not connect in background", e);
            socket = null;
            scheduleReconnect();
        }
    }

    private String subscription() {
        return "{\"type\":\"subscribe\",\"metrics\":false,\"interval\":5}";
    }

    private String sourceCommand() {
        String source = getSharedPreferences("settings", MODE_PRIVATE)
                .getString("display_v2", "{}");
        try {
            String id = new JSONObject(source).optString("playerSource", "");
            return new JSONObject().put("type", "command").put("action", "source").put("value", id).toString();
        } catch (org.json.JSONException e) {
            android.util.Log.e("LegacyBackground", "Could not restore player source", e);
            return "{\"type\":\"command\",\"action\":\"source\",\"value\":\"\"}";
        }
    }

    private void scheduleReconnect() {
        if (destroyed) return;
        handler.removeCallbacks(reconnect);
        long delay = Math.min(30_000, 2_000L << Math.min(retryCount++, 4));
        handler.postDelayed(reconnect, delay);
        handler.post(() -> updateNotification());
    }

    private void updateNotification() {
        if (!destroyed) {
            android.app.NotificationManager manager =
                    (android.app.NotificationManager)getSystemService(NOTIFICATION_SERVICE);
            if (manager != null) manager.notify(NOTIFICATION_ID, notification(
                    activityVisible ? "Приложение работает"
                            : connected ? trackText() : "Работает в фоне · нет связи с ПК"));
        }
    }

    private String trackText() {
        if (trackTitle == null || trackTitle.isEmpty()) return "Работает в фоне · ничего не играет";
        return trackArtist == null || trackArtist.isEmpty() ? trackTitle : trackTitle + " — " + trackArtist;
    }

    private Notification notification(String text) {
        Intent openIntent = new Intent(this, LegacyActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(this, 1, openIntent, PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder builder = new Notification.Builder(this)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(activeName)
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        if (connected && trackTitle != null) {
            builder.addAction(android.R.drawable.ic_media_previous, "Назад", commandIntent("prev", 2));
            builder.addAction(android.R.drawable.ic_media_pause, "Играть/пауза", commandIntent("toggle", 3));
            builder.addAction(android.R.drawable.ic_media_next, "Далее", commandIntent("next", 4));
        }
        builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Остановить", stopIntent());
        return builder.build();
    }

    private PendingIntent commandIntent(String action, int requestCode) {
        Intent intent = new Intent(this, LegacyBackgroundService.class).setAction(ACTION_COMMAND)
                .putExtra("action", action);
        return PendingIntent.getService(this, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private PendingIntent stopIntent() {
        Intent intent = new Intent(this, LegacyBackgroundService.class).setAction(ACTION_STOP);
        return PendingIntent.getService(this, 5, intent, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override public void onDestroy() {
        destroyed = true;
        handler.removeCallbacks(reconnect);
        if (socket != null) socket.close(1000, "background service stopped");
        releaseClient();
        super.onDestroy();
    }

    private void releaseClient() {
        if (client == null) return;
        client.dispatcher().executorService().shutdown();
        client.connectionPool().evictAll();
        client = null;
    }
}
