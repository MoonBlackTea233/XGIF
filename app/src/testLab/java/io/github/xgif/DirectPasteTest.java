package io.github.xgif;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Looper;

import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DirectPasteTest {
    // Capture the final job at the network boundary. Never fetch a real post.
    public static class Capture extends PasteActivity {
        int jobs;
        String post;
        MediaResolver.Item media;
        VideoExporter.Mode format;
        @Override void saveConfirmed(String id, MediaResolver.Item direct, VideoExporter.Mode mode) {
            jobs++;
            post = id;
            media = direct;
            format = mode;
        }
    }

    private final ClipboardManager clipboard =
            RuntimeEnvironment.getApplication().getSystemService(ClipboardManager.class);
    private final CopyRequest request = CopyRequest.begin(VideoExporter.Mode.SMALL);
    private final Intent intent = new Intent().putExtra(CopyRequest.EXTRA, request.id);

    private void setClip(String content, long offset) {
        clipboard.setPrimaryClip(ClipData.newPlainText("", content));
        // The Robolectric 4.16 clipboard shadow stamps uptime. Real Android uses
        // System.currentTimeMillis(), as specified by ClipDescription.getTimestamp().
        ReflectionHelpers.callInstanceMethod(clipboard.getPrimaryClipDescription(), "setTimestamp",
                ReflectionHelpers.ClassParameter.from(long.class, request.wall + offset));
    }

    private void advance(long millis) {
        shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS);
    }

    @Test public void freshPostUsesAlreadySelectedModeExactlyOnce() {
        setClip("https://x.com/test/status/1234/video/1?s=20", 10);
        try (var c = Robolectric.buildActivity(Capture.class, intent).setup()) {
            Capture a = c.get();
            a.onWindowFocusChanged(true);
            a.onWindowFocusChanged(false);
            a.onWindowFocusChanged(true);
            assertEquals(1, a.jobs);
            assertEquals("1234", a.post);
            assertNull(a.media);
            assertEquals(VideoExporter.Mode.SMALL, a.format);
            assertNull(ShadowDialog.getLatestDialog());
        }
    }

    @Test public void lateDirectLinkReplacesOldClipOnlyInForeground() {
        setClip("https://x.com/test/status/1000", -1);
        try (var c = Robolectric.buildActivity(Capture.class, intent).setup()) {
            Capture a = c.get();
            a.onWindowFocusChanged(true);
            advance(300);
            assertEquals(0, a.jobs);
            a.onWindowFocusChanged(false);
            String url = "https://video.twimg.com/tweet_video/media-1.mp4";
            setClip(url, 320);
            advance(250);
            assertEquals(0, a.jobs);
            a.onWindowFocusChanged(true);
            assertEquals(1, a.jobs);
            assertNull(a.post);
            assertEquals(url, a.media.url);
            assertNull(ShadowDialog.getLatestDialog());
        }
    }

    @Test public void staleLinkTimesOutWithoutStartingAnyJob() {
        setClip("https://x.com/test/status/1234/video/1", -1);
        try (var c = Robolectric.buildActivity(Capture.class, intent).setup()) {
            Capture a = c.get();
            a.onWindowFocusChanged(true);
            advance(4500);
            assertEquals(0, a.jobs);
            assertEquals(R.string.direct_stale, LongPressSession.INSTANCE.note());
            assertTrue(ShadowDialog.getLatestDialog().isShowing());
        }
    }

    @Test public void unsupportedClipNeverTriggersNetwork() {
        setClip("https://unknown.example/post/999", 5);
        try (var c = Robolectric.buildActivity(Capture.class, intent).setup()) {
            Capture a = c.get();
            a.onWindowFocusChanged(true);
            assertEquals(0, a.jobs);
            assertEquals(R.string.direct_bad, LongPressSession.INSTANCE.note());
        }
    }

    @Test public void staleLaunchCannotFallBackToManualPaste() {
        assertSame(request, CopyRequest.take(request.id));
        setClip("https://x.com/test/status/1234", 1);
        try (var c = Robolectric.buildActivity(Capture.class, intent).setup()) {
            assertTrue(c.get().isFinishing());
            assertNull(ShadowDialog.getLatestDialog());
            assertEquals(0, c.get().jobs);
        }
    }
}
