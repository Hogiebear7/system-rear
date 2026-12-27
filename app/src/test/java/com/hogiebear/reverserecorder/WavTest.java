package com.hogiebear.reverserecorder;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.io.File;
import java.io.RandomAccessFile;
import org.junit.Test;

public class WavTest {
    @Test public void playsForwardsAndExactlyReversed() throws Exception {
        for (int len : new int[] {0, 1, 2047, 2048, 2049, 10000}) {
            short[] in = new short[len], rev = new short[len];
            for (int i = 0; i < len; i++) in[i] = (short) (i * 7919 - 32768);
            for (int i = 0; i < len; i++) rev[i] = in[len - 1 - i];
            File f = File.createTempFile("wav", ".wav");
            try (RandomAccessFile r = new RandomAccessFile(f, "rw")) {
                r.write(Wav.header(len * 2L));
                r.write(Wav.toBytes(in, len));
                assertEquals(len, Wav.samples(r.length()));
                assertArrayEquals(in, all(r, len, false));
                assertArrayEquals(rev, all(r, len, true));
            }
            f.delete();
        }
    }

    private static short[] all(RandomAccessFile r, int len, boolean reverse) throws Exception {
        short[] out = new short[len], buf = new short[2048];
        int done = 0, n;
        while ((n = Wav.read(r, done, buf, reverse)) > 0) {
            System.arraycopy(buf, 0, out, done, n);
            done += n;
        }
        assertEquals(len, done);
        return out;
    }
}
