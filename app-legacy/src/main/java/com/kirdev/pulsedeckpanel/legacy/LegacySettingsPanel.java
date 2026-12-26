package com.kirdev.pulsedeckpanel.legacy;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

final class LegacySettingsPanel {
    interface Host {
        JSONObject displaySettings();
        JSONArray availablePlayers();
        JSONArray availableDisks();
        String selectedSource();
        List<LegacyPairingStore.PairedPc> pairedComputers();
        String activeComputerId();
        boolean settingBoolean(String key, boolean fallback);
        boolean isLightTheme();
        String uiFont();
        int settingsSurfaceColor();
        int settingsBorderColor();
        int settingsControlColor();
        int settingsAccentColor();
        int settingsTextColor();
        int settingsSecondaryColor();
        int dp(int value);
        void setDisplaySetting(String key, Object value);
        void showSettingsPage(String page);
        void moveTile(String key, int delta);
        void chooseSource(String id);
        void activateComputer(String id);
        void forgetComputer(String id);
        void startPairing();
        void checkForUpdates(boolean manual);
        String updateStatus();
    }

    private final Activity activity;
    private final Host host;
    private LinearLayout content;

    LegacySettingsPanel(Activity activity, Host host) {
        this.activity = activity;
        this.host = host;
    }

    LinearLayout create(String page) {
        content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        if ("home".equals(page)) {
            addHeading("Настройки", 22);
            addPageLink("Оформление", "Тема, фон и шрифт интерфейса", "look");
            addPageLink("Часы", "Формат, дата, шрифт и цвет", "clock");
            addPageLink("Плеер", "Источник, обложка, полоса и жесты", "player");
            addPageLink("Плитки", "Выбрать и упорядочить показатели", "tiles");
            addPageLink("Предупреждения", "Пороги и оповещения", "alerts");
            addPageLink("Экран", "Ночной режим, выгорание и нагрузка", "screen");
            addPageLink("Работа в фоне", "Уведомления и запуск после разблокировки", "background");
            addPageLink("Обновления", "Автопроверка новой версии приложения", "updates");
            addPageLink("Компьютеры", "Выбор и удаление подключённых ПК", "pcs");
            return content;
        }

        addHeading(pageTitle(page), 20);
        Button back = button("←  Все настройки");
        content.addView(back, buttonParams());
        back.setOnClickListener(v -> host.showSettingsPage("home"));

        if ("look".equals(page)) {
            addChoice("Тема", "theme", new String[]{"Тёмная", "Светлая"},
                    new String[]{"DARK", "LIGHT"}, "DARK");
            boolean light = host.isLightTheme();
            addChoice("Фон", light ? "bgLight" : "bgDark",
                    light
                            ? new String[]{"Белый", "Крем", "Мята", "Небо", "Лаванда", "Роза", "Песок"}
                            : new String[]{"Чёрный", "Графит", "Ночь", "Лес", "Слива", "Вино", "Кофе"},
                    light
                            ? new String[]{"default", "cream", "mint", "sky", "lavender", "rose", "sand"}
                            : new String[]{"default", "graphite", "midnight", "forest", "plum", "wine", "coffee"},
                    "default");
            addToggle("Белая днём, тёмная вечером", "Тема меняется автоматически.", "themeByTime", false);
            if (host.settingBoolean("themeByTime", false)) {
                addHourChoice("Светлая тема с", "dayFrom", 420, true);
                addHourChoice("Светлая тема до", "dayTo", 1200, true);
            }
            addChoice("Акцент", "accent",
                    new String[]{"Белый", "Голубой", "Зелёный", "Сиреневый", "Оранжевый", "Красный", "Розовый"},
                    new String[]{"white", "blue", "green", "purple", "orange", "red", "pink"}, "white");
            addToggle("Акцент из обложки", "Цвет плеера и полосок берётся из обложки.", "coverColors", true);
            addToggle("Размытая обложка на фоне", "Если обложка доступна.", "coverBackdrop", false);
            addChoice("Шрифт интерфейса", "uiFont",
                    new String[]{"Системный", "Узкий", "С засечками", "Моноширинный"},
                    new String[]{"system", "condensed", "serif", "mono"}, "system");
        } else if ("clock".equals(page)) {
            addChoice("Цвет часов", "clockColor",
                    new String[]{"Как текст", "Как акцент", "Белый", "Голубой", "Зелёный", "Сиреневый", "Золотой", "Красный"},
                    new String[]{"ink", "accent", "white", "blue", "green", "purple", "gold", "red"}, "ink");
            addChoice("Шрифт", "clockFont",
                    new String[]{"Системный", "Узкий", "С засечками", "Моноширинный", "Рукописный"},
                    new String[]{"system", "condensed", "serif", "mono", "hand"}, "system");
            addChoice("Толщина", "clockWeight",
                    new String[]{"Тонкие", "Обычные", "Жирные"},
                    new String[]{"thin", "regular", "bold"}, "thin");
            addChoice("Размер часов", "clockSize",
                    new String[]{"S", "M", "L"}, new String[]{"s", "m", "l"}, "m");
            addToggle("24 часа", "Иначе будет 12-часовой формат.", "use24h", true);
            addToggle("Секунды", "", "seconds", false);
            addToggle("Показывать дату", "", "showDate", true);
            addToggle("Что сейчас открыто на ПК", "Показывать приложение и окно под датой.", "showActivity", true);
        } else if ("player".equals(page)) {
            addPlayerSources();
            addToggle("Показывать без музыки", "", "playerAlways", false);
            addToggle("Обложка", "", "showCover", true);
            addToggle("Полоса времени", "", "showProgress", true);
            addToggle("Громкость ПК", "", "showVolume", true);
            addToggle("Полоски у названия", "Анимация, пока играет музыка.", "nowPlaying", true);
            addToggle("Пульс обложки", "Обложка слегка увеличивается во время воспроизведения.", "pulse", false);
            addToggle("Жесты плеера", "Свайпы: трек влево/вправо, громкость вверх/вниз; двойное касание — пауза.",
                    "gestures", true);
        } else if ("tiles".equals(page)) {
            addText("Выбери показатели для нижней полосы. Стрелками можно изменить порядок.");
            addText("Все выбранные плитки видны сразу; максимум — две строки.");
            for (String key : hostTiles()) addTile(key);
            addDiskChoice();
        } else if ("alerts".equals(page)) {
            addToggle("Подсвечивать и сообщать", "", "alerts", true);
            if (host.settingBoolean("alerts", true)) {
                addIntegerChoice("Порог CPU", "limitCPU", 90, percentOptions(50, 100, 5));
                addIntegerChoice("Порог GPU", "limitGPU", 90, percentOptions(50, 100, 5));
                addIntegerChoice("Порог RAM", "limitRAM", 90, percentOptions(50, 100, 5));
                addIntegerChoice("Порог VRAM", "limitVRAM", 95, percentOptions(50, 100, 5));
                addIntegerChoice("Свободно на диске", "limitDISK", 10, percentOptions(5, 50, 5));
                addIntegerChoice("Батарея ПК", "limitBATTERY", 20, percentOptions(5, 50, 5));
            }
            addToggle("Сообщать при потере связи", "", "alertOffline", true);
            addToggle("Системные уведомления", "Показывать предупреждения в шторке.", "notify", false);
        } else if ("screen".equals(page)) {
            addToggle("Защита от выгорания", "Экран смещается на несколько точек каждые 2 минуты.", "burnIn", true);
            addToggle("Без связи — только часы", "", "offlineClock", true);
            addToggle("Приглушать экран ночью", "Яркость окна приложения снижается по расписанию.", "night", false);
            if (host.settingBoolean("night", false)) {
                addIntegerChoice("Начало ночи", "nightStart", 23, hourOptions());
                addIntegerChoice("Конец ночи", "nightEnd", 7, hourOptions());
            }
            addChoice("Частота анимаций", "frameRate",
                    new String[]{"Экономно", "Плавно"}, new String[]{"eco", "smooth"}, "smooth");
            addChoice("Облегчённый режим", "lite",
                    new String[]{"Авто", "Включён", "Выключен"}, new String[]{"auto", "on", "off"}, "auto");
            addChoice("Обновление показателей", "interval",
                    new String[]{"1 сек", "1,5 сек", "3 сек", "5 сек", "10 сек"},
                    new String[]{"1.0", "1.5", "3.0", "5.0", "10.0"}, "1.5");
        } else if ("background".equals(page)) {
            addToggle("Работать в фоне", "Уведомление в шторке; при свёрнутом приложении связь с ПК и плеер.",
                    "background", true);
            addToggle("Открывать после разблокировки", "Действует, пока включена работа в фоне.",
                    "openOnUnlock", false, host.settingBoolean("background", true));
        } else if ("updates".equals(page)) {
            addText(host.updateStatus());
            addToggle("Автопроверка обновлений", "Раз в 12 часов при открытии приложения; установка по согласию.",
                    "autoUpdate", false);
            Button check = button("Проверить сейчас");
            check.setOnClickListener(v -> host.checkForUpdates(true));
            content.addView(check, buttonParams());
        } else if ("pcs".equals(page)) {
            addComputers();
        }
        return content;
    }

