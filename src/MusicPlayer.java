import java.awt.AWTException;
import java.awt.BorderLayout;
import java.awt.EventQueue;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.io.File;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import org.jaudiotagger.audio.AudioFile;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.audio.AudioHeader;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Timed Music Player — local folders + streams with daily scheduling.
 * Version 2.2.0
 */
@SuppressWarnings("serial")
public class MusicPlayer extends JFrame {
    private static final long serialVersionUID = 4L;
    public static final String APP_VERSION = "2.2.0";
    private static final String CONFIG_FILE = "config.json";
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    /** After reboot, catch up a missed schedule within this window. */
    private static final int MISSED_SCHEDULE_GRACE_MINUTES = 120;

    private final List<File> musicFiles = new ArrayList<>();
    private final List<File> musicFolders = new ArrayList<>();
    private final List<StreamConfig> streamConfigs = new ArrayList<>();

    private DefaultListModel<String> streamListModel;
    private DefaultListModel<String> folderListModel;
    private JTextArea consoleText;
    private JLabel statusLabel;
    private JLabel countdownLabel;

    private boolean isShuffle = false;
    private boolean fadeOutEnabled = true;
    private boolean weekdaysOnly = false;
    private boolean autostartEnabled = false;
    private boolean preventSleep = false;
    private boolean launchMinimized = false;
    private boolean suppressKeepAwakePrompt;
    private int totalMusicDuration = 60;
    private float volume = 0.8f;
    private String scheduleTime = "";

    private Iterator<Object> playbackIterator;
    private Timer playTimer;
    private Timer schedulerTimer;
    private Timer dailyTimer;
    private Timer countdownTimer;
    private int remainingSeconds;
    private volatile AudioPlayer currentPlayer;

    private JTextField streamUrlField;
    private JTextField streamDurationField;
    private JTextField playDurationField;
    private JCheckBox shuffleCheckBox;
    private JCheckBox fadeOutCheckBox;
    private JCheckBox weekdaysOnlyCheckBox;
    private JCheckBox autostartCheckBox;
    private JCheckBox preventSleepCheckBox;
    private JSlider volumeSlider;
    private JButton playButton;
    private JButton stopButton;
    private JButton pauseButton;
    private JButton skipButton;

    private boolean streamListAllPlayed;
    private long totalPlayedTime;
    private boolean isPlayingStream;
    private boolean scheduleActive;
    private String nowPlaying = "";
    private TrayIcon trayIcon;

    public MusicPlayer() {
        setTitle("Timed Music Player v" + APP_VERSION);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
        setSize(760, 560);
        setIconImages(IconAssets.getAppIcons());
        initUI();
        setupWindowCloseHandler();
        setupSystemTray();
        Runtime.getRuntime().addShutdownHook(new Thread(SystemKeepAwake::disableQuietly, "restore-power"));
    }

