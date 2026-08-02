import java.awt.AWTException;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.FlowLayout;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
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
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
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
 * Version 2.3.0
 */
@SuppressWarnings("serial")
public class MusicPlayer extends JFrame {
    private static final long serialVersionUID = 5L;
    public static final String APP_VERSION = "2.3.0";
    private static final String CONFIG_FILE = "config.json";
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final String[] LANGUAGE_PREFS = {I18n.AUTO, I18n.ZH, I18n.EN};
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
    private JTabbedPane tabbedPane;
    private JButton addFolderButton;
    private JButton deleteFolderButton;
    private JButton rescanButton;
    private JButton addStreamButton;
    private JButton deleteStreamButton;
    private JButton saveConfigButton;
    private JButton scheduleButton;
    private JButton cancelScheduleButton;
    private JLabel streamUrlLabel;
    private JLabel streamDurationLabel;
    private JLabel totalDurationLabel;
    private JLabel volumeLabel;
    private JLabel languageLabel;
    private JComboBox<String> languageCombo;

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
    private JPopupMenu trayPopup;
    private javax.swing.JDialog trayMenuHost;
    private JMenuItem trayShowItem;
    private JMenuItem trayHideItem;
    private JMenuItem trayPlayItem;
    private JMenuItem trayPauseItem;
    private JMenuItem trayNextItem;
    private JMenuItem trayStopItem;
    private JMenuItem trayExitItem;
    private String statusKey = "status.ready";
    private Object[] statusArgs = new Object[0];
    private boolean updatingLanguageCombo;

    public MusicPlayer() {
        setTitle(I18n.t("app.title") + " v" + APP_VERSION);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setIconImages(IconAssets.getAppIcons());
        initUI();
        setupWindowCloseHandler();
        setupSystemTray();
        applyLanguage();
        fitAndCenterOnScreen();
        Runtime.getRuntime().addShutdownHook(new Thread(SystemKeepAwake::disableQuietly, "restore-power"));
    }

    private void fitAndCenterOnScreen() {
        Rectangle bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int targetW = 960;
        int targetH = 720;
        int width = Math.min(targetW, Math.max(820, bounds.width - 40));
        int height = Math.min(targetH, Math.max(620, bounds.height - 40));
        // Keep fully inside the usable desktop area (taskbar excluded)
        width = Math.min(width, bounds.width);
        height = Math.min(height, bounds.height);
        setMinimumSize(new Dimension(Math.min(820, bounds.width), Math.min(600, bounds.height)));
        setSize(width, height);
        int x = bounds.x + Math.max(0, (bounds.width - width) / 2);
        int y = bounds.y + Math.max(0, (bounds.height - height) / 2);
        setLocation(x, y);
    }

    private void initUI() {
        tabbedPane = new JTabbedPane();

        // ---- Local music ----
        JPanel musicPanel = new JPanel(new BorderLayout(6, 6));
        JPanel topPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        addFolderButton = new JButton();
        deleteFolderButton = new JButton();
        rescanButton = new JButton();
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
        addStreamButton = new JButton();
        streamUrlLabel = new JLabel();
        streamDurationLabel = new JLabel();
        addStreamPanel.add(streamUrlLabel);
        addStreamPanel.add(streamUrlField);
        addStreamPanel.add(streamDurationLabel);
        addStreamPanel.add(streamDurationField);
        addStreamPanel.add(addStreamButton);

        streamListModel = new DefaultListModel<>();
        JList<String> streamList = new JList<>(streamListModel);
        deleteStreamButton = new JButton();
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
                JOptionPane.showMessageDialog(this, I18n.t("dlg.invalidDuration"));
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
        consoleText.setFont(UiFonts.mono());
        JScrollPane scrollPane = new JScrollPane(consoleText);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_ALWAYS);