    private String pageTitle(String page) {
        if ("look".equals(page)) return "Оформление";
        if ("clock".equals(page)) return "Часы";
        if ("player".equals(page)) return "Плеер";
        if ("tiles".equals(page)) return "Плитки";
        if ("alerts".equals(page)) return "Предупреждения";
        if ("screen".equals(page)) return "Экран";
        if ("background".equals(page)) return "Работа в фоне";
        if ("updates".equals(page)) return "Обновления";
        return "Компьютеры";
    }

    private void addPlayerSources() {
        JSONArray players = host.availablePlayers();
        if (players == null || players.length() == 0) {
            addText("Выбор источника появится, когда ПК пришлёт список плееров.");
            return;
        }
        String[] labels = new String[players.length() + 1];
        String[] ids = new String[players.length() + 1];
        labels[0] = "Автоматически";
        ids[0] = "";
        for (int i = 0; i < players.length(); i++) {
            JSONObject player = players.optJSONObject(i);
            if (player == null) {
                labels[i + 1] = "Плеер";
                ids[i + 1] = "";
                continue;
            }
            String source = player.optString("source", "Плеер");
            String title = player.optString("title");
            labels[i + 1] = title.isEmpty() ? source : source + " — " + title;
            ids[i + 1] = player.optString("id");
        }
        String selected = host.selectedSource();
        int checked = 0;
        for (int i = 1; i < ids.length; i++) if (ids[i].equals(selected)) checked = i;
        final int selectedIndex = checked;
        LinearLayout item = card();
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = label("Источник музыки", 14, titleColor());
        name.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        item.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        Button choose = button(labels[selectedIndex]);
        item.addView(choose, new LinearLayout.LayoutParams(-2, host.dp(34)));
        content.addView(item, cardParams());
        choose.setOnClickListener(v -> new AlertDialog.Builder(activity).setTitle("Источник музыки")
                .setSingleChoiceItems(labels, selectedIndex, (dialog, which) -> {
                    dialog.dismiss();
                    host.chooseSource(ids[which]);
                    host.showSettingsPage("player");
                }).setNegativeButton("Отмена", null).show());
    }

