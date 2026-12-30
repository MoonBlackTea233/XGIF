package io.github.xgif;

import android.os.SystemClock;

/** Single-use handoff from a confirmed copy operation to our own foreground window. */
final class CopyRequest {
    static final String EXTRA = "io.github.xgif.lab.COPY_REQUEST";
    static final long LIMIT = 4000;
    private static CopyRequest next;
    private static long counter;
    final long id, elapsed, wall;
    final VideoExporter.Mode mode;

    private CopyRequest(VideoExporter.Mode mode, long elapsed, long wall) {
        this.id = ++counter;
        this.mode = mode;
        this.elapsed = elapsed;
        this.wall = wall;
    }

    static CopyRequest begin(VideoExporter.Mode mode) {
        next = new CopyRequest(mode, SystemClock.elapsedRealtime(), System.currentTimeMillis());
        return next;
    }

    static CopyRequest take(long id) {
        if (next == null || next.id != id) return null;
        CopyRequest request = next;
        next = null;
        return request;
    }

    boolean inTime(long now) { return now >= elapsed && now - elapsed <= LIMIT; }
    boolean isFresh(long timestamp, long now) {
        return timestamp > 0 && timestamp >= wall && timestamp - wall <= LIMIT && inTime(now);
    }

    static String post(String text) {
        if (text == null || text.length() > 4096 || !text.matches(
                "(?i)https://(?:(?:www|mobile|m)\\.)?(?:x|twitter)\\.com/"
                + "(?:(?:[A-Za-z0-9_]{1,15}|i/web)/)?status/[1-9][0-9]{0,19}"
                + "(?:/(?:video|photo)/[1-9][0-9]?)?/?(?:[?#][^\\s]*)?")) return null;
        return PostLink.parse(text);
    }
}
