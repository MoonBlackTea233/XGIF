package io.github.xgif;

import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

import static io.github.xgif.VideoExporter.Frames;
import static io.github.xgif.VideoExporter.Problem;
import static io.github.xgif.VideoExporter.Timing;
import static io.github.xgif.VideoExporter.checkActive;

/** Sequential decoding avoids repeated seeks and vendor-specific thumbnail APIs. */
final class CodecFrames {
    private CodecFrames() {}

    static void decode(File file, Frames frames, int fps, int side) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        try {
            try (FileInputStream input = new FileInputStream(file)) {
                extractor.setDataSource(input.getFD());
            } catch (IOException invalidSource) {
                throw new Problem(R.string.decode);
            }
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat track = extractor.getTrackFormat(i);
                String mime = track.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("video/")) continue;
                extractor.selectTrack(i);
                Timeline timeline = timeline(extractor, track, fps);
                int rotation = track.getInteger(MediaFormat.KEY_ROTATION, 0);
                track.setInteger(MediaFormat.KEY_ROTATION, 0);
                track.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
                MediaCodec codec = openDecoder(mime, track);
                try {
                    read(extractor, codec, frames, timeline, side, rotation);
                } finally {
                    codec.release();
                }
                return;
            }
            throw new Problem(R.string.decode);
        } finally {
            extractor.release();
        }
    }

    // Only the fallback decoder scans sample headers. No video samples are retained.
    private static Timeline timeline(MediaExtractor source, MediaFormat track, int fps) throws IOException {
        long durationUs = track.getLong(MediaFormat.KEY_DURATION, 0L);
        if (durationUs > 30_000_499L) throw new Problem(R.string.too_long);
        long min = Long.MAX_VALUE, max = Long.MIN_VALUE;
        int count = 0;
        while (source.getSampleTrackIndex() >= 0) {
            checkActive();
            if (++count > 8192) throw new Problem(R.string.decode);
            long us = source.getSampleTime();
            min = Math.min(min, us);
            max = Math.max(max, us);
            if (max - min < 0 || max - min > 30_000_499L) throw new Problem(R.string.too_long);
            if (!source.advance()) break;
        }
        if (count == 0) throw new Problem(R.string.decode);
        source.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        int sourceFps = 0;
        try {
            sourceFps = track.getInteger(MediaFormat.KEY_FRAME_RATE, 0);
        } catch (ClassCastException e) {
            sourceFps = Math.round(track.getFloat(MediaFormat.KEY_FRAME_RATE));
        }
        return new Timeline(durationUs, max - min, count, sourceFps, fps);
    }

    static final class Timeline {
        final Timing timing;
        final int count;
        final boolean collapsed;

        Timeline(long durationUs, long spanUs, int count, int sourceFps, int fps) throws Problem {
            this.count = count;
            if (durationUs < 500) {
                // Include the last sample's presentation interval in the estimated duration.
                if (spanUs >= 500 && count > 1) durationUs = spanUs + spanUs / (count - 1);
                else durationUs = count * 1_000_000L / (sourceFps > 0 && sourceFps <= 240 ? sourceFps : fps);
            }
            timing = new Timing((durationUs + 500) / 1000, fps);
            collapsed = slot(timing, spanUs) == 0;
        }

        int target(int index, long elapsedUs) {
            int byTime = slot(timing, elapsedUs);
            if (!collapsed && (byTime != 0 || elapsedUs > 0 || index == 0)) return byTime;
            // Some codecs emit identical timestamps for distinct decoded images.
            return (int)Math.min(timing.frames - 1, ((long)index * timing.frames + count / 2) / count);
        }
    }

    // Prefer a platform software decoder when the ordinary thumbnail path has failed.
    private static MediaCodec openDecoder(String mime, MediaFormat track) throws Problem {
        MediaCodecInfo[] infos = new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos();
        for (boolean software : new boolean[]{true, false}) {
            for (MediaCodecInfo info : infos) {
                if (info.isEncoder() || info.isAlias() || info.isSoftwareOnly() != software) continue;
                for (String type : info.getSupportedTypes()) {
                    if (!mime.equalsIgnoreCase(type)) continue;
                    MediaCodec codec = null;
                    try {
                        codec = MediaCodec.createByCodecName(info.getName());
                        codec.configure(track, null, null, 0);
                        codec.start();
                        return codec;
                    } catch (IOException | RuntimeException unsupported) {
                        if (codec != null) codec.release();
                    }
                }
            }
        }
        throw new Problem(R.string.decode);
    }

    private static void read(MediaExtractor source, MediaCodec codec, Frames frames, Timeline timeline,
                             int side, int rotation) throws IOException {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean inputEnded = false;
        long firstUs = 0, lastProgress = System.nanoTime();
        int lastSlot = -1, decoded = 0;
        while (true) {
            checkActive();
            if (System.nanoTime() - lastProgress > 10_000_000_000L) throw new Problem(R.string.decode);
            if (!inputEnded) {
                int input = codec.dequeueInputBuffer(5_000);
                if (input >= 0) {
                    ByteBuffer buffer = codec.getInputBuffer(input);
                    if (buffer == null) throw new Problem(R.string.decode);
                    int count = source.readSampleData(buffer, 0);
                    if (count < 0) {
                        codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inputEnded = true;
                    } else {
                        codec.queueInputBuffer(input, 0, count, source.getSampleTime(), 0);
                        source.advance();
                    }
                    lastProgress = System.nanoTime();
                }
            }
            int output = codec.dequeueOutputBuffer(info, 5_000);
            if (output < 0) continue;
            try {
                if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    if (lastSlot < 0) firstUs = info.presentationTimeUs;
                    int slot = timeline.target(decoded++, info.presentationTimeUs - firstUs);
                    if (slot > lastSlot) {
                        try (Image image = codec.getOutputImage(output)) {
                            if (image == null || image.getFormat() != ImageFormat.YUV_420_888) {
                                throw new Problem(R.string.decode);
                            }
                            Rect rect = image.getCropRect();
                            if (lastSlot < 0) {
                                boolean swap = rotation == 90 || rotation == 270;
                                frames.start(timeline.timing, swap ? rect.height() : rect.width(),
                                        swap ? rect.width() : rect.height(), side);
                            }
                            convert(image, rect, codec.getOutputFormat(output), rotation, frames);
                            frames.accept(slot);
                            lastSlot = slot;
                        }
                    }
                }
            } finally {
                codec.releaseOutputBuffer(output, false);
            }
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
            lastProgress = System.nanoTime();
        }
    }

    static int slot(Timing timing, long elapsedUs) {
        long us = timing.durationMs * 1000L;
        long elapsed = Math.max(0, Math.min(us, elapsedUs));
        return (int)Math.min(timing.frames - 1, (elapsed * timing.frames + us / 2) / us);
    }

    private static void convert(Image image, Rect crop, MediaFormat format, int rotation, Frames frames) {
        Image.Plane[] planes = image.getPlanes();
        Plane y = new Plane(planes[0]), u = new Plane(planes[1]), v = new Plane(planes[2]);
        boolean full = format.getInteger(MediaFormat.KEY_COLOR_RANGE, 0) == MediaFormat.COLOR_RANGE_FULL;
        boolean hd = format.getInteger(MediaFormat.KEY_COLOR_STANDARD, 0) == MediaFormat.COLOR_STANDARD_BT709;
        sample(y, u, v, crop.left, crop.top, crop.width(), crop.height(), rotation, full, hd,
                frames.pixels, frames.width, frames.height);
    }

    /** Handle both planar and interleaved chroma, including row padding and buffer offsets. */
    static final class Plane {
        private final ByteBuffer bytes;
        private final int offset, row, step, bias;

        Plane(Image.Plane plane) {
            this(plane.getBuffer(), plane.getRowStride(), plane.getPixelStride());
        }

        Plane(ByteBuffer bytes, int row, int step) {
            this(bytes, row, step, 0);
        }

        Plane(ByteBuffer bytes, int row, int step, int bias) {
            this.bias = bias;
            this.bytes = bytes;
            this.offset = bytes.position();
            this.row = row;
            this.step = step;
        }

        int at(int x, int y) {
            return (bytes.get(offset + row * y + step * x) + bias) & 255;
        }
    }

    static void sample(Plane y, Plane u, Plane v, int left, int top, int width, int height,
                       int rotation, boolean full, boolean hd, int[] pixels, int dstW, int dstH) {
        boolean swap = rotation == 90 || rotation == 270;
        int w = swap ? dstH : dstW, h = swap ? dstW : dstH;
        for (int row = 0; row < h; row++) {
            int sy = top + (row * height + height / 2) / h;
            for (int col = 0; col < w; col++) {
                int sx = left + (col * width + width / 2) / w;
                int a = y.at(sx, sy);
                int b = u.at(sx >> 1, sy >> 1) - 128;
                int c = v.at(sx >> 1, sy >> 1) - 128;
                int dst = switch (rotation) {
                    case 90 -> col * h + h - 1 - row;
                    case 180 -> (h - 1 - row) * w + w - 1 - col;
                    case 270 -> (w - 1 - col) * h + row;
                    default -> row * w + col;
                };
                // Fixed-point BT.601 or BT.709 matrix, with independent range selection.
                int luma = (full ? 256 * a : 298 * (a - 16)) + 128;
                int red = luma + (full ? (hd ? 403 : 359) : (hd ? 459 : 409)) * c;
                int green = luma - (full ? (hd ? 48 : 88) : (hd ? 55 : 100)) * b
                        - (full ? (hd ? 120 : 183) : (hd ? 136 : 208)) * c;
                int blue = luma + (full ? (hd ? 475 : 454) : (hd ? 541 : 516)) * b;
                pixels[dst] = 0xff000000 | clamp(red) << 16 | clamp(green) << 8 | clamp(blue);
            }
        }
    }

    private static int clamp(int value) {
        return Math.min(255, Math.max(0, value >> 8));
    }
}
