package io.github.xgif;

import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.widget.EditText;
import android.widget.RadioGroup;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowMediaMetadataRetriever;
import org.robolectric.shadows.util.DataSource;

import java.io.*;
import java.nio.file.Files;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AppTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void publicMetadataFixtures() throws Exception { MediaResolverTest.main(new String[0]); }

    @Test public void sharePrefillsOnlyPostId() {
        Intent intent = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "Shared text https://x.com/example/status/1234?s=46");
        try (var controller = Robolectric.buildActivity(MainActivity.class, intent).setup()) {
            MainActivity screen = controller.get();
            EditText input = screen.findViewById(R.id.link);
            assertEquals("https://x.com/i/status/1234", input.getText().toString());
            assertTrue(screen.findViewById(R.id.save).isEnabled());
            assertEquals(R.id.gif, ((RadioGroup)screen.findViewById(R.id.formats)).getCheckedRadioButtonId());
        }
    }

    @Test public void browserHandoffRequiresTap() {
        for (String format : new String[]{"small", "mp4", "gif"}) {
            Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse("xgif://save/456?format=" + format));
            try (var controller = Robolectric.buildActivity(MainActivity.class, view).setup()) {
                MainActivity screen = controller.get();
                assertEquals("https://x.com/i/status/456", ((EditText)screen.findViewById(R.id.link)).getText().toString());
                int selected = ((RadioGroup)screen.findViewById(R.id.formats)).getCheckedRadioButtonId();
                assertEquals(format.equals("small") ? R.id.small : format.equals("gif") ? R.id.gif : R.id.mp4, selected);
                assertNull(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog());
            }
        }
    }

    @Test @Config(qualifiers="zh-rCN")
    public void invalidInputDoesNotStartRequest() {
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse("xgif://save/1/2?format=gif"));
        try (var controller = Robolectric.buildActivity(MainActivity.class, view).setup()) {
            MainActivity screen = controller.get();
            EditText input = screen.findViewById(R.id.link);
            assertEquals("", input.getText().toString());
            screen.findViewById(R.id.save).performClick();
            assertEquals("请粘贴一条有效的 X 公开帖子链接。", input.getError().toString());
        }
    }

    @Test public void timingIsBoundedAndDoesNotDrift() throws Exception {
        for (int fps : new int[]{10,15}) {
            for (int ms : new int[]{40, 300, 999, 2011, 29999, 30000}) {
                var timing = new VideoExporter.Timing(ms, fps);
                int duration = 0;
                for (int i = 0; i < timing.frames; i++) duration += timing.delay(i);
                assertTrue(Math.abs(ms - duration * 10) <= 5);
                assertTrue(timing.frames <= 30 * fps);
            }
        }
        assertThrows(VideoExporter.Problem.class, () -> new VideoExporter.Timing(30001, 15));
        assertThrows(VideoExporter.Problem.class, () -> new VideoExporter.Timing(0, 15));
        assertThrows(VideoExporter.Problem.class, () -> VideoExporter.copy(
                new ByteArrayInputStream(new byte[60]), new ByteArrayOutputStream(), 50));
    }

    @Test public void syntheticFramesEncodeAndDeduplicate() throws Exception {
        File source = folder.newFile("source.mp4"), gif = folder.newFile("animation.gif");
        DataSource key = DataSource.toDataSource(source.getAbsolutePath());
        ShadowMediaMetadataRetriever.addMetadata(key, MediaMetadataRetriever.METADATA_KEY_DURATION, "400");
        for (int i = 0; i < 4; i++) {
            Bitmap frame = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888);
            frame.setPixel(0, 0, i < 2 ? 0xffff0000 : 0xff00ff00);
            ShadowMediaMetadataRetriever.addScaledFrame(key, i * 100000L, 360, 360, frame);
        }
        VideoExporter.encode(source, gif, VideoExporter.Mode.SMALL, p -> {});
        ByteArrayOutputStream expected = new ByteArrayOutputStream();
        GifEncoder encoder = new GifEncoder(expected, 40, 20);
        int[] pixels = new int[800];
        pixels[0] = 0xffff0000;
        encoder.addFrame(pixels, 20);
        pixels[0] = 0xff00ff00;
        encoder.addFrame(pixels, 20);
        encoder.finish();
        assertArrayEquals(expected.toByteArray(), Files.readAllBytes(gif.toPath()));
    }
}