        JPanel controlButtonPanel = new JPanel(new GridBagLayout());
        playButton = new JButton();
        stopButton = new JButton();
        pauseButton = new JButton();
        skipButton = new JButton();
        saveConfigButton = new JButton();
        scheduleButton = new JButton();
        cancelScheduleButton = new JButton();
        shuffleCheckBox = new JCheckBox();
        fadeOutCheckBox = new JCheckBox();
        fadeOutCheckBox.setSelected(true);
        weekdaysOnlyCheckBox = new JCheckBox();
        autostartCheckBox = new JCheckBox();
        autostartCheckBox.setEnabled(AutostartManager.isSupported());
        autostartCheckBox.setSelected(AutostartManager.isEnabled());
        preventSleepCheckBox = new JCheckBox();
        playDurationField = new JTextField(String.valueOf(totalMusicDuration), 5);
        volumeSlider = new JSlider(0, 100, Math.round(volume * 100));
        volumeSlider.setMajorTickSpacing(25);
        volumeSlider.setPaintTicks(true);
        volumeSlider.setPreferredSize(new Dimension(160, volumeSlider.getPreferredSize().height));
        totalDurationLabel = new JLabel();
        volumeLabel = new JLabel();
        languageLabel = new JLabel();
        languageCombo = new JComboBox<>();

        addControlRow(controlButtonPanel, 0, playButton, pauseButton, skipButton, stopButton);
        addControlRow(controlButtonPanel, 1, saveConfigButton, scheduleButton, cancelScheduleButton);
        addControlRow(controlButtonPanel, 2, shuffleCheckBox, fadeOutCheckBox,
                weekdaysOnlyCheckBox, autostartCheckBox, preventSleepCheckBox);
        addControlRow(controlButtonPanel, 3, totalDurationLabel, playDurationField,
                volumeLabel, volumeSlider, languageLabel, languageCombo);

        JPanel statusPanel = new JPanel(new BorderLayout());
        statusLabel = new JLabel();
        countdownLabel = new JLabel();
        statusPanel.add(statusLabel, BorderLayout.WEST);
        statusPanel.add(countdownLabel, BorderLayout.EAST);

        JPanel south = new JPanel(new BorderLayout());
        JScrollPane controlsScrollPane = new JScrollPane(controlButtonPanel);
        controlsScrollPane.setBorder(null);
        controlsScrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        controlsScrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        // Reserve enough height so all control rows are visible without fullscreen
        controlsScrollPane.setPreferredSize(new Dimension(900, 175));
        south.add(controlsScrollPane, BorderLayout.CENTER);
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
                            I18n.t("dlg.preventSleep.needSchedule"),
                            I18n.t("dlg.preventSleep.title"),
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
        languageCombo.addActionListener(e -> {
            if (updatingLanguageCombo || languageCombo.getSelectedIndex() < 0) {
                return;
            }
            I18n.setPreference(LANGUAGE_PREFS[languageCombo.getSelectedIndex()]);
            applyLanguage();
            consoleLog(I18n.t("log.langChanged", I18n.preferenceLabel(I18n.getPreference())));
            saveConfigQuietly();
        });

