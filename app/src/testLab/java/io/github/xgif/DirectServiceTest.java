package io.github.xgif;

import android.app.Dialog;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.content.Intent;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import static io.github.xgif.GifMenuTest.group;
import static io.github.xgif.GifMenuTest.node;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Exercise the real lab service and sheet against a synthetic X menu. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "zh-rCN-mdpi")
public class DirectServiceTest {
    public static class TestService extends DirectService {
        AccessibilityNodeInfo root, revealed;
        int taps;
        @Override boolean tapPlayer(Rect verified) {
            assertTrue(verified.contains(195, 400));
            taps++;
            if (revealed != null) root = revealed;
            return true;
        }
        @Override AccessibilityNodeInfo currentRoot() { return root; }
        @Override void inspect(Runnable task) { task.run(); }
    }

    private ServiceController<TestService> controller;
    private TestService service;
    private AccessibilityNodeInfo copy;
    private final List<Integer> actions = new ArrayList<>();
    private boolean copySucceeds = true;

    @Before public void start() {
        controller = Robolectric.buildService(TestService.class).create();
        service = controller.get();
        service.onServiceConnected();
        service.enable();
        copy = node("复制 GIF 链接", 620, true);
        shadowOf(copy).setOnPerformActionListener((action, extra) -> {
            actions.add(action);
            return copySucceeds;
        });
        service.root = group(node("发布动图", 564, true), copy, node("添加到离线视频", 676, true));
    }

    @After public void stop() {
        if (controller != null) controller.destroy();
    }

