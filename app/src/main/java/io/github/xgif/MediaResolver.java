package io.github.xgif;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Public post lookup and bounded downloads. All calls must run off the UI thread. */
public final class MediaResolver {
    private static final String STATUS_API = "https://api.fxtwitter.com/2/status/";
    private static final int MAX_JSON = 1024 * 1024;
    private static final int MAX_VIDEO = 32 * 1024 * 1024;

    private MediaResolver() {}

    public static final class Item {
        public final String url;
        public final int width, height;
        final int position;

        private Item(String url, int width, int height, int position) {
            this.position = position;
            this.url = url;
            this.width = width;
            this.height = height;
        }
    }

    public static final class Failure extends IOException {
        private static final long serialVersionUID = 1L;
        public final String code;

        private Failure(String code) {
            super(code);
            this.code = code;
        }
    }

    /** Accept only the exact CDN path for an explicitly pasted X animation. */
    static Item directGif(String url) {
        if (!isVideoUrl(url) || !URI.create(url).getRawPath()
                .matches("/tweet_video/[A-Za-z0-9_-]+[.]mp4")) return null;
        return new Item(url, 0, 0, 0);
    }

    public static List<Item> resolve(String postId) throws IOException {
        if (!PostLink.isId(postId)) throw new Failure("INVALID_LINK");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        fetch(new URL(STATUS_API + postId), bytes, false);
        return parseResponse(postId, bytes.toString(StandardCharsets.UTF_8.name()));
    }

    // Only the requested post counts. An embedded quote or thread can belong to another author.
    static List<Item> parseResponse(String postId, String body) throws Failure {
        final JSONObject response;
        try {
            response = new JSONObject(body);
        } catch (JSONException e) {
            throw new Failure("INVALID_RESPONSE");
        }
        checkStatus(response.optInt("code", -1));
        JSONObject post = response.optJSONObject("status");
        if (post == null || "tombstone".equals(post.optString("type"))) {
            throw new Failure("UNAVAILABLE");
        }
        if (!postId.equals(post.optString("id"))) throw new Failure("INVALID_RESPONSE");
        JSONObject author = post.optJSONObject("author");
        if (author != null && author.optBoolean("protected")) throw new Failure("UNAVAILABLE");
        JSONObject media = post.optJSONObject("media");
        if (media == null) return Collections.emptyList();
        JSONArray entries = media.optJSONArray("all");
        boolean complete = entries != null;
        if (entries == null) entries = media.optJSONArray("videos");
        if (entries == null) return Collections.emptyList();
        List<Item> results = new ArrayList<>();
        for (int i = 0; i < entries.length(); i++) {
            JSONObject item = entries.optJSONObject(i);
            if (item == null || !"gif".equals(item.optString("type"))) continue;
            String url = item.optString("url");
            if (!isVideoUrl(url)) url = mp4From(item.optJSONArray("formats"));
            if (url == null) throw new Failure("INVALID_RESPONSE");
            results.add(new Item(url, item.optInt("width"), item.optInt("height"), complete ? i + 1 : 0));
        }
        return results;
    }

    private static String mp4From(JSONArray formats) {
        if (formats == null) return null;
        for (int i = 0; i < formats.length(); i++) {
            JSONObject format = formats.optJSONObject(i);
            if (format == null || !"mp4".equals(format.optString("container"))) continue;
            String url = format.optString("url");
            if (isVideoUrl(url)) return url;
        }
        return null;
    }

    // Compare the entire raw authority to reject embedded credentials, ports and host suffixes.
    static boolean isVideoUrl(String value) {
        if (value == null || value.length() > 4096) return false;
        try {
            URI uri = new URI(value);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && "video.twimg.com".equalsIgnoreCase(uri.getRawAuthority())
                    && uri.getRawFragment() == null
                    && uri.getRawPath().matches("/(?:tweet_video|ext_tw_video|amplify_video)/[A-Za-z0-9_/-]+\\.mp4");
        } catch (URISyntaxException e) {
            return false;
        }
    }

    /** Write to a fresh temporary file. The caller owns cleanup, including on cancellation. */
    public static void download(String url, File destination) throws IOException {
        if (!isVideoUrl(url)) throw new Failure("INVALID_RESPONSE");
        if (destination.length() != 0) throw new IOException("Expected empty temporary file");
        try (FileOutputStream output = new FileOutputStream(destination)) {
            fetch(new URL(url), output, true);
        }
    }

    private static void checkStatus(int code) throws Failure {
        if (code == 200) return;
        if (code == 429) throw new Failure("RATE_LIMIT");
        if (code == 401 || code == 403 || code == 404 || code == 410) throw new Failure("UNAVAILABLE");
        if (code >= 500) throw new Failure("SERVICE");
        throw new Failure("INVALID_RESPONSE");
    }

    private static void fetch(URL url, OutputStream out, boolean video) throws IOException {
        int limit = video ? MAX_VIDEO : MAX_JSON;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(video ? 90 : 30);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        try {
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(15_000);
            connection.setUseCaches(false);
            // Never let a redirect swap the validated origin for another host.
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent", "XGIF/1.0 (Android)");
            connection.setRequestProperty("Accept", video ? "video/mp4" : "application/json");
            connection.setRequestProperty("Accept-Encoding", "identity");
            checkStatus(connection.getResponseCode());
            long expected = connection.getContentLengthLong();
            if (expected > limit) throw new Failure("TOO_LARGE");
            try (InputStream in = new BufferedInputStream(connection.getInputStream())) {
                if (video) checkMp4(in);
                byte[] buffer = new byte[16 * 1024];
                long count = 0;
                for (;;) {
                    if (Thread.currentThread().isInterrupted() || System.nanoTime() - deadline >= 0) {
                        throw new InterruptedIOException();
                    }
                    int n = in.read(buffer);
                    if (n < 0) break;
                    count += n;
                    if (count > limit) throw new Failure("TOO_LARGE");
                    out.write(buffer, 0, n);
                }
                if (expected >= 0 && count != expected) throw new Failure("INVALID_RESPONSE");
            }
        } finally {
            connection.disconnect();
        }
    }

    // Reject HTML error pages and manifests before handing a file to the media decoder.
    static void checkMp4(InputStream in) throws IOException {
        in.mark(12);
        for (int i = 0; i < 4; i++) in.read();
        if (in.read() != 'f' || in.read() != 't' || in.read() != 'y' || in.read() != 'p') {
            throw new Failure("INVALID_RESPONSE");
        }
        in.reset();
    }
}
