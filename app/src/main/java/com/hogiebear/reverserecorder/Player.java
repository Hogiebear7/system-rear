package com.hogiebear.reverserecorder;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/** Plays one recording once, forwards or backwards, on its own thread. */
final class Player {
    static final AudioAttributes ATTRS = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();

    private volatile boolean running = true;

    Player(File file, boolean reverse, Runnable onDone) {
        new Thread(() -> {
            try {
                play(file, reverse);
            } catch (IOException | RuntimeException ignored) {
                // Falls through to onDone so the screen resets.
            }
            onDone.run();
        }, "player").start();
    }

    private void play(File file, boolean reverse) throws IOException {
        int min = AudioTrack.getMinBufferSize(Wav.RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack track = new AudioTrack.Builder().setAudioAttributes(ATTRS)
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(Wav.RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(Math.max(min, 16384)).build();
        try (RandomAccessFile f = new RandomAccessFile(file, "r")) {
            track.play();
            short[] buf = new short[2048];
            long done = 0;
            int n;
            while (running && (n = Wav.read(f, done, buf, reverse)) > 0) {
                if (track.write(buf, 0, n) < 0) return;
                done += n;
            }
            if (!running) return;
            track.stop(); // Lets the buffered tail play out.
            long deadline = System.currentTimeMillis() + 1500;
            while (running && track.getPlaybackHeadPosition() < done && System.currentTimeMillis() < deadline) {
                try { Thread.sleep(20); } catch (InterruptedException e) { return; }
            }
        } finally {
            track.pause();
            track.flush();
            track.release();
        }
    }

    void stop() {
        running = false;
    }
}
