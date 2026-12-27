package com.hogiebear.reverserecorder;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Mono 16-bit PCM WAV helpers. Lengths come from the file size, so an interrupted recording still plays. */
final class Wav {
    static final int RATE = 44100;
    static final int HEADER = 44;

    private Wav() {}

    static byte[] header(long dataBytes) {
        ByteBuffer b = ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[] {'R', 'I', 'F', 'F'}).putInt((int) (36 + dataBytes));
        b.put(new byte[] {'W', 'A', 'V', 'E', 'f', 'm', 't', ' '}).putInt(16);
        b.putShort((short) 1).putShort((short) 1).putInt(RATE).putInt(RATE * 2);
        b.putShort((short) 2).putShort((short) 16);
        b.put(new byte[] {'d', 'a', 't', 'a'}).putInt((int) dataBytes);
        return b.array();
    }

    static byte[] toBytes(short[] samples, int count) {
        ByteBuffer b = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < count; i++) b.putShort(samples[i]);
        return b.array();
    }

    static long samples(long fileLength) {
        return Math.max(0, (fileLength - HEADER) / 2);
    }

    /** Fills out with the next samples after `done` already played, in either direction. Returns the count, 0 at the end. */
    static int read(RandomAccessFile f, long done, short[] out, boolean reverse) throws IOException {
        long total = samples(f.length());
        int n = (int) Math.min(out.length, total - done);
        if (n <= 0) return 0;
        long start = reverse ? total - done - n : done;
        byte[] raw = new byte[n * 2];
        f.seek(HEADER + start * 2);
        f.readFully(raw);
        ByteBuffer b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < n; i++) out[reverse ? n - 1 - i : i] = b.getShort();
        return n;
    }
}
