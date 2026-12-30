package io.github.xgif;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.view.WindowManager;
import android.os.Looper;

import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.After;
import org.junit.Before;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DirectPasteTest {
    private SaveBanner window;
    private int jobs, reason, index;
    private String post;
    private MediaResolver.Item media;

    @Before public void open() {
        window = new SaveBanner(RuntimeEnvironment.getApplication(), request, () -> {});
        window.awaitLink(new SaveBanner.Result() {
            public void received(String id, MediaResolver.Item item, int position) {
                jobs++;
                post = id;
                media = item;
                index = position;
            }
            public void rejected(int error) { reason = error; }
        });
        window.onWindowFocusChanged(false);
    }

    @After public void close() { window.dismiss(); }

    private final ClipboardManager clipboard =
            RuntimeEnvironment.getApplication().getSystemService(ClipboardManager.class);
    private final CopyRequest request = CopyRequest.begin(VideoExporter.Mode.SMALL);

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

    @Test public void freshPostIsConsumedOnceWithoutAnActivity() {
        var attrs = window.getWindow().getAttributes();
        assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, attrs.type);
        assertEquals(0, attrs.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        setClip("https://x.com/test/status/1234/video/2?s=20", 10);
        window.onWindowFocusChanged(true);
        advance(80);
        window.onWindowFocusChanged(true);
        advance(5000);
        assertEquals(1, jobs);
        assertEquals("1234", post);
        assertEquals(2, index);
        assertNull(media);
        assertEquals(0, reason);
        assertFalse(window.isShowing());
        assertNull(shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity());
    }

    @Test public void lateDirectLinkReplacesOldClipOnlyInForeground() {
        setClip("https://x.com/test/status/1000", -1);
        window.onWindowFocusChanged(true);
        advance(300);
        assertEquals(0, jobs);
        window.onWindowFocusChanged(false);
        String url = "https://video.twimg.com/tweet_video/media-1.mp4";
        setClip(url, 320);
        advance(250);
        assertEquals(0, jobs);
        window.onWindowFocusChanged(true);
        advance(100);
        assertEquals(1, jobs);
        assertNull(post);
        assertEquals(url, media.url);
        assertEquals(0, index);
    }

    @Test public void staleLinkTimesOutWithoutStartingAnyJob() {
        setClip("https://x.com/test/status/1234/video/1", -1);
        window.onWindowFocusChanged(true);
        advance(4500);
        assertEquals(0, jobs);
        assertEquals(R.string.direct_stale, reason);
        assertFalse(window.isShowing());
    }

    @Test public void missingFocusHasAHardDeadline() {
        setClip("https://x.com/test/status/1234", 5);
        advance(4500);
        assertEquals(0, jobs);
        assertEquals(R.string.direct_focus, reason);
        assertFalse(window.isShowing());
    }

    @Test public void unsupportedClipNeverTriggersNetwork() {
        setClip("https://unknown.example/post/999", 5);
        window.onWindowFocusChanged(true);
        advance(100);
        assertEquals(0, jobs);
        assertEquals(R.string.direct_bad, reason);
    }

    @Test public void dismissedWindowCannotReadALaterClip() {
        window.dismiss();
        setClip("https://x.com/test/status/1234", 1);
        window.onWindowFocusChanged(true);
        advance(5000);
        assertEquals(0, jobs);
        assertEquals(0, reason);
    }
}
