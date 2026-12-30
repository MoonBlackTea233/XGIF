package io.github.xgif;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** With no platform frames supplied, the bundled sample must decode entirely in Java. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SoftwareFramesTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void convertsActualSampleAfterMissingAndroidMetadata() throws Exception {
        File source = new File("src/lab/res/raw/loop.mp4");
        assertTrue(source.isFile());
        for (VideoExporter.Mode mode : new VideoExporter.Mode[]{VideoExporter.Mode.SMALL, VideoExporter.Mode.GIF}) {
            File dst = folder.newFile();
            List<Integer> progress = new ArrayList<>();
            VideoExporter.encode(source, dst, mode, progress::add);
            assertTrue(progress.contains(-1));
            assertFalse(progress.contains(-2));
            byte[] bytes = Files.readAllBytes(dst.toPath());
            assertEquals("GIF89a", new String(bytes, 0, 6, java.nio.charset.StandardCharsets.US_ASCII));
            assertEquals(mode == VideoExporter.Mode.GIF ? 384 : 360, (bytes[6]&255) + ((bytes[7]&255)<<8));
            assertEquals(0x3b, bytes[bytes.length-1]);
            assertTrue(dst.length() > 10000);
        }
    }
}