    private void addComputers() {
        List<LegacyPairingStore.PairedPc> pcs = host.pairedComputers();
        if (pcs.isEmpty()) addText("Подключённых компьютеров пока нет.");
        String active = host.activeComputerId();
        for (LegacyPairingStore.PairedPc pc : pcs) {
            LinearLayout item = card();
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout text = new LinearLayout(activity);
            text.setOrientation(LinearLayout.VERTICAL);
            text.addView(label(pc.name, 14, titleColor()), new LinearLayout.LayoutParams(-1, -2));
            text.addView(label(pc.host + ":" + pc.port, 11, secondaryColor()),
                    new LinearLayout.LayoutParams(-1, -2));
            item.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
            Button choose = button(pc.id.equals(active) ? "Активен" : "Выбрать");
            choose.setEnabled(!pc.id.equals(active));
            item.addView(choose, new LinearLayout.LayoutParams(-2, host.dp(34)));
            Button forget = button("Забыть");
            item.addView(forget, new LinearLayout.LayoutParams(-2, host.dp(34)));
            content.addView(item, cardParams());
            choose.setOnClickListener(v -> host.activateComputer(pc.id));
            forget.setOnClickListener(v -> new AlertDialog.Builder(activity)
                    .setMessage("Удалить " + pc.name + " из списка подключённых ПК?")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Забыть", (dialog, which) -> host.forgetComputer(pc.id)).show());
        }
        Button add = button("Добавить компьютер");
        content.addView(add, buttonParams());
        add.setOnClickListener(v -> host.startPairing());
    }

    private void addHourChoice(String title, String key, int fallback, boolean minutes) {
        int count = 24;
        String[] labels = new String[count];
        int[] values = new int[count];
        for (int i = 0; i < count; i++) {
            values[i] = minutes ? i * 60 : i;
            labels[i] = String.format(java.util.Locale.US, "%02d:00", i);
        }
        addIntegerChoice(title, key, fallback, values, labels);
    }

    private int[] hourOptions() {
        int[] values = new int[24];
        for (int i = 0; i < values.length; i++) values[i] = i;
        return values;
    }

    private int[] percentOptions(int from, int to, int step) {
        int[] values = new int[(to - from) / step + 1];
        for (int i = 0; i < values.length; i++) values[i] = from + i * step;
        return values;
    }

    private void addIntegerChoice(String title, String key, int fallback, int[] values) {
        String[] labels = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            labels[i] = key.startsWith("limit") ? values[i] + "%"
                    : String.format(java.util.Locale.US, "%02d:00", values[i]);
        }
        addIntegerChoice(title, key, fallback, values, labels);
    }

