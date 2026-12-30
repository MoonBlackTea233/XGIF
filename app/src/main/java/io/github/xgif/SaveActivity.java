package io.github.xgif;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.text.format.Formatter;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import io.github.xgif.VideoExporter.Mode;
import io.github.xgif.VideoExporter.Problem;
import io.github.xgif.VideoExporter.Saved;

/** One save operation at a time, shared by the full form and the foreground paste sheet. */
abstract class SaveActivity extends Activity {
    @Override protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Languages.wrap(base));
    }

    void onSaveClosed() {}

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Future<?> pending;
    private AlertDialog progress;
    private File offeredVideo;
    private int generation;

    final void startSave(String id, MediaResolver.Item selected, Uri local, Mode format) {
        int job = ++generation;
        int first = local != null ? R.string.opening : selected == null ? R.string.working : R.string.downloading;
        progress = new AlertDialog.Builder(this).setMessage(first)
                .setNegativeButton(R.string.cancel, (dialog, which) -> abort())
                .setOnCancelListener(dialog -> abort()).show();
        progress.setCanceledOnTouchOutside(false);
        pending = worker.submit(() -> {
            boolean network = local == null;
            File src = null, dst = null;
            try {
                MediaResolver.Item item = selected;
                if (local == null && item == null) {
                    List<MediaResolver.Item> items = MediaResolver.resolve(id);
                    if (items.isEmpty()) throw new Problem(R.string.nofile);
                    if (items.size() > 1) {
                        finishJob(job, () -> select(id, items, format));
                        return;
                    }
                    item = items.get(0);
                }
                VideoExporter.checkActive();
                src = File.createTempFile("video-", local == null ? ".mp4" : ".tmp", getCacheDir());
                if (local != null) {
                    VideoExporter.importLocal(getContentResolver(), local, src);
                } else {
                    status(job, getString(R.string.downloading));
                    MediaResolver.download(item.url, src);
                }
                network = false;
                VideoExporter.checkActive();
                if (format != Mode.MP4) {
                    dst = File.createTempFile("export-", ".gif", getCacheDir());
                    status(job, getString(R.string.encoding, 0));
                    VideoExporter.encode(src, dst, format,
                            percent -> status(job, percent < 0 ? getString(R.string.retry_decode)
                                    : getString(R.string.encoding, percent)));
                }
                status(job, getString(R.string.writing));
                Saved saved = VideoExporter.publish(getContentResolver(),
                        dst == null ? src : dst, format == Mode.MP4);
                finishJob(job, () -> success(saved));
            } catch (Problem e) {
                if (!network && local == null && src != null && format != Mode.MP4
                        && (e.message == R.string.decode || e.message == R.string.output_large
                        || e.message == R.string.too_long)) {
                    File original = src;
                    src = null;
                    runOnUiThread(() -> {
                        if (job != generation || isFinishing() || isDestroyed()) original.delete();
                        else finishJob(job, () -> offerOriginal(original, e.message, e.detail));
                    });
                } else finishJob(job, () -> error(e.message));
            } catch (MediaResolver.Failure e) {
                finishJob(job, () -> error(switch (e.code) {
                    case "UNAVAILABLE" -> R.string.unavailable;
                    case "TOO_LARGE" -> R.string.too_large;
                    case "RATE_LIMIT" -> R.string.limit;
                    case "INVALID_LINK" -> R.string.invalid;
                    default -> R.string.service;
                }));
            } catch (IOException | RuntimeException e) {
                int message = network ? R.string.network : R.string.storage;
                finishJob(job, () -> error(message));
            } finally {
                if (src != null) src.delete();
                if (dst != null) dst.delete();
            }
        });
    }

    // Keep a verified download only while the user decides. Never save a different
    // format silently, and never fetch the post a second time.
    final void offerOriginal(File original, int reason) {
        offerOriginal(original, reason, "");
    }

    private void offerOriginal(File original, int reason, String detail) {
        offeredVideo = original;
        new AlertDialog.Builder(this).setTitle(R.string.error)
                .setMessage(getString(R.string.keep_message, getString(reason))
                        + (detail.isEmpty() ? "" : "\n\n" + detail))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.keep_video, (d, i) -> {
                    if (offeredVideo != original || isFinishing() || isDestroyed()) return;
                    int job = ++generation;
                    progress = new AlertDialog.Builder(this).setMessage(R.string.writing)
                            .setNegativeButton(R.string.cancel, (dialog, which) -> abort())
                            .setOnCancelListener(dialog -> abort()).show();
                    progress.setCanceledOnTouchOutside(false);
                    pending = worker.submit(() -> {
                        try {
                            Saved saved = VideoExporter.publish(getContentResolver(), original, true);
                            finishJob(job, () -> { releaseOriginal(); success(saved); });
                        } catch (IOException | RuntimeException e) {
                            finishJob(job, () -> { releaseOriginal(); error(R.string.storage); });
                        }
                    });
                })
                .setOnDismissListener(d -> {
                    if (offeredVideo == original && progress == null) {
                        releaseOriginal();
                        onSaveClosed();
                    }
                }).show();
    }

    private void releaseOriginal() {
        if (offeredVideo != null) offeredVideo.delete();
        offeredVideo = null;
    }

    private void select(String id, List<MediaResolver.Item> items, Mode format) {
        String[] labels = new String[items.size()];
        for (int i = 0; i < labels.length; i++) {
            MediaResolver.Item item = items.get(i);
            labels[i] = getString(R.string.choice, i + 1, item.width, item.height);
        }
        new AlertDialog.Builder(this).setTitle(R.string.choose)
                .setItems(labels, (d, i) -> startSave(id, items.get(i), null, format))
                .setNegativeButton(R.string.cancel, (d, i) -> onSaveClosed())
                .setOnCancelListener(d -> onSaveClosed()).show();
    }

    private void status(int job, String message) {
        runOnUiThread(() -> {
            if (generation == job && progress != null) progress.setMessage(message);
        });
    }

    private void finishJob(int job, Runnable next) {
        runOnUiThread(() -> {
            if (generation != job || isFinishing() || isDestroyed()) return;
            if (progress != null) progress.dismiss();
            progress = null;
            pending = null;
            next.run();
        });
    }

    private void abort() {
        cancel();
        onSaveClosed();
    }

    private void cancel() {
        generation++;
        if (pending != null) pending.cancel(true);
        releaseOriginal();
        if (progress != null) progress.dismiss();
        pending = null;
        progress = null;
    }

    private void success(Saved result) {
        new AlertDialog.Builder(this).setTitle(R.string.success)
                .setMessage(result.path + "\n" + Formatter.formatFileSize(this, result.bytes))
                .setPositiveButton(R.string.open, (d, i) -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(result.uri, result.mime)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                    } catch (android.content.ActivityNotFoundException e) {
                        Toast.makeText(this, R.string.no_viewer, Toast.LENGTH_LONG).show();
                    }
                }).setNegativeButton(R.string.done, (d, i) -> {
                    if (!Intent.ACTION_MAIN.equals(getIntent().getAction())) finish();
                }).setOnDismissListener(d -> onSaveClosed()).show();
    }

    final void error(int message) {
        new AlertDialog.Builder(this).setTitle(R.string.error).setMessage(message)
                .setPositiveButton(R.string.ok, null).setOnDismissListener(d -> onSaveClosed()).show();
    }

    @Override protected void onDestroy() {
        cancel();
        worker.shutdownNow();
        super.onDestroy();
    }
}
