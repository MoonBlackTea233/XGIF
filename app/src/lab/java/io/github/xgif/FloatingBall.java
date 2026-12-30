package io.github.xgif;

import android.accessibilityservice.AccessibilityService;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.widget.Button;

/** A single 48 dp touch target. All interactions outside it stay with the app below. */
final class FloatingBall {
    private final AccessibilityService service;
    private final WindowManager windows;
    private final WindowManager.LayoutParams frame;
    final View control;
    private boolean attached, active, right = true;
    private float heightFraction = .62f;
    private int edge, maxX, maxY;

    /** A tap toggles the helper. Holding the ball only allows repositioning it. */
    FloatingBall(AccessibilityService context, Runnable toggle) {
        service = context;
        windows = context.getSystemService(WindowManager.class);
        frame = new WindowManager.LayoutParams(0, 0,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        frame.gravity = Gravity.TOP | Gravity.LEFT; // Coordinates follow raw finger motion, including in RTL.
        frame.setTitle("XGIF");
        control = new BallView(context);
        control.setOnClickListener(v -> { if (attached) toggle.run(); });
    }

    boolean visible() { return attached; }

    /** Idempotent. A repeated call with the same state does not relayout or interrupt dragging. */
    boolean show(boolean enabled) {
        if (!attached || enabled != active) {
            active = enabled;
            control.setContentDescription(service.getString(enabled ? R.string.ball_on : R.string.ball_off));
            control.invalidate();
        }
        if (attached) return true;
        try {
            measureArea();
            place();
            windows.addView(control, frame);
            attached = true;
        } catch (RuntimeException lostWindow) {
            // A disconnect or display removal can race with the incoming X event.
            attached = false;
        }
        return attached;
    }

    void hide() {
        if (!attached) return;
        attached = false;
        ((BallView) control).cancelPress();
        try {
            windows.removeViewImmediate(control);
        } catch (RuntimeException alreadyDetached) {
            // The system already removed this service's overlay.
        }
    }

    private void measureArea() {
        DisplayMetrics metrics = service.getResources().getDisplayMetrics();
        int width = metrics.widthPixels, height = metrics.heightPixels;
        if (Build.VERSION.SDK_INT >= 30) {
            WindowMetrics bounds = windows.getCurrentWindowMetrics();
            Insets bars = bounds.getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            width = bounds.getBounds().width() - bars.left - bars.right;
            height = bounds.getBounds().height() - bars.top - bars.bottom;
        }
        frame.width = frame.height = Math.round(48 * metrics.density);
        edge = Math.round(6 * metrics.density);
        maxX = Math.max(edge, width - frame.width - edge);
        maxY = Math.max(edge, height - frame.height - edge);
    }

    private void place() {
        frame.x = right ? maxX : edge;
        frame.y = edge + Math.round(heightFraction * (maxY - edge));
    }

    private void update(boolean resize) {
        if (!attached) return;
        try {
            if (resize) {
                measureArea();
                place();
            }
            windows.updateViewLayout(control, frame);
        } catch (RuntimeException lostWindow) {
            hide();
        }
    }

    private final class BallView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();
        private final Path spark = new Path();
        private final int slop;
        private float startX, startY;
        private int baseX, baseY;
        private boolean pending, dragging;
        private long downTime;

        BallView(AccessibilityService context) {
            super(context);
            slop = ViewConfiguration.get(context).getScaledTouchSlop();
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            arrow.moveTo(23, 13); arrow.lineTo(23, 27);
            arrow.moveTo(17, 21); arrow.lineTo(23, 27); arrow.lineTo(29, 21);
            arrow.moveTo(13, 27); arrow.lineTo(13, 29); arrow.quadTo(13, 33, 17, 33);
            arrow.lineTo(29, 33); arrow.quadTo(33, 33, 33, 29); arrow.lineTo(33, 27);
            spark.moveTo(32, 10); spark.quadTo(33, 14, 37, 15); spark.quadTo(33, 16, 32, 20);
            spark.quadTo(31, 16, 27, 15); spark.quadTo(31, 14, 32, 10);
        }

        @Override public CharSequence getAccessibilityClassName() { return Button.class.getName(); }

        @Override protected void onConfigurationChanged(Configuration change) {
            super.onConfigurationChanged(change);
            cancelPress();
            post(() -> update(true));
        }

        @Override protected void onDetachedFromWindow() {
            cancelPress();
            super.onDetachedFromWindow();
        }

        void cancelPress() {
            pending = dragging = false;
            setPressed(false);
            invalidate();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!attached) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> {
                    cancelPress();
                    startX = e.getRawX();
                    startY = e.getRawY();
                    baseX = frame.x;
                    baseY = frame.y;
                    downTime = e.getEventTime();
                    pending = true;
                    setPressed(true);
                }
                case MotionEvent.ACTION_MOVE -> {
                    if (!pending) break;
                    float dx = e.getRawX() - startX, dy = e.getRawY() - startY;
                    if (!dragging && Math.hypot(dx, dy) <= slop) break;
                    dragging = true;
                    frame.x = Math.max(edge, Math.min(maxX, Math.round(baseX + dx)));
                    frame.y = Math.max(edge, Math.min(maxY, Math.round(baseY + dy)));
                    update(false);
                }
                case MotionEvent.ACTION_UP -> {
                    boolean tap = pending && !dragging
                            && e.getEventTime() - downTime < ViewConfiguration.getLongPressTimeout()
                            && Math.hypot(e.getRawX() - startX, e.getRawY() - startY) <= slop;
                    if (dragging) {
                        right = frame.x >= (edge + maxX) / 2;
                        if (maxY > edge) heightFraction = (float)(frame.y - edge) / (maxY - edge);
                        place();
                        update(false);
                    }
                    cancelPress();
                    if (tap) performClick();
                }
                case MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                    if (dragging) {
                        place();
                        update(false);
                    }
                    cancelPress();
                }
            }
            return true;
        }

        @Override protected void onDraw(Canvas canvas) {
            canvas.save();
            canvas.scale(getWidth() / 48f, getHeight() / 48f);
            if (isPressed()) canvas.scale(.93f, .93f, 24, 24);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x330d0b39);
            canvas.drawCircle(24, 25, 23, paint);
            paint.setColor(0xffffffff);
            canvas.drawCircle(24, 24, 22, paint);
            paint.setColor(active ? 0xff5445df : 0xff66677d);
            canvas.drawCircle(24, 24, 20.5f, paint);
            paint.setColor(active ? 0xffdbff76 : 0xffdbdcea);
            canvas.drawPath(spark, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(2.8f);
            paint.setColor(0xffffffff);
            canvas.drawPath(arrow, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(38, 38, 8.5f, paint);
            paint.setColor(active ? 0xffdbff76 : 0xffe1e2ee);
            canvas.drawCircle(38, 38, 7, paint);
            paint.setColor(0xff24243d);
            paint.setStrokeWidth(2);
            if (active) {
                canvas.drawLine(34.8f, 38, 37, 40.3f, paint);
                canvas.drawLine(37, 40.3f, 41.2f, 35.8f, paint);
            } else {
                canvas.drawLine(36, 35.5f, 36, 40.5f, paint);
                canvas.drawLine(40, 35.5f, 40, 40.5f, paint);
            }
            canvas.restore();
        }
    }
}
