package io.github.xgif;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.Button;

/** The caller supplies a verified, visible media rectangle in physical screen coordinates. */
final class MediaHold {
    private static final int HOLD_MS = 500;
    private final WindowManager windows;
    private final WindowManager.LayoutParams frame;
    private final Rect bounds = new Rect();
    private boolean attached;
    final View control;

    MediaHold(AccessibilityService service, Runnable hold, Runnable tap) {
        windows = service.getSystemService(WindowManager.class);
        frame = new WindowManager.LayoutParams(0, 0,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        // Screen coordinates already include system UI offsets. Do not inset the origin again.
        frame.gravity = Gravity.TOP | Gravity.LEFT;
        if (Build.VERSION.SDK_INT >= 30) {
            frame.setFitInsetsTypes(0);
            frame.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        } else {
            frame.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        frame.setTitle("XGIF");
        control = new Target(service);
        control.setOnClickListener(v -> { if (attached) tap.run(); });
        control.setOnLongClickListener(v -> {
            if (attached) hold.run();
            return true;
        });
    }

    boolean visible() { return attached; }
    boolean pressing() { return attached && ((Target)control).pending; }

    boolean show(Rect area) {
        if (area == null || area.isEmpty() || area.left < 0 || area.top < 0) {
            hide();
            return false;
        }
        if (attached && bounds.equals(area)) return true;
        ((Target) control).cancelPress();
        bounds.set(area);
        frame.x = area.left;
        frame.y = area.top;
        frame.width = area.width();
        frame.height = area.height();
        try {
            if (attached) windows.updateViewLayout(control, frame);
            else windows.addView(control, frame);
            attached = true;
        } catch (RuntimeException unavailable) {
            hide();
        }
        return attached;
    }

    void hide() {
        ((Target) control).cancelPress();
        if (!attached) return;
        attached = false;
        try {
            windows.removeViewImmediate(control);
        } catch (RuntimeException alreadyRemoved) {
            // A service disconnect can remove the window first.
        }
    }

    private final class Target extends View {
        private final float dp;
        private final int slop;
        private final String label;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path corners = new Path();
        private boolean pending;
        private float x0, y0;
        private long started;
        private final Runnable timeout = () -> {
            if (!pending || !attached) return;
            cancelPress();
            performLongClick();
        };

        Target(AccessibilityService service) {
            super(service);
            dp = getResources().getDisplayMetrics().density;
            slop = ViewConfiguration.get(service).getScaledTouchSlop();
            label = "XGIF  ·  " + getResources().getString(R.string.hold_here);
            setContentDescription(label);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }

        @Override public CharSequence getAccessibilityClassName() { return Button.class.getName(); }

        void cancelPress() {
            removeCallbacks(timeout);
            if (pending) {
                pending = false;
                invalidate();
            }
        }

        @Override protected void onDetachedFromWindow() {
            cancelPress();
            super.onDetachedFromWindow();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!attached) return false;
            int action = e.getActionMasked();
            if (e.getPointerCount() != 1 || action == MotionEvent.ACTION_CANCEL
                    || action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP) {
                cancelPress();
            } else if (action == MotionEvent.ACTION_DOWN) {
                cancelPress();
                started = e.getEventTime();
                x0 = e.getX();
                y0 = e.getY();
                pending = true;
                invalidate();
                postDelayed(timeout, HOLD_MS);
            } else if (pending) {
                for (int i = 0; i < e.getHistorySize(); i++) {
                    if (Math.hypot(e.getHistoricalX(i) - x0, e.getHistoricalY(i) - y0) > slop) {
                        cancelPress();
                        return true;
                    }
                }
                if (Math.hypot(e.getX() - x0, e.getY() - y0) > slop) {
                    cancelPress();
                } else if (action == MotionEvent.ACTION_UP) {
                    if (e.getEventTime() - started >= HOLD_MS) timeout.run();
                    else {
                        cancelPress();
                        performClick();
                    }
                }
            }
            return true;
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            corners.rewind();
            for (int dx : new int[]{1, -1}) {
                for (int dy : new int[]{1, -1}) {
                    float x = dx > 0 ? 5 * dp : w - 5 * dp;
                    float y = dy > 0 ? 5 * dp : h - 5 * dp;
                    corners.moveTo(x + 15 * dp * dx, y);
                    corners.lineTo(x + 6 * dp * dx, y);
                    corners.quadTo(x, y, x, y + 6 * dp * dy);
                    corners.lineTo(x, y + 15 * dp * dy);
                }
            }
        }

        @Override protected void onDraw(Canvas c) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3 * dp);
            paint.setColor(0x55201b43);
            c.drawPath(corners, paint);
            paint.setStrokeWidth(1.7f * dp);
            paint.setColor(pending ? 0xffdbff76 : 0xbcffffff);
            c.drawPath(corners, paint);

            float x = getWidth() / 2f, y = getHeight() - 21 * dp;
            paint.setStyle(Paint.Style.FILL);
            paint.setTextSize(12 * dp);
            float scale = Math.min(1, (getWidth() - 12 * dp) / (paint.measureText(label) + 24 * dp));
            if (scale <= 0) return;
            paint.setTextSize(12 * dp * scale);
            float half = paint.measureText(label) / 2f + 12 * dp * scale;
            paint.setColor(pending ? 0xf05445df : 0xc5272444);
            c.drawRoundRect(x - half, y - 12 * dp, x + half, y + 12 * dp, 12 * dp, 12 * dp, paint);
            paint.setColor(0xffffffff);
            c.drawText(label, x, y - (paint.ascent() + paint.descent()) / 2f, paint);
        }
    }
}
