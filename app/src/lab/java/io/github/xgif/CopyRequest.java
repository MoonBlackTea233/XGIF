package io.github.xgif;

import android.content.ClipData;
import android.os.SystemClock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Single-use handoff from a confirmed copy operation to our own foreground window. */
final class CopyRequest {
    static final long LIMIT = 4000;
    private static final Pattern VIDEO = Pattern.compile("/video/([1-9][0-9]?)/?$", Pattern.CASE_INSENSITIVE);
    final long elapsed, wall;
    final VideoExporter.Mode mode;

    private CopyRequest(VideoExporter.Mode mode, long elapsed, long wall) {
        this.mode = mode;
        this.elapsed = elapsed;
        this.wall = wall;
    }

    static CopyRequest begin(VideoExporter.Mode mode) {
        return new CopyRequest(mode, SystemClock.elapsedRealtime(), System.currentTimeMillis());
    }

    static String readLink(ClipData clip) {
        if (clip == null || clip.getItemCount() != 1) return null;
        ClipData.Item item = clip.getItemAt(0);
        CharSequence text = item.getText();
        if (text == null && item.getUri() != null && "https".equals(item.getUri().getScheme()))
            text = item.getUri().toString();
        if (text == null || text.length() > 16384) return null;
        String value = text.toString().trim();
        return value.isEmpty() ? null : value;
    }

    static int position(String url) {
        if (post(url) == null) return 0;
        Matcher m = VIDEO.matcher(url.split("[?#]", 2)[0]);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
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
