import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import javax.swing.*;

import javazoom.jl.player.Player;
import org.jaudiotagger.audio.AudioFile;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.audio.AudioHeader;
import org.jaudiotagger.audio.exceptions.CannotReadException;
import org.jaudiotagger.audio.exceptions.InvalidAudioFrameException;
import org.jaudiotagger.audio.exceptions.ReadOnlyFileException;
import org.jaudiotagger.tag.TagException;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.file.Files;
import java.util.stream.Stream;

public class MusicPlayer extends JFrame {
    // 全局变量定义
    private List<File> musicFiles = new ArrayList<>();
    private List<File> musicFolders = new ArrayList<>();
    private List<StreamConfig> streamConfigs = new ArrayList<>();
    private DefaultListModel<String> streamListModel;
    private JTextArea consoleText;
    // 播放模式及设置
    private boolean isShuffle = false;
    private int totalMusicDuration = 60; // 总播放时长
    private Iterator<Object> playbackIterator;
    private long playbackStartTime; // 播放开始时间戳
    // 定时器：播放和调度
    private Timer playTimer;
    private Timer schedulerTimer;
    private Timer dailyTimer; // 添加每日定时器变量
    // 当前播放的 JLayer Player 用于停止播放
    private volatile AudioPlayer currentPlayer;
    // 配置文件路径（自行调整）
    private static final String CONFIG_FILE = "config.json";
    // UI控件
    private JTextField streamUrlField, streamDurationField, playDurationField;
    private JCheckBox shuffleCheckBox;
    private JButton playButton, stopButton; // 添加按钮引用
    private DefaultListModel<String> folderListModel; // 添加文件夹列表模型

    public boolean streamListAllPlayed = false;

    private long totalPlayedTime = 0; // 添加累计播放时间跟踪
    private boolean isPlayingStream = false; // 添加流媒体播放状态跟踪

    public MusicPlayer() {
        setTitle("Java Swing 音乐播放器");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocation(300, 300);
        setSize(650, 400);
        initUI();
    }

