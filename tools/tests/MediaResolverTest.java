package io.github.xgif;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Offline fixtures. Run with org.json on the JVM classpath. */
public final class MediaResolverTest {
    private static final String MP4 = "https://video.twimg.com/tweet_video/abc_123-x.mp4?tag=6";
    private static final String GIF = "{\"type\":\"gif\",\"width\":480,\"height\":320,\"url\":\"" + MP4 + "\"}";

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static String fixture(String media) {
        return "{\"code\":200,\"status\":{\"type\":\"status\",\"id\":\"123\",\"media\":" + media + "}}";
    }

    private static void fails(String code, String json) {
        try {
            MediaResolver.parseResponse("123", json);
            throw new AssertionError("Expected " + code);
        } catch (MediaResolver.Failure e) {
            check(e.code.equals(code));
        }
    }

    public static void main(String[] args) throws IOException {
        String mixed = "{\"all\":[{\"type\":\"photo\"}," + GIF
                + ",{\"type\":\"video\",\"url\":\"" + MP4 + "\"}],\"videos\":[" + GIF + "]}";
        List<MediaResolver.Item> result = MediaResolver.parseResponse("123", fixture(mixed));
        check(result.size() == 1);
        check(MP4.equals(result.get(0).url));
        check(result.get(0).width == 480 && result.get(0).height == 320);
        check(MediaResolver.parseResponse("123", fixture("null")).isEmpty());
        String fallback = "{\"videos\":[{\"type\":\"gif\",\"formats\":["
                + "{\"container\":\"mp4\",\"url\":\"" + MP4 + "\"}]}]}";
        check(MP4.equals(MediaResolver.parseResponse("123", fixture(fallback)).get(0).url));
        fails("INVALID_RESPONSE", fixture(mixed).replace("video.twimg.com", "attacker.invalid"));
        fails("INVALID_RESPONSE", "{\"code\":200,\"status\":{\"id\":\"124\"}}");
        fails("INVALID_RESPONSE", "<html>error</html>");
        fails("UNAVAILABLE", "{\"code\":200,\"status\":null}");
        fails("UNAVAILABLE", "{\"code\":200,\"status\":{\"id\":\"123\",\"author\":{\"protected\":true}}}");
        fails("UNAVAILABLE", "{\"code\":404}");
        fails("RATE_LIMIT", "{\"code\":429}");
        fails("SERVICE", "{\"code\":503}");

        check(MediaResolver.isVideoUrl(MP4));
        check(!MediaResolver.isVideoUrl(MP4.replace("https:", "http:")));
        check(!MediaResolver.isVideoUrl(MP4.replace(".com/", ".com:8443/")));
        check(!MediaResolver.isVideoUrl(MP4.replace(".com/", ".com.attacker.invalid/")));
        check(!MediaResolver.isVideoUrl(MP4.replace(".com/", ".com@attacker.invalid/")));
        check(!MediaResolver.isVideoUrl(MP4.replace(".mp4", ".m3u8")));
        check(!MediaResolver.isVideoUrl(MP4.replace("abc", "../abc")));
        ByteArrayInputStream mp4 = new ByteArrayInputStream("1234ftypisom".getBytes(StandardCharsets.US_ASCII));
        MediaResolver.checkMp4(mp4);
        check(mp4.read() == '1');
        try {
            MediaResolver.checkMp4(new ByteArrayInputStream(new byte[0]));
            throw new AssertionError("Accepted empty media");
        } catch (MediaResolver.Failure expected) {
            check("INVALID_RESPONSE".equals(expected.code));
        }
        System.out.println("MediaResolver OK");
    }
}
