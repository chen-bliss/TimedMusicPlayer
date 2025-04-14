import javax.sound.sampled.*;
import java.io.*;
import java.net.URL;

public class AudioPlayer {
    private Clip clip;
    private AudioInputStream audioInputStream;
    private volatile boolean isPlaying = false;
    private String currentFile;
    private javazoom.jl.player.Player mp3Player;

    public void play(String filePath) throws Exception {
        stop(); // 停止当前播放
        
        currentFile = filePath;
        File file = new File(filePath);
        
        try {
            // 尝试使用 Java Sound API 播放
            audioInputStream = AudioSystem.getAudioInputStream(file);
            playAudioStream(audioInputStream);
        } catch (UnsupportedAudioFileException e) {
            // 如果Java Sound API不支持，尝试使用JLayer播放MP3
            if (filePath.toLowerCase().endsWith(".mp3")) {
                playMP3(file);
            } else {
                throw new UnsupportedAudioFileException("Unsupported audio format: " + file.getName());
            }
        }
    }

    public void playStream(InputStream stream) throws Exception {
        stop();
        
        try {
            // 尝试使用 Java Sound API 播放流
            audioInputStream = AudioSystem.getAudioInputStream(new BufferedInputStream(stream));
            playAudioStream(audioInputStream);
        } catch (UnsupportedAudioFileException e) {
            // 如果Java Sound API不支持，尝试使用JLayer播放MP3流
            playMP3Stream(stream);
        }
    }

    private void playAudioStream(AudioInputStream ais) throws Exception {
        AudioFormat baseFormat = ais.getFormat();
        
        // 转换音频格式以确保可以播放
        AudioFormat targetFormat = new AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED,
            baseFormat.getSampleRate(),
            16,
            baseFormat.getChannels(),
            baseFormat.getChannels() * 2,
            baseFormat.getSampleRate(),
            false
        );
        
        AudioInputStream convertedStream = AudioSystem.getAudioInputStream(targetFormat, ais);
        clip = AudioSystem.getClip();
        clip.open(convertedStream);
        clip.start();
        isPlaying = true;
        
        // 添加播放完成监听器
        clip.addLineListener(event -> {
            if (event.getType() == LineEvent.Type.STOP) {
                isPlaying = false;
                try {
                    close();
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        });
    }

    private void playMP3(File file) throws Exception {
        BufferedInputStream bis = new BufferedInputStream(new FileInputStream(file));
        playMP3Stream(bis);
    }

    private void playMP3Stream(InputStream stream) throws Exception {
        mp3Player = new javazoom.jl.player.Player(stream);
        new Thread(() -> {
            try {
                isPlaying = true;
                mp3Player.play();
            } catch (Exception e) {
                e.printStackTrace();
            } finally {
                isPlaying = false;
                try {
                    stream.close();
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }
        }).start();
    }

    public void stop() {
        isPlaying = false;
        if (clip != null) {
            clip.stop();
            clip.close();
        }
        if (mp3Player != null) {
            mp3Player.close();
            mp3Player = null;
        }
    }

    public void close() throws Exception {
        stop();
        if (audioInputStream != null) {
            audioInputStream.close();
        }
    }

    public boolean isPlaying() {
        return isPlaying;
    }
}
