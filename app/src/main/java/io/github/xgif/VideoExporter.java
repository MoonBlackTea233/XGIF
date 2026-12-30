package io.github.xgif;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Log;

import java.io.*;
import java.util.Arrays;
import java.util.function.IntConsumer;

final class VideoExporter {
    enum Mode { GIF, SMALL, MP4 }
    static final long INPUT_LIMIT = 32L << 20;
    private static final long OUTPUT_LIMIT = 48L << 20;

    static final class Problem extends IOException {
        final int message;
        final String detail;
        Problem(int message) { this(message, ""); }
        Problem(int message, String detail) {
            this.message = message;
            this.detail = detail;
        }
    }

    static void checkActive() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    }

    static void importLocal(ContentResolver resolver, Uri source, File temp) throws IOException {
        try (InputStream in = resolver.openInputStream(source);
             OutputStream out = new FileOutputStream(temp)) {
            if (in == null) throw new Problem(R.string.storage);
            copy(in, out, INPUT_LIMIT);
        }
    }

    static void copy(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buf = new byte[32768];
        for (int n; (n = in.read(buf)) != -1;) {
            checkActive();
            limit -= n;
            if (limit < 0) throw new Problem(R.string.too_large);
            out.write(buf, 0, n);
        }
    }

    // Keep the timing error of the whole loop within half a centisecond.
    static final class Timing {
        final int frames;
        final int durationMs;
        Timing(long millis, int fps) throws Problem {
            if (millis <= 0) throw new Problem(R.string.decode);
            if (millis > 30_000) throw new Problem(R.string.too_long);
            durationMs = (int)millis;
            frames = Math.max(2, (durationMs * fps + 500) / 1000);
        }
        long micros(int i) { return (long)i * durationMs * 1000 / frames; }
        int delay(int i) {
            long a = (micros(i) + 5000) / 10000;
            long b = (micros(i + 1) + 5000) / 10000;
            return Math.max(2, (int)(b - a));
        }
    }

    static void encode(File video, File target, Mode mode, IntConsumer percent) throws IOException {
        int side = mode == Mode.SMALL ? 360 : 640;
        int fps = mode == Mode.SMALL ? 10 : 15;
        boolean complete = false;
        try {
            StringBuilder report = new StringBuilder();
            for (int attempt = 0; attempt < 3; attempt++) {
                checkActive();
                if (attempt > 0) percent.accept(-attempt);
                try (OutputStream out = new BufferedOutputStream(new FileOutputStream(target), 65536)) {
                    Frames frames = new Frames(out, target, percent);
                    try {
                        switch (attempt) {
                            case 0 -> retrieve(video, frames, fps, side);
                            case 1 -> SoftwareFrames.decode(video, frames, fps, side);
                            case 2 -> CodecFrames.decode(video, frames, fps, side);
                        }
                        frames.finish();
                    } catch (IOException | RuntimeException failure) {
                        if (failure instanceof InterruptedIOException) throw failure;
                        if (failure instanceof Problem p && p.message != R.string.decode) throw p;
                        if (failure instanceof IOException && !(failure instanceof Problem)
                                && attempt != 1) throw failure;
                        checkActive();
                        // Local diagnostic contains only the decoder, sample count and stage.
                        // Never include exception messages, media addresses or file paths.
                        if (report.length() > 0) report.append("  ");
                        report.append("RJC".charAt(attempt)).append(frames.accepted).append('-')
                                .append(frames.gif == null ? "init" : frames.accepted == 0 ? "read"
                                        : frames.startSlot == 0 ? "still" : "frame");
                        logFailure(attempt, frames, failure);
                        if (attempt < 2) continue;
                        throw new Problem(R.string.decode, report.toString());
                    }
                }
                complete = true;
                return;
            }
        } finally {
            if (!complete) target.delete();
        }
    }

    private static void logFailure(int attempt, Frames frames, Exception failure) {
        // Exception messages can contain local paths. Report only decoder and stage.
        Log.w("XGIF", (attempt == 0 ? "Retriever" : attempt == 1 ? "JCodec" : "Codec")
                + " failed after " + frames.accepted + " samples ("
                + failure.getClass().getSimpleName() + ")");
    }

    private static void retrieve(File video, Frames frames, int fps, int side) throws IOException {
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(video.getAbsolutePath());
            String duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (duration == null) throw new Problem(R.string.decode);
            Timing t = new Timing(Long.parseLong(duration), fps);
            for (int i = 0; i < t.frames; i++) {
                checkActive();
                Bitmap frame = reader.getScaledFrameAtTime(t.micros(i),
                        MediaMetadataRetriever.OPTION_CLOSEST, side, side);
                // Some devices return no thumbnail at the final sampling point.
                if (frame == null && i == t.frames - 1 && frames.startSlot > 0) break;
                if (frame == null) throw new Problem(R.string.decode);
                try {
                    if (frame.getConfig() == Bitmap.Config.HARDWARE) {
                        Bitmap copy = frame.copy(Bitmap.Config.ARGB_8888, false);
                        if (copy == null) throw new Problem(R.string.decode);
                        frame.recycle();
                        frame = copy;
                    }
                    if (i == 0) {
                        frames.start(t, frame.getWidth(), frame.getHeight(), side);
                    }
                    if (frames.width != frame.getWidth() || frames.height != frame.getHeight()) {
                        Bitmap scaled = Bitmap.createScaledBitmap(frame, frames.width, frames.height, true);
                        if (scaled != frame) frame.recycle();
                        frame = scaled;
                    }
                    frame.getPixels(frames.pixels, 0, frames.width, 0, 0, frames.width, frames.height);
                    frames.accept(i);
                } finally {
                    frame.recycle();
                }
            }
        } finally {
            try { reader.release(); } catch (IOException | RuntimeException ignored) {}
        }
    }

    /** Common, bounded streaming sink for both decoders. Each slot is a target display time. */
    static final class Frames {
        final OutputStream out;
        final File target;
        final IntConsumer percent;
        private Timing timing;
        private GifEncoder gif;
        private int[] previous;
        private int startSlot, accepted;
        int width, height;
        int[] pixels;

        Frames(OutputStream out, File target, IntConsumer percent) {
            this.out = out;
            this.target = target;
            this.percent = percent;
        }

        void start(Timing timing, int sourceWidth, int sourceHeight, int side) throws IOException {
            this.timing = timing;
            if (sourceWidth <= 0 || sourceHeight <= 0) throw new Problem(R.string.decode);
            double scale = Math.min(1, (double)side / Math.max(sourceWidth, sourceHeight));
            width = Math.max(1, (int)Math.round(sourceWidth * scale));
            height = Math.max(1, (int)Math.round(sourceHeight * scale));
            gif = new GifEncoder(out, width, height);
            pixels = new int[width * height];
            previous = new int[pixels.length];
        }

        void accept(int slot) throws IOException {
            checkActive();
            if (accepted > 0 && !Arrays.equals(previous, pixels)) {
                writeUntil(slot);
                startSlot = slot;
            }
            int[] temp = previous;
            previous = pixels;
            pixels = temp;
            accepted++;
            percent.accept((slot + 1) * 100 / timing.frames);
        }

        private void writeUntil(int endSlot) throws IOException {
            int delay = 0;
            for (int i = startSlot; i < endSlot; i++) delay += timing.delay(i);
            gif.addFrame(previous, delay);
            if (target.length() > OUTPUT_LIMIT) throw new Problem(R.string.output_large);
        }

        void finish() throws IOException {
            checkActive();
            // Some retrievers repeatedly return only the first keyframe. Retry sequentially.
            if (startSlot == 0) throw new Problem(R.string.decode);
            writeUntil(timing.frames);
            gif.finish();
            if (target.length() > OUTPUT_LIMIT) throw new Problem(R.string.output_large);
        }
    }

    static final class Saved {
        final Uri uri;
        final String mime, path;
        final long bytes;
        Saved(Uri uri, String mime, String path, long bytes) {
            this.uri = uri;
            this.mime = mime;
            this.path = path;
            this.bytes = bytes;
        }
    }

    // Only expose a complete file. Remove the pending row on cancellation or storage failure.
    static Saved publish(ContentResolver resolver, File file, boolean isVideo) throws IOException {
        checkActive();
        Uri collection = isVideo ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                                  : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        String dir = isVideo ? "Movies/XGIF/" : "Pictures/XGIF/";
        String name = "XGIF_" + System.currentTimeMillis() + (isVideo ? ".mp4" : ".gif");
        String mime = isVideo ? "video/mp4" : "image/gif";
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, dir);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri row = resolver.insert(collection, values);
        if (row == null) throw new Problem(R.string.storage);
        boolean published = false;
        try {
            try (InputStream in = new FileInputStream(file);
                 OutputStream out = resolver.openOutputStream(row, "w")) {
                if (out == null) throw new Problem(R.string.storage);
                copy(in, out, OUTPUT_LIMIT);
            }
            checkActive();
            values.clear();
            values.put(MediaStore.MediaColumns.IS_PENDING, 0);
            if (resolver.update(row, values, null, null) != 1) throw new Problem(R.string.storage);
            published = true;
            return new Saved(row, mime, dir + name, file.length());
        } finally {
            if (!published) resolver.delete(row, null, null);
        }
    }
}
