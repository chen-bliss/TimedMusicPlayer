import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONObject;

/**
 * Simple zh / en message catalog. Preference: {@code auto} (follow OS), {@code zh}, {@code en}.
 */
public final class I18n {
    public static final String AUTO = "auto";
    public static final String ZH = "zh";
    public static final String EN = "en";

    private static String preference = AUTO; // stored value
    private static String active = ZH;       // resolved language

    private static final Map<String, String> ZH_MAP = new HashMap<>();
    private static final Map<String, String> EN_MAP = new HashMap<>();

    static {
        // Language selector
        put("lang.label", "界面语言", "Language");
        put("lang.auto", "跟随系统", "Follow system");
        put("lang.zh", "中文", "Chinese");
        put("lang.en", "English", "English");

        // Tabs / window
        put("app.title", "定时音乐播放器", "Timed Music Player");
        put("tab.local", "本地音乐", "Local Music");
        put("tab.stream", "流媒体", "Streams");
        put("tab.control", "播放控制", "Playback");

        // Local
        put("btn.addFolder", "添加音乐文件夹", "Add music folder");
        put("btn.deleteFolder", "删除选中文件夹", "Remove selected folder");
        put("btn.rescan", "重新扫描", "Rescan");

        // Stream
        put("label.url", "地址:", "URL:");
        put("label.streamDuration", "时长(秒，0=默认60):", "Duration (sec, 0=default 60):");
        put("btn.addStream", "添加流媒体", "Add stream");
        put("btn.deleteStream", "删除选中流媒体", "Remove selected stream");
        put("stream.item", "地址：%s  播放时长：%s", "URL: %s  Duration: %s");
        put("stream.defaultDuration", "默认60秒", "Default 60s");
        put("stream.seconds", "%s秒", "%ss");

        // Controls
        put("btn.play", "开始播放", "Play");
        put("btn.stop", "停止播放", "Stop");
        put("btn.pause", "暂停", "Pause");
        put("btn.resume", "继续", "Resume");
        put("btn.next", "下一首", "Next");
        put("btn.save", "保存设置", "Save settings");
        put("btn.schedule", "定时播放", "Schedule");
        put("btn.cancelSchedule", "取消定时", "Cancel schedule");
        put("chk.shuffle", "随机播放", "Shuffle");
        put("chk.fadeOut", "淡出停止", "Fade out");
        put("chk.weekdays", "仅工作日定时", "Weekdays only");
        put("chk.autostart", "开机自启（%s）", "Autostart (%s)");
        put("chk.autostartUnsupported", "当前系统暂不支持自动开机启动配置",
                "Autostart setup is not supported on this system");
        put("chk.preventSleep", "强制不关机（可熄屏）", "Stay awake (screen may sleep)");
        put("tip.preventSleep", "阻止自动睡眠/休眠，屏幕仍可关闭；退出应用后恢复原电源选项",
                "Blocks auto sleep/hibernate; display may turn off; restores power settings on exit");
        put("label.totalDuration", "本地音乐总时长(秒):", "Local total duration (sec):");
        put("label.volume", "音量:", "Volume:");
        put("status.ready", "就绪", "Ready");
        put("status.stopped", "已停止", "Stopped");
        put("status.ended", "播放结束", "Playback ended");
        put("status.schedule", "定时: %s", "Schedule: %s");
        put("status.scheduleStayAwake", "定时: %s | 强制不关机", "Schedule: %s | Stay awake");
        put("status.playing", "正在播放: %s", "Playing: %s");
        put("status.playingStream", "正在播放流媒体", "Playing stream");
        put("status.paused", "已暂停: %s", "Paused: %s");
        put("countdown", "倒计时: %02d:%02d", "Countdown: %02d:%02d");
        put("countdown.empty", "倒计时: --", "Countdown: --");

        // Tray
        put("tray.show", "显示窗口", "Show window");
        put("tray.hide", "隐藏到托盘", "Hide to tray");
        put("tray.play", "开始播放", "Play");
        put("tray.pause", "暂停/继续", "Pause / Resume");
        put("tray.next", "下一首", "Next");
        put("tray.stop", "停止播放", "Stop");
        put("tray.exit", "退出", "Exit");
        put("tray.tooltip", "定时音乐播放器 v%s", "Timed Music Player v%s");
        put("tray.running", "Timed Music Player 仍在后台运行", "Timed Music Player is still running in the background");
        put("notify.scheduleStarted", "定时播放已开始", "Scheduled playback started");
        put("notify.dailyScheduleStarted", "每日定时播放已开始", "Daily scheduled playback started");
        put("notify.autostartReady", "开机自启完成，定时任务已就绪", "Autostart complete; schedule is ready");
        put("notify.catchUp", "正在补播错过的定时音乐", "Playing missed scheduled music now");

        // Dialogs
        put("dlg.invalidDuration", "请输入正确的播放时长", "Please enter a valid duration");
        put("dlg.needMedia", "请先添加音乐文件或流媒体配置！", "Please add music folders or streams first!");
        put("dlg.invalidTotalDuration", "请填写正确的总时长数字，默认使用 60 秒",
                "Invalid total duration; using 60 seconds");
        put("dlg.schedule.prompt", "请输入定时播放时间（24小时制, 格式HH:mm）:",
                "Enter daily schedule time (24h, HH:mm):");
        put("dlg.schedule.badFormat", "请输入正确时间格式，如08:25", "Invalid time format, e.g. 08:25");
        put("dlg.schedule.badTime", "无效时间: %s", "Invalid time: %s");
        put("dlg.preventSleep.title", "强制不关机", "Stay awake");
        put("dlg.preventSleep.needSchedule", "请先设置定时播放，再启用强制不关机。",
                "Please set a schedule before enabling stay awake.");
        put("dlg.preventSleep.offer",
                "已设置定时播放 %s。\n\n是否启用「强制不关机」？\n\n· 启用后：阻止电脑自动睡眠/休眠/待机关机，保证到点可播放\n· 屏幕仍可正常关闭熄屏，不影响省电熄屏\n· 您手动退出本应用时，会自动恢复原来的电源选项",
                "Schedule set for %s.\n\nEnable stay awake?\n\n· Blocks automatic sleep/hibernate so playback can start on time\n· The screen may still turn off normally\n· Exiting the app restores your previous power settings");
        put("dlg.preventSleep.enabled",
                "已启用强制不关机。\n屏幕可以照常关闭；退出本应用后会恢复原先电源选项。",
                "Stay awake enabled.\nThe screen may still turn off; exiting restores previous power settings.");
        put("dlg.preventSleep.failed", "启用强制不关机失败：\n%s", "Failed to enable stay awake:\n%s");
        put("dlg.preventSleep.restored", "已恢复您原来的电源选项（睡眠/休眠设置）。",
                "Previous power settings (sleep/hibernate) have been restored.");
        put("dlg.autostart.title", "开机自启", "Autostart");
        put("dlg.autostart.enabled",
                "开机自启已开启。\n请再设置“定时播放”时间，关机重启后才会到点自动播放。\n若开机时已过设定时间但在 2 小时内，也会自动补播一次。",
                "Autostart enabled.\nAlso set a schedule time so playback can start after reboot.\nIf boot is within 2 hours after the scheduled time, a catch-up play will run.");
        put("dlg.autostart.failed", "设置开机自启失败:\n%s", "Failed to set autostart:\n%s");
        put("dlg.exit.title", "定时播放仍在生效", "Schedule still active");
        put("dlg.exit.body",
                "当前仍有定时播放任务：%s。\n退出后，本次运行中的定时器将停止；若已开启开机自启，下次登录仍可恢复定时。%s\n\n确定要退出 Timed Music Player 吗？",
                "A schedule is still active: %s.\nTimers in this session will stop; with autostart enabled, the schedule can restore on next login.%s\n\nQuit Timed Music Player?");
        put("dlg.exit.keepAwakeNote",
                "\n当前已启用「强制不关机」，退出后将恢复您原来的电源选项（屏幕关闭设置不受影响）。",
                "\nStay awake is on; quitting will restore your previous power settings (display timeout unchanged).");
        put("dlg.exit.scheduledPlaceholder", "（已配置定时）", "(schedule configured)");

        // Logs / misc short messages used in UI feedback
        put("log.trayReady", "系统托盘图标已就绪（%s）", "System tray ready (%s)");
        put("log.trayUnsupported", "当前环境不支持系统托盘（无图形桌面或策略限制）",
                "System tray is not supported in this environment");
        put("log.trayFailed", "系统托盘初始化失败: %s", "Failed to init system tray: %s");
        put("log.hiddenToTray", "窗口已隐藏，程序常驻托盘。可从托盘图标打开或退出。",
                "Window hidden; app stays in the tray. Use the tray icon to open or quit.");
        put("log.configSaved", "保存设置成功: %s", "Settings saved: %s");
        put("log.configSaveFailed", "保存设置失败: %s", "Failed to save settings: %s");
        put("log.configLoaded", "加载设置成功: %s", "Settings loaded: %s");
        put("log.configLoadFailed", "加载设置失败: %s", "Failed to load settings: %s");
        put("log.langChanged", "界面语言已切换为：%s", "UI language switched to: %s");
    }

