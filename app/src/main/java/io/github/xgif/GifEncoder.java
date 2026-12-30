package io.github.xgif;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

/**
 * Streaming GIF89a writer for opaque video frames. Each frame has a local palette.
 * The caller owns the stream and should discard the output after any I/O failure.
 */
public final class GifEncoder {
    private final OutputStream out;
    private final int width;
    private final int height;
    private final Palette palette = new Palette();
    private final Lzw lzw = new Lzw();
    private final byte[] table = new byte[256 * 3];
    private byte[] indices;
    private boolean finished;

    public GifEncoder(OutputStream out, int width, int height) throws IOException {
        if (width < 1 || width > 65535 || height < 1 || height > 65535
                || (long) width * height > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid GIF dimensions");
        }
        this.out = Objects.requireNonNull(out);
        this.width = width;
        this.height = height;
        out.write("GIF89a".getBytes(StandardCharsets.US_ASCII));
        word(width);
        word(height);
        out.write(new byte[] {0x70, 0, 0}); // 8 bits per channel, no global color table
        out.write(new byte[] {0x21, (byte) 0xff, 11});
        out.write("NETSCAPE2.0".getBytes(StandardCharsets.US_ASCII));
        out.write(new byte[] {3, 1, 0, 0, 0}); // loop forever
    }

    /** Appends width * height ARGB pixels in row order. Alpha is ignored. */
    public void addFrame(int[] argb, int delayCentiseconds) throws IOException {
        if (finished) throw new IllegalStateException("GIF already finished");
        if (argb.length != width * height || delayCentiseconds < 0 || delayCentiseconds > 65535) {
            throw new IllegalArgumentException("Invalid frame size or delay");
        }
        if (indices == null) indices = new byte[argb.length];
        int colors = palette.index(argb, indices);
        int bits = Math.max(1, 32 - Integer.numberOfLeadingZeros(colors - 1));

        out.write(new byte[] {0x21, (byte) 0xf9, 4, 4}); // keep the frame until the next one
        word(delayCentiseconds);
        word(0); // no transparency, extension terminator
        out.write(0x2c);
        word(0);
        word(0);
        word(width);
        word(height);
        out.write(0x80 | (bits - 1));
        int entries = 1 << bits;
        for (int i = 0; i < entries; i++) {
            int rgb = i < colors ? palette.rgb[i] : 0;
            table[i * 3] = (byte) (rgb >>> 16);
            table[i * 3 + 1] = (byte) (rgb >>> 8);
            table[i * 3 + 2] = (byte) rgb;
        }
        out.write(table, 0, entries * 3);
        lzw.write(indices, Math.max(2, bits));
    }

    /** Completes the animation and flushes the stream without closing it. */
    public void finish() throws IOException {
        if (finished) return;
        if (indices == null) throw new IllegalStateException("GIF requires at least one frame");
        out.write(0x3b);
        out.flush();
        finished = true;
    }

    private void word(int n) throws IOException {
        out.write(n);
        out.write(n >>> 8);
    }

    private static final class Palette {
        private static final int BINS = 1 << 15;
        private final int[] rgb = new int[256];
        private final int[] exact = new int[1024];
        private final int[] count = new int[BINS];
        private final long[] red = new long[BINS];
        private final long[] green = new long[BINS];
        private final long[] blue = new long[BINS];
        private final int[] active = new int[BINS];
        private final int[] projection = new int[3 * 32];
        private final Box[] boxes = new Box[256];

        private Palette() {
            for (int i = 0; i < boxes.length; i++) boxes[i] = new Box();
        }

        // Preserve flat artwork exactly, even when several colors share a 5-bit bin.
        private int exactColors(int[] pixels, byte[] dst) {
            Arrays.fill(exact, 0);
            int size = 0;
            for (int i = 0; i < pixels.length; i++) {
                int color = pixels[i] & 0xffffff;
                int slot = (color * 0x9e3779b9) >>> 22;
                while (exact[slot] != 0 && rgb[exact[slot] - 1] != color) {
                    slot = (slot + 1) & 1023;
                }
                if (exact[slot] == 0) {
                    if (size == 256) return 0;
                    rgb[size] = color;
                    exact[slot] = ++size;
                }
                dst[i] = (byte) (exact[slot] - 1);
            }
            return size;
        }

        private static int bin(int p) {
            return ((p >>> 9) & 0x7c00) | ((p >>> 6) & 0x03e0) | ((p >>> 3) & 31);
        }