    private static void advance(long millis) {
        shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS);
    }

    @SuppressWarnings("deprecation")
    private void event(String pkg) {
        AccessibilityEvent event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        event.setEventTime(SystemClock.uptimeMillis());
        event.setPackageName(pkg);
        service.onAccessibilityEvent(event);
        advance(500);
    }

    private Dialog menu() {
        event("com.twitter.android");
        Dialog dialog = ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, dialog.getWindow().getAttributes().type);
        assertTrue(actions.isEmpty());
        assertNull(nextIntent());
        return dialog;
    }

    private static Intent nextIntent() {
        return shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
    }

    private static Button choice(Dialog dialog, int resource) {
        String label = dialog.getContext().getString(resource);
        ArrayList<View> views = new ArrayList<>();
        dialog.getWindow().getDecorView().findViewsWithText(views, label, View.FIND_VIEWS_WITH_TEXT);
        for (View v : views) {
            if (v instanceof Button b && label.contentEquals(b.getText())) return b;
        }
        throw new AssertionError("Missing format button " + label);
    }

    @Test public void formatClickIsOneShotAndLaunchesOnlyTheMatchingRequest() {
        Dialog sheet = menu();
        event("com.twitter.android");
        assertSame(sheet, ShadowDialog.getLatestDialog());
        assertTrue(actions.isEmpty());
        Button button = choice(sheet, R.string.small);
        button.performClick();
        button.performClick();
        advance(1000);
        assertEquals(List.of(AccessibilityNodeInfo.ACTION_CLICK), actions);
        assertFalse(sheet.isShowing());
        Intent launch = nextIntent();
        assertNotNull(launch);
        assertEquals(PasteActivity.class.getName(), launch.getComponent().getClassName());
        long id = launch.getLongExtra(CopyRequest.EXTRA, -1);
        CopyRequest request = CopyRequest.take(id);
        assertNotNull(request);
        assertEquals(VideoExporter.Mode.SMALL, request.mode);
        assertNull(CopyRequest.take(id));
        assertNull(nextIntent());
    }

    @Test public void cancelledSheetNeverClicks() {
        Dialog sheet = menu();
        choice(sheet, R.string.cancel).performClick();
        advance(1000);
        assertFalse(sheet.isShowing());
        assertTrue(actions.isEmpty());
        assertNull(nextIntent());
    }

    @Test public void launcherExitAndSystemReconnectKeepTheChosenState() {
        var app = RuntimeEnvironment.getApplication();
        var bridge = Robolectric.buildService(ControlService.class).create();
        shadowOf(app).setComponentNameAndServiceForBindService(
                new android.content.ComponentName(app, ControlService.class), bridge.get().onBind(null));
        try {
            try (var screen = Robolectric.buildActivity(LabActivity.class).setup()) {
                advance(20);
                Button button = screen.get().findViewById(R.id.control);
                assertEquals(app.getString(R.string.lab_stop), button.getText().toString());
                button.performClick();
                advance(20);
                assertFalse(LongPressSession.INSTANCE.running());
                button.performClick();
                advance(20);
            }
            service.onTaskRemoved(new Intent(app, LabActivity.class));
            service.onInterrupt();
            assertTrue(LongPressSession.INSTANCE.running());
            controller.destroy();
            controller = Robolectric.buildService(TestService.class).create();
            service = controller.get();
            service.onServiceConnected();
            assertTrue(LongPressSession.INSTANCE.running());
            service.root = group(node("发布动图", 564, true), copy);
            menu().cancel();
        } finally {
            bridge.destroy();
        }
    }

    @Test public void openXWaitsForFocusEvenWithoutAnyLongClickEvent() {
        AccessibilityNodeInfo menu = service.root;
        service.root = null;
        service.openingX();
        advance(850);
        assertNull(ShadowDialog.getLatestDialog());
        service.root = menu;
        advance(600);
        assertTrue(ShadowDialog.getLatestDialog().isShowing());
        assertTrue(actions.isEmpty());
    }

    @Test public void focusRestorationAfterChoosingFormatCanBeDelayed() {
        Dialog d = menu();
        AccessibilityNodeInfo root = service.root;
        service.root = null;
        choice(d, R.string.gif).performClick();
        advance(250);
        assertTrue(actions.isEmpty());
        service.root = root;
        advance(600);
        assertEquals(List.of(AccessibilityNodeInfo.ACTION_CLICK), actions);
        assertNotNull(nextIntent());
    }

    @Test public void onlyLabelWithoutMenuProducesDiagnosticWithoutAction() {
        service.root = group(copy);
        event("com.twitter.android");
        assertTrue(LongPressSession.INSTANCE.labelFound());
        assertEquals(0, LongPressSession.INSTANCE.count());
        assertNull(ShadowDialog.getLatestDialog());
        assertTrue(actions.isEmpty());
    }

    @Test public void sameMenuIsNotShownAgainUntilClosedAndReopened() {
        Dialog first = menu();
        first.cancel();
        advance(1600);
        assertSame(first, ShadowDialog.getLatestDialog());
        assertFalse(first.isShowing());
        AccessibilityNodeInfo original = service.root;
        service.root = group(node("Text", 400, false));
        event("com.twitter.android");
        service.root = original;
        assertNotSame(first, menu());
        assertEquals(2, LongPressSession.INSTANCE.shown());
        assertTrue(actions.isEmpty());
    }

    @Test public void staleMenuIsRejectedBeforeActing() {
        Dialog sheet = menu();
        copy.setText("复制帖子链接");
        choice(sheet, R.string.gif).performClick();
        advance(1000);
        assertTrue(actions.isEmpty());
        assertNull(nextIntent());
    }

    @Test public void replacementWithSameLabelIsNotTheChosenRow() {
        Dialog sheet = menu();
        AccessibilityNodeInfo other = node("复制 GIF 链接", 620, true);
        shadowOf(other).setOnPerformActionListener((action, args) -> {
            fail("Must not copy from a different menu");
            return false;
        });
        service.root = group(node("发布动图", 564, true), other);
        choice(sheet, R.string.gif).performClick();
        advance(1000);
        assertTrue(actions.isEmpty());
        assertNull(nextIntent());
    }

    @Test public void failedNativeCopyDoesNotOpenPaste() {
        copySucceeds = false;
        choice(menu(), R.string.mp4).performClick();
        advance(1000);
        assertEquals(List.of(AccessibilityNodeInfo.ACTION_CLICK), actions);
        assertNull(nextIntent());
    }

    @Test public void rejectsForeignEventAndForeignRoot() {
        event("another.app");
        assertNull(ShadowDialog.getLatestDialog());
        service.root.setPackageName("another.app");
        event("com.twitter.android");
        assertNull(ShadowDialog.getLatestDialog());
        assertTrue(actions.isEmpty());
        assertNull(nextIntent());
    }

    @Test public void interruptDismissesOutstandingChoice() {
        Dialog sheet = menu();
        service.onInterrupt();
        advance(1000);
        assertFalse(sheet.isShowing());
        assertTrue(actions.isEmpty());
        assertNull(nextIntent());
    }

    @Test public void noAutomaticExpiryAndPausedStateSurvivesReconnect() {
        service.root = null;
        advance(3600_000);
        assertTrue(LongPressSession.INSTANCE.running());
        assertSame(service, DirectService.current());
        service.pause();
        controller.destroy();
        controller = Robolectric.buildService(TestService.class).create();
        service = controller.get();
        service.onServiceConnected();
        LongPressSession state = LongPressSession.INSTANCE;
        assertTrue(state.configured());
        assertFalse(state.running());
        service.root = group(node("发布动图", 564, true), copy);
        event("com.twitter.android");
        assertNull(ShadowDialog.getLatestDialog());
        service.enable();
        advance(500);
        assertTrue(ShadowDialog.getLatestDialog().isShowing());
        service.removeBall();
        assertFalse(state.configured());
        assertFalse(ShadowDialog.getLatestDialog().isShowing());
        assertSame(service, DirectService.current());
    }

    @Test public void holdImageInViewerOpensShareThenCopiesOnceAfterChoice() {
        AccessibilityNodeInfo share = ShareMenuTest.icon("分享", 330, 730);
        service.root = group(ShareMenuTest.icon("返回", 10, 40), ShareMenuTest.media(), share);
        AccessibilityNodeInfo link = node("复制链接", 620, true);
        List<String> taps = new ArrayList<>();
        shadowOf(share).setOnPerformActionListener((action, args) -> {
            taps.add("share");
            service.root = group(link, node("以私信发送", 680, true));
            return true;
        });
        shadowOf(link).setOnPerformActionListener((action, args) -> {
            taps.add("copy");
            return true;
        });
        event("com.twitter.android");
        assertNull(ShadowDialog.getLatestDialog());
        event("com.twitter.android");
        pressImage();
        advance(350);
        assertTrue(taps.isEmpty());
        choice(ShadowDialog.getLatestDialog(), R.string.gif).performClick();
        advance(1000);
        assertEquals(List.of("share", "copy"), taps);
        Intent launch = nextIntent();
        assertNotNull(launch);
        assertEquals(VideoExporter.Mode.GIF, CopyRequest.take(
                launch.getLongExtra(CopyRequest.EXTRA, -1)).mode);
    }

    @Test public void neverChoosesAnythingInSystemShareSheet() {
        AccessibilityNodeInfo share = ShareMenuTest.icon("分享", 330, 730);
        service.root = group(ShareMenuTest.icon("返回", 10, 40), ShareMenuTest.media(), share);
        AccessibilityNodeInfo link = node("复制链接", 620, true);
        shadowOf(share).setOnPerformActionListener((action, args) -> {
            service.root = group(link, node("以私信发送", 680, true));
            service.root.setPackageName("android");
            return true;
        });
        event("com.twitter.android");
        pressImage();
        advance(350);
        choice(ShadowDialog.getLatestDialog(), R.string.gif).performClick();
        advance(1000);
        assertTrue(shadowOf(link).getPerformedActions().isEmpty());
        assertNull(nextIntent());
        assertEquals(R.string.float_share_error, LongPressSession.INSTANCE.note());
    }

    private void pressImage() {
        assertTrue(service.mediaHold().visible());
        long when = SystemClock.uptimeMillis();
        MotionEvent press = MotionEvent.obtain(when, when, MotionEvent.ACTION_DOWN, 122, 115, 0);
        service.mediaHold().control.onTouchEvent(press);
        press.recycle();
        advance(499);
        assertNull(ShadowDialog.getLatestDialog());
        advance(160);
    }

    @Test public void holdingWhileControlsHiddenRevealsOnlyAfterSelectingFormat() {
        AccessibilityNodeInfo share = ShareMenuTest.icon("分享", 330, 730);
        service.root = group(ShareMenuTest.icon("返回", 10, 40), ShareMenuTest.media(), share);
        service.revealed = service.root;
        event("com.twitter.android");
        service.root = group(ShareMenuTest.media());
        event("com.twitter.android");
        pressImage();
        assertEquals(0, service.taps);
        AccessibilityNodeInfo link = node("复制链接", 620, true);
        shadowOf(share).setOnPerformActionListener((action, args) -> {
            service.root = group(link, node("以私信发送", 680, true));
            return true;
        });
        shadowOf(link).setOnPerformActionListener((action, args) -> true);
        choice(ShadowDialog.getLatestDialog(), R.string.small).performClick();
        advance(1500);
        assertEquals(1, service.taps);
        assertNotNull(nextIntent());
    }

    @Test public void staleMediaTargetIsRemovedAndCannotTapOtherApps() {
        service.root = group(ShareMenuTest.icon("返回", 10, 40), ShareMenuTest.media(),
                ShareMenuTest.icon("分享", 330, 730));
        event("com.twitter.android");
        assertTrue(service.mediaHold().visible());
        service.root.setPackageName("different.app");
        service.mediaHold().control.performClick();
        advance(900);
        assertFalse(service.mediaHold().visible());
        assertEquals(0, service.taps);
        assertNull(nextIntent());
        assertNull(ShadowDialog.getLatestDialog());
    }

    @Test public void pauseRemovesTouchAreaAndBlocksFurtherHolds() {
        service.root = group(ShareMenuTest.icon("返回", 10, 40), ShareMenuTest.media(),
                ShareMenuTest.icon("分享", 330, 730));
        event("com.twitter.android");
        assertTrue(service.mediaHold().visible());
        long when = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(when, when, MotionEvent.ACTION_DOWN, 90, 90, 0);
        service.mediaHold().control.onTouchEvent(down);
        down.recycle();
        assertTrue(service.mediaHold().pressing());
        advance(200);
        service.pause();
        event("com.twitter.android");
        assertFalse(service.mediaHold().visible());
        assertFalse(service.mediaHold().pressing());
        advance(500);
        assertNull(ShadowDialog.getLatestDialog());
        assertEquals(0, service.taps);
    }
}