    private void addIntegerChoice(String title, String key, int fallback, int[] values, String[] labels) {
        int current = host.displaySettings().optInt(key, fallback);
        int selected = 0;
        for (int i = 0; i < values.length; i++) if (values[i] == current) selected = i;
        final int selectedIndex = selected;
        LinearLayout item = card();
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = label(title, 14, titleColor());
        name.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        item.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        Button choose = button(labels[selectedIndex]);
        item.addView(choose, new LinearLayout.LayoutParams(-2, host.dp(34)));
        content.addView(item, cardParams());
        choose.setOnClickListener(v -> new AlertDialog.Builder(activity).setTitle(title)
                .setSingleChoiceItems(labels, selectedIndex, (dialog, which) -> {
                    dialog.dismiss();
                    host.setDisplaySetting(key, values[which]);
                }).setNegativeButton("Отмена", null).show());
    }

    private void addPageLink(String title, String subtitle, String page) {
        LinearLayout item = card();
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        addHeading(text, title, 14);
        addText(text, subtitle);
        item.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        TextView arrow = label("›", 23, host.settingsAccentColor());
        item.addView(arrow, new LinearLayout.LayoutParams(host.dp(24), -2));
        content.addView(item, cardParams());
        item.setClickable(true);
        item.setOnClickListener(v -> host.showSettingsPage(page));
    }

