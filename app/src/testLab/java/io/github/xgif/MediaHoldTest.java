package io.github.xgif;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "zh-rCN-mdpi")
public class MediaHoldTest {
    public static class Host extends AccessibilityService {
        @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
        @Override public void onInterrupt() {}
    }

    private final Rect area = new Rect(21, 108, 287, 333);
    private ServiceController<Host> controller;
    private MediaHold target;
    private int holds, taps;

    @Before public void open() {
        controller = Robolectric.buildService(Host.class).create();
        target = new MediaHold(controller.get(), () -> holds++, () -> taps++);
        assertTrue(target.show(area));
        shadowOf(Looper.getMainLooper()).idle();
    }

    @After public void close() {
        target.hide();
        controller.destroy();
    }

    private void send(int action, int x) {
        long now = SystemClock.uptimeMillis();
        MotionEvent e = MotionEvent.obtain(now, now, action, x, 75, 0);
        try { target.control.onTouchEvent(e); }
        finally { e.recycle(); }
    }

    private static void advance(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS);
    }

    @Test public void boundedLabeledNonModalWindowUsesScreenCoordinates() {
        WindowManager.LayoutParams p = (WindowManager.LayoutParams)target.control.getLayoutParams();
        assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, p.type);
        assertEquals(area, new Rect(p.x, p.y, p.x + p.width, p.y + p.height));
        assertNotEquals(0, p.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        assertNotEquals(0, p.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
        assertEquals(0, p.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        assertEquals(0, p.getFitInsetsTypes());
        assertTrue(target.control.getContentDescription().toString().contains("XGIF"));
    }

    @Test public void refreshingSameAreaDoesNotBreakHoldOrFireTap() {
        send(MotionEvent.ACTION_DOWN, 61);
        advance(350);
        assertTrue(target.show(new Rect(area)));
        advance(149);
        assertEquals(0, holds);
        advance(1);
        assertEquals(1, holds);
        advance(1100);
        send(MotionEvent.ACTION_UP, 61);
        assertEquals(1, holds);
        assertEquals(0, taps);
    }

    @Test public void tapIsSingleAndDoesNotScheduleHold() {
        send(MotionEvent.ACTION_DOWN, 70);
        advance(90);
        send(MotionEvent.ACTION_UP, 71);
        advance(600);
        assertEquals(1, taps);
        assertEquals(0, holds);
    }

    @Test public void movementCancellationAndAdditionalPointerNeverAct() {
        for (int action : new int[]{MotionEvent.ACTION_MOVE, MotionEvent.ACTION_CANCEL,
                MotionEvent.ACTION_POINTER_DOWN}) {
            send(MotionEvent.ACTION_DOWN, 60);
            send(action, action == MotionEvent.ACTION_MOVE ? 160 : 60);
            advance(600);
            send(MotionEvent.ACTION_UP, 60);
        }
        assertEquals(0, holds + taps);
    }

    @Test public void relocationAndDismissalCancelOutstandingPress() {
        send(MotionEvent.ACTION_DOWN, 61);
        area.offset(0, 10);
        assertTrue(target.show(area));
        advance(600);
        send(MotionEvent.ACTION_UP, 61);
        send(MotionEvent.ACTION_DOWN, 61);
        target.hide();
        advance(600);
        assertFalse(target.visible());
        assertEquals(0, holds + taps);
        assertTrue(target.show(area));
        assertFalse(target.show(new Rect()));
        assertFalse(target.visible());
    }
}