    private void initUI() {
        JTabbedPane tabbedPane = new JTabbedPane();

        // 本地音乐面板
        JPanel musicPanel = new JPanel(new BorderLayout());
        JPanel topPanel = new JPanel(new BorderLayout());
        JButton addFolderButton = new JButton("添加音乐文件夹");
        topPanel.add(addFolderButton, BorderLayout.WEST);
        
        // 添加删除文件夹按钮
        JButton deleteFolderButton = new JButton("删除选中文件夹");
        topPanel.add(deleteFolderButton, BorderLayout.EAST);
        musicPanel.add(topPanel, BorderLayout.NORTH);

        // 添加文件夹列表
        folderListModel = new DefaultListModel<>();
        JList<String> folderList = new JList<>(folderListModel);
        folderList.setVisibleRowCount(6);
        JScrollPane folderScrollPane = new JScrollPane(folderList);
        musicPanel.add(folderScrollPane, BorderLayout.CENTER);

        addFolderButton.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            int result = chooser.showOpenDialog(this);
            if (result == JFileChooser.APPROVE_OPTION) {
                File folder = chooser.getSelectedFile();
                musicFolders.add(folder);
                folderListModel.addElement(folder.getAbsolutePath());
                scanMusicFiles(folder);
                consoleLog("添加文件夹: " + folder.getAbsolutePath());
                consoleLog("总计添加文件"+ musicFiles.size() +"个");
            }
        });

        deleteFolderButton.addActionListener(e -> {
            int selectedIndex = folderList.getSelectedIndex();
            if (selectedIndex != -1) {
                String folderPath = folderListModel.getElementAt(selectedIndex);
                File folder = new File(folderPath);
                musicFolders.remove(folder);
                folderListModel.remove(selectedIndex);
                // 重新扫描所有文件
                musicFiles.clear();
                for (File f : musicFolders) {
                    scanMusicFiles(f);
                }
                consoleLog("删除文件夹: " + folderPath);
                consoleLog("剩余音乐文件数量: " + musicFiles.size());
            }
        });

        // 流媒体面板
        JPanel streamPanel = new JPanel(new BorderLayout());
        JPanel addStreamPanel = new JPanel();
        streamUrlField = new JTextField(20);
        streamDurationField = new JTextField(5);
        JButton addStreamButton = new JButton("添加流媒体");
        addStreamPanel.add(new JLabel("地址:"));
        addStreamPanel.add(streamUrlField);
        addStreamPanel.add(new JLabel("播放时长(秒，0表示全曲):"));
        addStreamPanel.add(streamDurationField);
        addStreamPanel.add(addStreamButton);
        
        // 流媒体列表和删除按钮
        streamListModel = new DefaultListModel<>();
        JList<String> streamList = new JList<>(streamListModel);
        streamList.setVisibleRowCount(6);
        JScrollPane streamScrollPane = new JScrollPane(streamList);
        JPanel streamListPanel = new JPanel(new BorderLayout());
        JButton deleteStreamButton = new JButton("删除选中流媒体");
        streamListPanel.add(streamScrollPane, BorderLayout.CENTER);
        streamListPanel.add(deleteStreamButton, BorderLayout.SOUTH);
        
        streamPanel.add(addStreamPanel, BorderLayout.NORTH);
        streamPanel.add(streamListPanel, BorderLayout.CENTER);

        addStreamButton.addActionListener(e -> {
            String url = streamUrlField.getText().trim();
            int duration = 0;
            try {
                duration = Integer.parseInt(streamDurationField.getText().trim());
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(this, "请输入正确的播放时长");
                return;
            }
            if (!url.isEmpty()) {
                addStreamConfig(url, duration);
                streamUrlField.setText("");
                streamDurationField.setText("");
            }
        });

        deleteStreamButton.addActionListener(e -> {
            int selectedIndex = streamList.getSelectedIndex();
            if (selectedIndex != -1) {
                streamConfigs.remove(selectedIndex);
                streamListModel.remove(selectedIndex);
                consoleLog("删除流媒体配置");
            }
        });

        // 播放控制面板
        JPanel controlPanel = new JPanel(new BorderLayout());
        consoleText = new JTextArea(8, 40);
        consoleText.setEditable(false);
        JScrollPane scrollPane = new JScrollPane(consoleText);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_ALWAYS);
        JPanel controlButtonPanel = new JPanel();
        playButton = new JButton("开始播放"); // 使用类成员变量
        stopButton = new JButton("停止播放"); // 使用类成员变量
        JButton saveConfigButton = new JButton("保存设置");
        JButton scheduleButton = new JButton("定时播放");
        shuffleCheckBox = new JCheckBox("随机播放");
        playDurationField = new JTextField(String.valueOf(totalMusicDuration), 5);
        controlButtonPanel.add(playButton);
        controlButtonPanel.add(stopButton);
        controlButtonPanel.add(saveConfigButton);
        controlButtonPanel.add(scheduleButton);
        controlButtonPanel.add(shuffleCheckBox);
        controlButtonPanel.add(new JLabel("音乐总时长(秒):"));
        controlButtonPanel.add(playDurationField);
        controlPanel.add(scrollPane, BorderLayout.CENTER);
        controlPanel.add(controlButtonPanel, BorderLayout.SOUTH);

        playButton.addActionListener(e -> startPlayback());
        stopButton.addActionListener(e -> stopPlayback());
        saveConfigButton.addActionListener(e -> saveConfig());
        scheduleButton.addActionListener(e -> scheduleDailyPlayback());
        tabbedPane.addTab("本地音乐", musicPanel);
        tabbedPane.addTab("流媒体", streamPanel);
        tabbedPane.addTab("播放控制", controlPanel);
        add(tabbedPane);
    }

    private void scheduleDailyPlayback() {
        String timeStr = JOptionPane.showInputDialog(this, "请输入定时播放时间（24小时制, 格式HH:mm）:", "07:30");
        if (timeStr == null || !timeStr.matches("\\d{2}:\\d{2}")) {
            JOptionPane.showMessageDialog(this, "请输入正确时间格式，如08:25");
            return;
        }
        String[] parts = timeStr.split(":");
        int hour = Integer.parseInt(parts[0]);
        int minute = Integer.parseInt(parts[1]);

        Calendar now = Calendar.getInstance();
        Calendar scheduledTime = (Calendar) now.clone();
        scheduledTime.set(Calendar.HOUR_OF_DAY, hour);
        scheduledTime.set(Calendar.MINUTE, minute);
        scheduledTime.set(Calendar.SECOND, 0);
        scheduledTime.set(Calendar.MILLISECOND, 0);

        if (scheduledTime.before(now)) {
            scheduledTime.add(Calendar.DATE, 1);
        }
        long initialDelay = scheduledTime.getTimeInMillis() - now.getTimeInMillis();
        long period = 24 * 60 * 60 * 1000;

        // 取消之前存在的schedulerTimer和dailyTimer
        if (schedulerTimer != null && schedulerTimer.isRunning()) {
            schedulerTimer.stop();
        }
        if (dailyTimer != null && dailyTimer.isRunning()) {
            dailyTimer.stop();
        }

        // 禁用开始播放和停止播放按钮
        playButton.setEnabled(false);
        //stopButton.setEnabled(false);
        consoleLog("已设置定时播放，手动播放控制已禁用");

        // 先设定一个一次性的定时器，到达指定时间后触发播放，并启动每日定时器
        schedulerTimer = new Timer((int) initialDelay, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                consoleLog("定时播放触发，开始播放~~");
                startPlayback();

                // 启动每日定时器，并保存到成员变量
                dailyTimer = new Timer((int) period, new ActionListener() {
                    @Override
                    public void actionPerformed(ActionEvent e) {
                        consoleLog("每日定时播放触发，开始播放~~");
                        startPlayback();
                    }
                });
                dailyTimer.setRepeats(true);
                dailyTimer.start();
                ((Timer) e.getSource()).stop();
            }
        });
        schedulerTimer.setRepeats(false);
        schedulerTimer.start();
        consoleLog("定时播放设置成功，将在 " + scheduledTime.getTime().toString() + " 开始播放每日重复播放。");
    }

    private void scanMusicFiles(File file) {
        if (file.isDirectory()) {
            for (File child : file.listFiles()) {
                scanMusicFiles(child);
            }
        } else if (file.isFile()) {
            String fileName = file.getName().toLowerCase();
            // 支持更多音频格式
            if (fileName.endsWith(".mp3") || 
                fileName.endsWith(".wav") || 
                fileName.endsWith(".aiff") || 
                fileName.endsWith(".au") || 
                fileName.endsWith(".mid") || 
                fileName.endsWith(".midi") ||
                fileName.endsWith(".aif")) {
                musicFiles.add(file);
            }
        }
    }

    private void addStreamConfig(String urlStr, int playDuration) {
        try {
            URL url = new URL(urlStr);
            StreamConfig config = new StreamConfig(url.toString(), playDuration);
            streamConfigs.add(config);
            streamListModel.addElement("地址：" + urlStr + " 播放时长：" + (playDuration == 0 ? "全曲" : playDuration + "秒"));
            consoleLog("添加流媒体地址: " + urlStr);
        } catch (Exception e) {
            consoleLog("无效的URL: " + urlStr);
        }
    }

    private List<Object> buildPlaybackList() {
        List<Object> playbackList = new ArrayList<>();
        playbackList.addAll(musicFiles);
        playbackList.addAll(streamConfigs);
        if (isShuffle) {
            List<Object> musicPart = new ArrayList<>(musicFiles);
            Collections.shuffle(musicPart);
            playbackList.clear();
            playbackList.addAll(musicPart);
            playbackList.addAll(streamConfigs);
        }
        return playbackList;
    }

    private void startPlayback() {
        if (musicFiles.isEmpty() && streamConfigs.isEmpty()) {
            JOptionPane.showMessageDialog(this, "请先添加音乐文件或流媒体配置！");
            return;
        }
        
        isShuffle = shuffleCheckBox.isSelected();
        try {
            totalMusicDuration = Integer.parseInt(playDurationField.getText().trim());
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "请填写正确的总时长数字，默认使用 " + totalMusicDuration + " 秒");
            totalMusicDuration = 60;
        }
        
        // 重置播放状态
        playbackStartTime = System.currentTimeMillis();
        totalPlayedTime = 0;
        isPlayingStream = false;
        streamListAllPlayed = false;
        
        List<Object> playList = buildPlaybackList();
        playbackIterator = playList.iterator();
        consoleLog("准备播放，音乐总时长：" + totalMusicDuration + "秒");
        playNext();
    }

    private void playNext() {
        stopCurrentPlayer();

        if (streamListAllPlayed && !playbackIterator.hasNext()) {
            consoleLog("播放列表结束。");
            return;
        }

        // 如果正在播放本地音乐且累计播放时间已达到设定时长，切换到流媒体
        if (!isPlayingStream && totalPlayedTime >= totalMusicDuration) {
            consoleLog("音乐总时长已到（" + totalPlayedTime + "秒），开始播放流媒体...");
            playbackIterator = (Iterator<Object>)(Iterator<?>) streamConfigs.iterator();
            isPlayingStream = true;
            streamListAllPlayed = true;
        }

        if (!playbackIterator.hasNext()) {
            consoleLog("播放列表结束。");
            return;
        }

        Object item = playbackIterator.next();
        if (item instanceof File) {
            File musicFile = (File) item;
            int fileDuration = getFileDuration(musicFile);
            
            // 计算还剩多少时间到达总时长
            int remainingTime = totalMusicDuration - (int)totalPlayedTime;
            
            consoleLog("播放本地音乐: " + musicFile.getName());
            new Thread(() -> playLocalFile(musicFile)).start();
            
            if (!isPlayingStream) {
                if (totalPlayedTime < totalMusicDuration) {
                    // 如果这首歌会超出总时长，只播放到总时长为止
                    if (totalPlayedTime + fileDuration > totalMusicDuration) {
                        consoleLog("此歌曲将在" + remainingTime + "秒后停止以切换到流媒体");
                        totalPlayedTime = totalMusicDuration; // 更新已播放时间为总时长
                        startTimer(remainingTime, () -> {
                            stopCurrentPlayer();
                            isPlayingStream = true;
                            streamListAllPlayed = true;
                            playbackIterator = (Iterator<Object>)(Iterator<?>) streamConfigs.iterator();
                            playNext();
                        });
                    } else {
                        totalPlayedTime += fileDuration;
                        startTimer(fileDuration, () -> playNext());
                    }
                }
            }
        } else if (item instanceof StreamConfig) {
            StreamConfig stream = (StreamConfig) item;
            consoleLog("播放流媒体: " + stream.getUrl());
            int duration = stream.getPlayDuration() == 0 ? 60 : stream.getPlayDuration();
            new Thread(() -> playStream(stream)).start();
            startTimer(duration, () -> playNext());
        }
    }

    private void stopCurrentPlayer() {
        if (currentPlayer != null) {
            currentPlayer.stop();
            currentPlayer = null;
            consoleLog("当前播放已停止。");
        }
    }

    private void playLocalFile(File musicFile) {
        try {
            AudioPlayer player = new AudioPlayer();
            player.play(musicFile.getAbsolutePath());
            currentPlayer = player;
        } catch (Exception e) {
            consoleLog("播放本地音乐错误: " + e.getMessage());
            playNext(); // 如果当前文件播放失败，自动播放下一个
        }
    }

    private void playStream(StreamConfig stream) {
        try {
            URL url = new URL(stream.getUrl());
            BufferedInputStream bis = new BufferedInputStream(url.openStream());
            AudioPlayer player = new AudioPlayer();
            player.playStream(bis);
            currentPlayer = player;
        } catch (Exception e) {
            consoleLog("播放流媒体错误: " + e.getMessage());
            playNext(); // 如果当前流媒体播放失败，自动播放下一个
        }
    }

    private void startTimer(int seconds, Runnable callback) {
        if (playTimer != null && playTimer.isRunning()) {
            playTimer.stop();
        }
        playTimer = new Timer(1000 * seconds, e -> {
            playTimer.stop();
            stopCurrentPlayer();
            callback.run();
        });
        playTimer.setRepeats(false);
        playTimer.start();
    }

    private void stopPlayback() {
        if (playTimer != null && playTimer.isRunning()) playTimer.stop();
        if (schedulerTimer != null && schedulerTimer.isRunning()) {
            schedulerTimer.stop();
            // 重新启用开始播放和停止播放按钮
            playButton.setEnabled(true);
            stopButton.setEnabled(true);
            consoleLog("定时播放已取消，手动播放控制已恢复");
        }
        if (dailyTimer != null && dailyTimer.isRunning()) {
            dailyTimer.stop();
        }
        stopCurrentPlayer();
        totalPlayedTime = 0;
        isPlayingStream = false;
        streamListAllPlayed = false;
    }

    private void consoleLog(String message) {
        consoleText.append(message + "\n");
    }

    private void saveConfig() {
        try {
            // 在保存之前，先从UI控件获取最新的值
            isShuffle = shuffleCheckBox.isSelected();
            try {
                totalMusicDuration = Integer.parseInt(playDurationField.getText().trim());
            } catch (NumberFormatException ex) {
                consoleLog("总时长格式错误，使用当前值：" + totalMusicDuration);
            }

            JSONObject root = new JSONObject();
            JSONArray foldersArray = new JSONArray();
            for (File folder : musicFolders) foldersArray.put(folder.getAbsolutePath());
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
            Files.write(new File(CONFIG_FILE).toPath(), root.toString(2).getBytes());
            consoleLog("保存设置成功.");
        } catch (Exception e) {
            consoleLog("保存设置失败: " + e.getMessage());
        }
    }

    private void loadConfig() {
        File configFile = new File(CONFIG_FILE);
        if (!configFile.exists()) return;
        try {
            String content = new String(Files.readAllBytes(configFile.toPath()));
            JSONObject root = new JSONObject(content);

            // 清空现有列表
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
                consoleLog("总计添加文件"+ musicFiles.size() +"个");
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
            shuffleCheckBox.setSelected(isShuffle);
            playDurationField.setText(String.valueOf(totalMusicDuration));
            consoleLog("加载设置成功.");
        } catch (Exception e) {
            consoleLog("加载设置失败: " + e.getMessage());
        }
    }

    private int getFileDuration(File file) {
        try {
            AudioFile audioFile = AudioFileIO.read(file);
            AudioHeader audioHeader = audioFile.getAudioHeader();
            return audioHeader.getTrackLength();
        } catch (Exception e) {
            // 如果无法读取时长，返回默认值
            consoleLog("无法读取文件时长: " + file.getName() + ", 使用默认时长60秒");
            return 60;
        }
    }

    public static class StreamConfig {
        private String url;
        private int playDuration;

        public StreamConfig(String url, int playDuration) {
            this.url = url;
            this.playDuration = playDuration;
        }

        public String getUrl() { return url; }
        public int getPlayDuration() { return playDuration; }
    }

    private void processCommandLineArgs(String[] args) {
        if (args.length > 0 && (args[0].equals("-h") || args[0].equals("--help"))) {
            System.out.println("Timed Music Player 命令行参数说明：");
            System.out.println("-f, --folder <path>      添加音乐文件夹路径");
            System.out.println("-s, --stream <url,duration>  添加流媒体URL和播放时长(秒)，用逗号分隔");
            System.out.println("-t, --time <HH:mm>      设置每日定时播放时间（24小时制）");
            System.out.println("-d, --duration <seconds> 设置音乐总播放时长（秒）");
            System.out.println("--shuffle                启用随机播放");
            System.out.println("-h, --help              显示此帮助信息");
            System.out.println("\n示例：");
            System.out.println("java -jar MusicPlayer.jar -f \"D:\\Music\" -s \"http://example.com/stream,300\" -t \"08:30\" -d 3600 --shuffle");
            System.exit(0);
        }

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "-f":
                case "--folder":
                    if (i + 1 < args.length) {
                        File folder = new File(args[++i]);
                        if (folder.exists() && folder.isDirectory()) {
                            musicFolders.add(folder);
                            folderListModel.addElement(folder.getAbsolutePath());
                            scanMusicFiles(folder);
                            consoleLog("通过命令行添加文件夹: " + folder.getAbsolutePath());
                        }
                    }
                    break;

                case "-s":
                case "--stream":
                    if (i + 1 < args.length) {
                        String[] streamParts = args[++i].split(",");
                        if (streamParts.length == 2) {
                            try {
                                String url = streamParts[0];
                                int duration = Integer.parseInt(streamParts[1]);
                                addStreamConfig(url, duration);
                                consoleLog("通过命令行添加流媒体: " + url);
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
                            // 使用SwingUtilities.invokeLater确保在EDT线程中调用
                            final String finalTimeStr = timeStr;
                            SwingUtilities.invokeLater(() -> {
                                String[] parts = finalTimeStr.split(":");
                                int hour = Integer.parseInt(parts[0]);
                                int minute = Integer.parseInt(parts[1]);
                                
                                Calendar now = Calendar.getInstance();
                                Calendar scheduledTime = (Calendar) now.clone();
                                scheduledTime.set(Calendar.HOUR_OF_DAY, hour);
                                scheduledTime.set(Calendar.MINUTE, minute);
                                scheduledTime.set(Calendar.SECOND, 0);
                                scheduledTime.set(Calendar.MILLISECOND, 0);

                                if (scheduledTime.before(now)) {
                                    scheduledTime.add(Calendar.DATE, 1);
                                }
                                
                                consoleLog("通过命令行设置定时播放时间: " + finalTimeStr);
                                scheduleDailyPlayback(hour, minute);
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
                            consoleLog("通过命令行设置音乐总时长: " + totalMusicDuration + "秒");
                        } catch (NumberFormatException e) {
                            consoleLog("时长参数格式错误: " + args[i]);
                        }
                    }
                    break;

                case "--shuffle":
                    isShuffle = true;
                    shuffleCheckBox.setSelected(true);
                    consoleLog("通过命令行启用随机播放");
                    break;
            }
        }
    }

    // 添加一个新的scheduleDailyPlayback重载方法，用于命令行参数设置
    private void scheduleDailyPlayback(int hour, int minute) {
        Calendar now = Calendar.getInstance();
        Calendar scheduledTime = (Calendar) now.clone();
        scheduledTime.set(Calendar.HOUR_OF_DAY, hour);
        scheduledTime.set(Calendar.MINUTE, minute);
        scheduledTime.set(Calendar.SECOND, 0);
        scheduledTime.set(Calendar.MILLISECOND, 0);

        if (scheduledTime.before(now)) {
            scheduledTime.add(Calendar.DATE, 1);
        }
        long initialDelay = scheduledTime.getTimeInMillis() - now.getTimeInMillis();
        long period = 24 * 60 * 60 * 1000;

        // 取消之前存在的schedulerTimer和dailyTimer
        if (schedulerTimer != null && schedulerTimer.isRunning()) {
            schedulerTimer.stop();
        }
        if (dailyTimer != null && dailyTimer.isRunning()) {
            dailyTimer.stop();
        }

        // 禁用开始播放和停止播放按钮
        playButton.setEnabled(false);
        consoleLog("已设置定时播放，手动播放控制已禁用");

        schedulerTimer = new Timer((int) initialDelay, e -> {
            consoleLog("定时播放触发，开始播放~~");
            startPlayback();

            dailyTimer = new Timer((int) period, ev -> {
                consoleLog("每日定时播放触发，开始播放~~");
                startPlayback();
            });
            dailyTimer.setRepeats(true);
            dailyTimer.start();
            ((Timer) e.getSource()).stop();
        });
        schedulerTimer.setRepeats(false);
        schedulerTimer.start();
        consoleLog("定时播放设置成功，将在 " + scheduledTime.getTime().toString() + " 开始播放每日重复播放。");
    }

    public static void main(String[] args) {
        EventQueue.invokeLater(() -> {
            MusicPlayer player = new MusicPlayer();
            player.setVisible(true);
            player.loadConfig();
            // 处理命令行参数
            if (args.length > 0) {
                player.processCommandLineArgs(args);
            }
        });
    }
}