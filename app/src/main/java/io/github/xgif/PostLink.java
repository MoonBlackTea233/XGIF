package io.github.xgif;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Extracts a single X post ID without opening the supplied URL or forwarding any shared text. */
public final class PostLink {
    private static final String ID = "[1-9][0-9]{0,19}";
    private static final Pattern LINK = Pattern.compile(
            "(?:^|[\\s(\\[<\"'“‘（【：，。])"
            + "(?:https?://)?(?:(?:www|mobile|m)\\.)?(?:x|twitter)\\.com/"
            + "(?:(?:[A-Za-z0-9_]{1,15}|i/web)/)?status/(" + ID + ")"
            + "(?=$|[/?#\\s)\\]>\"'”’）】。，！、,!:;]|\\.(?:$|\\s))",
            Pattern.CASE_INSENSITIVE);

    private PostLink() {}

    static boolean isId(String value) {
        return value != null && value.matches(ID);
    }

    /** Multiple distinct posts in one share are ambiguous. Ask the user to pick just one. */
    public static String parse(String sharedText) {
        if (sharedText == null || sharedText.length() > 16_384) return null;
        Matcher matcher = LINK.matcher(sharedText);
        String id = null;
        while (matcher.find()) {
            if (id != null && !id.equals(matcher.group(1))) return null;
            id = matcher.group(1);
        }
        return id;
    }
}