        private int index(int[] pixels, byte[] dst) {
            int size = exactColors(pixels, dst);
            if (size > 0) return size;

            // Histogram coarse colors, preserving the full precision of their means.
            Arrays.fill(count, 0);
            int used = 0;
            for (int p : pixels) {
                int b = bin(p);
                if (count[b]++ == 0) {
                    active[used++] = b;
                    red[b] = green[b] = blue[b] = 0;
                }
                red[b] += (p >>> 16) & 255;
                green[b] += (p >>> 8) & 255;
                blue[b] += p & 255;
            }

            // Split the region offering the largest reduction in color error first.
            fit(boxes[0], 0, used);
            size = 1;
            while (size < 256 && size < used) {
                Box best = boxes[0];
                for (int i = 1; i < size; i++) {
                    if (boxes[i].gain > best.gain) best = boxes[i];
                }
                int mid = best.start;
                for (int i = mid; i < best.end; i++) {
                    if (((active[i] >>> best.shift) & 31) <= best.cut) {
                        int tmp = active[mid];
                        active[mid++] = active[i];
                        active[i] = tmp;
                    }
                }
                fit(boxes[size++], mid, best.end);
                fit(best, best.start, mid);
            }

            for (int i = 0; i < size; i++) {
                long r = 0, g = 0, b = 0;
                int n = 0;
                for (int j = boxes[i].start; j < boxes[i].end; j++) {
                    int k = active[j];
                    r += red[k];
                    g += green[k];
                    b += blue[k];
                    n += count[k];
                    count[k] = i; // reuse histogram as a bin-to-palette map
                }
                rgb[i] = (int) ((r + n / 2) / n) << 16
                        | (int) ((g + n / 2) / n) << 8 | (int) ((b + n / 2) / n);
            }
            for (int i = 0; i < pixels.length; i++) dst[i] = (byte) count[bin(pixels[i])];
            return size;
        }

        private static final class Box {
            int start, end, shift, cut;
            double gain;
        }

        // Compare all cuts of the three channel histograms by between-group variance.
        private void fit(Box box, int start, int end) {
            box.start = start;
            box.end = end;
            box.gain = 0;
            if (end - start < 2) return;
            Arrays.fill(projection, 0);
            int total = 0;
            for (int j = start; j < end; j++) {
                int b = active[j];
                int n = count[b];
                projection[b & 31] += n;
                projection[32 + ((b >>> 5) & 31)] += n;
                projection[64 + (b >>> 10)] += n;
                total += n;
            }
            for (int axis = 0; axis < 3; axis++) {
                int offset = axis * 32;
                double mean = 0;
                for (int j = 0; j < 32; j++) mean += (double) j * projection[offset + j];
                mean /= total;
                int weight = axis == 1 ? 3 : axis == 2 ? 2 : 1; // green, red, blue
                int left = 0;
                double delta = 0;
                for (int j = 0; j < 31; j++) {
                    int n = projection[offset + j];
                    if (n == 0) continue;
                    left += n;
                    if (left == total) break;
                    delta += (j - mean) * n;
                    double gain = weight * delta * delta * total / left / (total - left);
                    if (gain > box.gain) {
                        box.gain = gain;
                        box.shift = axis * 5;
                        box.cut = j;
                    }
                }
            }
        }
    }

    private final class Lzw {
        private final int[] keys = new int[8192];
        private final short[] codes = new short[8192];
        private final byte[] block = new byte[255];
        private int used, pending, pendingBits;

        private void write(byte[] pixels, int minBits) throws IOException {
            int clear = 1 << minBits;
            int stop = clear + 1;
            int next = stop + 1;
            int bits = minBits + 1;
            Arrays.fill(keys, -1);
            out.write(minBits);
            emit(clear, bits);
            int prefix = pixels[0] & 255;
            for (int i = 1; i < pixels.length; i++) {
                int symbol = pixels[i] & 255;
                int key = (prefix << 8) | symbol;
                int slot = (key * 0x9e3779b9) >>> 19;
                while (keys[slot] != -1 && keys[slot] != key) slot = (slot + 1) & 8191;
                if (keys[slot] == key) {
                    prefix = codes[slot];
                    continue;
                }
                emit(prefix, bits);
                if (next == 4096) {
                    emit(clear, bits);
                    Arrays.fill(keys, -1);
                    next = stop + 1;
                    bits = minBits + 1;
                } else {
                    // The decoder learns a phrase one code later than the encoder.
                    if (next == (1 << bits)) bits++;
                    keys[slot] = key;
                    codes[slot] = (short) next++;
                }
                prefix = symbol;
            }
            emit(prefix, bits);
            if (bits < 12 && next == (1 << bits)) bits++;
            emit(stop, bits);
            if (pendingBits > 0) emit(0, 8 - pendingBits);
            if (used > 0) flushBlock();
            out.write(0);
        }

        // GIF uses least-significant bit first packing across data sub-blocks.
        private void emit(int code, int bits) throws IOException {
            pending |= code << pendingBits;
            pendingBits += bits;
            while (pendingBits >= 8) {
                block[used++] = (byte) pending;
                if (used == block.length) flushBlock();
                pending >>>= 8;
                pendingBits -= 8;
            }
        }

        private void flushBlock() throws IOException {
            out.write(used);
            out.write(block, 0, used);
            used = 0;
        }
    }
}
