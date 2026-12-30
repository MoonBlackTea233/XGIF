package io.github.xgif;

import org.jcodec.api.specific.AVCMP4Adaptor;
import org.jcodec.common.Codec;
import org.jcodec.common.DemuxerTrack;
import org.jcodec.common.DemuxerTrackMeta;
import org.jcodec.common.io.NIOUtils;
import org.jcodec.common.io.SeekableByteChannel;
import org.jcodec.common.model.ColorSpace;
import org.jcodec.common.model.Packet;
import org.jcodec.common.model.Picture;
import org.jcodec.common.model.Size;
import org.jcodec.containers.mp4.demuxer.MP4Demuxer;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Comparator;
import java.util.PriorityQueue;

import static io.github.xgif.VideoExporter.*;

/** The MP4 demuxer and AVC decoder here are independent of the Android media stack. */
final class SoftwareFrames {
    private SoftwareFrames() {}

    private static final class Sample {
        final long pts;
        final int[] pixels;
        Sample(long pts, int[] pixels) { this.pts = pts; this.pixels = pixels; }
    }

    static void decode(File source, Frames output, int fps, int side) throws IOException {
        try (SeekableByteChannel in = NIOUtils.readableChannel(source)) {
            DemuxerTrack track = MP4Demuxer.createMP4Demuxer(in).getVideoTrack();
            if (track == null) throw new Problem(R.string.decode);
            DemuxerTrackMeta meta = track.getMeta();
            if (meta.getCodec() != Codec.H264) throw new Problem(R.string.decode);
            int count = meta.getTotalFrames();
            if (count <= 0 || count > 8192) throw new Problem(R.string.decode);
            AVCMP4Adaptor decoder = new AVCMP4Adaptor(meta);
            Size dim = decoder.getMediaInfo().getDim();
            if (dim.getWidth() <= 0 || dim.getHeight() <= 0 || dim.getWidth() > 4096
                    || dim.getHeight() > 4096 || (long)dim.getHeight() * dim.getWidth() > 2560L * 1440)
                throw new Problem(R.string.decode);
            int rotation = switch (meta.getOrientation()) {
                case D_90 -> 90;
                case D_180 -> 180;
                case D_270 -> 270;
                default -> 0;
            };
            Packet packet = track.nextFrame();
            if (packet == null) throw new Problem(R.string.decode);
            double seconds = meta.getTotalDuration();
            if (!(seconds > 0)) seconds = packet.getDurationD() * count;
            Timing timing = new Timing(Math.round(seconds * 1000), fps);
            byte[][] data = decoder.allocatePicture();
            // AVC packets arrive in decode order. Sort a small window by display time
            // and keep only scaled pixels, never a list of full resolution frames.
            PriorityQueue<Sample> buffer = new PriorityQueue<>(Comparator.comparingLong(s -> s.pts));
            long firstUs = Long.MIN_VALUE;
            int last = -1, index = 0;
            int[] reusable = null;
            for (int n = 0; packet != null || !buffer.isEmpty(); ) {
                checkActive();
                if (packet != null) {
                    if (++n > 8192) throw new Problem(R.string.decode);
                    Picture pic = decoder.decodeFrame(packet, data);
                    if (pic == null || (pic.getColor() != ColorSpace.YUV420
                            && pic.getColor() != ColorSpace.YUV420J)) throw new Problem(R.string.decode);
                    int w = pic.getCroppedWidth(), h = pic.getCroppedHeight();
                    if (n == 1) {
                        boolean swap = rotation == 90 || rotation == 270;
                        output.start(timing, swap ? h : w, swap ? w : h, side);
                    }
                    int[] pixels = reusable == null ? new int[output.width * output.height] : reusable;
                    reusable = null;
                    CodecFrames.sample(plane(pic, 0), plane(pic, 1), plane(pic, 2),
                            pic.getStartX(), pic.getStartY(), w, h, rotation,
                            pic.getColor() == ColorSpace.YUV420J, h >= 720, pixels, output.width, output.height);
                    buffer.add(new Sample(Math.round(packet.getPtsD() * 1_000_000), pixels));
                    packet = track.nextFrame();
                    if (buffer.size() < 5 && packet != null) continue;
                }
                Sample next = buffer.remove();
                if (firstUs == Long.MIN_VALUE) firstUs = next.pts;
                int slot = CodecFrames.slot(timing, next.pts - firstUs);
                if (index > 0 && next.pts == firstUs) {
                    slot = (int)Math.min(timing.frames - 1, (long)index * timing.frames / count);
                }
                index++;
                if (slot <= last) {
                    reusable = next.pixels;
                    continue;
                }
                reusable = output.pixels;
                output.pixels = next.pixels;
                output.accept(slot);
                last = slot;
            }
        }
    }

    private static CodecFrames.Plane plane(Picture picture, int plane) {
        // JCodec stores the whole unsigned 0..255 range shifted by -128.
        return new CodecFrames.Plane(ByteBuffer.wrap(picture.getPlaneData(plane)),
                picture.getPlaneWidth(plane), 1, 128);
    }
}