        tabbedPane.addTab("", musicPanel);
        tabbedPane.addTab("", streamPanel);
        tabbedPane.addTab("", controlPanel);
        add(tabbedPane);
    }

    private void addControlRow(JPanel panel, int row, Component... components) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(3, 4, 3, 4);
        for (Component component : components) {
            if (component == volumeSlider) {
                gbc.fill = GridBagConstraints.HORIZONTAL;
                gbc.weightx = 0.35;
            } else {
                gbc.fill = GridBagConstraints.NONE;
                gbc.weightx = 0;
            }
            panel.add(component, gbc);
            gbc.gridx++;
        }
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1;
        panel.add(javax.swing.Box.createHorizontalGlue(), gbc);
    }

    private void applyLanguage() {
        setTitle(I18n.t("app.title") + " v" + APP_VERSION);
        if (tabbedPane != null) {
            tabbedPane.setTitleAt(0, I18n.t("tab.local"));
            tabbedPane.setTitleAt(1, I18n.t("tab.stream"));
            tabbedPane.setTitleAt(2, I18n.t("tab.control"));
        }
        setButtonText(addFolderButton, "btn.addFolder");
        setButtonText(deleteFolderButton, "btn.deleteFolder");
        setButtonText(rescanButton, "btn.rescan");
        setButtonText(addStreamButton, "btn.addStream");
        setButtonText(deleteStreamButton, "btn.deleteStream");
        setButtonText(playButton, "btn.play");
        if (isCurrentPaused()) {
            setButtonText(pauseButton, "btn.resume");
        } else {
            setButtonText(pauseButton, "btn.pause");
        }
        setButtonText(skipButton, "btn.next");
        setButtonText(stopButton, "btn.stop");
        setButtonText(saveConfigButton, "btn.save");
        setButtonText(scheduleButton, "btn.schedule");
        setButtonText(cancelScheduleButton, "btn.cancelSchedule");
        setLabelText(streamUrlLabel, "label.url");
        setLabelText(streamDurationLabel, "label.streamDuration");
        setLabelText(totalDurationLabel, "label.totalDuration");
        setLabelText(volumeLabel, "label.volume");
        setLabelText(languageLabel, "lang.label");
        if (shuffleCheckBox != null) {
            shuffleCheckBox.setText(I18n.t("chk.shuffle"));
        }
        if (fadeOutCheckBox != null) {
            fadeOutCheckBox.setText(I18n.t("chk.fadeOut"));
        }
        if (weekdaysOnlyCheckBox != null) {
            weekdaysOnlyCheckBox.setText(I18n.t("chk.weekdays"));
        }
        if (autostartCheckBox != null) {
            autostartCheckBox.setText(AutostartManager.isSupported()
                    ? I18n.t("chk.autostart", AppPaths.getOsFamily())
                    : I18n.t("chk.autostartUnsupported"));
        }
        if (preventSleepCheckBox != null) {
            preventSleepCheckBox.setText(I18n.t("chk.preventSleep"));
            preventSleepCheckBox.setToolTipText(I18n.t("tip.preventSleep"));
        }
        refreshLanguageCombo();
        refreshStreamListModel();
        applyTrayLanguage();
        updateStatusFromKey();
        updateCountdown();
    }

    private void setButtonText(JButton button, String key) {
        if (button != null) {
            button.setText(I18n.t(key));
        }
    }

    private void setLabelText(JLabel label, String key) {
        if (label != null) {
            label.setText(I18n.t(key));
        }
    }

    private boolean isCurrentPaused() {
        AudioPlayer player = currentPlayer;
        return player != null && player.supportsPause() && player.isPaused();
    }

    private void refreshLanguageCombo() {
        if (languageCombo == null) {
            return;
        }
        updatingLanguageCombo = true;
        try {
            languageCombo.removeAllItems();
            for (String pref : LANGUAGE_PREFS) {
                languageCombo.addItem(I18n.preferenceLabel(pref));
            }
            languageCombo.setSelectedIndex(languagePreferenceIndex(I18n.getPreference()));
        } finally {
            updatingLanguageCombo = false;
        }
    }

    private int languagePreferenceIndex(String preference) {
        for (int i = 0; i < LANGUAGE_PREFS.length; i++) {
            if (LANGUAGE_PREFS[i].equals(preference)) {
                return i;
            }
        }
        return 0;
    }

    private void refreshStreamListModel() {
        if (streamListModel == null) {
            return;
        }
        streamListModel.clear();
        for (StreamConfig config : streamConfigs) {
            streamListModel.addElement(formatStreamItem(config));
        }
    }

    private String formatStreamItem(StreamConfig config) {
        int duration = config.getPlayDuration();
        String durationText = duration == 0
                ? I18n.t("stream.defaultDuration")
                : I18n.t("stream.seconds", duration);
        return I18n.t("stream.item", config.getUrl(), durationText);
    }

    private void applyTrayLanguage() {
        if (trayShowItem != null) {
            trayShowItem.setText(I18n.t("tray.show"));
        }
        if (trayHideItem != null) {
            trayHideItem.setText(I18n.t("tray.hide"));
        }
        if (trayPlayItem != null) {
            trayPlayItem.setText(I18n.t("tray.play"));
        }
        if (trayPauseItem != null) {
            trayPauseItem.setText(I18n.t("tray.pause"));
        }
        if (trayNextItem != null) {
            trayNextItem.setText(I18n.t("tray.next"));
        }
        if (trayStopItem != null) {
            trayStopItem.setText(I18n.t("tray.stop"));
        }
        if (trayExitItem != null) {
            trayExitItem.setText(I18n.t("tray.exit"));
        }
        if (trayIcon != null) {
            trayIcon.setToolTip(I18n.t("tray.tooltip", APP_VERSION));
        }
    }

    private void setupWindowCloseHandler() {
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                // Keep resident in tray whenever available (Windows taskbar corner / macOS menu bar)
                if (SystemTray.isSupported() && trayIcon != null) {
                    setVisible(false);
                    consoleLog(I18n.t("log.hiddenToTray"));
                    notifyTray(I18n.t("tray.running"));
                    return;
                }
                exitApplication();
            }
        });
    }

    private void exitApplication() {
        if (scheduleActive || (scheduleTime != null && !scheduleTime.isEmpty())) {
            showMainWindow();
            String timeInfo = (scheduleTime == null || scheduleTime.isEmpty())
                    ? I18n.t("dlg.exit.scheduledPlaceholder")
                    : scheduleTime;
            String keepAwakeInfo = SystemKeepAwake.isActive()
                    ? I18n.t("dlg.exit.keepAwakeNote")
                    : "";
            int choice = JOptionPane.showConfirmDialog(
                    this,
                    I18n.t("dlg.exit.body", timeInfo, keepAwakeInfo),
                    I18n.t("dlg.exit.title"),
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
            consoleLog(I18n.t("log.trayUnsupported"));
            return;
        }
        try {
            SystemTray tray = SystemTray.getSystemTray();
            Image image = IconAssets.getTrayIconImage();

            // Use Swing JPopupMenu (not AWT PopupMenu) so CJK text renders correctly on Windows
            trayMenuHost = new javax.swing.JDialog((java.awt.Frame) null);
            trayMenuHost.setUndecorated(true);
            trayMenuHost.setAlwaysOnTop(true);
            trayMenuHost.setSize(0, 0);
            trayPopup = new JPopupMenu();
            trayPopup.setFont(UiFonts.ui());
            trayPopup.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
                @Override
                public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent e) {
                }

                @Override
                public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent e) {
                    if (trayMenuHost != null) {
                        trayMenuHost.setVisible(false);
                    }
                }

                @Override
                public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e) {
                    if (trayMenuHost != null) {
                        trayMenuHost.setVisible(false);
                    }
                }
            });
            trayShowItem = createTrayMenuItem(e -> showMainWindow());
            trayHideItem = createTrayMenuItem(e -> setVisible(false));
            trayPlayItem = createTrayMenuItem(e -> startPlayback());
            trayPauseItem = createTrayMenuItem(e -> togglePause());
            trayNextItem = createTrayMenuItem(e -> skipToNext());
            trayStopItem = createTrayMenuItem(e -> stopPlayback());
            trayExitItem = createTrayMenuItem(e -> exitApplication());
            trayPopup.add(trayShowItem);
            trayPopup.add(trayHideItem);
            trayPopup.addSeparator();
            trayPopup.add(trayPlayItem);
            trayPopup.add(trayPauseItem);
            trayPopup.add(trayNextItem);
            trayPopup.add(trayStopItem);
            trayPopup.addSeparator();
            trayPopup.add(trayExitItem);

            applyTrayLanguage();
            trayIcon = new TrayIcon(image, I18n.t("tray.tooltip", APP_VERSION));
            trayIcon.setImageAutoSize(true);
            trayIcon.addActionListener(e -> SwingUtilities.invokeLater(this::showMainWindow));
            trayIcon.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseReleased(MouseEvent e) {
                    maybeShowTrayMenu(e);
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    maybeShowTrayMenu(e);
                }
            });
            tray.add(trayIcon);
            consoleLog(I18n.t("log.trayReady", AppPaths.getOsFamily()));
        } catch (AWTException ex) {
            consoleLog(I18n.t("log.trayFailed", ex.getMessage()));
        }
    }

    private JMenuItem createTrayMenuItem(java.awt.event.ActionListener listener) {
        JMenuItem item = new JMenuItem();
        item.setFont(UiFonts.ui());
        item.addActionListener(listener);
        return item;
    }

    private void maybeShowTrayMenu(MouseEvent e) {
        if (!e.isPopupTrigger() || trayPopup == null || trayMenuHost == null) {
            return;
        }
        final int x = e.getXOnScreen();
        final int y = e.getYOnScreen();
        SwingUtilities.invokeLater(() -> {
            trayMenuHost.setLocation(x, y);
            trayMenuHost.setVisible(true);
            trayPopup.show(trayMenuHost, 0, 0);
        });
    }

    private void showMainWindow() {
        setExtendedState(JFrame.NORMAL);
        // Re-center if somehow off-screen (e.g. after display change)
        Rectangle bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        Rectangle frame = getBounds();
        if (!bounds.intersects(frame) || frame.x + 80 > bounds.x + bounds.width
                || frame.y + 80 > bounds.y + bounds.height) {
            fitAndCenterOnScreen();
        }
        setVisible(true);
        toFront();
        requestFocus();
    }

    private void removeTray() {
        if (trayIcon != null && SystemTray.isSupported()) {
            SystemTray.getSystemTray().remove(trayIcon);
            trayIcon = null;
        }
        if (trayMenuHost != null) {
            trayMenuHost.dispose();
            trayMenuHost = null;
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
                I18n.t("dlg.schedule.prompt"), defaultTime);
        if (timeStr == null) {
            return;
        }
        timeStr = timeStr.trim();
        if (!timeStr.matches("\\d{2}:\\d{2}")) {
            JOptionPane.showMessageDialog(this, I18n.t("dlg.schedule.badFormat"));
            return;
        }
        try {
            LocalTime.parse(timeStr, TIME_FMT);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, I18n.t("dlg.schedule.badTime", timeStr));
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
                notifyTray(I18n.t("notify.scheduleStarted"));
                startPlayback();
            } else {
                consoleLog("今日为周末，跳过定时播放");
            }
            dailyTimer = new Timer(periodMs, ev -> {
                if (shouldRunScheduledPlayback()) {
                    consoleLog("每日定时播放触发，开始播放");
                    notifyTray(I18n.t("notify.dailyScheduleStarted"));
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
        updateScheduleStatus();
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
                I18n.t("dlg.preventSleep.offer", scheduleTime),
                I18n.t("dlg.preventSleep.title"),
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
                updateScheduleStatus();
                if (interactive) {
                    JOptionPane.showMessageDialog(this,
                            I18n.t("dlg.preventSleep.enabled"),
                            I18n.t("dlg.preventSleep.title"),
                            JOptionPane.INFORMATION_MESSAGE);
                }
            } else {
                consoleLog("启用强制不关机失败: " + SystemKeepAwake.getLastError());
                if (interactive) {
                    JOptionPane.showMessageDialog(this,
                            I18n.t("dlg.preventSleep.failed", SystemKeepAwake.getLastError()),
                            I18n.t("dlg.preventSleep.title"),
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
                            I18n.t("dlg.preventSleep.restored"),
                            I18n.t("dlg.preventSleep.title"),
                            JOptionPane.INFORMATION_MESSAGE);
                }
            }
            if (scheduleActive) {
                updateScheduleStatus();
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
            updateStatusKey("status.ready");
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
            streamListModel.addElement(formatStreamItem(config));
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
            JOptionPane.showMessageDialog(this, I18n.t("dlg.needMedia"));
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
            JOptionPane.showMessageDialog(this, I18n.t("dlg.invalidTotalDuration"));
            totalMusicDuration = 60;
            playDurationField.setText("60");
        }

        totalPlayedTime = 0;
        isPlayingStream = false;
        streamListAllPlayed = false;
        pauseButton.setText(I18n.t("btn.pause"));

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
            updateStatusKey("status.ended");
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
            updateStatusKey("status.playing", nowPlaying);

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
            updateStatusKey("status.playingStream");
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
                countdownLabel.setText(I18n.t("countdown", m, s));
            } else {
                countdownLabel.setText(I18n.t("countdown.empty"));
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
            pauseButton.setText(I18n.t("btn.pause"));
            // Recreate one-shot timer with remaining seconds (Swing Timer restart is not a pause)
            if (pausedSegmentCallback != null && remainingSeconds > 0) {
                startSegmentTimer(remainingSeconds, pausedSegmentCallback);
            }
            consoleLog("继续播放");
            updateStatusKey("status.playing", nowPlaying);
        } else if (player.isPlaying()) {
            player.pause();
            pauseButton.setText(I18n.t("btn.resume"));
            if (playTimer != null) {
                // Capture callback by wrapping: store remaining; callback kept in field below
                playTimer.stop();
            }
            if (countdownTimer != null) {
                countdownTimer.stop();
            }
            consoleLog("已暂停");
            updateStatusKey("status.paused", nowPlaying);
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
        pauseButton.setText(I18n.t("btn.pause"));
        // Keep schedule unless user cancels it explicitly; only restore play if no schedule
        if (!scheduleActive) {
            playButton.setEnabled(true);
        }
        if (scheduleActive) {
            updateScheduleStatus();
        } else {
            updateStatusKey("status.stopped");
        }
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

    private void updateScheduleStatus() {
        if (SystemKeepAwake.isActive()) {
            updateStatusKey("status.scheduleStayAwake", scheduleTime);
        } else {
            updateStatusKey("status.schedule", scheduleTime);
        }
    }

    private void updateStatusKey(String key, Object... args) {
        statusKey = key;
        statusArgs = args == null ? new Object[0] : args.clone();
        updateStatusFromKey();
    }

    private void updateStatusFromKey() {
        updateStatus(I18n.t(statusKey, statusArgs));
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
            trayIcon.displayMessage(I18n.t("app.title"), message, TrayIcon.MessageType.INFO);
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
            root.put("uiLanguage", I18n.getPreference());
            root.put("version", APP_VERSION);
            // Prefer jar directory so reboot autostart finds the same config
            File configTarget = resolveConfigFile();
            Files.write(configTarget.toPath(), root.toString(2).getBytes(StandardCharsets.UTF_8));
            consoleLog(I18n.t("log.configSaved", configTarget.getAbsolutePath()));
        } catch (Exception e) {
            consoleLog(I18n.t("log.configSaveFailed", e.getMessage()));
        }
    }

    private File resolveConfigFile() {
        return resolveConfigFileStatic();
    }

    private static File resolveConfigFileStatic() {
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
            I18n.setPreference(root.optString("uiLanguage", I18n.getPreference()));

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
            applyLanguage();

            consoleLog(I18n.t("log.configLoaded", configFile.getAbsolutePath()));
        } catch (Exception e) {
            consoleLog(I18n.t("log.configLoadFailed", e.getMessage()));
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
                                I18n.t("dlg.autostart.enabled"),
                                I18n.t("dlg.autostart.title"),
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
                        I18n.t("dlg.autostart.failed", ex.getMessage()),
                        I18n.t("dlg.autostart.title"),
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
            notifyTray(I18n.t("notify.autostartReady"));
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
                notifyTray(I18n.t("notify.catchUp"));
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
        I18n.loadPreferenceFromConfig(resolveConfigFileStatic());
        UiFonts.applySwingDefaults();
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