    private void addChoice(String title, String key, String[] labels, String[] values, String fallback) {
        LinearLayout item = card();
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = label(title, 14, titleColor());
        name.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        item.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        JSONObject settings = host.displaySettings();
        Object saved = settings == null ? null : settings.opt(key);
        String current = saved == null ? fallback : String.valueOf(saved);
        int selected = 0;
        for (int i = 0; i < values.length; i++) if (values[i].equals(current)) selected = i;
        Button choose = button(labels[selected]);
        item.addView(choose, new LinearLayout.LayoutParams(-2, host.dp(34)));
        content.addView(item, cardParams());
        int checked = selected;
        choose.setOnClickListener(v -> new AlertDialog.Builder(activity).setTitle(title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    host.setDisplaySetting(key, values[which]);
                }).setNegativeButton("Отмена", null).show());
    }

    private void addToggle(String title, String subtitle, String key, boolean fallback) {
        addToggle(title, subtitle, key, fallback, true);
    }

    private void addToggle(String title, String subtitle, String key, boolean fallback, boolean enabled) {
        LinearLayout item = card();
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        text.addView(label(title, 14, titleColor()), new LinearLayout.LayoutParams(-1, -2));
        if (!subtitle.isEmpty()) text.addView(label(subtitle, 13, secondaryColor()),
                new LinearLayout.LayoutParams(-1, -2));
        item.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        Switch toggle = new Switch(activity);
        toggle.setChecked(host.settingBoolean(key, fallback));
        toggle.setEnabled(enabled);
        item.addView(toggle, new LinearLayout.LayoutParams(-2, -2));
        content.addView(item, cardParams());
        toggle.setOnCheckedChangeListener((button, checked) -> host.setDisplaySetting(key, checked));
        item.setOnClickListener(v -> {
            if (toggle.isEnabled()) toggle.setChecked(!toggle.isChecked());
        });
    }

    private void addTile(String key) {
        JSONArray selected = host.displaySettings().optJSONArray("tiles");
        boolean enabled = selected == null ? isDefaultTile(key) : contains(selected, key);
        LinearLayout item = card();
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = label(tileTitle(key), 15, titleColor());
        name.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        item.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        Button up = button("↑"), down = button("↓");
        item.addView(up, new LinearLayout.LayoutParams(host.dp(34), host.dp(34)));
        item.addView(down, new LinearLayout.LayoutParams(host.dp(34), host.dp(34)));
        Switch toggle = new Switch(activity);
        toggle.setChecked(enabled);
        item.addView(toggle, new LinearLayout.LayoutParams(-2, -2));
        content.addView(item, cardParams());
        up.setOnClickListener(v -> host.moveTile(key, -1));
        down.setOnClickListener(v -> host.moveTile(key, 1));
        toggle.setOnCheckedChangeListener((button, checked) ->
                host.setDisplaySetting("tile_" + key, checked));
    }

    private void addDiskChoice() {
        JSONArray disks = host.availableDisks();
        String[] labels = new String[(disks == null ? 0 : disks.length()) + 1];
        String[] ids = new String[labels.length];
        labels[0] = "Автоматически";
        ids[0] = "";
        for (int i = 0; disks != null && i < disks.length(); i++) {
            JSONObject disk = disks.optJSONObject(i);
            String name = disk == null ? "" : disk.optString("name");
            String label = disk == null ? "" : disk.optString("label");
            ids[i + 1] = name.length() > 0 ? name : label;
            labels[i + 1] = label.length() > 0 ? label : (name.length() > 0 ? name : "Диск");
        }
        String selected = host.displaySettings().optString("disk", "");
        int selectedIndex = 0;
        for (int i = 1; i < ids.length; i++) if (selected.equals(ids[i])) selectedIndex = i;
        final int checked = selectedIndex;
        LinearLayout item = card();
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = label("Диск для плитки", 14, titleColor());
        name.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        item.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        Button choose = button(labels[checked]);
        item.addView(choose, new LinearLayout.LayoutParams(-2, host.dp(34)));
        content.addView(item, cardParams());
        choose.setOnClickListener(v -> new AlertDialog.Builder(activity).setTitle("Диск")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    host.setDisplaySetting("disk", ids[which]);
                }).setNegativeButton("Отмена", null).show());
    }

    private String[] hostTiles() {
        JSONArray order = host.displaySettings().optJSONArray("tileOrder");
        String[] defaults = {"CPU", "GPU", "RAM", "NET", "DISK", "VRAM", "CORES", "VOLUME"};
        if (order == null) return defaults;
        String[] result = new String[order.length()];
        for (int i = 0; i < order.length(); i++) result[i] = order.optString(i);
        return result;
    }

    private boolean isDefaultTile(String key) {
        return "CPU".equals(key) || "GPU".equals(key) || "RAM".equals(key)
                || "NET".equals(key) || "DISK".equals(key);
    }

    private boolean contains(JSONArray array, String value) {
        for (int i = 0; i < array.length(); i++) if (value.equals(array.optString(i))) return true;
        return false;
    }

    private String tileTitle(String key) {
        if ("CPU".equals(key)) return "Процессор";
        if ("GPU".equals(key)) return "Видеокарта";
        if ("RAM".equals(key)) return "Память";
        if ("NET".equals(key)) return "Сеть";
        if ("DISK".equals(key)) return "Диск";
        if ("VRAM".equals(key)) return "Видеопамять";
        if ("CORES".equals(key)) return "Ядра процессора";
        return "Громкость ПК";
    }

    private void addHeading(String text, int size) { addHeading(content, text, size); }

    private void addHeading(LinearLayout parent, String text, int size) {
        TextView view = label(text, size, titleColor());
        view.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        parent.addView(view, new LinearLayout.LayoutParams(-1, host.dp(42)));
    }

    private void addText(String text) { addText(content, text); }

    private void addText(LinearLayout parent, String text) {
        TextView view = label(text, 14, secondaryColor());
        view.setTypeface(android.graphics.Typeface.DEFAULT);
        view.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        parent.addView(view, new LinearLayout.LayoutParams(-1, -2));
    }

    private TextView label(String text, float size, int color) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(android.graphics.Typeface.create(host.uiFont(), android.graphics.Typeface.NORMAL));
        return view;
    }

    private Button button(String text) {
        Button button = new Button(activity);
        button.setText(text);
        button.setTextColor(titleColor());
        button.setTextSize(12);
        button.setAllCaps(false);
        button.setMinHeight(host.dp(34));
        button.setMinWidth(host.dp(52));
        button.setPadding(host.dp(8), 0, host.dp(8), 0);
        button.setBackground(rounded(host.settingsControlColor(), host.dp(8), host.settingsBorderColor()));
        button.setTextColor(host.settingsAccentColor());
        return button;
    }

    private LinearLayout card() {
        LinearLayout item = new LinearLayout(activity);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(host.dp(14), host.dp(10), host.dp(14), host.dp(10));
        item.setBackground(rounded(host.settingsSurfaceColor(), host.dp(10), host.settingsBorderColor()));
        return item;
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = host.dp(6);
        return params;
    }

    private LinearLayout.LayoutParams buttonParams() {
        return new LinearLayout.LayoutParams(-1, host.dp(36));
    }

    private GradientDrawable rounded(int fill, int radius, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(radius);
        drawable.setStroke(host.dp(1), stroke);
        return drawable;
    }

    private int titleColor() { return host.settingsTextColor(); }
    private int secondaryColor() { return host.settingsSecondaryColor(); }
}
