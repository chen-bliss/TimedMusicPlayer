import javax.sound.sampled.*;
import java.io.*;
import java.net.URL;

public class StreamAudioPlayer {
    private Clip clip;
    private AudioInputStream audioInputStream;
    private volatile boolean isPlaying = false;

    public void play(URL url) throws Exception {
        stop();
        
        try {
            // 尝试使用 Java Sound API 播放流
            audioInputStream = AudioSystem.getAudioInputStream(url);
            AudioFormat baseFormat = audioInputStream.getFormat();
            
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
            
            AudioInputStream convertedStream = AudioSystem.getAudioInputStream(targetFormat, audioInputStream);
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
        } catch (UnsupportedAudioFileException e) {
            // 如果Java Sound API不支持，尝试使用JLayer播放MP3流
            playMP3Stream(url);
        }
    }

    private void playMP3Stream(URL url) throws Exception {
        BufferedInputStream bis = new BufferedInputStream(url.openStream());
        javazoom.jl.player.Player player = new javazoom.jl.player.Player(bis);
        new Thread(() -> {
            try {
                isPlaying = true;
                player.play();
            } catch (Exception e) {
                e.printStackTrace();
            } finally {
                isPlaying = false;
                try {
                    bis.close();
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
