import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineEvent;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.URL;

/**
 * Unified local / stream audio player with Clip and JLayer (MP3) backends.
 */
public class AudioPlayer {
    private Clip clip;
    private AudioInputStream audioInputStream;
    private InputStream mp3Stream;
    private volatile boolean playing;
    private volatile boolean paused;
    private javazoom.jl.player.Player mp3Player;
    private float volume = 0.8f; // 0.0 ~ 1.0
    private final Object lock = new Object();

    public void play(String filePath) throws Exception {
        stop();
        File file = new File(filePath);
        try {
            audioInputStream = AudioSystem.getAudioInputStream(file);
            playAudioStream(audioInputStream);
        } catch (UnsupportedAudioFileException e) {
            if (filePath.toLowerCase().endsWith(".mp3")) {
                playMP3(file);
            } else {
                throw new UnsupportedAudioFileException("Unsupported audio format: " + file.getName());
            }
        }
    }

    /**
     * Play from a URL. Re-opens the connection for the MP3 fallback so HTTP
     * streams that cannot be rewound still work.
     */
    public void playUrl(URL url) throws Exception {
        stop();
        try {
            audioInputStream = AudioSystem.getAudioInputStream(url);
            playAudioStream(audioInputStream);
        } catch (UnsupportedAudioFileException e) {
            playMP3Stream(new BufferedInputStream(url.openStream()));
        }
    }

    public void playStream(InputStream stream) throws Exception {
        stop();
        BufferedInputStream buffered = stream instanceof BufferedInputStream
                ? (BufferedInputStream) stream
                : new BufferedInputStream(stream);
        // mark/reset only works for rewindable streams; prefer playUrl for HTTP
        if (buffered.markSupported()) {
            buffered.mark(1 << 20);
            try {
                audioInputStream = AudioSystem.getAudioInputStream(buffered);
                playAudioStream(audioInputStream);
                return;
            } catch (UnsupportedAudioFileException e) {
                buffered.reset();
            }
        }
        playMP3Stream(buffered);
    }

    private void playAudioStream(AudioInputStream ais) throws Exception {
        AudioFormat baseFormat = ais.getFormat();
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
        synchronized (lock) {
            clip = AudioSystem.getClip();
            clip.open(convertedStream);
            applyVolumeToClip();
            clip.start();
            playing = true;
            paused = false;
            clip.addLineListener(event -> {
                if (event.getType() == LineEvent.Type.STOP && !paused) {
                    playing = false;
                    closeQuietly();
                }
            });
        }
    }

    private void playMP3(File file) throws Exception {
        playMP3Stream(new BufferedInputStream(new FileInputStream(file)));
    }

    private void playMP3Stream(InputStream stream) throws Exception {
        synchronized (lock) {
            mp3Stream = stream;
            mp3Player = new javazoom.jl.player.Player(stream);
            playing = true;
            paused = false;
        }
        Thread worker = new Thread(() -> {
            try {
                javazoom.jl.player.Player local;
                synchronized (lock) {
                    local = mp3Player;
                }
                if (local != null) {
                    local.play();
                }
            } catch (Exception e) {
                System.err.println("MP3 playback error: " + e.getMessage());
            } finally {
                playing = false;
                paused = false;
                closeQuietly(stream);
            }
        }, "mp3-playback");
        worker.setDaemon(true);
        worker.start();
    }

    public void setVolume(float volume) {
        this.volume = Math.max(0f, Math.min(1f, volume));
        synchronized (lock) {
            applyVolumeToClip();
        }
    }

    public float getVolume() {
        return volume;
    }

    private void applyVolumeToClip() {
        if (clip == null) {
            return;
        }
        try {
            if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
                // Map 0..1 to gain range (mute at 0)
                if (volume <= 0.0001f) {
                    gain.setValue(gain.getMinimum());
                } else {
                    float min = gain.getMinimum();
                    float max = gain.getMaximum();
                    float value = min + (max - min) * volume;
                    gain.setValue(Math.max(min, Math.min(max, value)));
                }
            }
        } catch (Exception ignored) {
            // Some mixers do not expose gain controls
        }
    }

    public void pause() {
        synchronized (lock) {
            if (clip != null && playing && !paused) {
                paused = true;
                clip.stop();
            }
            // JLayer Player has no reliable pause API in jl1.0.1
        }
    }

    public void resume() {
        synchronized (lock) {
            if (clip != null && paused) {
                applyVolumeToClip();
                clip.start();
                paused = false;
                playing = true;
            }
        }
    }

    public boolean isPaused() {
        return paused;
    }

    public boolean supportsPause() {
        synchronized (lock) {
            return clip != null;
        }
    }

    /**
     * Gradually lower Clip volume then stop. No-op for MP3 backend.
     */
    public void fadeOutAndStop(int millis) {
        Thread fader = new Thread(() -> {
            float start = volume;
            int steps = Math.max(1, millis / 50);
            for (int i = 0; i < steps; i++) {
                if (!playing) {
                    break;
                }
                setVolume(start * (1f - (float) (i + 1) / steps));
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            stop();
            setVolume(start);
        }, "fade-out");
        fader.setDaemon(true);
        fader.start();
    }

    public void stop() {
        playing = false;
        paused = false;
        synchronized (lock) {
            if (clip != null) {
                try {
                    clip.stop();
                    clip.close();
                } catch (Exception ignored) {
                }
                clip = null;
            }
            if (mp3Player != null) {
                try {
                    mp3Player.close();
                } catch (Exception ignored) {
                }
                mp3Player = null;
            }
            closeQuietly(audioInputStream);
            audioInputStream = null;
            closeQuietly(mp3Stream);
            mp3Stream = null;
        }
    }

    public void close() {
        stop();
    }

    private void closeQuietly() {
        closeQuietly(audioInputStream);
        audioInputStream = null;
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (Exception ignored) {
        }
    }

    public boolean isPlaying() {
        return playing && !paused;
    }
}
