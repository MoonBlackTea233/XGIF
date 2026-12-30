package io.github.xgif;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A visible, short-lived focused window for a user-confirmed copy. A separate
 * non-focusable instance displays progress while the user continues browsing X. */
final class SaveBanner extends Dialog {
    interface Result {
        void received(String id, MediaResolver.Item direct, int position);
        void rejected(int reason);
    }

    private final TextView label;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final CopyRequest request;
    private final DirectService owner;
    private Result result;
    private boolean focused;
    private final Runnable retry = this::read;

    SaveBanner(Context context, CopyRequest request, Runnable cancel) {
        super(context, android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        owner = context instanceof DirectService s ? s : null;
        this.request = request;
        Context c = getContext();
        setTitle("XGIF");
        setCanceledOnTouchOutside(false);
        setOnCancelListener(d -> cancel.run());
        LinearLayout bar = new LinearLayout(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPaddingRelative(dp(14), dp(3), dp(5), dp(3));
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xff24243d);
        background.setCornerRadius(dp(18));
        bar.setBackground(background);
        TextView brand = new TextView(c);
        brand.setText("XGIF");
        brand.setTextSize(14);
        brand.setTextColor(0xffdbff76);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        bar.addView(brand);
        label = new TextView(c);
        label.setTextSize(14);
        label.setTextColor(Color.WHITE);
        label.setPaddingRelative(dp(10),dp(6),dp(3),dp(6));
        label.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        bar.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        Button stop = new Button(c, null, 0);
        stop.setText("×");
        stop.setContentDescription(c.getString(R.string.cancel));
        stop.setTextColor(Color.WHITE);
        stop.setTextSize(23);
        stop.setGravity(Gravity.CENTER);
        stop.setMinWidth(0);
        stop.setMinHeight(0);
        stop.setPadding(0,0,0,0);
        stop.setBackgroundColor(Color.TRANSPARENT);
        stop.setOnClickListener(v -> cancel());
        bar.addView(stop, dp(48), dp(48));
        setContentView(bar);
        Window w = getWindow();
        w.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.addFlags(WindowManager.LayoutParams.FLAG_SECURE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
        if (request == null) w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        w.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        WindowManager.LayoutParams p = w.getAttributes();
        p.width = Math.min(dp(360), c.getResources().getDisplayMetrics().widthPixels - dp(24));
        p.height = WindowManager.LayoutParams.WRAP_CONTENT;
        p.y = dp(56);
        p.windowAnimations = 0;
        w.setAttributes(p);
    }

    private int dp(int n) { return Math.round(n * getContext().getResources().getDisplayMetrics().density); }
    void message(String text) { label.setText(text); }

    void awaitLink(Result callback) {
        result = callback;
        label.setText(R.string.direct_launch);
        show();
        long remaining = request.elapsed + CopyRequest.LIMIT - SystemClock.elapsedRealtime();
        timer.postDelayed(() -> reject(focused ? R.string.direct_stale : R.string.direct_focus), Math.max(0, remaining));
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (result == null) return;
        focused = focus;
        timer.removeCallbacks(retry);
        if (focus) timer.post(retry);
    }

    private void read() {
        if (result == null || !isShowing() || !focused) return;
        long now = SystemClock.elapsedRealtime();
        if (!request.inTime(now)) { reject(R.string.direct_stale); return; }
        ClipboardManager manager = getContext().getSystemService(ClipboardManager.class);
        ClipData clip;
        try {
            // Android may deliver focus before X has updated the clipboard.
            ClipDescription description = manager.getPrimaryClipDescription();
            if (description == null || !request.isFresh(description.getTimestamp(), now)) {
                timer.postDelayed(retry, 100);
                return;
            }
            if (owner != null && owner.leftX()) { reject(R.string.direct_stale); return; }
            clip = manager.getPrimaryClip();
            if (clip == null || clip.getDescription().getTimestamp() != description.getTimestamp()
                    || !request.isFresh(clip.getDescription().getTimestamp(), SystemClock.elapsedRealtime())) {
                reject(R.string.direct_stale);
                return;
            }
        } catch (RuntimeException denied) {
            reject(R.string.direct_focus);
            return;
        }
        String text = CopyRequest.readLink(clip);
        String post = CopyRequest.post(text);
        MediaResolver.Item item = post == null ? MediaResolver.directGif(text) : null;
        if (post == null && item == null) { reject(R.string.direct_bad); return; }
        Result callback = result;
        dismiss();
        callback.received(post, item, CopyRequest.position(text));
    }

    private void reject(int reason) {
        if (result == null) return;
        Result callback = result;
        dismiss();
        callback.rejected(reason);
    }

    @Override public void dismiss() {
        timer.removeCallbacksAndMessages(null);
        result = null;
        super.dismiss();
    }
}
