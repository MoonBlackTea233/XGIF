package io.github.xgif;

import android.content.Context;
import android.net.Uri;
import java.io.File;
import java.io.IOException;
import java.util.List;
import io.github.xgif.VideoExporter.Mode;
import io.github.xgif.VideoExporter.Problem;
import io.github.xgif.VideoExporter.Saved;

/** The same off-main-thread export for manual saves and the accessibility overlay. */
class SaveJob {
    interface Events {
        void progress(int message, int percent);
        void choose(List<MediaResolver.Item> choices);
        void saved(Saved result);
        void failed(int reason);
        // Ownership of the cached file is transferred to the UI, including on cancellation.
        void offer(File original, int reason, String detail);
    }

    private final Context context;

    SaveJob(Context context) { this.context = context.getApplicationContext(); }

    List<MediaResolver.Item> resolve(String id) throws IOException { return MediaResolver.resolve(id); }
    void download(String url, File dest) throws IOException { MediaResolver.download(url, dest); }

    final void run(String id, MediaResolver.Item selected, int position, Uri local, Mode format, Events ui) {
        boolean network = local == null;
        File src = null, dst = null;
        try {
            VideoExporter.checkActive();
            MediaResolver.Item item = selected;
            if (local == null && item == null) {
                List<MediaResolver.Item> items = resolve(id);
                if (items.isEmpty()) throw new Problem(R.string.nofile);
                // Only use a media index from an explicit /video/N URL and a complete
                // media list. A filtered GIF list may have photos or videos missing.
                if (position > 0 && items.get(0).position > 0) {
                    for (MediaResolver.Item candidate : items) {
                        if (candidate.position == position) { item = candidate; break; }
                    }
                    if (item == null) throw new Problem(R.string.nofile);
                } else if (items.size() == 1) item = items.get(0);
                else {
                    ui.choose(items);
                    return;
                }
            }
            VideoExporter.checkActive();
            network = false;
            src = File.createTempFile("video-", local == null ? ".mp4" : ".tmp", context.getCacheDir());
            if (local != null) {
                VideoExporter.importLocal(context.getContentResolver(), local, src);
            } else {
                ui.progress(R.string.downloading, 0);
                network = true;
                download(item.url, src);
                network = false;
            }
            VideoExporter.checkActive();
            if (format != Mode.MP4) {
                dst = File.createTempFile("export-", ".gif", context.getCacheDir());
                ui.progress(R.string.encoding, 0);
                VideoExporter.encode(src, dst, format,
                        pct -> ui.progress(pct < 0 ? R.string.retry_decode : R.string.encoding, pct));
            }
            ui.progress(R.string.writing, 0);
            ui.saved(VideoExporter.publish(context.getContentResolver(), dst == null ? src : dst, format == Mode.MP4));
        } catch (Problem e) {
            if (!network && local == null && src != null && format != Mode.MP4
                    && (e.message == R.string.decode || e.message == R.string.output_large
                    || e.message == R.string.too_long)) {
                ui.offer(src, e.message, e.detail);
                src = null;
            } else ui.failed(e.message);
        } catch (MediaResolver.Failure e) {
            ui.failed(switch (e.code) {
                case "UNAVAILABLE" -> R.string.unavailable;
                case "TOO_LARGE" -> R.string.too_large;
                case "RATE_LIMIT" -> R.string.limit;
                case "INVALID_LINK" -> R.string.invalid;
                default -> R.string.service;
            });
        } catch (IOException | RuntimeException e) {
            ui.failed(network ? R.string.network : R.string.storage);
        } finally {
            if (src != null) src.delete();
            if (dst != null) dst.delete();
        }
    }
}
