package io.github.xgif;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.TextView;

import io.github.xgif.VideoExporter.Mode;

/** A share or browser link only pre-fills the form. Network access always requires a tap. */
public final class MainActivity extends SaveActivity {
    private static final int PICK = 1;
    private EditText link;
    private RadioGroup formats;
    private Mode localMode = Mode.GIF;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.main);
        View screen = findViewById(R.id.screen);
        screen.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets safe = Build.VERSION.SDK_INT >= 30
                    ? insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                            | WindowInsets.Type.ime())
                    : insets.getSystemWindowInsets();
            int pad = Math.max(0, (view.getWidth() - dp(520) - safe.left - safe.right) / 2);
            view.setPadding(pad + safe.left, safe.top, pad + safe.right, safe.bottom);
            return insets;
        });
        screen.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) v.requestApplyInsets();
        });
        link = findViewById(R.id.link);
        formats = findViewById(R.id.formats);
        TextView detail = findViewById(R.id.detail);
        formats.setOnCheckedChangeListener((group, id) -> detail.setText(
                id == R.id.mp4 ? R.string.mp4_detail : id == R.id.small ? R.string.small_detail : R.string.gif_detail));
        formats.check(R.id.gif);
        findViewById(R.id.help).setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.help).setMessage(R.string.instructions).setPositiveButton(R.string.ok, null).show());
        findViewById(R.id.paste).setOnClickListener(v -> {
            ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0 || !fill(clip.getItemAt(0).getText()))
                link.setError(getString(R.string.invalid));
        });
        findViewById(R.id.save).setOnClickListener(v -> {
            String id = PostLink.parse(link.getText().toString());
            if (id == null) {
                link.setError(getString(R.string.invalid));
                link.requestFocus();
                return;
            }
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(link.getWindowToken(), 0);
            startSave(id, null, null, mode());
        });
        findViewById(R.id.local).setOnClickListener(v -> {
            if (mode() == Mode.MP4) formats.check(R.id.gif);
            localMode = mode();
            try {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("video/*"), PICK);
            } catch (android.content.ActivityNotFoundException e) {
                error(R.string.storage);
            }
        });
        if (state == null) receive(getIntent());
        else localMode = state.getBoolean("small") ? Mode.SMALL : Mode.GIF;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private Mode mode() {
        int choice = formats.getCheckedRadioButtonId();
        return choice == R.id.mp4 ? Mode.MP4 : choice == R.id.small ? Mode.SMALL : Mode.GIF;
    }

    private boolean fill(CharSequence text) {
        String id = text == null ? null : PostLink.parse(text.toString());
        if (id == null) return false;
        link.setText("https://x.com/i/status/" + id);
        link.setError(null);
        return true;
    }

    private void receive(Intent intent) {
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            if (!fill(intent.getCharSequenceExtra(Intent.EXTRA_TEXT))) link.setError(getString(R.string.invalid));
        } else if (Intent.ACTION_VIEW.equals(intent.getAction())) {
            Uri uri = intent.getData();
            if (uri == null || !uri.isHierarchical() || !"xgif".equals(uri.getScheme())
                    || !"save".equals(uri.getEncodedAuthority()) || uri.getPathSegments().size() != 1
                    || !PostLink.isId(uri.getLastPathSegment())) {
                link.setError(getString(R.string.invalid));
                return;
            }
            fill("https://x.com/i/status/" + uri.getLastPathSegment());
            String format = uri.getQueryParameter("format");
            formats.check("small".equals(format) ? R.id.small : "mp4".equals(format) ? R.id.mp4 : R.id.gif);
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("small", localMode == Mode.SMALL);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PICK && result == RESULT_OK && data != null) {
            Uri source = data.getData();
            if (source != null && "content".equals(source.getScheme()))
                startSave(null, null, source, localMode);
            else error(R.string.storage);
        }
    }
}
