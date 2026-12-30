package io.github.xgif;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.WindowManager;

import io.github.xgif.VideoExporter.Mode;

/** Private foreground window for a confirmed X menu action, paste button or tile. */
public class PasteActivity extends SaveActivity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean handled, focused;
    private Dialog sheet;
    private CopyRequest request;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        // A restored or consumed automatic request must never become a manual paste.
        if (state != null) {
            finish();
        } else if (getIntent().hasExtra(CopyRequest.EXTRA)) {
            request = CopyRequest.take(getIntent().getLongExtra(CopyRequest.EXTRA, -1));
            if (request == null) finish();
        }
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        focused = hasFocus;
        main.removeCallbacksAndMessages(null);
        if (focused) read();
    }

    private void read() {
        if (!focused || handled || isFinishing() || isDestroyed()) return;
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        ClipData clip;
        try {
            if (request != null) {
                long now = SystemClock.elapsedRealtime();
                if (!request.inTime(now)) {
                    reject(R.string.direct_stale);
                    return;
                }
                // X may still be writing. Check metadata only, never read an old item.
                ClipDescription desc = clipboard.getPrimaryClipDescription();
                if (desc == null || !request.isFresh(desc.getTimestamp(), now)) {
                    main.postDelayed(this::read, 120);
                    return;
                }
            }
            clip = clipboard.getPrimaryClip();
        } catch (SecurityException denied) {
            reject(request != null ? R.string.direct_stale : R.string.paste_empty);
            return;
        }
        if (request != null && (clip == null || !request.isFresh(
                clip.getDescription().getTimestamp(), SystemClock.elapsedRealtime()))) {
            reject(R.string.direct_stale);
            return;
        }
        String input = readLink(clip);
        if (input == null) {
            reject(request != null ? R.string.direct_bad : R.string.paste_empty);
            return;
        }
        String id = request != null ? CopyRequest.post(input) : PostLink.parse(input);
        MediaResolver.Item direct = id == null ? MediaResolver.directGif(input) : null;
        if (id == null && direct == null) {
            reject(request != null ? R.string.direct_bad : R.string.paste_bad);
            return;
        }
        handled = true;
        if (request != null) {
            LongPressSession.INSTANCE.linked();
            saveConfirmed(id, direct, request.mode);
            return;
        }
        String message = id != null ? getString(R.string.paste_post, id)
                : getString(R.string.paste_direct, Uri.parse(direct.url).getLastPathSegment());
        sheet = FormatSheet.create(this, false, message, format -> {
            Mode mode = "small".equals(format) ? Mode.SMALL : "mp4".equals(format) ? Mode.MP4 : Mode.GIF;
            startSave(id, direct, null, mode);
        });
        sheet.setOnCancelListener(d -> finish());
        sheet.show();
    }

    void saveConfirmed(String id, MediaResolver.Item direct, Mode mode) {
        startSave(id, direct, null, mode);
    }

    private void reject(int message) {
        handled = true;
        if (request != null) LongPressSession.INSTANCE.note(message);
        error(message);
    }

    private static String readLink(ClipData clip) {
        if (clip == null || clip.getItemCount() != 1) return null;
        ClipData.Item item = clip.getItemAt(0);
        CharSequence text = item.getText();
        if (text == null && item.getUri() != null && "https".equals(item.getUri().getScheme()))
            text = item.getUri().toString();
        if (text == null || text.length() > 16384) return null;
        String value = text.toString().trim();
        return value.isEmpty() ? null : value;
    }

    @Override void onSaveClosed() { finish(); }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        if (sheet != null && sheet.isShowing()) sheet.dismiss();
        super.onDestroy();
    }
}
