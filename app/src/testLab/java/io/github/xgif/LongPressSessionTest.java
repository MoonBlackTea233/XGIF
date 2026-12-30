package io.github.xgif;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LongPressSessionTest {
    @Test public void pauseLeavesBallAvailableUntilExplicitRemoval() {
        LongPressSession s = new LongPressSession();
        assertFalse(s.running());
        s.start();
        assertTrue(s.running());
        s.pause();
        assertFalse(s.running());
        assertTrue(s.configured());
        s.resume();
        assertTrue(s.running());
        s.clear();
        s.resume();
        assertFalse(s.running());
        assertFalse(s.configured());
    }

    @Test public void sessionOnlyStoresCountersAndStatus() {
        LongPressSession s = new LongPressSession();
        s.start();
        s.event();
        s.detected();
        s.menuShown();
        s.linked();
        assertTrue(s.receivedX());
        assertEquals(1, s.count());
        assertEquals(1, s.shown());
        assertEquals(1, s.links());
        assertEquals(R.string.direct_ready, s.note());
        s.pause();
        assertEquals(1, s.links());
        s.start();
        assertFalse(s.receivedX());
        assertEquals(0, s.count() + s.shown() + s.links() + s.note());
    }

    @Test public void mediaPositionRequiresAnExplicitVideoPath() {
        assertEquals(3, CopyRequest.position("https://x.com/i/status/1234/video/3?s=20"));
        assertEquals(0, CopyRequest.position("https://x.com/test/status/1234/photo/2"));
        assertEquals(0, CopyRequest.position("https://x.com/test/status/1234?next=/video/3"));
        assertEquals(0, CopyRequest.position("https://outside.test/status/10/video/3"));
    }

    @Test public void previousAndExpiredClipCannotTriggerSave() {
        CopyRequest r = CopyRequest.begin(VideoExporter.Mode.GIF);
        assertFalse(r.isFresh(0, r.elapsed));
        assertFalse(r.isFresh(r.wall - 1, r.elapsed + 100));
        assertFalse(r.isFresh(r.wall + 10, r.elapsed + 4001));
        assertFalse(r.isFresh(r.wall, r.elapsed - 1));
        assertFalse(r.isFresh(r.wall + 4001, r.elapsed + 100));
        assertTrue(r.isFresh(r.wall, r.elapsed));
        assertTrue(r.isFresh(r.wall + 50, r.elapsed + 150));
    }

    @Test public void acceptsOnlyOneSecurePostUrl() {
        assertEquals("1234", CopyRequest.post("https://x.com/i/status/1234/video/1?s=20"));
        assertEquals("1234", CopyRequest.post("https://twitter.com/abc/status/1234"));
        for (String value : new String[]{null, "http://x.com/i/status/1234", "https://x.com.evil.test/i/status/1234",
                "https://example.org/(https://x.com/i/status/1234)", "see https://x.com/i/status/1234",
                "https://x.com/i/status/1234 https://x.com/i/status/5678", "https://t.co/1234"})
            assertNull(CopyRequest.post(value));
    }
}