    private I18n() {
    }

    private static void put(String key, String zh, String en) {
        ZH_MAP.put(key, zh);
        EN_MAP.put(key, en);
    }

    public static String getPreference() {
        return preference;
    }

    public static String getActiveLanguage() {
        return active;
    }

    public static void setPreference(String pref) {
        if (pref == null) {
            pref = AUTO;
        }
        pref = pref.toLowerCase(Locale.ROOT);
        if (!AUTO.equals(pref) && !ZH.equals(pref) && !EN.equals(pref)) {
            pref = AUTO;
        }
        preference = pref;
        resolveActive();
    }

    public static void resolveActive() {
        if (ZH.equals(preference)) {
            active = ZH;
        } else if (EN.equals(preference)) {
            active = EN;
        } else {
            String lang = Locale.getDefault().getLanguage();
            active = lang != null && lang.toLowerCase(Locale.ROOT).startsWith("zh") ? ZH : EN;
        }
    }

    public static boolean isChinese() {
        return ZH.equals(active);
    }

    public static String t(String key) {
        Map<String, String> map = isChinese() ? ZH_MAP : EN_MAP;
        String value = map.get(key);
        if (value != null) {
            return value;
        }
        String fallback = ZH_MAP.getOrDefault(key, EN_MAP.getOrDefault(key, key));
        return fallback;
    }

    public static String t(String key, Object... args) {
        return String.format(Locale.ROOT, t(key), args);
    }

    /** Peek uiLanguage from config.json before UI construction. */
    public static void loadPreferenceFromConfig(File configFile) {
        preference = AUTO;
        try {
            if (configFile != null && configFile.isFile()) {
                String content = new String(Files.readAllBytes(configFile.toPath()), StandardCharsets.UTF_8);
                JSONObject root = new JSONObject(content);
                setPreference(root.optString("uiLanguage", AUTO));
                return;
            }
        } catch (Exception ignored) {
        }
        resolveActive();
    }

    public static String preferenceLabel(String pref) {
        if (ZH.equals(pref)) {
            return t("lang.zh");
        }
        if (EN.equals(pref)) {
            return t("lang.en");
        }
        return t("lang.auto");
    }
}
