package io.github.xgif;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.text.format.Formatter;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import java.io.*;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import io.github.xgif.VideoExporter.Mode;
import io.github.xgif.VideoExporter.Saved;

/** A real long-click target we own. It never needs the experiment service. */
final class PreviewPlayer {
    private final LabActivity activity;
    private final VideoView video;
    private final TextView playing;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Future<?> pending;
    private AlertDialog progress;
    private Dialog menu;
    private int sequence;
    private File source;
    private boolean ready;

    PreviewPlayer(LabActivity activity) {
        this.activity = activity;
        video = activity.findViewById(R.id.video);
        playing = activity.findViewById(R.id.playing);
        video.setOnPreparedListener(media -> {
            media.setLooping(true);
            media.setVolume(0f, 0f);
            ready = true;
            if (video.isShown() && activity.hasWindowFocus()) video.start();
        });
        video.setOnErrorListener((media, what, extra) -> {
            ready = false;
            if (!activity.isDestroyed() && source != null) {
                new AlertDialog.Builder(activity).setMessage(R.string.preview_failed)
                        .setPositiveButton(R.string.sheet_save, (d, i) -> choices())
                        .setNegativeButton(R.string.cancel, null).show();
            }
            return true;
        });
        View hold = activity.findViewById(R.id.hold);
        hold.setOnClickListener(v -> Toast.makeText(activity, ready ? R.string.lab_tap
                : R.string.lab_empty, Toast.LENGTH_SHORT).show());
        hold.setOnLongClickListener(v -> {
            if (source == null || progress != null) {
                Toast.makeText(activity, source == null ? R.string.lab_empty
                        : R.string.lab_busy, Toast.LENGTH_SHORT).show();
            } else choices();
            return true;
        });
    }

    private void choices() {
        if (progress == null && source != null && (menu == null || !menu.isShowing())) {
            menu = FormatSheet.create(activity, false, this::save);
            menu.show();
        }
    }

    boolean hasSource() { return source != null; }
    void pause() { if (ready) video.pause(); }
    void resume() { if (ready && video.isShown()) video.start(); }

    private interface Work { void run(int seq) throws IOException; }

    private void submit(int title, boolean network, Work work) {
        cancel();
        int seq = sequence;
        progress = new AlertDialog.Builder(activity).setMessage(title)
                .setNegativeButton(R.string.cancel, (d, i) -> cancel())
                .setOnCancelListener(d -> cancel()).show();
        progress.setCanceledOnTouchOutside(false);
        pending = worker.submit(() -> {
            try {
                work.run(seq);
            } catch (MediaResolver.Failure e) {
                fail(seq, switch (e.code) {
                    case "UNAVAILABLE" -> R.string.unavailable;
                    case "RATE_LIMIT" -> R.string.limit;
                    case "TOO_LARGE" -> R.string.too_large;
                    default -> R.string.service;
                });
            } catch (VideoExporter.Problem e) {
                fail(seq, e.message);
            } catch (IOException | RuntimeException e) {
                fail(seq, network ? R.string.network : R.string.storage);
            }
        });
    }

    void load(String postId) { load(postId, null, 0); }

    private void load(String postId, MediaResolver.Item selected, int index) {
        activity.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(playing.getWindowToken(), 0);
        submit(postId == null ? R.string.lab_busy : R.string.working, postId != null, seq -> {
            MediaResolver.Item item = selected;
            if (postId != null && item == null) {
                List<MediaResolver.Item> items = MediaResolver.resolve(postId);
                if (items.isEmpty()) throw new VideoExporter.Problem(R.string.nofile);
                if (items.size() > 1) {
                    finish(seq, null, () -> choose(postId, items));
                    return;
                }
                item = items.get(0);
            }
            VideoExporter.checkActive();
            File clip = File.createTempFile("lab_", ".mp4", activity.getCacheDir());
            boolean handedOff = false;
            try {
                if (postId == null) {
                    try (InputStream input = activity.getResources().openRawResource(R.raw.loop);
                         OutputStream bytes = new FileOutputStream(clip)) {
                        VideoExporter.copy(input, bytes, VideoExporter.INPUT_LIMIT);
                    }
                } else {
                    status(seq, activity.getString(R.string.downloading));
                    MediaResolver.download(item.url, clip);
                }
                VideoExporter.checkActive();
                finish(seq, clip, () -> {
                    release();
                    source = clip;
                    playing.setText(postId == null ? activity.getString(R.string.lab_demo)
                            : activity.getString(R.string.lab_current, postId, index + 1));
                    video.setVisibility(View.VISIBLE);
                    video.setVideoURI(Uri.fromFile(clip));
                    if (video.isShown()) video.start();
                });
                handedOff = true;
            } finally {
                if (!handedOff) clip.delete();
            }
        });
    }

