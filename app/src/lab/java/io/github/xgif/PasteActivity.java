package io.github.xgif;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.WindowManager;

import io.github.xgif.VideoExporter.Mode;

/** Manual paste only. Long presses never launch this activity. */
public class PasteActivity extends SaveActivity {
    private boolean handled;
    private Dialog sheet;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (state != null) finish();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus || handled || isFinishing() || isDestroyed()) return;
        handled = true;
        ClipData clip;
        try {
            clip = getSystemService(ClipboardManager.class).getPrimaryClip();
        } catch (SecurityException denied) {
            error(R.string.paste_empty);
            return;
        }
        String input = CopyRequest.readLink(clip);
        if (input == null) {
            error(R.string.paste_empty);
            return;
        }
        String id = PostLink.parse(input);
        MediaResolver.Item direct = id == null ? MediaResolver.directGif(input) : null;
        if (id == null && direct == null) {
            error(R.string.paste_bad);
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

    @Override void onSaveClosed() { finish(); }

    @Override protected void onDestroy() {
        if (sheet != null && sheet.isShowing()) sheet.dismiss();
        super.onDestroy();
    }
}
