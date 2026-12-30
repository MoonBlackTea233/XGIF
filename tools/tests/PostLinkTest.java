import io.github.xgif.PostLink;
import java.util.Objects;

public final class PostLinkTest {
    private static void expect(String id, String input) {
        String actual = PostLink.parse(input);
        if (!Objects.equals(id, actual)) {
            throw new AssertionError("Expected " + id + " for " + input + ", got " + actual);
        }
    }

    public static void main(String[] args) {
        expect("20", "https://twitter.com/jack/status/20");
        expect("123", "https://x.com/i/status/123");
        expect("123", "See also\nhttps://x.com/i/web/status/123?ref=anything");
        expect("123", "x.com/name_1/status/123/photo/1");
        expect("123", "https://mobile.twitter.com/name_1/status/123/video/2?s=20");
        expect("123", "这条：HTTPS://WWW.X.COM/name/status/123。");
        expect("123", "http://twitter.com/status/123#reply");
        expect("123", "https://x.com/user/status/123 https://x.com/i/status/123");
        expect("2034567890123456789", "https://x.com/abc/status/2034567890123456789?t=share&s=19");
        expect(null, null);
        expect(null, "123");
        expect(null, "https://x.com");
        expect(null, "https://x.com/user/status/123 https://x.com/user/status/456");
        expect(null, "https://x.com/user/status/123bad");
        expect(null, "https://x.com/user/status/123456789012345678901");
        expect(null, "https://x.com/user/status/0");
        expect(null, "https://badx.com/user/status/123");
        expect(null, "https://bad.x.com/user/status/123");
        expect(null, "https://x.com.invalid/user/status/123");
        expect(null, "https://x.com@evil.invalid/user/status/123");
        expect(null, "https://evil.invalid/?p=https://x.com/user/status/123");
        expect(null, "javascript:https://x.com/user/status/123");
        expect(null, "https://t.co/random");
        System.out.println("PostLink OK");
    }
}
