package io.github.xgif;

import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import io.github.xgif.VideoExporter.Mode;

/** One user-selected export at a time. The service owns the work, not the
 * clipboard dialog or the activity displaying XGIF settings. UI runs on main. */
final class InlineSave {
    private final DirectService service;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private int sequence;
    private boolean visible;
    private Future<?> task;
    private SaveBanner banner;
    private AlertDialog question;
    private File original;
    private String status;
    private final Runnable timeout = () -> {
        if (question != null) question.cancel();
    };
    private final Runnable checkQuestion = new Runnable() {
        @Override public void run() {
            if (question == null) return;
            if (service.leftX()) question.cancel();
            else ui.postDelayed(this, 500);
        }
    };

    InlineSave(DirectService service) { this.service = service; }
    boolean busy() { return task != null || question != null; }
    boolean asking() { return question != null; }

    void inX(boolean show) {
        visible = show;
        if (!show) {
            hide();
            if (question != null) cancel();
        } else if (task != null && banner == null) showStatus();
    }

    void start(String id, MediaResolver.Item item, int position, Mode format) {
        if (busy()) return;
        int key = ++sequence;
        status = service.getString(item == null ? R.string.working : R.string.downloading);
        SaveJob job = service.createJob();
        task = worker.submit(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            job.run(id, item, position, null, format, new SaveJob.Events() {
                private int lastPercent = -1;
                public void progress(int msg, int percent) {
                    if (msg == R.string.encoding && percent == lastPercent) return;
                    lastPercent = percent;
                    ui.post(() -> {
                        if (key != sequence) return;
                        status = msg == R.string.encoding ? service.getString(msg, percent) : service.getString(msg);
                        if (banner != null) banner.message(status);
                    });
                }
                public void choose(List<MediaResolver.Item> items) {
                    ui.post(() -> {
                        if (key != sequence) return;
                        String[] labels = new String[items.size()];
                        for (int i = 0; i < items.size(); i++) {
                            MediaResolver.Item m = items.get(i);
                            labels[i] = service.getString(R.string.choice, i + 1, m.width, m.height);
                        }
                        ask(key, R.string.choose, new AlertDialog.Builder(service, android.R.style.Theme_Material_Light_Dialog_Alert)
                                .setTitle(R.string.choose)
                                .setItems(labels, (d, i) -> {
                                    if (answer(key)) start(id, items.get(i), 0, format);
                                }));
                    });
                }
                public void offer(File file, int reason, String detail) {
                    ui.post(() -> {
                        if (key != sequence) { file.delete(); return; }
                        original = file;
                        ask(key, reason, new AlertDialog.Builder(service, android.R.style.Theme_Material_Light_Dialog_Alert)
                                .setTitle(R.string.error)
                                .setMessage(service.getString(R.string.keep_message, service.getString(reason))
                                        + (detail.isEmpty() ? "" : "\n\n" + detail))
                                .setPositiveButton(R.string.keep_video, (d, i) -> {
                                    if (answer(key)) keepVideo(file);
                                }));
                    });
                }
                public void saved(VideoExporter.Saved result) { ui.post(() -> finish(key, R.string.success)); }
                public void failed(int reason) { ui.post(() -> finish(key, reason)); }
            });
        });
        showStatus();
    }

    private void keepVideo(File file) {
        int key = ++sequence;
        status = service.getString(R.string.writing);
        task = worker.submit(() -> {
            try {
                VideoExporter.publish(service.getContentResolver(), file, true);
                ui.post(() -> finish(key, R.string.success));
            } catch (IOException | RuntimeException failure) {
                ui.post(() -> finish(key, R.string.storage));
            }
        });
        showStatus();
    }

    private void ask(int key, int reason, AlertDialog.Builder builder) {
        hide();
        if (!visible || !service.canPrompt()) { finish(key, reason); return; }
        task = null;
        question = builder.setNegativeButton(R.string.cancel, (d, i) -> { if (key == sequence) cancel(); })
                .setOnCancelListener(d -> { if (key == sequence) cancel(); }).create();
        try {
            question.getWindow().setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
            question.show();
            ui.postDelayed(checkQuestion, 500);
            ui.postDelayed(timeout, 30000);
        } catch (RuntimeException unavailable) {
            finish(key, reason);
        }
    }

    private boolean answer(int key) {
        if (sequence != key || question == null) return false;
        question = null;
        ui.removeCallbacks(timeout);
        ui.removeCallbacks(checkQuestion);
        service.resumeAfterSave();
        return true;
    }

    private void showStatus() {
        if (!visible || banner != null) return;
        int key = sequence;
        try {
            banner = new SaveBanner(service, null, () -> { if (key == sequence) cancel(); });
            banner.message(status);
            banner.show();
        } catch (RuntimeException unavailable) {
            banner = null; // An unavailable display must not discard an accepted save.
        }
    }

    private void hide() {
        if (banner != null) banner.dismiss();
        banner = null;
    }

    private void finish(int key, int message) {
        if (key != sequence) return;
        reset();
        LongPressSession.INSTANCE.note(message);
        Toast.makeText(service, service.getString(message), Toast.LENGTH_LONG).show();
        service.resumeAfterSave();
    }

    private void cancel() {
        if (task != null) task.cancel(true);
        reset();
        LongPressSession.INSTANCE.note(R.string.direct_cancelled);
        service.resumeAfterSave();
    }

    private void reset() {
        ++sequence;
        task = null;
        ui.removeCallbacks(timeout);
        ui.removeCallbacks(checkQuestion);
        if (question != null) question.dismiss();
        question = null;
        hide();
        if (original != null) original.delete();
        original = null;
    }

    void close() {
        if (task != null) task.cancel(true);
        reset();
        worker.shutdownNow();
    }
}
