package io.github.xgif;

import android.accessibilityservice.AccessibilityService;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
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
public class FloatingBallTest {
    public static class Host extends AccessibilityService {
        @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
        @Override public void onInterrupt() {}
    }
    private ServiceController<Host> controller;
    private FloatingBall ball;
    private int toggles;

    @Before public void open() {
        controller = Robolectric.buildService(Host.class).create();
        ball = new FloatingBall(controller.get(), () -> toggles++);
        assertTrue(ball.show(true));
        shadowOf(Looper.getMainLooper()).idle();
    }

    @After public void close() {
        ball.hide();
        controller.destroy();
    }

    private void touch(int action, int x, int y) {
        long now = SystemClock.uptimeMillis();
        MotionEvent e = MotionEvent.obtain(now, now, action, x, y, 0);
        try { ball.control.onTouchEvent(e); }
        finally { e.recycle(); }
    }

    private void hold() {
        shadowOf(Looper.getMainLooper()).idleFor(ViewConfiguration.getLongPressTimeout() + 80L,
                TimeUnit.MILLISECONDS);
    }

    private WindowManager.LayoutParams frame() {
        return (WindowManager.LayoutParams)ball.control.getLayoutParams();
    }

    @Test public void overlayNeverRequestsFocusAndRefreshDoesNotInterrupt() {
        assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, frame().type);
        assertNotEquals(0, frame().flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        assertNotEquals(0, frame().flags & WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
        touch(MotionEvent.ACTION_DOWN, 20, 20);
        assertTrue(ball.show(true));
        touch(MotionEvent.ACTION_UP, 20, 20);
        assertEquals(1, toggles);
        assertTrue(ball.show(false));
        assertTrue(ball.control.getContentDescription().toString().contains("已暂停"));
        assertFalse(ball.control.isLongClickable());
    }

    @Test public void holdDoesNothingAndFollowingTapStillToggles() {
        touch(MotionEvent.ACTION_DOWN, 20, 20);
        hold();
        touch(MotionEvent.ACTION_UP, 20, 20);
        assertEquals(0, toggles);
        touch(MotionEvent.ACTION_DOWN, 20, 20);
        touch(MotionEvent.ACTION_UP, 20, 20);
        assertEquals(1, toggles);
    }

    @Test public void dragClampsToEdgeAndSurvivesHide() {
        int before = frame().x;
        touch(MotionEvent.ACTION_DOWN, 20, 20);
        hold();
        touch(MotionEvent.ACTION_MOVE, -2000, -2000);
        hold();
        touch(MotionEvent.ACTION_UP, -2000, -2000);
        int x = frame().x, y = frame().y;
        assertTrue(x >= 0 && x < before);
        assertTrue(y >= 0);
        ball.hide();
        ball.hide();
        assertFalse(ball.visible());
        assertTrue(ball.show(false));
        assertEquals(x, frame().x);
        assertEquals(y, frame().y);
        assertEquals(0, toggles);
    }

    @Test public void hideAndCancellationClearPendingHolds() {
        touch(MotionEvent.ACTION_DOWN, 20, 20);
        touch(MotionEvent.ACTION_CANCEL, 20, 20);
        hold();
        touch(MotionEvent.ACTION_DOWN, 20, 20);
        ball.hide();
        hold();
        assertFalse(ball.visible());
        assertEquals(0, toggles);
    }
}
