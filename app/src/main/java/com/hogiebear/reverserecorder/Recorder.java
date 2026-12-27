package com.hogiebear.reverserecorder;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/** Streams the microphone into a WAV file on its own thread. */
final class Recorder {
    private final AudioRecord mic;
    private final RandomAccessFile out;
    private final Thread thread;
    private volatile boolean running = true;

    @SuppressLint("MissingPermission") // MainActivity checks the permission first.
    Recorder(File file, Runnable onError) throws IOException {
        int min = AudioRecord.getMinBufferSize(Wav.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        mic = new AudioRecord(MediaRecorder.AudioSource.MIC, Wav.RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, Math.max(min, Wav.RATE));
        if (mic.getState() != AudioRecord.STATE_INITIALIZED) {
            mic.release();
            throw new IOException("Microphone unavailable");
        }
        RandomAccessFile opened = null;
        try {
            opened = new RandomAccessFile(file, "rw");
            opened.write(Wav.header(0));
            mic.startRecording();
            if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IOException("Microphone busy");
        } catch (IOException | RuntimeException e) {
            mic.release();
            if (opened != null) opened.close();
            file.delete();
            throw new IOException(e);
        }
        out = opened;
        thread = new Thread(() -> run(onError), "recorder");
        thread.start();
    }

    private void run(Runnable onError) {
        short[] buf = new short[2048];
        long bytes = 0;
        boolean failed = false;
        try {
            while (running) {
                int n = mic.read(buf, 0, buf.length);
                if (n < 0) throw new IOException("Read error " + n);
                out.write(Wav.toBytes(buf, n));
                bytes += n * 2L;
            }
        } catch (IOException e) {
            failed = true;
        }
        try {
            out.seek(0);
            out.write(Wav.header(bytes));
        } catch (IOException ignored) {
            // Playback uses the file length, so a stale header is harmless.
        }
        try { out.close(); } catch (IOException ignored) { }
        try { mic.stop(); } catch (IllegalStateException ignored) { }
        mic.release();
        if (failed && running) onError.run();
    }

    /** Waits for the last samples to reach the file. */
    void stop() {
        running = false;
        try { thread.join(2000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