    private void choose(String id, List<MediaResolver.Item> items) {
        String[] titles = new String[items.size()];
        for (int i = 0; i < items.size(); i++) {
            MediaResolver.Item item = items.get(i);
            titles[i] = activity.getString(R.string.choice, i + 1, item.width, item.height);
        }
        new AlertDialog.Builder(activity).setTitle(R.string.choose).setItems(titles,
                (dialog, index) -> load(id, items.get(index), index)).setNegativeButton(R.string.cancel, null).show();
    }

    private void save(String format) {
        File clip = source;
        if (clip == null) return;
        Mode mode = "mp4".equals(format) ? Mode.MP4 : "small".equals(format) ? Mode.SMALL : Mode.GIF;
        submit(R.string.writing, false, seq -> {
            File gif = null;
            try {
                if (mode != Mode.MP4) {
                    gif = File.createTempFile("converted_", ".gif", activity.getCacheDir());
                    VideoExporter.encode(clip, gif, mode, percent ->
                            status(seq, percent < 0 ? activity.getString(R.string.retry_decode)
                                    : activity.getString(R.string.encoding, percent)));
                }
                status(seq, activity.getString(R.string.writing));
                Saved saved = VideoExporter.publish(activity.getContentResolver(), gif == null ? clip : gif,
                        mode == Mode.MP4);
                finish(seq, null, () -> success(saved));
            } finally {
                if (gif != null) gif.delete();
            }
        });
    }

    private void success(Saved saved) {
        new AlertDialog.Builder(activity).setTitle(R.string.success)
                .setMessage(saved.path + "\n" + Formatter.formatFileSize(activity, saved.bytes))
                .setPositiveButton(R.string.open, (d, i) -> {
                    try {
                        activity.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(saved.uri, saved.mime)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                    } catch (ActivityNotFoundException ex) {
                        Toast.makeText(activity, R.string.no_viewer, Toast.LENGTH_LONG).show();
                    }
                }).setNegativeButton(R.string.done, null).show();
    }

    private void status(int seq, String message) {
        activity.runOnUiThread(() -> {
            if (seq == sequence && progress != null) progress.setMessage(message);
        });
    }

    private void fail(int seq, int message) { finish(seq, null, () -> error(message)); }

    private void error(int message) {
        AlertDialog.Builder alert = new AlertDialog.Builder(activity).setMessage(message);
        if (source != null && (message == R.string.decode || message == R.string.output_large
                || message == R.string.too_long)) {
            alert.setPositiveButton(R.string.keep_video, (d, i) -> save("mp4"))
                    .setNegativeButton(R.string.cancel, null);
        } else alert.setPositiveButton(R.string.ok, null);
        alert.show();
    }

    private void finish(int seq, File incoming, Runnable next) {
        activity.runOnUiThread(() -> {
            if (seq != sequence || activity.isFinishing() || activity.isDestroyed()) {
                if (incoming != null) incoming.delete();
                return;
            }
            if (progress != null) progress.dismiss();
            progress = null;
            pending = null;
            next.run();
        });
    }

    private void cancel() {
        ++sequence;
        if (pending != null) pending.cancel(true);
        if (progress != null) progress.dismiss();
        pending = null;
        progress = null;
    }

    private void release() {
        ready = false;
        video.stopPlayback();
        if (source != null) source.delete();
        source = null;
    }

    void close() {
        cancel();
        if (menu != null) menu.dismiss();
        release();
        worker.shutdownNow();
    }
}
