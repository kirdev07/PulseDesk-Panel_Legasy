package com.kirdev.pulsedeckpanel.legacy;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.renderscript.Allocation;
import android.renderscript.Element;
import android.renderscript.RenderScript;
import android.renderscript.ScriptIntrinsicBlur;
import android.view.Gravity;
import android.view.GestureDetector;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.content.Intent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.ImageView;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;
import okhttp3.MediaType;
import java.io.File;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/** Native API 19 version of the panel's pairing and live dashboard. */
public final class LegacyActivity extends Activity implements LegacySettingsPanel.Host {
    private final Handler main = new Handler();
    private final java.util.concurrent.ExecutorService io = java.util.concurrent.Executors.newSingleThreadExecutor();
    private boolean updateChecking;
    private LinearLayout root;
    private LinearLayout body;
    private ScrollView contentScroll;
    private TextView status;
    private LegacyControls.SettingsIconView settingsButton;
    private JSONObject displaySettings;
    private LegacySettingsStore settingsStore;
    private LegacyPairingStore pairingStore;
    private LegacyAppearance appearance;
    private boolean showingSettings;
    private String settingsPage = "home";
    private TextView clock;
    private TextView dateView;
    private TextView trackTitle;
    private TextView trackMeta;
    private LegacyControls.NowPlayingView nowPlayingView;
    private LegacyControls.PlayerControlView playButton;
    private ImageView coverView;
    private View coverFallback;
    private Drawable backdropDrawable;
    private int coverAccent = Color.WHITE;
    private boolean hasCoverAccent;
    private FrameLayout coverFrame;
    private LinearLayout playerCard;
    private LinearLayout progressRow;
    private LinearLayout volumeRow;
    private TextView activityView;
    private LegacyControls.PlaybackProgressView trackProgress;
    private TextView positionText;
    private TextView durationText;
    private TextView volumeText;
    private LegacyControls.VolumeSliderView volumeProgress;
    private double mediaPosition;
    private double mediaDuration;
    private long mediaReceivedAt;
    private boolean mediaPlaying;
    private boolean mediaAvailable;
    private int pcVolume = -1;
    private JSONArray availablePlayers = new JSONArray();
    private JSONArray latestPerCore = new JSONArray();
    private String selectedSource = "";
    private boolean wasStopped;
    private boolean rediscovering;
    private final java.util.Map<String, java.util.ArrayList<Float>> metricHistory = new java.util.HashMap<>();
    private MetricBlock cpuBlock, gpuBlock, ramBlock, netBlock, diskBlock, vramBlock, coresBlock, systemVolumeBlock;
    private final java.util.Map<String, MetricBlock> metricBlocks = new java.util.LinkedHashMap<>();
    private String pcName;
    private String pcActivityText = "";
    private String activeHost;
    private volatile boolean connected;
    private boolean usbConnection;
    private volatile boolean pcTimeSynced;
    private volatile long pcTimeOffsetMillis;
    private double pcUptime = -1;
    private double pcBattery = -1;
    private boolean pcBatteryPlugged;
    private final java.util.Set<String> activeWarnings = new java.util.HashSet<>();
    private final LegacyAlertMonitor alertMonitor = new LegacyAlertMonitor();
    private boolean diskWarning;
    private JSONArray latestDisks;
    private int diskIndex;
    private long lastDiskChange;
    private String coverKey = "";
    private String accessToken;
    private EditText codeInput;
    private String host;
    private int port;
    private String fingerprint;
    private WebSocket socket;
    private OkHttpClient liveClient;
    // Callbacks of a replaced or closed connection carry an older number and are ignored.
    private volatile int connectionId;
    private volatile boolean destroyed;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (wasStopped) {
                if (!destroyed) main.postDelayed(this, 1000);
                return;
            }
            if (clock != null) clock.setText(formattedClock());
            if (dateView != null) {
                dateView.setText(capitalize(new SimpleDateFormat("EEEE, d MMMM", new Locale("ru"))
                        .format(new Date(displayTimeMillis()))));
                dateView.setVisibility(settingBoolean("showDate", true) ? View.VISIBLE : View.GONE);
            }
            updateActivityVisibility();
            applyTheme();
            applyScreenOptions();
            updatePlayerAnimation();
            if (connected) updateStatusLine();
            if (latestDisks != null && latestDisks.length() > 1
                    && settingString("disk", "").length() == 0
                    && android.os.SystemClock.elapsedRealtime() - lastDiskChange >= 5000) {
                diskIndex = (diskIndex + 1) % latestDisks.length();
                lastDiskChange = android.os.SystemClock.elapsedRealtime();
                updateDiskBlock();
            }
            updatePlayerProgress();
            if (!destroyed) main.postDelayed(this, 1000);
        }
    };
    private final Runnable offlineWarning = () ->
            checkWarning("offline", !connected, "Связь с ПК потеряна");

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        settingsStore = new LegacySettingsStore(this);
        pairingStore = new LegacyPairingStore(this);
        pairingStore.migrate(getPreferences(MODE_PRIVATE));
        displaySettings = settingsStore.readDisplay();
        selectedSource = displaySettings.optString("playerSource", "");
        appearance = new LegacyAppearance(settingsStore, displaySettings);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(backgroundColor());
        applyRootInsets();
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL); top.setOrientation(LinearLayout.HORIZONTAL);
        status = label("●  PulseDeck Panel", 13, Color.rgb(165, 165, 165));
        status.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        status.setSingleLine(true);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(status, new LinearLayout.LayoutParams(0, dp(34), 1));
        settingsButton = new LegacyControls.SettingsIconView(this);
        settingsButton.setContentDescription("Настройки");
        settingsButton.setClickable(true);
        settingsButton.setOnClickListener(v -> {
            if (showingSettings) {
                if (host == null) showPairing();
                else showDashboard();
            }
            else showSettingsPage("home");
        });
        top.addView(settingsButton, new LinearLayout.LayoutParams(dp(44), dp(34)));
        root.addView(top, new LinearLayout.LayoutParams(-1, dp(34)));
        status.setOnLongClickListener(v -> { confirmDisconnect(); return true; });
        contentScroll = new ScrollView(this);
        contentScroll.setFillViewport(true);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(2), dp(6), dp(2), 0);
        contentScroll.addView(body);
        root.addView(contentScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        main.post(tick);
        if (pairingStore.active() != null) connectSaved();
        else showPairing();
    }

    @Override protected void onResume() {
        super.onResume();
        syncBackgroundService(true);
        if (settingBoolean("autoUpdate", false) && System.currentTimeMillis()
                - getSharedPreferences("updater", MODE_PRIVATE).getLong("lastCheck", 0)
                > LegacyUpdater.AUTO_CHECK_INTERVAL_MS) {
            checkForUpdates(false);
        }
        if (wasStopped) {
            wasStopped = false;
            if (pairingStore.active() != null) reconnectSavedSocket();
        }
    }

    @Override protected void onStop() {
        wasStopped = true;
        syncBackgroundService(false);
        closeActivityConnection();
        super.onStop();
    }

    private void syncBackgroundService(boolean visible) {
        LegacyBackgroundService.setActivityVisible(visible);
        if (settingBoolean("background", true) && pairingStore.active() != null) {
            LegacyBackgroundService.start(this);
        }
    }

    // "Back" leaves the settings, and on the main screen only minimizes the app.
    @Override public void onBackPressed() {
        if (showingSettings && !"home".equals(settingsPage)) {
            showSettingsPage("home");
        } else if (showingSettings) {
            if (host == null) showPairing();
            else showDashboard();
        } else {
            moveTaskToBack(true);
        }
    }

    private void showPairing() {
        body.removeAllViews();
        showingSettings = false;
        addClockSection(body);
        LinearLayout intro = card();
        addHeading(intro, "Подключение");
        addText(intro, "Телефон и ПК должны быть в одной сети Wi‑Fi. Запусти PulseDeck на компьютере.");
        Button find = button("Найти компьютер");
        intro.addView(find, buttonParams());
        body.addView(intro, cardParams());
        find.setOnClickListener(v -> discover());
        LinearLayout manualCard = card();
        addHeading(manualCard, "Подключение по адресу");
        addText(manualCard, "Если компьютер не найден, укажи его IP-адрес.");
        EditText address = new EditText(this);
        address.setSingleLine(true);
        address.setHint("192.168.1.10:8767");
        address.setTextColor(Color.WHITE);
        address.setHintTextColor(Color.rgb(115, 130, 150));
        address.setBackground(rounded(Color.rgb(9, 14, 22), dp(10), Color.rgb(44, 59, 80)));
        address.setPadding(dp(14), 0, dp(14), 0);
        manualCard.addView(address, new LinearLayout.LayoutParams(-1, dp(50)));
        Button manual = secondaryButton("Проверить адрес");
        manualCard.addView(manual, buttonParams());
        body.addView(manualCard, cardParams());
        manual.setOnClickListener(v -> {
            String value = address.getText().toString().trim();
            String[] bits = value.split(":");
            int selectedPort = bits.length == 2 ? parsePort(bits[1]) : 8767;
            if (selectedPort < 1 || bits.length > 2 || bits[0].length() == 0) { say("Введите адрес в формате 192.168.1.10:8767"); return; }
            probe(bits[0], selectedPort, bits[0]);
        });
    }

    private String settingString(String key, String fallback) {
        return settingsStore.getString(displaySettings, key, fallback);
    }
    @Override public boolean settingBoolean(String key, boolean fallback) {
        return settingsStore.getBoolean(displaySettings, key, fallback);
    }
    private int settingInt(String key, int fallback) {
        return settingsStore.getInt(displaySettings, key, fallback);
    }
    private double settingDouble(String key, double fallback) {
        return settingsStore.getDouble(displaySettings, key, fallback);
    }
    @Override public JSONObject displaySettings() { return displaySettings; }
    @Override public JSONArray availablePlayers() { return availablePlayers; }
    @Override public JSONArray availableDisks() { return latestDisks; }
    @Override public String selectedSource() { return selectedSource; }
    @Override public java.util.List<LegacyPairingStore.PairedPc> pairedComputers() { return pairingStore.all(); }
    @Override public String activeComputerId() {
        LegacyPairingStore.PairedPc active = pairingStore.active();
        return active == null ? "" : active.id;
    }

    @Override public void chooseSource(String id) {
        selectedSource = id;
        try {
            displaySettings.put("playerSource", id);
            settingsStore.saveDisplay(displaySettings);
        } catch (org.json.JSONException e) {
            android.util.Log.e("LegacySettings", "Could not save player source", e);
            say("Не удалось сохранить источник плеера.");
        }
        command("source", id);
    }

    @Override public void activateComputer(String id) {
        LegacyBackgroundService.stop(this);
        pairingStore.activate(id);
        connectSaved();
    }

    @Override public void forgetComputer(String id) {
        boolean wasActive = id.equals(activeComputerId());
        if (wasActive) LegacyBackgroundService.stop(this);
        pairingStore.forget(id);
        if (wasActive) {
            if (pairingStore.active() == null) {
                closeActivityConnection();
                LegacyBackgroundService.stop(this);
                showPairing();
            } else {
                connectSaved();
            }
        } else {
            showSettingsPage("pcs");
        }
    }

    @Override public void startPairing() { showPairing(); }

    @Override public void checkForUpdates(boolean manual) {
        if (updateChecking) return;
        updateChecking = true;
        getSharedPreferences("updater", MODE_PRIVATE).edit()
                .putLong("lastCheck", System.currentTimeMillis()).apply();
        io.execute(() -> {
            LegacyUpdater.Release found = null;
            String failure = null;
            try {
                found = LegacyUpdater.fetchNewer(this);
            } catch (Exception e) {
                failure = String.valueOf(e.getMessage());
            }
            LegacyUpdater.Release release = found;
            String error = failure;
            main.post(() -> {
                updateChecking = false;
                String result = error != null ? "не удалось проверить"
                        : release == null ? "версия актуальна" : "доступна версия " + release.version;
                getSharedPreferences("updater", MODE_PRIVATE).edit().putString("lastResult",
                        new SimpleDateFormat("d MMMM, HH:mm", new Locale("ru")).format(new Date())
                                + " — " + result).apply();
                if (showingSettings && "updates".equals(settingsPage)) showSettingsPage("updates");
                if (error != null) {
                    if (manual) showToast("Не удалось проверить обновления: " + error);
                } else if (release != null) {
                    offerUpdate(release);
                } else if (manual) {
                    showUpToDate();
                }
            });
        });
    }

    private void showUpToDate() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("Версия актуальна")
                .setMessage("Установлена " + installedVersion() + ", новее на GitHub нет.\n\n"
                        + "Обновления скачиваются отсюда:\n" + LegacyUpdater.REPOSITORY)
                .setPositiveButton("ОК", null)
                .show();
    }

    private String installedVersion() {
        try {
            return LegacyUpdater.installedVersion(this);
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override public String updateStatus() {
        return "Установлена версия " + installedVersion()
                + "\nОбновления скачиваются с GitHub:\n" + LegacyUpdater.REPOSITORY
                + "\nПоследняя проверка: "
                + getSharedPreferences("updater", MODE_PRIVATE).getString("lastResult", "ещё не было");
    }

    private void offerUpdate(LegacyUpdater.Release release) {
        new android.app.AlertDialog.Builder(this)
                .setTitle("Доступна версия " + release.version)
                .setMessage("Скачать с " + LegacyUpdater.REPOSITORY + " и установить?")
                .setPositiveButton("Установить", (dialog, which) -> downloadUpdate(release))
                .setNegativeButton("Позже", null)
                .show();
    }

    private void downloadUpdate(LegacyUpdater.Release release) {
        showToast("Загрузка обновления…");
        io.execute(() -> {
            File apk = null;
            String failure = null;
            try {
                apk = LegacyUpdater.download(this, release);
            } catch (Exception e) {
                failure = String.valueOf(e.getMessage());
            }
            File file = apk;
            String error = failure;
            main.post(() -> {
                if (error != null) {
                    showToast("Не удалось скачать обновление: " + error);
                    return;
                }
                try {
                    startActivity(LegacyUpdater.installIntent(file));
                } catch (android.content.ActivityNotFoundException e) {
                    showToast("Установщик пакетов не найден");
                }
            });
        });
    }

    private void showToast(String text) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show();
    }

    @Override public void setDisplaySetting(String key, Object value) {
        try {
            if (key.startsWith("tile_")) {
                String tile = key.substring(5);
                JSONArray selected = displaySettings.optJSONArray("tiles");
                java.util.ArrayList<String> values = selected == null
                        ? new java.util.ArrayList<>(java.util.Arrays.asList("CPU", "GPU", "RAM", "NET", "DISK"))
                        : jsonStrings(selected);
                if (Boolean.TRUE.equals(value) && !values.contains(tile)) values.add(tile);
                if (Boolean.FALSE.equals(value)) {
                    if (values.size() <= 1) {
                        say("Оставьте хотя бы одну плитку.");
                        showSettingsPage(settingsPage);
                        return;
                    }
                    values.remove(tile);
                }
                displaySettings.put("tiles", new JSONArray(values));
            } else if ("background".equals(key) || "openOnUnlock".equals(key)) {
                settingsStore.setBoolean(key, Boolean.TRUE.equals(value));
                if ("background".equals(key)) {
                    if (Boolean.TRUE.equals(value)) {
                        LegacyBackgroundService.start(this);
                    } else {
                        settingsStore.setBoolean("openOnUnlock", false);
                        LegacyBackgroundService.stop(this);
                    }
                } else if (settingBoolean("background", true) && pairingStore.active() != null) {
                    LegacyBackgroundService.start(this);
                }
            } else if (key.startsWith("limit")) {
                JSONObject limits = displaySettings.optJSONObject("limits");
                if (limits == null) limits = new JSONObject();
                limits.put(key.substring(5), value);
                displaySettings.put("limits", limits);
            } else {
                displaySettings.put(key, value);
            }
            settingsStore.saveDisplay(displaySettings);
            if ("interval".equals(key) && socket != null) socket.send(subscription());
            if (showingSettings) showSettingsPage(settingsPage);
            else showDashboard();
        } catch (org.json.JSONException e) {
            android.util.Log.e("LegacySettings", "Could not save setting " + key, e);
            say("Не удалось сохранить настройку.");
        }
    }

    private void showDashboard() {
        showingSettings = false;
        settingsButton.setContentDescription("Настройки");
        root.setBackgroundColor(backgroundColor());
        body.removeAllViews();
        buildDashboard();
        contentScroll.post(() -> contentScroll.scrollTo(0, 0));
    }

    @Override public void showSettingsPage(String page) {
        showingSettings = true;
        settingsPage = page;
        settingsButton.setContentDescription("Закрыть настройки");
        body.removeAllViews();
        body.addView(new LegacySettingsPanel(this, this).create(page),
                new LinearLayout.LayoutParams(-1, -2));
        contentScroll.post(() -> contentScroll.scrollTo(0, 0));
    }

    @Override public void moveTile(String key, int delta) {
        java.util.ArrayList<String> order = configuredTiles("tileOrder",
                new String[]{"CPU", "GPU", "RAM", "NET", "DISK", "VRAM", "CORES", "VOLUME"});
        int from = order.indexOf(key);
        int to = from + delta;
        if (from < 0 || to < 0 || to >= order.size()) return;
        java.util.Collections.swap(order, from, to);
        setDisplaySetting("tileOrder", new JSONArray(order));
    }

    private java.util.ArrayList<String> jsonStrings(JSONArray array) {
        java.util.ArrayList<String> values = new java.util.ArrayList<>();
        for (int i = 0; i < array.length(); i++) values.add(array.optString(i));
        return values;
    }

    private void discover() {
        say("Ищем PulseDeck в локальной сети…");
        body.removeAllViews();
        addClockSection(body);
        io.execute(() -> {
            final java.util.LinkedHashMap<String, String[]> found = scanNetwork();
            main.post(() -> {
                body.removeAllViews();
                addClockSection(body);
                if (found.isEmpty()) { say("Компьютер не найден. Проверь Wi‑Fi и PulseDeck."); showPairing(); return; }
                addHeading("Выберите компьютер");
                for (java.util.Map.Entry<String, String[]> entry : found.entrySet()) {
                    final String pcHost = entry.getKey(); final String pcName = entry.getValue()[0]; final int pcPort = parsePort(entry.getValue()[1]);
                    LinearLayout item = card();
                    addHeading(item, pcName);
                    addText(item, pcHost + "  ·  TLS " + (pcPort > 0 ? pcPort : 8767));
                    Button choice = button("Выбрать компьютер");
                    item.addView(choice, buttonParams());
                    body.addView(item, cardParams());
                    choice.setOnClickListener(v -> probe(pcHost, pcPort > 0 ? pcPort : 8767, pcName));
                }
                Button again = secondaryButton("Назад"); body.addView(again, buttonParams()); again.setOnClickListener(v -> showPairing());
            });
        });
    }

    private java.util.LinkedHashMap<String, String[]> scanNetwork() {
        final java.util.LinkedHashMap<String, String[]> found = new java.util.LinkedHashMap<String, String[]>();
        try (DatagramSocket udp = new DatagramSocket()) {
            udp.setBroadcast(true);
            byte[] request = "PULSEPC?".getBytes("UTF-8");
            udp.send(new DatagramPacket(request, request.length, InetAddress.getByName("255.255.255.255"), 8766));
            udp.setSoTimeout(350);
            long until = System.currentTimeMillis() + 2200;
            while (System.currentTimeMillis() < until) {
                byte[] data = new byte[1024];
                DatagramPacket packet = new DatagramPacket(data, data.length);
                try {
                    udp.receive(packet);
                    JSONObject info = new JSONObject(new String(packet.getData(), 0, packet.getLength(), "UTF-8"));
                    if ("PulsePC".equals(info.optString("app"))) found.put(packet.getAddress().getHostAddress(), new String[]{info.optString("name", packet.getAddress().getHostAddress()), String.valueOf(info.optInt("tls_port", 8767))});
                } catch (java.net.SocketTimeoutException timeout) { }
            }
        } catch (Exception ignored) { }
        return found;
    }

    // Ищет сохранённый ПК в сети: ПК после выключения часто получает новый IP.
    private void rediscoverSavedPc() {
        if (rediscovering || destroyed || wasStopped) return;
        final LegacyPairingStore.PairedPc saved = pairingStore.active();
        if (saved == null) return;
        rediscovering = true;
        say("Связь потеряна. Ищем компьютер в сети…");
        io.execute(() -> {
            String foundHost = null;
            int foundPort = saved.port;
            for (java.util.Map.Entry<String, String[]> entry : scanNetwork().entrySet()) {
                int tlsPort = parsePort(entry.getValue()[1]);
                if (tlsPort < 0) tlsPort = 8767;
                if (matchesSavedPc(entry.getKey(), tlsPort, saved.fingerprint)) {
                    foundHost = entry.getKey();
                    foundPort = tlsPort;
                    break;
                }
            }
            final String newHost = foundHost;
            final int newPort = foundPort;
            main.post(() -> {
                rediscovering = false;
                if (destroyed || wasStopped) return;
                if (newHost == null) {
                    say("Компьютер не найден. Включите PulseDeck на ПК и проверьте Wi‑Fi.");
                    return;
                }
                pairingStore.updateEndpoint(saved.id, newHost, newPort);
                say("Компьютер найден по новому адресу, подключаемся…");
                connectSaved();
            });
        });
    }

    // Совпадение проверяется по сохранённому отпечатку сертификата, а не только по адресу.
    private boolean matchesSavedPc(String pcHost, int tlsPort, String fingerprint) {
        try {
            OkHttpClient client = LegacySecureTransport.client(new LegacySecureTransport.PinTrust(fingerprint));
            Request request = new Request.Builder().url("https://" + pcHost + ":" + tlsPort + "/api/v1/info").build();
            Response response = client.newCall(request).execute();
            boolean ok = response.isSuccessful();
            response.close();
            return ok;
        } catch (Exception e) {
            return false;
        }
    }

    private void probe(String pcHost, int pcPort, String pcName) {
        say("Проверяем защищённое подключение…");
        io.execute(() -> {
            try {
                LegacySecureTransport.PinTrust trust = new LegacySecureTransport.PinTrust(null);
                OkHttpClient client = LegacySecureTransport.client(trust);
                Request request = new Request.Builder().url("https://" + pcHost + ":" + pcPort + "/api/v1/info").build();
                Response response = client.newCall(request).execute();
                String text = response.body() == null ? "{}" : response.body().string();
                response.close();
                JSONObject info = new JSONObject(text);
                if (!"PulsePC".equals(info.optString("app")) || info.optInt("api") < 1) throw new Exception("Это не PulseDeck или версия без защищённого подключения.");
                final String seen = trust.seen;
                if (seen == null) throw new Exception("Не удалось проверить сертификат ПК.");
                final boolean codeShown = info.optBoolean("pairing");
                main.post(() -> showCode(pcHost, pcPort, pcName, seen, codeShown));
            } catch (Exception e) { main.post(() -> { say("Не удалось связаться с ПК: " + error(e)); showPairing(); }); }
        });
    }

    private void showCode(String pcHost, int pcPort, String pcName, String cert, boolean codeShown) {
        host = pcHost; port = pcPort; fingerprint = cert;
        body.removeAllViews();
        addClockSection();
        LinearLayout security = card();
        addHeading(security, "Проверь сертификат ПК");
        addText(security, "Сверь отпечаток с экраном «Телефон» в PulseDeck:");
        TextView fp = label(shortFingerprint(cert), 24, Color.WHITE);
        fp.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        fp.setBackground(rounded(Color.rgb(8, 14, 23), dp(10), Color.rgb(43, 61, 84)));
        security.addView(fp, new LinearLayout.LayoutParams(-1, dp(58)));
        body.addView(security, cardParams());
        LinearLayout enterCode = card();
        addHeading(enterCode, "Код подключения");
        addText(enterCode, codeShown ? "Отпечатки совпадают? Введи одноразовый код с ПК:" : "На ПК открой «Телефон» → «Показать код», затем введи 6 цифр:");
        codeInput = new EditText(this); codeInput.setSingleLine(true); codeInput.setInputType(2); codeInput.setTextColor(Color.WHITE); codeInput.setHintTextColor(Color.rgb(115, 130, 150)); codeInput.setHint("000000");
        codeInput.setTextSize(22); codeInput.setGravity(Gravity.CENTER); codeInput.setBackground(rounded(Color.rgb(8, 14, 23), dp(10), Color.rgb(44, 59, 80)));
        enterCode.addView(codeInput, new LinearLayout.LayoutParams(-1, dp(54)));
        Button pair = button("Подключить"); enterCode.addView(pair, buttonParams()); pair.setOnClickListener(v -> pair(pcName));
        Button cancel = secondaryButton("Назад"); enterCode.addView(cancel, buttonParams()); cancel.setOnClickListener(v -> showPairing());
        body.addView(enterCode, cardParams());
    }

    private void pair(String pcName) {
        final String code = codeInput.getText().toString().trim();
        if (!code.matches("[0-9]{6}")) { say("Введите 6 цифр с экрана ПК."); return; }
        ((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(codeInput.getWindowToken(), 0);
        say("Подключаемся…");
        io.execute(() -> {
            try {
                LegacySecureTransport.PinTrust trust = new LegacySecureTransport.PinTrust(fingerprint);
                OkHttpClient client = LegacySecureTransport.client(trust);
                JSONObject payload = new JSONObject().put("device", "PulseDeck Panel (" + android.os.Build.MODEL + ")").put("code", code);
                Request request = new Request.Builder().url("https://" + host + ":" + port + "/api/v1/pair")
                        .post(RequestBody.create(MediaType.parse("application/json"), payload.toString())).build();
                Response response = client.newCall(request).execute();
                JSONObject result = new JSONObject(response.body() == null ? "{}" : response.body().string());
                int statusCode = response.code(); response.close();
                if (!response.isSuccessful()) throw new Exception(result.optString("error", "ПК отклонил код (" + statusCode + ")."));
                String token = result.optString("token"); if (token.length() == 0) throw new Exception("ПК не выдал ключ доступа.");
                String name = result.optString("name", pcName);
                pairingStore.save(host, port, fingerprint, name, LegacySecureTransport.encryptToken(this, token));
                main.post(this::connectSaved);
            } catch (Exception e) { main.post(() -> say("Сопряжение не удалось: " + error(e))); }
        });
    }

    private void connectSaved() {
        closeActivityConnection();
        if (!loadActivePairing()) return;
        body.removeAllViews();
        buildDashboard();
        updateStatusLine();
        connectActiveSocket();
        syncBackgroundService(true);
    }

    private boolean loadActivePairing() {
        LegacyPairingStore.PairedPc active = pairingStore.active();
        if (active == null) {
            showPairing();
            return false;
        }
        host = active.host;
        port = active.port;
        fingerprint = active.fingerprint;
        final String token;
        try { token = LegacySecureTransport.decryptToken(active.encryptedToken); }
        catch (Exception e) {
            say("Не удалось открыть ключ для " + active.name + ". Удалите ПК и сопрягите его заново.");
            pairingStore.forget(active.id);
            showPairing();
            return false;
        }
        if (host == null || token == null || fingerprint == null) {
            showPairing();
            return false;
        }
        accessToken = token;
        pcName = active.name;
        return true;
    }

    private void reconnectSavedSocket() {
        closeActivityConnection();
        if (loadActivePairing()) connectActiveSocket();
    }

    private void connectActiveSocket() {
        connected = false;
        updateStatusLine();
        io.execute(() -> {
            boolean useUsb = isUsbAvailable(port);
            main.post(() -> connectSocket(accessToken, useUsb ? "127.0.0.1" : host, useUsb));
        });
    }

    private void closeActivityConnection() {
        connectionId++;
        connected = false;
        if (socket != null) socket.close(1000, "activity stopped");
        socket = null;
        if (liveClient != null) {
            liveClient.dispatcher().executorService().shutdown();
            liveClient.connectionPool().evictAll();
            liveClient = null;
        }
    }

    private boolean isUsbAvailable(int selectedPort) {
        try (Socket probe = new Socket()) {
            probe.connect(new InetSocketAddress("127.0.0.1", selectedPort), 300);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private void connectSocket(String token, String endpoint, boolean useUsb) {
        if (destroyed || wasStopped || accessToken == null) return;
        closeActivityConnection();
        final int id = connectionId;
        final long requestStartedAt = System.currentTimeMillis();
        activeHost = endpoint;
        usbConnection = useUsb;
        try {
            LegacySecureTransport.PinTrust trust = new LegacySecureTransport.PinTrust(fingerprint);
            liveClient = LegacySecureTransport.client(trust);
            Request request = new Request.Builder().url("wss://" + endpoint + ":" + port + "/api/v1/display")
                    .header("Authorization", "Bearer " + token).build();
            socket = liveClient.newWebSocket(request, new WebSocketListener() {
                @Override public void onOpen(WebSocket webSocket, Response response) {
                    if (id != connectionId) return;
                    connected = true;
                    synchronizePcTime(response.header("Date"), requestStartedAt);
                    main.post(() -> {
                        main.removeCallbacks(offlineWarning);
                        checkWarning("offline", false, "");
                        alertMonitor.reset();
                        updateOfflineVisibility();
                        updateStatusLine();
                    });
                    webSocket.send(subscription());
                    if (selectedSource.length() > 0) command("source", selectedSource);
                }
                @Override public void onMessage(WebSocket webSocket, String text) {
                    if (id == connectionId) renderMessage(text);
                }
                @Override public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                    if (id != connectionId) return;
                    connected = false;
                    main.post(() -> {
                        scheduleOfflineWarning();
                        updateOfflineVisibility();
                    });
                    if (useUsb && !destroyed && accessToken != null) {
                        main.post(() -> {
                            say("USB недоступен, подключаемся по Wi-Fi…");
                            connectSocket(token, host, false);
                        });
                    } else if (response != null && response.code() == 401) {
                        say("Доступ отозван. Подключите компьютер заново.");
                    } else {
                        say("Связь потеряна: " + t.getClass().getSimpleName());
                        rediscoverSavedPc();
                    }
                }
                @Override public void onClosed(WebSocket webSocket, int code, String reason) {
                    if (id != connectionId) return;
                    connected = false;
                    main.post(() -> {
                        scheduleOfflineWarning();
                        updateOfflineVisibility();
                    });
                    say("Связь закрыта");
                }
            });
        } catch (Exception e) {
            connected = false;
            scheduleOfflineWarning();
            updateOfflineVisibility();
            say("Ошибка TLS: " + error(e));
        }
    }

    private void scheduleOfflineWarning() {
        main.removeCallbacks(offlineWarning);
        if (!wasStopped && settingBoolean("alerts", true)
                && settingBoolean("alertOffline", true)) {
            main.postDelayed(offlineWarning, 30_000);
        }
    }

    private void buildDashboard() {
        LinearLayout mainPanel = new LinearLayout(this);
        mainPanel.setOrientation(LinearLayout.VERTICAL);
        addClockSection(mainPanel);
        buildPlayerCard(mainPanel);
        addActivitySection(mainPanel);
        if (playerCard != null) {
            boolean showPlayer = mediaAvailable || settingBoolean("playerAlways", false);
            playerCard.setVisibility(showPlayer ? View.VISIBLE : View.GONE);
        }
        if (!isPortrait()) mainPanel.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));
        buildMetricStrip(mainPanel);
        LinearLayout.LayoutParams mainParams = new LinearLayout.LayoutParams(-1, isPortrait() ? -2 : -1);
        mainParams.topMargin = dp(2);
        body.addView(mainPanel, mainParams);
        updateOfflineVisibility();
    }

    private void confirmDisconnect() {
        new AlertDialog.Builder(this).setMessage("Отключить этот компьютер?")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Отключить", (dialog, which) -> {
                    accessToken = null;
                    closeActivityConnection();
                    LegacyPairingStore.PairedPc active = pairingStore.active();
                    if (active != null) pairingStore.forget(active.id);
                    if (pairingStore.active() != null) connectSaved();
                    else {
                        LegacyBackgroundService.stop(this);
                        showPairing();
                    }
                }).show();
    }

    private void addClockSection() { addClockSection(body); }

    private void addClockSection(LinearLayout parent) {
        boolean portrait = isPortrait();
        clock = label("--:--", clockSize(portrait), clockColor());
        clock.setTypeface(android.graphics.Typeface.create(clockFont(), clockTypefaceStyle()));
        clock.setGravity(Gravity.CENTER);
        clock.setSingleLine(true);
        FrameLayout clockSlot = new FrameLayout(this);
        clockSlot.setClipChildren(false);
        int clockSlotHeight = dp(portrait ? 118 : 205);
        clockSlot.addView(clock, new FrameLayout.LayoutParams(-1, -2,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        parent.addView(clockSlot, new LinearLayout.LayoutParams(-1, clockSlotHeight));
        dateView = label("", portrait ? 19 : 20, isLightTheme() ? Color.rgb(95, 95, 95) : Color.rgb(150, 150, 150));
        dateView.setTypeface(android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL));
        LinearLayout.LayoutParams dateParams = new LinearLayout.LayoutParams(-1, dp(32));
        dateParams.bottomMargin = dp(8);
        parent.addView(dateView, dateParams);
        activityView = label("", 14, isLightTheme() ? Color.rgb(95, 95, 95) : Color.rgb(150, 150, 150));
        activityView.setText(pcActivityText);
        activityView.setVisibility(View.GONE);
        dateView.setText(capitalize(new SimpleDateFormat("EEEE, d MMMM", new Locale("ru"))
                .format(new Date(displayTimeMillis()))));
        dateView.setVisibility(settingBoolean("showDate", true) ? View.VISIBLE : View.GONE);
    }

    private void addActivitySection(LinearLayout parent) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(20));
        params.bottomMargin = dp(2);
        parent.addView(activityView, params);
        updateActivityVisibility();
    }

    private void updateActivityVisibility() {
        if (activityView == null) return;
        boolean visible = settingBoolean("showActivity", true) && !pcActivityText.isEmpty();
        activityView.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void buildPlayerCard(LinearLayout parent) {
        LinearLayout player = card();
        playerCard = player;
        player.setOrientation(LinearLayout.HORIZONTAL);
        player.setGravity(Gravity.CENTER_VERTICAL);
        player.setPadding(dp(14), dp(8), dp(14), dp(8));
        int screenWidth = getWindowManager().getDefaultDisplay().getWidth();
        int cardWidth = Math.round(screenWidth * 0.92f);
        cardWidth = Math.min(cardWidth, dp(960));
        LinearLayout.LayoutParams playerParams = new LinearLayout.LayoutParams(cardWidth, -2);
        playerParams.gravity = Gravity.CENTER_HORIZONTAL;
        playerParams.setMargins(0, 0, 0, dp(8));
        player.setBackground(rounded(Color.rgb(16, 16, 16), dp(22), Color.rgb(43, 43, 43)));

        coverFrame = new FrameLayout(this);
        coverFrame.setBackground(rounded(Color.rgb(38, 42, 47), dp(12), Color.rgb(53, 57, 62)));
        coverView = new ImageView(this); coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverFallback = new LegacyControls.MusicNoteView(this);
        coverFrame.addView(coverView, new FrameLayout.LayoutParams(-1, -1));
        coverFrame.addView(coverFallback, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams coverParams = new LinearLayout.LayoutParams(dp(88), dp(88));
        player.addView(coverFrame, coverParams);

        LinearLayout info = new LinearLayout(this); info.setOrientation(LinearLayout.VERTICAL); info.setGravity(Gravity.CENTER_VERTICAL);
        info.setPadding(dp(18), 0, dp(14), 0);
        player.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        trackTitle = label("Ожидание плеера", 20, Color.WHITE);
        trackTitle.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        trackTitle.setSingleLine(true);
        trackTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        trackTitle.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        nowPlayingView = new LegacyControls.NowPlayingView(this, this::accentColor);
        nowPlayingView.setVisibility(settingBoolean("nowPlaying", true) ? View.VISIBLE : View.GONE);
        titleRow.addView(nowPlayingView, new LinearLayout.LayoutParams(dp(18), dp(16)));
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1);
        titleParams.leftMargin = dp(6);
        titleRow.addView(trackTitle, titleParams);
        info.addView(titleRow, new LinearLayout.LayoutParams(-1, -2));
        trackMeta = label("Запусти музыку на компьютере", 14, Color.rgb(155, 155, 155));
        trackMeta.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        trackMeta.setSingleLine(true);
        trackMeta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(trackMeta, new LinearLayout.LayoutParams(-1, -2));
        progressRow = new LinearLayout(this);
        progressRow.setOrientation(LinearLayout.VERTICAL);
        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setGravity(Gravity.CENTER_VERTICAL);
        positionText = label("0:00", 12, Color.rgb(180, 180, 180));
        positionText.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        positionText.setSingleLine(true);
        timeRow.addView(positionText, new LinearLayout.LayoutParams(-2, dp(20)));
        timeRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        durationText = label("0:00", 12, Color.rgb(180, 180, 180));
        durationText.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        durationText.setSingleLine(true);
        timeRow.addView(durationText, new LinearLayout.LayoutParams(-2, dp(20)));
        progressRow.addView(timeRow, new LinearLayout.LayoutParams(-1, dp(20)));
        trackProgress = new LegacyControls.PlaybackProgressView(this, this::accentColor);
        trackProgress.setOnSeekListener(fraction -> {
            if (mediaDuration <= 0) return;
            mediaPosition = fraction * mediaDuration;
            mediaReceivedAt = android.os.SystemClock.elapsedRealtime();
            updatePlayerProgress();
            command("seek", mediaPosition);
        });
        progressRow.addView(trackProgress, new LinearLayout.LayoutParams(-1, dp(22)));
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, -2); progressParams.topMargin = dp(4);
        info.addView(progressRow, progressParams);

        LinearLayout controls = new LinearLayout(this); controls.setGravity(Gravity.CENTER); controls.setOrientation(LinearLayout.VERTICAL);
        LinearLayout buttonRow = new LinearLayout(this); buttonRow.setGravity(Gravity.CENTER); buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        LegacyControls.PlayerControlView prev = playerControl(LegacyControls.PlayerControlView.PREVIOUS);
        playButton = playerControl(LegacyControls.PlayerControlView.PLAY);
        LegacyControls.PlayerControlView next = playerControl(LegacyControls.PlayerControlView.NEXT);
        playButton.setBackground(rounded(Color.rgb(25, 25, 25), dp(36), Color.rgb(155, 155, 155)));
        buttonRow.addView(prev, new LinearLayout.LayoutParams(dp(48), dp(54)));
        buttonRow.addView(playButton, new LinearLayout.LayoutParams(dp(58), dp(58)));
        buttonRow.addView(next, new LinearLayout.LayoutParams(dp(48), dp(54)));
        controls.addView(buttonRow, new LinearLayout.LayoutParams(-1, dp(60)));
        volumeRow = new LinearLayout(this); volumeRow.setGravity(Gravity.CENTER_VERTICAL);
        volumeRow.addView(new LegacyControls.VolumeIconView(this), new LinearLayout.LayoutParams(dp(24), dp(24)));
        volumeProgress = new LegacyControls.VolumeSliderView(this);
        volumeProgress.setOnVolumeChange(level -> command("volume", level));
        volumeRow.addView(volumeProgress, new LinearLayout.LayoutParams(0, dp(30), 1));
        volumeText = label("—", 12, Color.rgb(135, 135, 135)); volumeText.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        volumeRow.addView(volumeText, new LinearLayout.LayoutParams(dp(34), dp(24)));
        controls.addView(volumeRow, new LinearLayout.LayoutParams(-1, dp(30)));
        player.addView(controls, new LinearLayout.LayoutParams(dp(160), -2));
        coverFrame.setVisibility(settingBoolean("showCover", true) ? View.VISIBLE : View.GONE);
        progressRow.setVisibility(settingBoolean("showProgress", true) ? View.VISIBLE : View.GONE);
        volumeRow.setVisibility(settingBoolean("showVolume", true) ? View.VISIBLE : View.GONE);
        prev.setOnClickListener(v -> command("prev", null)); playButton.setOnClickListener(v -> command("toggle", null)); next.setOnClickListener(v -> command("next", null));
        installPlayerGestures();
        parent.addView(player, playerParams);
    }

    private void installPlayerGestures() {
        if (!settingBoolean("gestures", true)) return;
        GestureDetector detector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(android.view.MotionEvent event) { return true; }

            @Override public boolean onDoubleTap(android.view.MotionEvent event) {
                command("toggle", null);
                return true;
            }

            @Override public boolean onFling(android.view.MotionEvent start, android.view.MotionEvent end,
                    float velocityX, float velocityY) {
                float dx = end.getX() - start.getX();
                float dy = start.getY() - end.getY();
                if (Math.abs(dx) > dp(50) && Math.abs(dx) > Math.abs(dy)) {
                    command(dx < 0 ? "next" : "prev", null);
                    return true;
                }
                if (Math.abs(dy) > dp(40) && Math.abs(dy) > Math.abs(dx) && pcVolume >= 0) {
                    int level = Math.max(0, Math.min(100, pcVolume + Math.round(dy / dp(4))));
                    command("volume", level);
                    return true;
                }
                return false;
            }
        });
        View.OnTouchListener listener = (view, event) -> detector.onTouchEvent(event);
        coverFrame.setOnTouchListener(listener);
        trackTitle.setOnTouchListener(listener);
        trackMeta.setOnTouchListener(listener);
    }

    private LegacyControls.PlayerControlView playerControl(int type) {
        return new LegacyControls.PlayerControlView(this, type);
    }

    private void buildMetricStrip(LinearLayout parent) {
        cpuBlock = new MetricBlock("CPU", "Процессор", "—", "", LegacyControls.MetricIconView.CPU);
        gpuBlock = new MetricBlock("GPU", "Видеокарта", "—", "", LegacyControls.MetricIconView.GPU);
        ramBlock = new MetricBlock("RAM", "Память", "—", "", LegacyControls.MetricIconView.RAM);
        netBlock = new MetricBlock("NET", "Сеть", "—", "", LegacyControls.MetricIconView.NETWORK);
        diskBlock = new MetricBlock("DISK", "Диск", "—", "", LegacyControls.MetricIconView.DISK);
        vramBlock = new MetricBlock("VRAM", "Видеопамять", "—", "", LegacyControls.MetricIconView.GPU);
        coresBlock = new MetricBlock("CORES", "Ядра", "—", "", LegacyControls.MetricIconView.CPU);
        systemVolumeBlock = new MetricBlock("VOLUME", "Звук", "—", "", LegacyControls.MetricIconView.VOLUME);
        metricBlocks.clear();
        metricBlocks.put("CPU", cpuBlock);
        metricBlocks.put("GPU", gpuBlock);
        metricBlocks.put("RAM", ramBlock);
        metricBlocks.put("NET", netBlock);
        metricBlocks.put("DISK", diskBlock);
        metricBlocks.put("VRAM", vramBlock);
        metricBlocks.put("CORES", coresBlock);
        metricBlocks.put("VOLUME", systemVolumeBlock);
        applyTheme();

        java.util.ArrayList<String> selected = configuredTiles("tiles",
                new String[]{"CPU", "GPU", "RAM", "NET", "DISK"});
        java.util.ArrayList<String> order = configuredTiles("tileOrder",
                new String[]{"CPU", "GPU", "RAM", "NET", "DISK", "VRAM", "CORES", "VOLUME"});
        java.util.ArrayList<MetricBlock> blocks = new java.util.ArrayList<>();
        for (String key : order) if (selected.contains(key) && metricBlocks.containsKey(key)) blocks.add(metricBlocks.get(key));
        for (String key : selected) if (metricBlocks.containsKey(key) && !blocks.contains(metricBlocks.get(key))) blocks.add(metricBlocks.get(key));
        if (blocks.isEmpty()) blocks.add(cpuBlock);

        if (isPortrait()) {
            LinearLayout grid = new LinearLayout(this);
            grid.setOrientation(LinearLayout.VERTICAL);
            for (int start = 0; start < blocks.size(); start += 2) {
                LinearLayout metricRow = new LinearLayout(this);
                metricRow.setGravity(Gravity.CENTER_VERTICAL);
                for (int column = 0; column < 2; column++) {
                    int index = start + column;
                    View block = index < blocks.size() ? blocks.get(index) : new View(this);
                    LinearLayout.LayoutParams blockParams = new LinearLayout.LayoutParams(0, -2, 1);
                    if (column == 0) blockParams.rightMargin = dp(8);
                    metricRow.addView(block, blockParams);
                }
                LinearLayout.LayoutParams metricRowParams = new LinearLayout.LayoutParams(-1, -2);
                metricRowParams.topMargin = dp(4);
                grid.addView(metricRow, metricRowParams);
            }
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.topMargin = dp(4);
            parent.addView(grid, rowParams);
            return;
        }

        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        int firstRowEnd = blocks.size() > 4 ? (blocks.size() + 1) / 2 : blocks.size();
        for (int start = 0; start < blocks.size(); ) {
            int end = start == 0 ? firstRowEnd : blocks.size();
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(2), 0, 0);
            addMetricRow(row, blocks, start, end, 0);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.topMargin = dp(start == 0 ? 4 : 2);
            grid.addView(row, rowParams);
            start = end;
        }
        parent.addView(grid, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addMetricRow(LinearLayout row, java.util.ArrayList<MetricBlock> blocks, int start, int end, int fixedWidth) {
        for (int i = start; i < end; i++) {
            LinearLayout.LayoutParams blockParams = fixedWidth > 0
                    ? new LinearLayout.LayoutParams(fixedWidth, -2)
                    : new LinearLayout.LayoutParams(0, -2, 1);
            row.addView(blocks.get(i), blockParams);
            if (i < end - 1) {
                View divider = new View(this);
                divider.setBackgroundColor(isLightTheme() ? Color.rgb(190, 190, 190) : Color.rgb(54, 54, 54));
                LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(dp(1), dp(44));
                dividerParams.setMargins(dp(4), 0, dp(4), 0);
                row.addView(divider, dividerParams);
            }
        }
    }

    private java.util.ArrayList<String> configuredTiles(String key, String[] defaults) {
        JSONArray array = displaySettings == null ? null : displaySettings.optJSONArray(key);
        java.util.ArrayList<String> result = array == null
                ? new java.util.ArrayList<>(java.util.Arrays.asList(defaults))
                : jsonStrings(array);
        if ("tileOrder".equals(key)) {
            for (String item : defaults) if (!result.contains(item)) result.add(item);
        }
        return result;
    }

    private void loadCover(String key) {
        final String expected = key;
        io.execute(() -> {
            Bitmap bitmap = null;
            Bitmap blurred = null;
            try {
                String url = "https://" + (activeHost == null ? host : activeHost) + ":" + port
                        + "/api/v1/player/cover?key=" + java.net.URLEncoder.encode(expected, "UTF-8");
                Request req = new Request.Builder().url(url).header("Authorization", "Bearer " + accessToken).build();
                Response response = LegacySecureTransport.client(
                        new LegacySecureTransport.PinTrust(fingerprint)).newCall(req).execute();
                byte[] bytes = response.isSuccessful() && response.body() != null ? response.body().bytes() : null; response.close();
                if (bytes != null) bitmap = decodeCover(bytes);
                if (bitmap != null && settingBoolean("coverBackdrop", false)
                        && !"on".equals(settingString("lite", "auto"))) {
                    try {
                        blurred = blurCover(bitmap);
                    } catch (Exception e) {
                        android.util.Log.w("LegacyBlur", "Could not blur the cover art", e);
                    }
                }
            } catch (Exception ignored) { }
            final Bitmap result = bitmap;
            final Bitmap blurredResult = blurred;
            main.post(() -> {
                if (expected.equals(coverKey) && coverView != null && result != null) {
                    coverView.setImageBitmap(result);
                    if (coverFallback != null) coverFallback.setVisibility(View.GONE);
                    if (settingBoolean("coverColors", true)) {
                        coverAccent = averageColor(result);
                        hasCoverAccent = true;
                    }
                    if (blurredResult != null && settingBoolean("coverBackdrop", false)) {
                        BitmapDrawable drawable = new BitmapDrawable(getResources(), blurredResult);
                        drawable.setAlpha(82);
                        backdropDrawable = drawable;
                    } else {
                        backdropDrawable = null;
                    }
                    applyTheme();
                }
            });
        });
    }

    private void clearCover() {
        if (coverView != null) coverView.setImageDrawable(null);
        if (coverFallback != null) coverFallback.setVisibility(View.VISIBLE);
        backdropDrawable = null;
        coverAccent = Color.WHITE;
        hasCoverAccent = false;
        applyTheme();
    }

    // Large covers are downsampled: a full-size bitmap can exhaust the heap on old devices.
    private static Bitmap decodeCover(byte[] bytes) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 1024) {
            options.inSampleSize *= 2;
        }
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    }

    private Bitmap blurCover(Bitmap source) {
        int width = Math.min(256, source.getWidth());
        int height = Math.max(1, source.getHeight() * width / source.getWidth());
        Bitmap scaled = Bitmap.createScaledBitmap(source, width, height, true);
        RenderScript rs = RenderScript.create(getApplicationContext());
        try {
            Allocation input = Allocation.createFromBitmap(rs, scaled);
            Allocation output = Allocation.createTyped(rs, input.getType());
            ScriptIntrinsicBlur blur = ScriptIntrinsicBlur.create(rs, Element.U8_4(rs));
            blur.setRadius(18f);
            blur.setInput(input);
            blur.forEach(output);
            Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            output.copyTo(result);
            return result;
        } finally {
            rs.destroy(); // also releases the allocations and the script
            if (scaled != source) scaled.recycle();
        }
    }

    private int averageColor(Bitmap bitmap) {
        long red = 0, green = 0, blue = 0;
        int count = 0;
        int stepX = Math.max(1, bitmap.getWidth() / 24);
        int stepY = Math.max(1, bitmap.getHeight() / 24);
        for (int y = 0; y < bitmap.getHeight(); y += stepY) {
            for (int x = 0; x < bitmap.getWidth(); x += stepX) {
                int color = bitmap.getPixel(x, y);
                red += Color.red(color);
                green += Color.green(color);
                blue += Color.blue(color);
                count++;
            }
        }
        return count == 0 ? Color.WHITE : Color.rgb((int)(red / count), (int)(green / count), (int)(blue / count));
    }

    private void updatePlayerProgress() {
        if (trackProgress == null) return;
        double position = mediaPosition + (mediaPlaying ? (android.os.SystemClock.elapsedRealtime() - mediaReceivedAt) / 1000.0 : 0);
        if (mediaDuration > 0) position = Math.min(position, mediaDuration);
        trackProgress.setDuration(mediaDuration);
        trackProgress.setValue(mediaDuration <= 0 ? 0 : (float)(position / mediaDuration));
        if (positionText != null) positionText.setText(time(position));
        if (durationText != null) durationText.setText(time(mediaDuration));
    }

    private static String time(double seconds) { int total = Math.max(0, (int)seconds); return String.format(Locale.US, "%d:%02d", total / 60, total % 60); }
    private static String capitalize(String text) { if (text == null || text.length() == 0) return text; return text.substring(0, 1).toUpperCase(new Locale("ru")) + text.substring(1); }

    private void renderMessage(String raw) {
        try {
            JSONObject msg = new JSONObject(raw); String type = msg.optString("type");
            if ("hello".equals(type)) {
                String name = msg.optString("name");
                main.post(() -> {
                    if (name.length() > 0) pcName = name;
                    updateStatusLine();
                });
                return;
            }
            if ("metrics".equals(type)) {
                JSONObject cpu = msg.optJSONObject("cpu"), gpu = msg.optJSONObject("gpu"), ram = msg.optJSONObject("ram");
                JSONObject net = msg.optJSONObject("net"); JSONArray disks = msg.optJSONArray("disks");
                JSONObject battery = msg.optJSONObject("battery");
                JSONArray perCore = cpu == null ? null : cpu.optJSONArray("per_core");
                final String cpuValue = percent(cpu, "load");
                final int coreCount = cpu == null ? 0 : cpu.optInt("cores", 0);
                final String cpuDetail = cpu == null ? "" : compactCpuName(cpu.optString("name", "")) + temp(cpu)
                        + (coreCount > 0 ? " · " + coreCount + " ядер" : "");
                final String gpuValue = percent(gpu, "load");
                final long vramTotal = gpu == null ? 0 : gpu.optLong("memory_total");
                final long vramUsed = gpu == null ? 0 : gpu.optLong("memory_used");
                final String gpuDetail = compactGpuName(gpuName(gpu)) + temp(gpu)
                        + (vramTotal > 0 ? " · " + human(vramTotal) : "");
                final String vramValue = vramTotal > 0
                        ? String.format(Locale.US, "%.0f%%", 100f * vramUsed / vramTotal) : "—";
                final String vramDetail = vramTotal > 0 ? human(vramUsed) + " / " + human(vramTotal) : "Нет данных";
                final String coresValue = coreCount > 0 ? String.valueOf(coreCount)
                        : perCore == null ? "—" : String.valueOf(perCore.length());
                final String coresDetail = coreDetails(perCore);
                final String ramValue = percent(ram, "percent"); final String ramDetail = ram == null ? "" : human(ram.optLong("used")) + " / " + human(ram.optLong("total"));
                final String netValue = net == null ? "—" : "↓ " + rate(net, "down");
                final String netDetail = net == null ? "" : "↑ " + rate(net, "up");
                final double uptime = msg.optDouble("uptime", -1);
                final double cpuLoad = cpu == null ? -1 : cpu.optDouble("load", -1);
                final double gpuLoad = gpu == null ? -1 : gpu.optDouble("load", -1);
                final double ramLoad = ram == null ? -1 : ram.optDouble("percent", -1);
                final double batteryPercent = battery == null || !battery.has("percent") || battery.isNull("percent")
                        ? -1 : battery.optDouble("percent", -1);
                final boolean batteryPlugged = battery != null && battery.optBoolean("plugged");
                main.post(() -> {
                    boolean cpuWarning = checkMetricWarning("cpu", cpuLoad, settingInt("limitCPU", 90),
                            true, "Высокая загрузка процессора");
                    boolean gpuWarning = checkMetricWarning("gpu", gpuLoad, settingInt("limitGPU", 90),
                            true, "Высокая загрузка видеокарты");
                    boolean ramWarning = checkMetricWarning("ram", ramLoad, settingInt("limitRAM", 90),
                            true, "Почти закончилась оперативная память");
                    double vramPercent = vramTotal <= 0 ? -1 : 100.0 * vramUsed / vramTotal;
                    boolean vramWarning = checkMetricWarning("vram", vramPercent, settingInt("limitVRAM", 95),
                            true, "Почти закончилась видеопамять");
                    checkMetricWarning("battery", batteryPlugged ? -1 : batteryPercent,
                            settingInt("limitBATTERY", 20), false, "Низкий заряд батареи ПК");
                    if (cpuBlock != null) cpuBlock.set(cpuValue, cpuDetail, cpuLoad < 0 ? 0 : (float)cpuLoad / 100f,
                            cpuWarning);
                    if (gpuBlock != null) gpuBlock.set(gpuValue, gpuDetail, gpuLoad < 0 ? 0 : (float)gpuLoad / 100f,
                            gpuWarning);
                    if (ramBlock != null) ramBlock.set(ramValue, ramDetail, ramLoad < 0 ? 0 : (float)ramLoad / 100f,
                            ramWarning);
                    latestPerCore = perCore == null ? new JSONArray() : perCore;
                    recordMetric("cpu", cpuLoad);
                    recordMetric("gpu", gpuLoad);
                    recordMetric("ram", ramLoad);
                    recordMetric("vram", vramTotal <= 0 ? -1 : 100.0 * vramUsed / vramTotal);
                    recordMetric("down", net == null ? -1 : net.optDouble("down", -1));
                    recordMetric("up", net == null ? -1 : net.optDouble("up", -1));
                    if (netBlock != null) netBlock.set(netValue, netDetail, 0);
                    if (vramBlock != null) vramBlock.set(vramValue, vramDetail,
                            vramTotal <= 0 ? 0 : (float)vramUsed / vramTotal,
                            vramWarning);
                    if (coresBlock != null) coresBlock.set(coresValue, coresDetail, 0);
                    pcUptime = uptime;
                    pcBattery = batteryPercent;
                    pcBatteryPlugged = batteryPlugged;
                    if (disks != null) {
                        latestDisks = disks;
                        if (diskIndex >= disks.length()) diskIndex = 0;
                        if (lastDiskChange == 0) lastDiskChange = android.os.SystemClock.elapsedRealtime();
                        diskWarning = checkMetricWarning("disk", lowestDiskFreePercent(),
                                settingInt("limitDISK", 10), false, "Мало свободного места на диске");
                        updateDiskBlock();
                        recordMetric("diskFree", diskFreePercent());
                    } else {
                        diskWarning = checkMetricWarning("disk", -1, settingInt("limitDISK", 10),
                                false, "Мало свободного места на диске");
                    }
                    updateStatusLine();
                });
            } else if ("media".equals(type)) {
                JSONObject media = msg.optJSONObject("session");
                final String title = media == null ? "Ничего не играет" : media.optString("title", "Неизвестный трек");
                final String meta = media == null ? "Запусти музыку на компьютере" : media.optString("artist") + "  ·  " + media.optString("source");
                final String key = media == null ? "" : media.optString("cover", "");
                final double position = media == null ? 0 : media.optDouble("position");
                final double duration = media == null ? 0 : media.optDouble("duration");
                final boolean playing = media != null && "playing".equals(media.optString("status"));
                JSONObject systemVolume = msg.optJSONObject("system_volume");
                final int volumeLevel = systemVolume == null ? -1 : Math.max(0, Math.min(100, systemVolume.optInt("level")));
                final boolean muted = systemVolume != null && systemVolume.optBoolean("muted");
                main.post(() -> {
                    if (playerCard != null) {
                        mediaAvailable = media != null;
                    boolean showPlayer = media != null || settingBoolean("playerAlways", false);
                        playerCard.setVisibility(showPlayer ? View.VISIBLE : View.GONE);
                    }
                    if (trackTitle != null) trackTitle.setText(title);
                    if (trackMeta != null) trackMeta.setText(meta);
                    if (playButton != null) playButton.setPlaying(playing);
                    if (volumeText != null) volumeText.setText(volumeLevel < 0 ? "—" : volumeLevel + "%");
                    pcVolume = volumeLevel;
                    if (volumeProgress != null) volumeProgress.setVolume(volumeLevel);
                    if (systemVolumeBlock != null) systemVolumeBlock.set(
                            volumeLevel < 0 ? "—" : muted ? "Без звука" : volumeLevel + "%",
                            systemVolume == null ? "Нет данных" : "Громкость ПК",
                            volumeLevel < 0 || muted ? 0 : volumeLevel / 100f);
                    updateOfflineVisibility();
                    mediaPosition = position; mediaDuration = duration; mediaReceivedAt = android.os.SystemClock.elapsedRealtime(); mediaPlaying = playing;
                    if (!key.equals(coverKey)) { coverKey = key; if (key.length() > 0) loadCover(key); else clearCover(); }
                    updatePlayerAnimation();
                    updatePlayerProgress();
                });
            } else if ("sessions".equals(type)) {
                JSONArray items = msg.optJSONArray("items");
                final JSONArray updated = items == null ? new JSONArray() : items;
                main.post(() -> {
                    availablePlayers = updated;
                    boolean selectedExists = selectedSource.isEmpty();
                    for (int i = 0; i < updated.length(); i++) {
                        JSONObject item = updated.optJSONObject(i);
                        if (item != null && selectedSource.equals(item.optString("id"))) selectedExists = true;
                    }
                    if (!selectedExists) chooseSource("");
                    if (showingSettings && "player".equals(settingsPage)) showSettingsPage("player");
                });
            } else if ("activity".equals(type)) {
                String app = msg.optString("app");
                String title = msg.optString("title");
                final String text = app.length() == 0 ? "Рабочий стол"
                        : app + (title.length() > 0 && !title.equals(app) ? " · " + title : "");
                main.post(() -> {
                    pcActivityText = text;
                    if (activityView != null) activityView.setText(text);
                    updateActivityVisibility();
                });
            }
        } catch (Exception ignored) { }
    }

    private void command(String action, Object value) {
        if (socket == null) return;
        try { JSONObject json = new JSONObject().put("type", "command").put("action", action); if (value != null) json.put("value", value); socket.send(json.toString()); } catch (Exception ignored) { }
    }

    private static String percent(JSONObject obj, String key) {
        return obj == null || !obj.has(key) || obj.isNull(key) ? "—" : String.format(Locale.US, "%.0f%%", obj.optDouble(key));
    }
    private static String temp(JSONObject obj) {
        return obj == null || !obj.has("temp") || obj.isNull("temp") ? "" : String.format(Locale.US, " · %.0f°C", obj.optDouble("temp"));
    }
    private static String gpuName(JSONObject obj) { return obj == null ? "" : obj.optString("name", ""); }
    private static String compactCpuName(String name) {
        return name.replace("(R)", "").replace("(TM)", "").replace("  ", " ").trim();
    }
    private static String compactGpuName(String name) {
        return name.replace("NVIDIA GeForce ", "").replace("NVIDIA ", "")
                .replace("AMD Radeon ", "").replace("Advanced Micro Devices, Inc. ", "").trim();
    }
    private static String coreDetails(JSONArray cores) {
        if (cores == null || cores.length() == 0) return "Нет данных по ядрам";
        double total = 0;
        int count = 0;
        for (int i = 0; i < cores.length(); i++) {
            if (!cores.isNull(i)) {
                total += cores.optDouble(i);
                count++;
            }
        }
        return count == 0 ? "Нет данных по ядрам"
                : String.format(Locale.US, "средняя нагрузка %.0f%%", total / count);
    }
    private void updateDiskBlock() {
        if (diskBlock == null) return;
        JSONObject disk = null;
        String chosen = settingString("disk", "");
        if (latestDisks != null && chosen.length() > 0) {
            for (int i = 0; i < latestDisks.length(); i++) {
                JSONObject candidate = latestDisks.optJSONObject(i);
                if (candidate != null && (chosen.equals(candidate.optString("name"))
                        || chosen.equals(candidate.optString("label")))) {
                    disk = candidate;
                    break;
                }
            }
        }
        if (disk == null) disk = latestDisks == null ? null : latestDisks.optJSONObject(diskIndex);
        if (disk == null) {
            diskBlock.setTitle("Диск");
            diskBlock.set("—", "Нет данных", 0);
            return;
        }
        String title = disk.optString("label", "");
        if (title.length() == 0) title = disk.optString("name", "Диск");
        long total = disk.optLong("total");
        long free = disk.optLong("free");
        float used = total <= 0 ? 0 : (float)(total - free) / total;
        diskBlock.setTitle(title);
        diskBlock.set(human(free), "свободно из " + human(total), used,
                diskWarning && total > 0);
    }

    private double diskFreePercent() {
        if (latestDisks == null) return 100;
        String chosen = settingString("disk", "");
        if (chosen.isEmpty()) {
            JSONObject disk = latestDisks.optJSONObject(diskIndex);
            long total = disk == null ? 0 : disk.optLong("total");
            return total <= 0 ? 100 : 100.0 * disk.optLong("free") / total;
        }
        for (int i = 0; i < latestDisks.length(); i++) {
            JSONObject disk = latestDisks.optJSONObject(i);
            if (disk == null || (!chosen.equals(disk.optString("name"))
                    && !chosen.equals(disk.optString("label")))) continue;
            long total = disk.optLong("total");
            return total <= 0 ? 100 : 100.0 * disk.optLong("free") / total;
        }
        return 100;
    }

    private double lowestDiskFreePercent() {
        if (latestDisks == null) return -1;
        String chosen = settingString("disk", "");
        if (!chosen.isEmpty()) return diskFreePercent();
        double lowest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < latestDisks.length(); i++) {
            JSONObject disk = latestDisks.optJSONObject(i);
            if (disk == null || disk.optLong("total") <= 0) continue;
            lowest = Math.min(lowest, 100.0 * disk.optLong("free") / disk.optLong("total"));
        }
        return Double.isInfinite(lowest) ? -1 : lowest;
    }

    private void updateOfflineVisibility() {
        boolean offlineOnly = !connected && settingBoolean("offlineClock", true);
        for (MetricBlock block : metricBlocks.values()) block.setVisibility(offlineOnly ? View.GONE : View.VISIBLE);
        if (playerCard != null) {
            boolean showPlayer = !offlineOnly && (mediaAvailable
                    || settingBoolean("playerAlways", false));
            playerCard.setVisibility(showPlayer ? View.VISIBLE : View.GONE);
        }
    }

    private void recordMetric(String key, double value) {
        if (value < 0 || Double.isNaN(value) || Double.isInfinite(value)) return;
        java.util.ArrayList<Float> samples = metricHistory.get(key);
        if (samples == null) {
            samples = new java.util.ArrayList<>();
            metricHistory.put(key, samples);
        }
        samples.add((float)value);
        int maxPoints = Math.max(2, (int)Math.ceil(180.0 / Math.max(1.0, settingDouble("interval", 1.5))));
        while (samples.size() > maxPoints) samples.remove(0);
    }

    private float[] historyValues(String key) {
        java.util.ArrayList<Float> samples = metricHistory.get(key);
        if (samples == null || samples.isEmpty()) return new float[0];
        float[] result = new float[samples.size()];
        for (int i = 0; i < samples.size(); i++) result[i] = samples.get(i);
        return result;
    }

    private void showMetricDetails(String key) {
        MetricBlock block = metricBlocks.get(key);
        if (block == null) return;
        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(18), dp(8), dp(18), dp(8));
        TextView value = label(String.valueOf(block.value.getText()), 24, clockColor());
        value.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        details.addView(value, new LinearLayout.LayoutParams(-1, dp(40)));
        TextView caption = label(String.valueOf(block.detail.getText()), 13, settingsSecondaryColor());
        caption.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        details.addView(caption, new LinearLayout.LayoutParams(-1, -2));

        String[] series = "NET".equals(key) ? new String[]{"down", "up"}
                : "CPU".equals(key) ? new String[]{"cpu"}
                : "GPU".equals(key) ? new String[]{"gpu"}
                : "RAM".equals(key) ? new String[]{"ram"}
                : "VRAM".equals(key) ? new String[]{"vram"}
                : "DISK".equals(key) ? new String[]{"diskFree"} : new String[0];
        if (series.length > 0) {
            float[][] values = new float[series.length][];
            for (int i = 0; i < series.length; i++) values[i] = historyValues(series[i]);
            LegacyControls.SparklineView graph = new LegacyControls.SparklineView(this, this::accentColor);
            graph.setValues(values, !"NET".equals(key));
            LinearLayout.LayoutParams graphParams = new LinearLayout.LayoutParams(-1, dp(110));
            graphParams.topMargin = dp(10);
            details.addView(graph, graphParams);
        }
        if ("CORES".equals(key) && latestPerCore.length() > 0) {
            for (int i = 0; i < latestPerCore.length(); i++) {
                String load = latestPerCore.isNull(i) ? "—"
                        : String.format(Locale.US, "%.0f%%", latestPerCore.optDouble(i));
                addText(details, "Ядро " + (i + 1) + "  ·  " + load);
            }
        } else if ("DISK".equals(key) && latestDisks != null) {
            for (int i = 0; i < latestDisks.length(); i++) {
                JSONObject disk = latestDisks.optJSONObject(i);
                if (disk != null) addText(details, disk.optString("name") + "  ·  свободно "
                        + human(disk.optLong("free")) + " из " + human(disk.optLong("total")));
            }
        }
        new AlertDialog.Builder(this).setTitle(block.name.getText()).setView(details)
                .setPositiveButton("Закрыть", null).show();
    }

    private void checkWarning(String key, boolean warning, String message) {
        if (!settingBoolean("alerts", true) || ("offline".equals(key) && !settingBoolean("alertOffline", true))) {
            activeWarnings.remove(key);
            return;
        }
        if (!warning) {
            activeWarnings.remove(key);
            return;
        }
        if (activeWarnings.add(key) && settingBoolean("notify", false)) {
            notifyWarning(key, message);
        }
    }

    private boolean checkMetricWarning(String key, double value, int limit, boolean over, String message) {
        LegacyAlertMonitor.Status state = alertMonitor.update(key, value, limit, over,
                settingBoolean("alerts", true), android.os.SystemClock.elapsedRealtime());
        if (state.newlyActive && settingBoolean("notify", false)) notifyWarning(key, message);
        return state.active;
    }

    private void notifyWarning(String key, String message) {
        Intent intent = new Intent(this, LegacyActivity.class);
        PendingIntent contentIntent = PendingIntent.getActivity(this, key.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification = new Notification.Builder(this)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle("PulseDeck Panel")
                .setContentText(message)
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .build();
        NotificationManager manager = (NotificationManager)getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(key.hashCode(), notification);
    }
    private void updateStatusLine() {
        if (status == null) return;
        StringBuilder line = new StringBuilder("●  ").append(pcName == null ? host : pcName);
        line.append("  ·  ").append(connected ? (usbConnection ? "USB" : "Wi-Fi") : "Подключение…");
        if (pcUptime >= 0 && !Double.isNaN(pcUptime)) line.append("  ·  работает ").append(uptime(pcUptime));
        if (pcBattery >= 0 && !Double.isNaN(pcBattery)) {
            line.append("  ·  ").append(String.format(Locale.US, "%.0f%%", pcBattery));
            if (pcBatteryPlugged) line.append(" ⚡");
        }
        status.setText(line.toString());
    }

    private String subscription() {
        return "{\"type\":\"subscribe\",\"metrics\":true,\"interval\":"
                + settingDouble("interval", 1.5) + "}";
    }

    private void synchronizePcTime(String header, long requestStartedAt) {
        if (header == null || header.length() == 0) return;
        try {
            SimpleDateFormat parser = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US);
            parser.setTimeZone(TimeZone.getTimeZone("GMT"));
            Date serverTime = parser.parse(header);
            if (serverTime == null) return;
            long midpoint = requestStartedAt + (System.currentTimeMillis() - requestStartedAt) / 2;
            long offset = serverTime.getTime() - midpoint;
            main.post(() -> {
                pcTimeOffsetMillis = offset;
                pcTimeSynced = true;
                if (clock != null) clock.setText(formattedClock());
            });
        } catch (Exception e) {
            android.util.Log.w("LegacyTime", "PC time header could not be parsed", e);
        }
    }

    private String formattedClock() {
        String pattern;
        boolean seconds = settingBoolean("seconds", false);
        if (settingBoolean("use24h", true)) pattern = seconds ? "HH:mm:ss" : "HH:mm";
        else pattern = seconds ? "h:mm:ss a" : "h:mm a";
        return new SimpleDateFormat(pattern, Locale.getDefault()).format(new Date(displayTimeMillis()));
    }

    private long displayTimeMillis() {
        return System.currentTimeMillis() + (pcTimeSynced ? pcTimeOffsetMillis : 0);
    }

    @Override public boolean isLightTheme() {
        return appearance.isLightTheme();
    }

    private int backgroundColor() {
        return appearance.backgroundColor();
    }

    @Override public String uiFont() {
        return appearance.uiFont();
    }

    @Override public int settingsSurfaceColor() { return appearance.settingsSurfaceColor(); }
    @Override public int settingsBorderColor() { return appearance.settingsBorderColor(); }
    @Override public int settingsControlColor() { return appearance.settingsControlColor(); }
    @Override public int settingsAccentColor() { return accentColor(); }
    @Override public int settingsTextColor() { return appearance.settingsTextColor(); }
    @Override public int settingsSecondaryColor() { return appearance.settingsSecondaryColor(); }

    private int accentColor() {
        return appearance.accentColor(coverAccent, hasCoverAccent);
    }

    private int clockColor() {
        return appearance.clockColor(coverAccent, hasCoverAccent);
    }

    private float clockSize(boolean portrait) {
        return appearance.clockSize(portrait);
    }

    private boolean liteMode() {
        String mode = settingString("lite", "auto");
        if ("on".equals(mode)) return true;
        if ("off".equals(mode)) return false;
        android.app.ActivityManager.MemoryInfo memory = new android.app.ActivityManager.MemoryInfo();
        ((android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(memory);
        return memory.totalMem < 3L * 1024 * 1024 * 1024
                || Runtime.getRuntime().availableProcessors() < 4;
    }

    private void applyScreenOptions() {
        if (root == null) return;
        if (settingBoolean("burnIn", true)) {
            int phase = (int)((android.os.SystemClock.elapsedRealtime() / 120_000) % 8);
            int[] x = {0, 1, 1, 0, -1, -1, 0, 0};
            int[] y = {0, 0, 1, 1, 1, 0, -1, 0};
            root.setTranslationX(dp(x[phase]));
            root.setTranslationY(dp(y[phase]));
        } else {
            root.setTranslationX(0);
            root.setTranslationY(0);
        }

        Calendar now = Calendar.getInstance();
        int hour = now.get(Calendar.HOUR_OF_DAY);
        int start = settingInt("nightStart", 23);
        int end = settingInt("nightEnd", 7);
        boolean night = settingBoolean("night", false)
                && (start <= end ? hour >= start && hour < end : hour >= start || hour < end);
        android.view.WindowManager.LayoutParams params = getWindow().getAttributes();
        float brightness = night ? 0.08f : -1f;
        if (Math.abs(params.screenBrightness - brightness) > 0.01f) {
            params.screenBrightness = brightness;
            getWindow().setAttributes(params);
        }
    }

    private void updatePlayerAnimation() {
        boolean animate = mediaPlaying && settingBoolean("pulse", false)
                && settingBoolean("motion", true) && !liteMode();
        float scale = animate
                ? 1f + 0.025f * (0.5f + 0.5f * (float)Math.sin(android.os.SystemClock.elapsedRealtime() / 600.0))
                : 1f;
        if (coverFrame != null) {
            coverFrame.setScaleX(scale);
            coverFrame.setScaleY(scale);
        }
        if (nowPlayingView != null) {
            String rate = settingString("frameRate", "smooth");
            nowPlayingView.setPlayback(mediaPlaying && settingBoolean("nowPlaying", true),
                    settingBoolean("motion", true) && !liteMode(), "eco".equals(rate) ? 600 : 250);
        }
    }

    private String clockFont() {
        return appearance.clockFont();
    }

    private int clockTypefaceStyle() {
        return appearance.clockTypefaceStyle();
    }

    private void applyTheme() {
        if (root != null) {
            if (backdropDrawable != null && settingBoolean("coverBackdrop", false) && !liteMode()) root.setBackground(backdropDrawable);
            else root.setBackgroundColor(backgroundColor());
        }
        if (clock != null) {
            clock.setTextColor(clockColor());
            clock.setTextSize(clockSize(isPortrait()));
            clock.setTypeface(android.graphics.Typeface.create(clockFont(), clockTypefaceStyle()));
        }
        if (dateView != null) dateView.setTextColor(isLightTheme() ? Color.rgb(95, 95, 95) : Color.rgb(150, 150, 150));
        if (activityView != null) activityView.setTextColor(isLightTheme() ? Color.rgb(95, 95, 95) : Color.rgb(150, 150, 150));
        if (cpuBlock != null) cpuBlock.applyTheme();
        if (gpuBlock != null) gpuBlock.applyTheme();
        if (ramBlock != null) ramBlock.applyTheme();
        if (netBlock != null) netBlock.applyTheme();
        if (diskBlock != null) diskBlock.applyTheme();
        if (vramBlock != null) vramBlock.applyTheme();
        if (coresBlock != null) coresBlock.applyTheme();
        if (systemVolumeBlock != null) systemVolumeBlock.applyTheme();
    }
    private static String uptime(double seconds) {
        long total = Math.max(0, (long)seconds);
        long days = total / 86400;
        long hours = total % 86400 / 3600;
        long minutes = total % 3600 / 60;
        if (days > 0) return days + " д " + hours + " ч";
        if (hours > 0) return hours + " ч " + minutes + " мин";
        return minutes + " мин";
    }
    private static String human(long bytes) {
        if (bytes < 0) return "—";
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        double size = bytes;
        int unit = 0;
        while (size >= 1024 && unit < units.length - 1) { size /= 1024; unit++; }
        return size >= 100 || unit == 0 ? String.format(Locale.US, "%.0f %s", size, units[unit])
                : String.format(Locale.US, "%.1f %s", size, units[unit]);
    }
    private static String rate(double bytesPerSecond) {
        if (Double.isNaN(bytesPerSecond) || bytesPerSecond < 0) return "—";
        if (bytesPerSecond < 1024) return String.format(Locale.getDefault(), "%.0f B/s", bytesPerSecond);
        if (bytesPerSecond < 1048576) return String.format(Locale.getDefault(), "%.1f KB/s", bytesPerSecond / 1024.0);
        return String.format(Locale.getDefault(), "%.1f MB/s", bytesPerSecond / 1048576.0);
    }
    private static String rate(JSONObject obj, String key) {
        return obj == null || !obj.has(key) || obj.isNull(key) ? "—" : rate(obj.optDouble(key));
    }
    private static int parsePort(String value) { try { int n = Integer.parseInt(value); return n > 0 && n < 65536 ? n : -1; } catch (Exception e) { return -1; } }
    private static String shortFingerprint(String value) { String hex = value.replace(":", "").substring(0, 16).toUpperCase(Locale.US); StringBuilder out = new StringBuilder(); for (int i = 0; i < hex.length(); i += 4) { if (i > 0) out.append(' '); out.append(hex.substring(i, i + 4)); } return out.toString(); }
    private static String error(Exception e) { return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); }

    private final class MetricBlock extends LinearLayout {
        private final String key;
        private final TextView name;
        private final TextView value;
        private final TextView detail;
        private final LegacyControls.GaugeView gauge;
        private boolean warningActive;
        private boolean warningBright;
        private final Runnable warningPulse = new Runnable() {
            @Override public void run() {
                if (!warningActive || destroyed) return;
                warningBright = !warningBright;
                applyTheme();
                postDelayed(this, 500);
            }
        };

        MetricBlock(String key, String title, String initial, String sub, int iconType) {
            super(LegacyActivity.this);
            this.key = key;
            setOrientation(HORIZONTAL); setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(6), dp(3), dp(6), dp(3));
            setBackgroundColor(Color.TRANSPARENT);
            LegacyControls.MetricIconView icon = new LegacyControls.MetricIconView(LegacyActivity.this, iconType);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(24), dp(24));
            iconParams.rightMargin = dp(8);
            addView(icon, iconParams);
            LinearLayout content = new LinearLayout(LegacyActivity.this);
            content.setOrientation(VERTICAL);
            content.setGravity(Gravity.CENTER_VERTICAL);
            addView(content, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout heading = new LinearLayout(LegacyActivity.this); heading.setGravity(Gravity.CENTER_VERTICAL); heading.setOrientation(HORIZONTAL);
            name = label(title, 14, Color.rgb(165, 165, 165));
            name.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            heading.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            value = label(initial, 17, Color.WHITE);
            value.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            value.setSingleLine(true);
            heading.addView(value, new LinearLayout.LayoutParams(-2, -2));
            content.addView(heading, new LinearLayout.LayoutParams(-1, -2));
            detail = label(sub, 12, Color.rgb(145, 145, 145));
            detail.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            detail.setSingleLine(true);
            detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
            content.addView(detail, new LinearLayout.LayoutParams(-1, dp(18)));
            gauge = new LegacyControls.GaugeView(LegacyActivity.this, LegacyActivity.this::accentColor);
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, dp(3));
            gp.topMargin = dp(3);
            content.addView(gauge, gp);
            setClickable(true);
            setOnClickListener(v -> showMetricDetails(this.key));
            applyTheme();
        }

        void applyTheme() {
            if (warningActive) {
                int backgroundColor = warningBright ? Color.rgb(52, 17, 21) : Color.rgb(28, 14, 16);
                int borderColor = warningBright ? Color.rgb(255, 72, 82) : Color.rgb(118, 37, 43);
                setBackground(rounded(backgroundColor, dp(12), borderColor));
                value.setTextColor(warningBright ? Color.rgb(255, 92, 102) : Color.rgb(170, 67, 73));
            } else {
                if (isLightTheme()) setBackground(rounded(Color.rgb(24, 24, 24), dp(12), Color.rgb(65, 65, 65)));
                else setBackgroundColor(Color.TRANSPARENT);
                value.setTextColor(Color.WHITE);
            }
        }
        void setTitle(String title) { name.setText(title); }
        void set(String v, String d, float ratio) { set(v, d, ratio, false); }
        void set(String v, String d, float ratio, boolean warning) {
            value.setText(v);
            detail.setText(d);
            boolean active = warning && settingBoolean("alerts", true);
            gauge.setWarning(active);
            gauge.setValue(ratio);
            if (warningActive != active) {
                warningActive = active;
                removeCallbacks(warningPulse);
                warningBright = active;
                applyTheme();
                if (active) postDelayed(warningPulse, 500);
            }
        }
        void stopWarningPulse() {
            warningActive = false;
            removeCallbacks(warningPulse);
            gauge.setWarning(false);
            applyTheme();
        }
    }

    private TextView label(String text, float size, int color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(android.graphics.Typeface.create(uiFont(), android.graphics.Typeface.NORMAL));
        return view;
    }
    private void addHeading(String text) { TextView view = label(text, 22, Color.WHITE); view.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL); body.addView(view, new LinearLayout.LayoutParams(-1, dp(54))); }
    private void addHeading(LinearLayout parent, String text) { TextView view = label(text, 19, Color.WHITE); view.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL); view.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)); parent.addView(view, new LinearLayout.LayoutParams(-1, dp(40))); }
    private void addText(String text) { TextView view = label(text, 15, Color.rgb(166, 183, 205)); view.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL); body.addView(view, new LinearLayout.LayoutParams(-1, -2)); }
    private void addText(LinearLayout parent, String text) { TextView view = label(text, 15, Color.rgb(166, 183, 205)); view.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL); parent.addView(view, new LinearLayout.LayoutParams(-1, -2)); }
    private Button button(String text) { return styledButton(text, true); }
    private Button secondaryButton(String text) { return styledButton(text, false); }
    private Button styledButton(String text, boolean primary) {
        Button button = new Button(this); button.setText(text); button.setTextColor(primary ? Color.WHITE : Color.rgb(194, 207, 225));
        button.setTextSize(15); button.setAllCaps(false); button.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        button.setMinHeight(dp(48)); button.setBackground(rounded(primary ? Color.rgb(38, 117, 222) : Color.rgb(22, 32, 46), dp(10), primary ? Color.rgb(66, 145, 250) : Color.rgb(47, 64, 85)));
        return button;
    }
    private LinearLayout card() {
        LinearLayout panel = new LinearLayout(this); panel.setOrientation(LinearLayout.VERTICAL); panel.setPadding(dp(18), dp(12), dp(18), dp(14));
        panel.setBackground(rounded(Color.rgb(16, 23, 34), dp(14), Color.rgb(31, 43, 59))); return panel;
    }
    private LinearLayout.LayoutParams cardParams() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.setMargins(0, 0, 0, dp(12)); return p; }
    private GradientDrawable rounded(int fill, int radius, int stroke) { GradientDrawable d = new GradientDrawable(); d.setColor(fill); d.setCornerRadius(radius); d.setStroke(dp(1), stroke); return d; }
    private LinearLayout.LayoutParams buttonParams() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(54)); p.setMargins(0, dp(4), 0, dp(4)); return p; }
    private void say(String text) {
        main.post(() -> {
            if (status != null) status.setText(text);
        });
    }
    @Override public int dp(int value) { return (int)(value * getResources().getDisplayMetrics().density + 0.5f); }
    private boolean isPortrait() {
        return getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT;
    }
    private void applyRootInsets() {
        int horizontal = dp(isPortrait() ? 12 : 28);
        root.setPadding(horizontal, dp(12), horizontal, dp(12));
    }

    @Override protected void onDestroy() {
        destroyed = true;
        main.removeCallbacks(tick);
        main.removeCallbacks(offlineWarning);
        for (MetricBlock block : metricBlocks.values()) block.stopWarningPulse();
        closeActivityConnection();
        io.shutdownNow();
        super.onDestroy();
    }
}