    private void initUI() {
        JTabbedPane tabbedPane = new JTabbedPane();

        // ---- Local music ----
        JPanel musicPanel = new JPanel(new BorderLayout(6, 6));
        JPanel topPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JButton addFolderButton = new JButton("添加音乐文件夹");
        JButton deleteFolderButton = new JButton("删除选中文件夹");
        JButton rescanButton = new JButton("重新扫描");
        topPanel.add(addFolderButton);
        topPanel.add(deleteFolderButton);
        topPanel.add(rescanButton);
        musicPanel.add(topPanel, BorderLayout.NORTH);

        folderListModel = new DefaultListModel<>();
        JList<String> folderList = new JList<>(folderListModel);
        folderList.setVisibleRowCount(8);
        musicPanel.add(new JScrollPane(folderList), BorderLayout.CENTER);

        addFolderButton.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                File folder = chooser.getSelectedFile();
                if (!containsFolder(folder)) {
                    musicFolders.add(folder);
                    folderListModel.addElement(folder.getAbsolutePath());
                    scanMusicFiles(folder);
                    consoleLog("添加文件夹: " + folder.getAbsolutePath());
                    consoleLog("当前音乐文件数: " + musicFiles.size());
                } else {
                    consoleLog("文件夹已存在: " + folder.getAbsolutePath());
                }
            }
        });

        deleteFolderButton.addActionListener(e -> {
            int selectedIndex = folderList.getSelectedIndex();
            if (selectedIndex < 0) {
                return;
            }
            String folderPath = folderListModel.getElementAt(selectedIndex);
            musicFolders.removeIf(f -> f.getAbsolutePath().equals(folderPath));
            folderListModel.remove(selectedIndex);
            rescanAllFolders();
            consoleLog("删除文件夹: " + folderPath);
            consoleLog("剩余音乐文件数量: " + musicFiles.size());
        });

        rescanButton.addActionListener(e -> {
            rescanAllFolders();
            consoleLog("重新扫描完成，音乐文件数量: " + musicFiles.size());
        });

        // ---- Streams ----
        JPanel streamPanel = new JPanel(new BorderLayout(6, 6));
        JPanel addStreamPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        streamUrlField = new JTextField(22);
        streamDurationField = new JTextField("0", 5);
        JButton addStreamButton = new JButton("添加流媒体");
        addStreamPanel.add(new JLabel("地址:"));
        addStreamPanel.add(streamUrlField);
        addStreamPanel.add(new JLabel("时长(秒，0=默认60):"));
        addStreamPanel.add(streamDurationField);
        addStreamPanel.add(addStreamButton);

        streamListModel = new DefaultListModel<>();
        JList<String> streamList = new JList<>(streamListModel);
        JButton deleteStreamButton = new JButton("删除选中流媒体");
        JPanel streamListPanel = new JPanel(new BorderLayout());
        streamListPanel.add(new JScrollPane(streamList), BorderLayout.CENTER);
        streamListPanel.add(deleteStreamButton, BorderLayout.SOUTH);
        streamPanel.add(addStreamPanel, BorderLayout.NORTH);
        streamPanel.add(streamListPanel, BorderLayout.CENTER);

        addStreamButton.addActionListener(e -> {
            String url = streamUrlField.getText().trim();
            int duration;
            try {
                duration = Integer.parseInt(streamDurationField.getText().trim());
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(this, "请输入正确的播放时长");
                return;
            }
            if (!url.isEmpty()) {
                addStreamConfig(url, duration);
                streamUrlField.setText("");
                streamDurationField.setText("0");
            }
        });

        deleteStreamButton.addActionListener(e -> {
            int selectedIndex = streamList.getSelectedIndex();
            if (selectedIndex >= 0) {
                streamConfigs.remove(selectedIndex);
                streamListModel.remove(selectedIndex);
                consoleLog("删除流媒体配置");
            }
        });

        // ---- Playback control ----
        JPanel controlPanel = new JPanel(new BorderLayout(6, 6));
        consoleText = new JTextArea(10, 48);
        consoleText.setEditable(false);
        consoleText.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane scrollPane = new JScrollPane(consoleText);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_ALWAYS);

        JPanel controlButtonPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        playButton = new JButton("开始播放");
        stopButton = new JButton("停止播放");
        pauseButton = new JButton("暂停");
        skipButton = new JButton("下一首");
        JButton saveConfigButton = new JButton("保存设置");
        JButton scheduleButton = new JButton("定时播放");
        JButton cancelScheduleButton = new JButton("取消定时");
        shuffleCheckBox = new JCheckBox("随机播放");
        fadeOutCheckBox = new JCheckBox("淡出停止", true);
        weekdaysOnlyCheckBox = new JCheckBox("仅工作日定时");
        autostartCheckBox = new JCheckBox(AutostartManager.describeSupport());
        autostartCheckBox.setEnabled(AutostartManager.isSupported());
        autostartCheckBox.setSelected(AutostartManager.isEnabled());
        preventSleepCheckBox = new JCheckBox("强制不关机（可熄屏）");
        preventSleepCheckBox.setToolTipText("阻止自动睡眠/休眠，屏幕仍可关闭；退出应用后恢复原电源选项");
        playDurationField = new JTextField(String.valueOf(totalMusicDuration), 5);
        volumeSlider = new JSlider(0, 100, Math.round(volume * 100));
        volumeSlider.setMajorTickSpacing(25);
        volumeSlider.setPaintTicks(true);

        controlButtonPanel.add(playButton);
        controlButtonPanel.add(pauseButton);
        controlButtonPanel.add(skipButton);
        controlButtonPanel.add(stopButton);
        controlButtonPanel.add(saveConfigButton);
        controlButtonPanel.add(scheduleButton);
        controlButtonPanel.add(cancelScheduleButton);
        controlButtonPanel.add(shuffleCheckBox);
        controlButtonPanel.add(fadeOutCheckBox);
        controlButtonPanel.add(weekdaysOnlyCheckBox);
        controlButtonPanel.add(autostartCheckBox);
        controlButtonPanel.add(preventSleepCheckBox);
        controlButtonPanel.add(new JLabel("本地音乐总时长(秒):"));
        controlButtonPanel.add(playDurationField);
        controlButtonPanel.add(new JLabel("音量:"));
        controlButtonPanel.add(volumeSlider);

        JPanel statusPanel = new JPanel(new BorderLayout());
        statusLabel = new JLabel("就绪");
        countdownLabel = new JLabel("倒计时: --");
        statusPanel.add(statusLabel, BorderLayout.WEST);
        statusPanel.add(countdownLabel, BorderLayout.EAST);

        JPanel south = new JPanel(new BorderLayout());
        south.add(controlButtonPanel, BorderLayout.CENTER);
        south.add(statusPanel, BorderLayout.SOUTH);

        controlPanel.add(scrollPane, BorderLayout.CENTER);
        controlPanel.add(south, BorderLayout.SOUTH);

        playButton.addActionListener(e -> startPlayback());
        stopButton.addActionListener(e -> stopPlayback());
        pauseButton.addActionListener(e -> togglePause());
        skipButton.addActionListener(e -> skipToNext());
        saveConfigButton.addActionListener(e -> saveConfig());
        scheduleButton.addActionListener(e -> promptAndSchedule());
        cancelScheduleButton.addActionListener(e -> cancelSchedule(true));
        autostartCheckBox.addActionListener(e -> applyAutostartPreference(autostartCheckBox.isSelected(), true));
        preventSleepCheckBox.addActionListener(e -> {
            if (preventSleepCheckBox.isSelected()) {
                if (!scheduleActive && (scheduleTime == null || scheduleTime.isEmpty())) {
                    preventSleepCheckBox.setSelected(false);
                    JOptionPane.showMessageDialog(this,
                            "请先设置定时播放，再启用强制不关机。",
                            "强制不关机",
                            JOptionPane.INFORMATION_MESSAGE);
                    return;
                }
                setPreventSleep(true, true);
            } else {
                setPreventSleep(false, true);
            }
        });
        volumeSlider.addChangeListener(e -> {
            volume = volumeSlider.getValue() / 100f;
            if (currentPlayer != null) {
                currentPlayer.setVolume(volume);
            }
        });

        tabbedPane.addTab("本地音乐", musicPanel);
        tabbedPane.addTab("流媒体", streamPanel);
        tabbedPane.addTab("播放控制", controlPanel);
        add(tabbedPane);
    }

    private void setupWindowCloseHandler() {
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                // Keep resident in tray whenever available (Windows taskbar corner / macOS menu bar)
                if (SystemTray.isSupported() && trayIcon != null) {
                    setVisible(false);
                    consoleLog("窗口已隐藏，程序常驻托盘。可从托盘图标打开或退出。");
                    notifyTray("Timed Music Player 仍在后台运行");
                    return;
                }
                exitApplication();
            }
        });
    }

    private void exitApplication() {
        if (scheduleActive || (scheduleTime != null && !scheduleTime.isEmpty())) {
            showMainWindow();
            String timeInfo = (scheduleTime == null || scheduleTime.isEmpty()) ? "（已配置定时）" : scheduleTime;
            String keepAwakeInfo = SystemKeepAwake.isActive()
                    ? "\n当前已启用「强制不关机」，退出后将恢复您原来的电源选项（屏幕关闭设置不受影响）。"
                    : "";
            int choice = JOptionPane.showConfirmDialog(
                    this,
                    "当前仍有定时播放任务：" + timeInfo + "。\n"
                            + "退出后，本次运行中的定时器将停止；若已开启开机自启，下次登录仍可恢复定时。"
                            + keepAwakeInfo + "\n\n确定要退出 Timed Music Player 吗？",
                    "定时播放仍在生效",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE);
            if (choice != JOptionPane.YES_OPTION) {
                consoleLog("已取消退出，定时任务继续运行");
                return;
            }
        }
        // Restore OS power policy now; keep user's preventSleep preference in config for next launch
        if (SystemKeepAwake.isActive()) {
            SystemKeepAwake.disable();
            consoleLog("退出前已恢复电源选项（强制不关机已解除）");
        }
        saveConfigQuietly();
        stopPlayback();
        cancelSchedule(false);
        removeTray();
        dispose();
        System.exit(0);
    }

    private void setupSystemTray() {
        if (!SystemTray.isSupported()) {
            consoleLog("当前环境不支持系统托盘（无图形桌面或策略限制）");
            return;
        }
        try {
            SystemTray tray = SystemTray.getSystemTray();
            Image image = IconAssets.getTrayIconImage();

            PopupMenu popup = new PopupMenu();
            MenuItem showItem = new MenuItem("显示窗口");
            MenuItem hideItem = new MenuItem("隐藏到托盘");
            MenuItem playItem = new MenuItem("开始播放");
            MenuItem pauseItem = new MenuItem("暂停/继续");
            MenuItem nextItem = new MenuItem("下一首");
            MenuItem stopItem = new MenuItem("停止播放");
            MenuItem exitItem = new MenuItem("退出");
            showItem.addActionListener(e -> SwingUtilities.invokeLater(this::showMainWindow));
            hideItem.addActionListener(e -> SwingUtilities.invokeLater(() -> setVisible(false)));
            playItem.addActionListener(e -> SwingUtilities.invokeLater(this::startPlayback));
            pauseItem.addActionListener(e -> SwingUtilities.invokeLater(this::togglePause));
            nextItem.addActionListener(e -> SwingUtilities.invokeLater(this::skipToNext));
            stopItem.addActionListener(e -> SwingUtilities.invokeLater(this::stopPlayback));
            exitItem.addActionListener(e -> SwingUtilities.invokeLater(this::exitApplication));
            popup.add(showItem);
            popup.add(hideItem);
            popup.addSeparator();
            popup.add(playItem);
            popup.add(pauseItem);
            popup.add(nextItem);
            popup.add(stopItem);
            popup.addSeparator();
            popup.add(exitItem);

            trayIcon = new TrayIcon(image, "Timed Music Player v" + APP_VERSION, popup);
            trayIcon.setImageAutoSize(true);
            trayIcon.addActionListener(e -> SwingUtilities.invokeLater(this::showMainWindow));
            tray.add(trayIcon);
            consoleLog("系统托盘图标已就绪（" + AppPaths.getOsFamily() + "）");
        } catch (AWTException ex) {
            consoleLog("系统托盘初始化失败: " + ex.getMessage());
        }
    }

    private void showMainWindow() {
        setVisible(true);
        setExtendedState(JFrame.NORMAL);
        toFront();
        requestFocus();
    }

    private void removeTray() {
        if (trayIcon != null && SystemTray.isSupported()) {
            SystemTray.getSystemTray().remove(trayIcon);
            trayIcon = null;
        }
    }

    private boolean containsFolder(File folder) {
        String path = folder.getAbsolutePath();
        for (File f : musicFolders) {
            if (f.getAbsolutePath().equals(path)) {
                return true;
            }
        }
        return false;
    }

    private void rescanAllFolders() {
        musicFiles.clear();
        for (File f : musicFolders) {
            if (f.exists() && f.isDirectory()) {
                scanMusicFiles(f);
            }
        }
    }

    private void promptAndSchedule() {
        String defaultTime = scheduleTime.isEmpty() ? "07:30" : scheduleTime;
        String timeStr = JOptionPane.showInputDialog(this,
                "请输入定时播放时间（24小时制, 格式HH:mm）:", defaultTime);
        if (timeStr == null) {
            return;
        }
        timeStr = timeStr.trim();
        if (!timeStr.matches("\\d{2}:\\d{2}")) {
            JOptionPane.showMessageDialog(this, "请输入正确时间格式，如08:25");
            return;
        }
        try {
            LocalTime.parse(timeStr, TIME_FMT);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "无效时间: " + timeStr);
            return;
        }
        String[] parts = timeStr.split(":");
        scheduleDailyPlayback(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), true);
    }

    private void scheduleDailyPlayback(int hour, int minute) {
        scheduleDailyPlayback(hour, minute, false);
    }

    private void scheduleDailyPlayback(int hour, int minute, boolean promptKeepAwake) {
        Calendar now = Calendar.getInstance();
        Calendar scheduledTime = (Calendar) now.clone();
        scheduledTime.set(Calendar.HOUR_OF_DAY, hour);
        scheduledTime.set(Calendar.MINUTE, minute);
        scheduledTime.set(Calendar.SECOND, 0);
        scheduledTime.set(Calendar.MILLISECOND, 0);

        if (!scheduledTime.after(now)) {
            scheduledTime.add(Calendar.DATE, 1);
        }

        long initialDelay = scheduledTime.getTimeInMillis() - now.getTimeInMillis();
        // Swing Timer uses int millis; clamp to Integer.MAX_VALUE (~24 days)
        int delayMs = (int) Math.min(initialDelay, Integer.MAX_VALUE);
        int periodMs = 24 * 60 * 60 * 1000;

        cancelSchedule(false);
        scheduleTime = String.format("%02d:%02d", hour, minute);
        scheduleActive = true;
        weekdaysOnly = weekdaysOnlyCheckBox.isSelected();
        playButton.setEnabled(false);
        consoleLog("已设置定时播放 " + scheduleTime
                + (weekdaysOnly ? "（仅工作日）" : "")
                + "，手动开始已禁用，仍可停止或取消定时");

        schedulerTimer = new Timer(delayMs, e -> {
            ((Timer) e.getSource()).stop();
            if (shouldRunScheduledPlayback()) {
                consoleLog("定时播放触发，开始播放");
                notifyTray("定时播放已开始");
                startPlayback();
            } else {
                consoleLog("今日为周末，跳过定时播放");
            }
            dailyTimer = new Timer(periodMs, ev -> {
                if (shouldRunScheduledPlayback()) {
                    consoleLog("每日定时播放触发，开始播放");
                    notifyTray("每日定时播放已开始");
                    startPlayback();
                } else {
                    consoleLog("今日为周末，跳过定时播放");
                }
            });
            dailyTimer.setRepeats(true);
            dailyTimer.start();
        });
        schedulerTimer.setRepeats(false);
        schedulerTimer.start();
        consoleLog("定时播放设置成功，将在 " + scheduledTime.getTime() + " 首次触发。");
        updateStatus("定时: " + scheduleTime
                + (SystemKeepAwake.isActive() ? " | 强制不关机" : ""));
        if (autostartCheckBox != null && autostartCheckBox.isSelected() && !AutostartManager.isEnabled()) {
            applyAutostartPreference(true, false);
        }
        if (promptKeepAwake && !suppressKeepAwakePrompt) {
            offerPreventSleepChoice();
        } else if (preventSleep) {
            setPreventSleep(true, false);
        }
        saveConfigQuietly();
    }

    private void offerPreventSleepChoice() {
        int choice = JOptionPane.showConfirmDialog(
                this,
                "已设置定时播放 " + scheduleTime + "。\n\n"
                        + "是否启用「强制不关机」？\n\n"
                        + "· 启用后：阻止电脑自动睡眠/休眠/待机关机，保证到点可播放\n"
                        + "· 屏幕仍可正常关闭熄屏，不影响省电熄屏\n"
                        + "· 您手动退出本应用时，会自动恢复原来的电源选项",
                "强制不关机",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE);
        if (choice == JOptionPane.YES_OPTION) {
            setPreventSleep(true, true);
        } else {
            setPreventSleep(false, false);
            consoleLog("未启用强制不关机：系统仍可能在定时前自动睡眠");
        }
    }

    private void setPreventSleep(boolean enabled, boolean interactive) {
        if (enabled) {
            boolean ok = SystemKeepAwake.enable("Timed Music Player 定时播放 " + scheduleTime);
            preventSleep = ok;
            if (preventSleepCheckBox != null) {
                preventSleepCheckBox.setSelected(ok);
            }
            if (ok) {
                consoleLog("已启用强制不关机：阻止自动睡眠，屏幕可正常熄屏");
                updateStatus("定时: " + scheduleTime + " | 强制不关机");
                if (interactive) {
                    JOptionPane.showMessageDialog(this,
                            "已启用强制不关机。\n屏幕可以照常关闭；退出本应用后会恢复原先电源选项。",
                            "强制不关机",
                            JOptionPane.INFORMATION_MESSAGE);
                }
            } else {
                consoleLog("启用强制不关机失败: " + SystemKeepAwake.getLastError());
                if (interactive) {
                    JOptionPane.showMessageDialog(this,
                            "启用强制不关机失败：\n" + SystemKeepAwake.getLastError(),
                            "强制不关机",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        } else {
            boolean wasActive = SystemKeepAwake.isActive();
            SystemKeepAwake.disable();
            preventSleep = false;
            if (preventSleepCheckBox != null) {
                preventSleepCheckBox.setSelected(false);
            }
            if (wasActive) {
                consoleLog("已关闭强制不关机，电源选项已恢复");
                if (interactive) {
                    JOptionPane.showMessageDialog(this,
                            "已恢复您原来的电源选项（睡眠/休眠设置）。",
                            "强制不关机",
                            JOptionPane.INFORMATION_MESSAGE);
                }
            }
            if (scheduleActive) {
                updateStatus("定时: " + scheduleTime);
            }
            String err = SystemKeepAwake.getLastError();
            if (err != null && !err.isEmpty()) {
                consoleLog(err);
            }
        }
        saveConfigQuietly();
    }

    private boolean shouldRunScheduledPlayback() {
        if (!weekdaysOnlyCheckBox.isSelected() && !weekdaysOnly) {
            return true;
        }
        int day = Calendar.getInstance().get(Calendar.DAY_OF_WEEK);
        return day != Calendar.SATURDAY && day != Calendar.SUNDAY;
    }

    private void cancelSchedule(boolean log) {
        if (schedulerTimer != null && schedulerTimer.isRunning()) {
            schedulerTimer.stop();
        }
        if (dailyTimer != null && dailyTimer.isRunning()) {
            dailyTimer.stop();
        }
        schedulerTimer = null;
        dailyTimer = null;
        boolean wasActive = scheduleActive;
        scheduleActive = false;
        playButton.setEnabled(true);
        stopButton.setEnabled(true);
        if (log && wasActive) {
            scheduleTime = "";
            setPreventSleep(false, false);
            consoleLog("定时播放已取消，手动播放控制已恢复");
            updateStatus("就绪");
            saveConfigQuietly();
        }
    }

    private void scanMusicFiles(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) {
                return;
            }
            for (File child : children) {
                scanMusicFiles(child);
            }
            return;
        }
        if (file.isFile() && isSupportedAudio(file.getName())) {
            musicFiles.add(file);
        }
    }

    private static boolean isSupportedAudio(String name) {
        String lower = name.toLowerCase();
        return lower.endsWith(".mp3")
                || lower.endsWith(".wav")
                || lower.endsWith(".aiff")
                || lower.endsWith(".aif")
                || lower.endsWith(".au")
                || lower.endsWith(".mid")
                || lower.endsWith(".midi");
    }

    private void addStreamConfig(String urlStr, int playDuration) {
        try {
            URI uri = URI.create(urlStr);
            if (uri.getScheme() == null) {
                throw new IllegalArgumentException("URL 缺少协议（http/https）");
            }
            URL url = uri.toURL();
            StreamConfig config = new StreamConfig(url.toString(), playDuration);
            streamConfigs.add(config);
            streamListModel.addElement("地址：" + urlStr + " 播放时长："
                    + (playDuration == 0 ? "默认60秒" : playDuration + "秒"));
            consoleLog("添加流媒体地址: " + urlStr);
        } catch (Exception e) {
            consoleLog("无效的URL: " + urlStr + " (" + e.getMessage() + ")");
        }
    }

    private List<Object> buildPlaybackList() {
        List<Object> musicPart = new ArrayList<>(musicFiles);
        if (isShuffle) {
            Collections.shuffle(musicPart);
        }
        List<Object> playbackList = new ArrayList<>(musicPart);
        playbackList.addAll(streamConfigs);
        return playbackList;
    }

    private void startPlayback() {
        if (musicFiles.isEmpty() && streamConfigs.isEmpty()) {
            JOptionPane.showMessageDialog(this, "请先添加音乐文件或流媒体配置！");
            return;
        }

        isShuffle = shuffleCheckBox.isSelected();
        fadeOutEnabled = fadeOutCheckBox.isSelected();
        try {
            totalMusicDuration = Integer.parseInt(playDurationField.getText().trim());
            if (totalMusicDuration < 0) {
                throw new NumberFormatException("negative");
            }
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "请填写正确的总时长数字，默认使用 60 秒");
            totalMusicDuration = 60;
            playDurationField.setText("60");
        }

        totalPlayedTime = 0;
        isPlayingStream = false;
        streamListAllPlayed = false;
        pauseButton.setText("暂停");

        List<Object> playList = buildPlaybackList();
        playbackIterator = playList.iterator();
        consoleLog("准备播放，本地音乐总时长：" + totalMusicDuration + " 秒，音量："
                + Math.round(volume * 100) + "%");
        playNext();
    }

    private void playNext() {
        stopCurrentPlayer(false);

        if (!isPlayingStream && totalPlayedTime >= totalMusicDuration && !streamConfigs.isEmpty()) {
            consoleLog("本地音乐总时长已到（" + totalPlayedTime + " 秒），开始播放流媒体...");
            playbackIterator = new ArrayList<Object>(streamConfigs).iterator();
            isPlayingStream = true;
            streamListAllPlayed = true;
        }

        if (playbackIterator == null || !playbackIterator.hasNext()) {
            consoleLog("播放列表结束。");
            updateStatus("播放结束");
            stopCountdown();
            nowPlaying = "";
            return;
        }

        Object item = playbackIterator.next();
        if (item instanceof File) {
            File musicFile = (File) item;
            int fileDuration = getFileDuration(musicFile);
            int remainingTime = totalMusicDuration - (int) totalPlayedTime;
            nowPlaying = musicFile.getName();
            consoleLog("播放本地音乐: " + nowPlaying);
            updateStatus("正在播放: " + nowPlaying);

            AudioPlayer player = new AudioPlayer();
            player.setVolume(volume);
            currentPlayer = player;
            Thread worker = new Thread(() -> {
                try {
                    player.play(musicFile.getAbsolutePath());
                } catch (Exception e) {
                    consoleLog("播放本地音乐错误: " + e.getMessage());
                    SwingUtilities.invokeLater(this::playNext);
                }
            }, "local-playback");
            worker.setDaemon(true);
            worker.start();

            if (!isPlayingStream && totalPlayedTime < totalMusicDuration) {
                if (totalPlayedTime + fileDuration > totalMusicDuration) {
                    consoleLog("此曲将在 " + remainingTime + " 秒后停止并切换到流媒体");
                    totalPlayedTime = totalMusicDuration;
                    startSegmentTimer(remainingTime, () -> {
                        stopCurrentPlayer(fadeOutEnabled);
                        isPlayingStream = true;
                        streamListAllPlayed = true;
                        playbackIterator = new ArrayList<Object>(streamConfigs).iterator();
                        playNext();
                    });
                } else {
                    totalPlayedTime += fileDuration;
                    startSegmentTimer(fileDuration, this::playNext);
                }
            }
        } else if (item instanceof StreamConfig) {
            StreamConfig stream = (StreamConfig) item;
            nowPlaying = stream.getUrl();
            consoleLog("播放流媒体: " + nowPlaying);
            updateStatus("正在播放流媒体");
            int duration = stream.getPlayDuration() == 0 ? 60 : stream.getPlayDuration();

            AudioPlayer player = new AudioPlayer();
            player.setVolume(volume);
            currentPlayer = player;
            Thread worker = new Thread(() -> {
                try {
                    URL url = URI.create(stream.getUrl()).toURL();
                    player.playUrl(url);
                } catch (Exception e) {
                    consoleLog("播放流媒体错误: " + e.getMessage());
                    SwingUtilities.invokeLater(this::playNext);
                }
            }, "stream-playback");
            worker.setDaemon(true);
            worker.start();
            startSegmentTimer(duration, this::playNext);
        }
    }

    private void stopCurrentPlayer(boolean fade) {
        AudioPlayer player = currentPlayer;
        currentPlayer = null;
        if (player == null) {
            return;
        }
        if (fade && fadeOutCheckBox.isSelected()) {
            player.fadeOutAndStop(800);
            consoleLog("淡出停止当前播放。");
        } else {
            player.stop();
            consoleLog("当前播放已停止。");
        }
    }

    private void startSegmentTimer(int seconds, Runnable callback) {
        if (playTimer != null && playTimer.isRunning()) {
            playTimer.stop();
        }
        pausedSegmentCallback = callback;
        remainingSeconds = Math.max(0, seconds);
        updateCountdown();
        if (countdownTimer != null && countdownTimer.isRunning()) {
            countdownTimer.stop();
        }
        countdownTimer = new Timer(1000, e -> {
            remainingSeconds--;
            updateCountdown();
            if (remainingSeconds <= 0) {
                ((Timer) e.getSource()).stop();
            }
        });
        countdownTimer.start();

        final int delaySec = Math.max(1, seconds);
        playTimer = new Timer(1000 * delaySec, e -> {
            playTimer.stop();
            stopCountdown();
            pausedSegmentCallback = null;
            stopCurrentPlayer(false);
            callback.run();
        });
        playTimer.setRepeats(false);
        playTimer.start();
    }

    private void stopCountdown() {
        if (countdownTimer != null && countdownTimer.isRunning()) {
            countdownTimer.stop();
        }
        remainingSeconds = 0;
        updateCountdown();
    }

    private void updateCountdown() {
        SwingUtilities.invokeLater(() -> {
            if (remainingSeconds > 0) {
                int m = remainingSeconds / 60;
                int s = remainingSeconds % 60;
                countdownLabel.setText(String.format("倒计时: %02d:%02d", m, s));
            } else {
                countdownLabel.setText("倒计时: --");
            }
        });
    }

    private Runnable pausedSegmentCallback;

    private void togglePause() {
        AudioPlayer player = currentPlayer;
        if (player == null) {
            return;
        }
        if (!player.supportsPause()) {
            consoleLog("当前音频格式（如 MP3）暂不支持暂停，请使用停止或下一首");
            return;
        }
        if (player.isPaused()) {
            player.resume();
            pauseButton.setText("暂停");
            // Recreate one-shot timer with remaining seconds (Swing Timer restart is not a pause)
            if (pausedSegmentCallback != null && remainingSeconds > 0) {
                startSegmentTimer(remainingSeconds, pausedSegmentCallback);
            }
            consoleLog("继续播放");
            updateStatus("正在播放: " + nowPlaying);
        } else if (player.isPlaying()) {
            player.pause();
            pauseButton.setText("继续");
            if (playTimer != null) {
                // Capture callback by wrapping: store remaining; callback kept in field below
                playTimer.stop();
            }
            if (countdownTimer != null) {
                countdownTimer.stop();
            }
            consoleLog("已暂停");
            updateStatus("已暂停: " + nowPlaying);
        }
    }

    private void skipToNext() {
        consoleLog("跳过到下一首");
        if (playTimer != null && playTimer.isRunning()) {
            playTimer.stop();
        }
        stopCountdown();
        playNext();
    }

    private void stopPlayback() {
        if (playTimer != null && playTimer.isRunning()) {
            playTimer.stop();
        }
        stopCountdown();
        pausedSegmentCallback = null;
        stopCurrentPlayer(fadeOutCheckBox.isSelected());
        totalPlayedTime = 0;
        isPlayingStream = false;
        streamListAllPlayed = false;
        nowPlaying = "";
        pauseButton.setText("暂停");
        // Keep schedule unless user cancels it explicitly; only restore play if no schedule
        if (!scheduleActive) {
            playButton.setEnabled(true);
        }
        updateStatus(scheduleActive ? "定时: " + scheduleTime : "已停止");
        consoleLog("播放已停止");
    }

    private void consoleLog(String message) {
        Runnable append = () -> {
            if (consoleText != null) {
                consoleText.append(message + "\n");
                consoleText.setCaretPosition(consoleText.getDocument().getLength());
            }
            System.out.println(message);
        };
        if (SwingUtilities.isEventDispatchThread()) {
            append.run();
        } else {
            SwingUtilities.invokeLater(append);
        }
    }

    private void updateStatus(String text) {
        SwingUtilities.invokeLater(() -> {
            if (statusLabel != null) {
                statusLabel.setText(text);
            }
        });
    }

    private void notifyTray(String message) {
        if (trayIcon != null) {
            trayIcon.displayMessage("Timed Music Player", message, TrayIcon.MessageType.INFO);
        }
    }

    private void saveConfigQuietly() {
        try {
            saveConfig();
        } catch (Exception ignored) {
        }
    }

    private void saveConfig() {
        try {
            isShuffle = shuffleCheckBox.isSelected();
            fadeOutEnabled = fadeOutCheckBox.isSelected();
            weekdaysOnly = weekdaysOnlyCheckBox.isSelected();
            volume = volumeSlider.getValue() / 100f;
            try {
                totalMusicDuration = Integer.parseInt(playDurationField.getText().trim());
            } catch (NumberFormatException ex) {
                consoleLog("总时长格式错误，使用当前值：" + totalMusicDuration);
            }

            JSONObject root = new JSONObject();
            JSONArray foldersArray = new JSONArray();
            for (File folder : musicFolders) {
                foldersArray.put(folder.getAbsolutePath());
            }
            root.put("musicFolders", foldersArray);

            JSONArray streamsArray = new JSONArray();
            for (StreamConfig config : streamConfigs) {
                JSONObject sObj = new JSONObject();
                sObj.put("url", config.getUrl());
                sObj.put("duration", config.getPlayDuration());
                streamsArray.put(sObj);
            }
            root.put("streamConfigs", streamsArray);
            root.put("isShuffle", isShuffle);
            root.put("totalMusicDuration", totalMusicDuration);
            root.put("volume", volume);
            root.put("fadeOut", fadeOutEnabled);
            root.put("weekdaysOnly", weekdaysOnly);
            root.put("scheduleTime", scheduleTime);
            root.put("autostart", autostartCheckBox != null && autostartCheckBox.isSelected());
            root.put("preventSleep", preventSleepCheckBox != null && preventSleepCheckBox.isSelected());
            root.put("version", APP_VERSION);
            // Prefer jar directory so reboot autostart finds the same config
            File configTarget = resolveConfigFile();
            Files.write(configTarget.toPath(), root.toString(2).getBytes(StandardCharsets.UTF_8));
            consoleLog("保存设置成功: " + configTarget.getAbsolutePath());
        } catch (Exception e) {
            consoleLog("保存设置失败: " + e.getMessage());
        }
    }

    private File resolveConfigFile() {
        File jar = AppPaths.getJarFile();
        if (jar != null && jar.getParentFile() != null) {
            return new File(jar.getParentFile(), CONFIG_FILE);
        }
        return new File(CONFIG_FILE);
    }

    private void loadConfig() {
        File configFile = resolveConfigFile();
        if (!configFile.exists()) {
            configFile = new File(CONFIG_FILE);
        }
        if (!configFile.exists()) {
            autostartCheckBox.setSelected(AutostartManager.isEnabled());
            return;
        }
        try {
            String content = new String(Files.readAllBytes(configFile.toPath()), StandardCharsets.UTF_8);
            JSONObject root = new JSONObject(content);

            musicFiles.clear();
            musicFolders.clear();
            folderListModel.clear();
            streamListModel.clear();
            streamConfigs.clear();

            JSONArray foldersArray = root.optJSONArray("musicFolders");
            if (foldersArray != null) {
                for (int i = 0; i < foldersArray.length(); i++) {
                    File folder = new File(foldersArray.getString(i));
                    if (folder.exists()) {
                        musicFolders.add(folder);
                        folderListModel.addElement(folder.getAbsolutePath());
                        scanMusicFiles(folder);
                    }
                }
                consoleLog("加载音乐文件 " + musicFiles.size() + " 个");
            }

            JSONArray streamsArray = root.optJSONArray("streamConfigs");
            if (streamsArray != null) {
                for (int i = 0; i < streamsArray.length(); i++) {
                    JSONObject sObj = streamsArray.getJSONObject(i);
                    addStreamConfig(sObj.getString("url"), sObj.getInt("duration"));
                }
            }

            isShuffle = root.optBoolean("isShuffle", false);
            totalMusicDuration = root.optInt("totalMusicDuration", 60);
            volume = (float) root.optDouble("volume", 0.8);
            fadeOutEnabled = root.optBoolean("fadeOut", true);
            weekdaysOnly = root.optBoolean("weekdaysOnly", false);
            scheduleTime = root.optString("scheduleTime", "");
            autostartEnabled = root.optBoolean("autostart", AutostartManager.isEnabled());
            preventSleep = root.optBoolean("preventSleep", false);

            shuffleCheckBox.setSelected(isShuffle);
            fadeOutCheckBox.setSelected(fadeOutEnabled);
            weekdaysOnlyCheckBox.setSelected(weekdaysOnly);
            playDurationField.setText(String.valueOf(totalMusicDuration));
            volumeSlider.setValue(Math.round(volume * 100));
            autostartCheckBox.setSelected(autostartEnabled || AutostartManager.isEnabled());
            preventSleepCheckBox.setSelected(preventSleep);

            consoleLog("加载设置成功: " + configFile.getAbsolutePath());
        } catch (Exception e) {
            consoleLog("加载设置失败: " + e.getMessage());
        }
    }

    private void restoreScheduleFromConfig() {
        if (scheduleTime == null || scheduleTime.isEmpty() || !scheduleTime.matches("\\d{2}:\\d{2}")) {
            return;
        }
        String[] parts = scheduleTime.split(":");
        suppressKeepAwakePrompt = true;
        try {
            scheduleDailyPlayback(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), false);
        } finally {
            suppressKeepAwakePrompt = false;
        }
        if (preventSleep) {
            setPreventSleep(true, false);
        }
        consoleLog("已根据配置恢复定时: " + scheduleTime
                + (preventSleep ? "（含强制不关机）" : ""));
    }

    private void applyAutostartPreference(boolean enabled, boolean interactive) {
        try {
            AutostartManager.setEnabled(enabled);
            autostartEnabled = enabled;
            if (interactive) {
                if (enabled) {
                    consoleLog("已启用开机自启（" + AppPaths.getOsFamily() + "）。请同时设置定时播放时间。");
                    if (scheduleTime == null || scheduleTime.isEmpty()) {
                        JOptionPane.showMessageDialog(this,
                                "开机自启已开启。\n请再设置“定时播放”时间，关机重启后才会到点自动播放。\n"
                                        + "若开机时已过设定时间但在 2 小时内，也会自动补播一次。",
                                "开机自启",
                                JOptionPane.INFORMATION_MESSAGE);
                    }
                } else {
                    consoleLog("已关闭开机自启");
                }
            }
            saveConfigQuietly();
        } catch (Exception ex) {
            autostartCheckBox.setSelected(AutostartManager.isEnabled());
            consoleLog("设置开机自启失败: " + ex.getMessage());
            if (interactive) {
                JOptionPane.showMessageDialog(this,
                        "设置开机自启失败:\n" + ex.getMessage(),
                        "开机自启",
                        JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    /**
     * Called when launched via OS login item with {@code --autostart}.
     * Hides to tray and catches up a missed daily schedule after reboot.
     */
    private void applyAutostartLaunchMode() {
        launchMinimized = true;
        if (SystemTray.isSupported() && trayIcon != null) {
            setVisible(false);
            consoleLog("开机自启：已最小化到托盘");
            notifyTray("开机自启完成，定时任务已就绪");
        } else {
            setVisible(true);
            consoleLog("开机自启：当前无托盘，保持窗口显示");
        }
        restoreScheduleFromConfig();
        maybeCatchUpMissedSchedule();
    }

    private void maybeCatchUpMissedSchedule() {
        if (scheduleTime == null || !scheduleTime.matches("\\d{2}:\\d{2}")) {
            return;
        }
        if (!shouldRunScheduledPlayback()) {
            consoleLog("开机补播：今日非工作日，跳过");
            return;
        }
        try {
            LocalTime scheduled = LocalTime.parse(scheduleTime, TIME_FMT);
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime todayAt = now.toLocalDate().atTime(scheduled);
            if (now.isBefore(todayAt)) {
                return; // still upcoming today
            }
            long minutesLate = Duration.between(todayAt, now).toMinutes();
            if (minutesLate <= MISSED_SCHEDULE_GRACE_MINUTES) {
                consoleLog("检测到关机错过定时（迟到 " + minutesLate + " 分钟），正在补播…");
                notifyTray("正在补播错过的定时音乐");
                startPlayback();
            } else {
                consoleLog("已超过补播宽限（" + MISSED_SCHEDULE_GRACE_MINUTES + " 分钟），等待明日定时");
            }
        } catch (Exception e) {
            consoleLog("补播检查失败: " + e.getMessage());
        }
    }

    private int getFileDuration(File file) {
        try {
            AudioFile audioFile = AudioFileIO.read(file);
            AudioHeader audioHeader = audioFile.getAudioHeader();
            int length = audioHeader.getTrackLength();
            return length > 0 ? length : 60;
        } catch (Exception e) {
            consoleLog("无法读取文件时长: " + file.getName() + "，使用默认 60 秒");
            return 60;
        }
    }

    public static class StreamConfig {
        private final String url;
        private final int playDuration;

        public StreamConfig(String url, int playDuration) {
            this.url = url;
            this.playDuration = playDuration;
        }

        public String getUrl() {
            return url;
        }

        public int getPlayDuration() {
            return playDuration;
        }
    }

    private void processCommandLineArgs(String[] args) {
        if (args.length > 0 && (args[0].equals("-h") || args[0].equals("--help"))) {
            printHelp();
            System.exit(0);
        }

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "-f":
                case "--folder":
                    if (i + 1 < args.length) {
                        File folder = new File(args[++i]);
                        if (folder.exists() && folder.isDirectory()) {
                            if (!containsFolder(folder)) {
                                musicFolders.add(folder);
                                folderListModel.addElement(folder.getAbsolutePath());
                                scanMusicFiles(folder);
                            }
                            consoleLog("通过命令行添加文件夹: " + folder.getAbsolutePath());
                        } else {
                            consoleLog("文件夹不存在: " + folder);
                        }
                    }
                    break;
                case "-s":
                case "--stream":
                    if (i + 1 < args.length) {
                        String[] streamParts = args[++i].split(",", 2);
                        if (streamParts.length == 2) {
                            try {
                                addStreamConfig(streamParts[0], Integer.parseInt(streamParts[1]));
                            } catch (NumberFormatException e) {
                                consoleLog("流媒体参数格式错误: " + args[i]);
                            }
                        }
                    }
                    break;
                case "-t":
                case "--time":
                    if (i + 1 < args.length) {
                        String timeStr = args[++i];
                        if (timeStr.matches("\\d{2}:\\d{2}")) {
                            final String finalTimeStr = timeStr;
                            SwingUtilities.invokeLater(() -> {
                                String[] parts = finalTimeStr.split(":");
                                scheduleDailyPlayback(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
                                consoleLog("通过命令行设置定时播放时间: " + finalTimeStr);
                            });
                        }
                    }
                    break;
                case "-d":
                case "--duration":
                    if (i + 1 < args.length) {
                        try {
                            totalMusicDuration = Integer.parseInt(args[++i]);
                            playDurationField.setText(String.valueOf(totalMusicDuration));
                            consoleLog("通过命令行设置音乐总时长: " + totalMusicDuration + " 秒");
                        } catch (NumberFormatException e) {
                            consoleLog("时长参数格式错误");
                        }
                    }
                    break;
                case "-v":
                case "--volume":
                    if (i + 1 < args.length) {
                        try {
                            int pct = Integer.parseInt(args[++i]);
                            volume = Math.max(0, Math.min(100, pct)) / 100f;
                            volumeSlider.setValue(Math.round(volume * 100));
                            consoleLog("通过命令行设置音量: " + Math.round(volume * 100) + "%");
                        } catch (NumberFormatException e) {
                            consoleLog("音量参数格式错误，应为 0-100");
                        }
                    }
                    break;
                case "--shuffle":
                    isShuffle = true;
                    shuffleCheckBox.setSelected(true);
                    consoleLog("通过命令行启用随机播放");
                    break;
                case "--weekdays":
                    weekdaysOnly = true;
                    weekdaysOnlyCheckBox.setSelected(true);
                    consoleLog("通过命令行启用仅工作日定时");
                    break;
                case "--play":
                    SwingUtilities.invokeLater(this::startPlayback);
                    break;
                case "--autostart":
                    // Handled in main(); ignore here
                    break;
                case "--minimized":
                    launchMinimized = true;
                    setVisible(false);
                    break;
                case "-h":
                case "--help":
                    printHelp();
                    System.exit(0);
                    break;
                default:
                    consoleLog("未知参数: " + args[i]);
                    break;
            }
        }
    }

    private static boolean hasFlag(String[] args, String flag) {
        for (String arg : args) {
            if (flag.equals(arg)) {
                return true;
            }
        }
        return false;
    }

    private static void printHelp() {
        System.out.println("Timed Music Player v" + APP_VERSION);
        System.out.println("用法: java -jar TimedMusicPlayer.jar [选项]");
        System.out.println();
        System.out.println("选项:");
        System.out.println("  -f, --folder <path>           添加音乐文件夹");
        System.out.println("  -s, --stream <url,duration>   添加流媒体 URL 与时长(秒)");
        System.out.println("  -t, --time <HH:mm>            设置每日定时播放时间");
        System.out.println("  -d, --duration <seconds>      本地音乐总播放时长");
        System.out.println("  -v, --volume <0-100>          音量百分比");
        System.out.println("  --shuffle                     启用随机播放");
        System.out.println("  --weekdays                    定时仅在工作日触发");
        System.out.println("  --play                        启动后立即播放");
        System.out.println("  --autostart                   开机自启模式（托盘常驻并补播错过的定时）");
        System.out.println("  --minimized                   启动后隐藏到托盘");
        System.out.println("  -h, --help                    显示帮助");
        System.out.println();
        System.out.println("平台: Windows / macOS / Linux（JRE 11+）");
        System.out.println("示例:");
        System.out.println("  java -jar TimedMusicPlayer.jar -f \"/Music\" -t \"08:30\" -d 3600 -v 70 --shuffle");
    }

    public static void main(String[] args) {
        if (args.length > 0 && (args[0].equals("-h") || args[0].equals("--help"))) {
            printHelp();
            return;
        }
        final boolean autostartLaunch = hasFlag(args, "--autostart");
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }
        // Prefer working directory next to the jar for config.json
        try {
            File jar = AppPaths.getJarFile();
            if (jar != null && jar.getParentFile() != null) {
                System.setProperty("user.dir", jar.getParentFile().getAbsolutePath());
            }
        } catch (Exception ignored) {
        }
        EventQueue.invokeLater(() -> {
            MusicPlayer player = new MusicPlayer();
            player.loadConfig();
            if (args.length > 0) {
                player.processCommandLineArgs(args);
            }
            if (autostartLaunch) {
                player.applyAutostartLaunchMode();
            } else {
                if (!player.launchMinimized) {
                    player.setVisible(true);
                }
                player.restoreScheduleFromConfig();
            }
        });
    }
}
