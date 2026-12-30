package io.github.xgif;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;

import static org.junit.Assert.*;

public final class CodecFramesTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void handlesCropRotationAndInterleavedChroma() {
        ByteBuffer luma = ByteBuffer.wrap(new byte[]{
                0, 0, 10, 20, 30, 0,
                0, 0, 40, 50, 60, 0
        });
        ByteBuffer uv = ByteBuffer.wrap(new byte[]{0, 0, -128, -128, -128, -128});
        CodecFrames.Plane y = new CodecFrames.Plane(luma, 6, 1);
        CodecFrames.Plane u = new CodecFrames.Plane(uv.duplicate(), 6, 2);
        ByteBuffer vBuffer = uv.duplicate();
        vBuffer.position(1);
        CodecFrames.Plane v = new CodecFrames.Plane(vBuffer, 6, 2);
        int[] pixels = new int[6];
        CodecFrames.sample(y, u, v, 2, 0, 3, 2, 90, true, false, pixels, 2, 3);
        int[] rotated = {40, 10, 50, 20, 60, 30};
        for (int i = 0; i < pixels.length; i++) {
            assertEquals(0xff000000 | (rotated[i] * 0x010101), pixels[i]);
        }
    }

    @Test public void transformsLimitedRangeColors() {
        CodecFrames.Plane y = new CodecFrames.Plane(ByteBuffer.wrap(new byte[]{16, -21, 81}), 3, 1);
        CodecFrames.Plane u = new CodecFrames.Plane(ByteBuffer.wrap(new byte[]{-128, 90}), 2, 1);
        CodecFrames.Plane v = new CodecFrames.Plane(ByteBuffer.wrap(new byte[]{-128, -16}), 2, 1);
        int[] pixels = new int[3];
        CodecFrames.sample(y, u, v, 0, 0, 3, 1, 0, false, false, pixels, 3, 1);
        assertArrayEquals(new int[]{0xff000000, 0xffffffff, 0xffff0000}, pixels);
    }

    @Test public void preservesTimingWithMissingAndDuplicateFrames() throws Exception {
        VideoExporter.Timing timing = new VideoExporter.Timing(400, 10);
        assertEquals(0, CodecFrames.slot(timing, 0));
        assertEquals(2, CodecFrames.slot(timing, 201_000));
        assertEquals(3, CodecFrames.slot(timing, 400_000));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        VideoExporter.Frames frames = new VideoExporter.Frames(out, folder.newFile(), p -> {});
        frames.start(timing, 2, 2, 1);
        frames.pixels[0] = 0xffff0000;
        frames.accept(0);
        frames.pixels[0] = 0xffff0000;
        frames.accept(1);
        frames.pixels[0] = 0xff00ff00;
        frames.accept(3);
        frames.finish();
        ByteArrayOutputStream reference = new ByteArrayOutputStream();
        GifEncoder gif = new GifEncoder(reference, 1, 1);
        gif.addFrame(new int[]{0xffff0000}, 30);
        gif.addFrame(new int[]{0xff00ff00}, 10);
        gif.finish();
        assertArrayEquals(reference.toByteArray(), out.toByteArray());
    }

    @Test public void stillFrameIsNotPublishedAsAnimation() throws Exception {
        VideoExporter.Frames frames = new VideoExporter.Frames(
                new ByteArrayOutputStream(), folder.newFile(), p -> {});
        frames.start(new VideoExporter.Timing(400, 10), 2, 2, 1);
        frames.accept(0);
        frames.accept(2);
        VideoExporter.Problem problem = assertThrows(VideoExporter.Problem.class, frames::finish);
        assertEquals(R.string.decode, problem.message);
    }
}
