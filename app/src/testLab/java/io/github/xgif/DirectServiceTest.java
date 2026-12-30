package io.github.xgif;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.net.Uri;
import android.provider.MediaStore;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import org.robolectric.util.ReflectionHelpers;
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
import java.util.concurrent.CountDownLatch;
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
        volatile int downloads;
        volatile String downloaded;
        volatile String resolved;
        CountDownLatch block;
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch interrupted = new CountDownLatch(1);
        @Override SaveJob createJob() {
            return new SaveJob(this) {
                @Override List<MediaResolver.Item> resolve(String id) throws IOException {
                    resolved = id;
                    return MediaResolver.parseResponse(id, """
                            {"code":200,"status":{"id":"1234","media":{"all":[
                             {"type":"photo"},
                             {"type":"gif","url":"https://video.twimg.com/tweet_video/one.mp4"},
                             {"type":"gif","url":"https://video.twimg.com/tweet_video/two.mp4"}
                            ]}}}
                            """);
                }

                @Override void download(String url, File file) throws IOException {
                    downloads++;
                    downloaded = url;
                    entered.countDown();
                    if (block != null) try {
                        if (!block.await(8, TimeUnit.SECONDS)) throw new IOException();
                    } catch (InterruptedException cancelled) {
                        interrupted.countDown();
                        throw new IOException(cancelled);
                    }
                    Files.copy(new File("src/lab/res/raw/loop.mp4").toPath(),
                            file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            };
        }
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

    private SaveBanner reading() {
        assertNull(nextIntent());
        SaveBanner dialog = (SaveBanner) ShadowDialog.getLatestDialog();
        assertTrue(dialog.isShowing());
        assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                dialog.getWindow().getAttributes().type);
        return dialog;
    }

    private void completeSave(String link, int width) throws Exception {
        SaveBanner receipt = reading();
        var gallery = Robolectric.buildContentProvider(GalleryTest.Gallery.class).create("media").get();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Uri row = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "23");
        shadowOf(service.getContentResolver()).registerOutputStream(row, out);
        ClipboardManager clipboard = service.getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText("", link));
        ReflectionHelpers.callInstanceMethod(clipboard.getPrimaryClipDescription(), "setTimestamp",
                ReflectionHelpers.ClassParameter.from(long.class, System.currentTimeMillis()));
        receipt.onWindowFocusChanged(true);
        advance(1);
        assertFalse(receipt.isShowing());
        assertEquals(1, LongPressSession.INSTANCE.links());
        Dialog progress = ShadowDialog.getLatestDialog();
        assertNotSame(receipt, progress);
        assertTrue((progress.getWindow().getAttributes().flags
                & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0);
        receipt.onWindowFocusChanged(true);
        service.root = group(node("X", 100, false));
        service.onTaskRemoved(new Intent(service, LabActivity.class));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (LongPressSession.INSTANCE.note() == R.string.direct_ready && System.nanoTime() < deadline) {
            Thread.sleep(15);
            advance(20);
        }
        assertEquals(R.string.success, LongPressSession.INSTANCE.note());
        assertFalse(progress.isShowing());
        assertEquals(1, service.downloads);
        assertNull(nextIntent());
        assertTrue(gallery.published);
        assertEquals("image/gif", gallery.inserted.getAsString(MediaStore.MediaColumns.MIME_TYPE));
        assertEquals("Pictures/XGIF/", gallery.inserted.getAsString(MediaStore.MediaColumns.RELATIVE_PATH));
        byte[] bytes = out.toByteArray();
        assertTrue(bytes.length > 10000);
        assertEquals("GIF89a", new String(bytes, 0, 6, java.nio.charset.StandardCharsets.US_ASCII));
        assertEquals(width, (bytes[6] & 255) + ((bytes[7] & 255) << 8));
        assertEquals(0x3b, bytes[bytes.length - 1]);
    }

    @Test public void formatClickSavesOnceWithoutLaunchingAnyActivity() throws Exception {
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
        String link = "https://video.twimg.com/tweet_video/direct-test.mp4";
        completeSave(link, 360);
        assertNull(service.resolved);
        assertEquals(link, service.downloaded);
    }

    @Test public void stoppingRecognitionDiscardsThePendingClipboardRead() {
        choice(menu(), R.string.gif).performClick();
        advance(800);
        SaveBanner receipt = reading();
        service.pause();
        assertFalse(receipt.isShowing());
        receipt.onWindowFocusChanged(true);
        advance(5500);
        assertEquals(0, service.downloads);
        assertEquals(0, LongPressSession.INSTANCE.links());
        assertNull(nextIntent());
    }

    @Test public void ambiguousPostAsksInXAndCancelsWhenLeaving() throws Exception {
        InlineSave save = new InlineSave(service);
        try {
            save.inX(true);
            save.start("1234", null, 0, VideoExporter.Mode.GIF);
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!save.asking() && System.nanoTime() < end) {
                Thread.sleep(10);
                advance(10);
            }
            assertTrue(save.asking());
            Dialog chooser = ShadowDialog.getLatestDialog();
            assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    chooser.getWindow().getAttributes().type);
            assertNull(nextIntent());
            service.root.setPackageName("other.app");
            advance(850);
            assertFalse(chooser.isShowing());
            assertFalse(save.busy());
            assertEquals(0, service.downloads);
        } finally { save.close(); }
    }

    @Test public void explicitPositionForANonGifCannotSaveADifferentItem() throws Exception {
        service.root = group(node("X", 100, false));
        InlineSave save = new InlineSave(service);
        try {
            save.inX(true);
            save.start("1234", null, 1, VideoExporter.Mode.GIF);
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (save.busy() && System.nanoTime() < end) {
                Thread.sleep(10);
                advance(10);
            }
            assertEquals(R.string.nofile, LongPressSession.INSTANCE.note());
            assertEquals(0, service.downloads);
            assertNull(nextIntent());
        } finally { save.close(); }
    }

    @Test public void progressCancelInterruptsTheWorkerAndDropsLateErrors() throws Exception {
        InlineSave save = new InlineSave(service);
        // Copy has completed. The original X menu is no longer on screen.
        service.root = group(node("X", 100, false));
        service.block = new CountDownLatch(1);
        try {
            save.inX(true);
            save.start(null, MediaResolver.directGif("https://video.twimg.com/tweet_video/sample.mp4"),
                    0, VideoExporter.Mode.MP4);
            assertTrue(service.entered.await(5, TimeUnit.SECONDS));
            Dialog progress = ShadowDialog.getLatestDialog();
            progress.cancel();
            advance(50);
            assertTrue(service.interrupted.await(5, TimeUnit.SECONDS));
            advance(500);
            assertFalse(save.busy());
            assertFalse(progress.isShowing());
            assertEquals(R.string.direct_cancelled, LongPressSession.INSTANCE.note());
            assertNull(nextIntent());
        } finally {
            service.block.countDown();
            save.close();
        }
    }

    @Test public void mp4FinishesEvenAfterLeavingXAndNeverDisplaysOverAnotherApp() throws Exception {
        InlineSave save = new InlineSave(service);
        service.block = new CountDownLatch(1);
        try {
            var gallery = Robolectric.buildContentProvider(GalleryTest.Gallery.class).create("media").get();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Uri row = Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "23");
            shadowOf(service.getContentResolver()).registerOutputStream(row, out);
            save.inX(true);
            save.start(null, MediaResolver.directGif("https://video.twimg.com/tweet_video/sample.mp4"),
                    0, VideoExporter.Mode.MP4);
            assertTrue(service.entered.await(5, TimeUnit.SECONDS));
            Dialog progress = ShadowDialog.getLatestDialog();
            service.root.setPackageName("other.app");
            save.inX(false);
            assertFalse(progress.isShowing());
            service.block.countDown();
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (save.busy() && System.nanoTime() < end) {
                Thread.sleep(10);
                advance(10);
            }
            assertEquals(R.string.success, LongPressSession.INSTANCE.note());
            assertTrue(gallery.published);
            assertArrayEquals(Files.readAllBytes(new File("src/lab/res/raw/loop.mp4").toPath()), out.toByteArray());
            assertFalse(progress.isShowing());
            assertNull(nextIntent());
        } finally {
            service.block.countDown();
            save.close();
        }
    }

    @Test public void switchingToAnotherAppBeforeCopyCompletesNeverReads() {
        choice(menu(), R.string.gif).performClick();
        advance(210);
        service.root.setPackageName("other.app");
        advance(900);
        assertFalse(ShadowDialog.getLatestDialog().isShowing());
        assertEquals(0, service.downloads);
        assertEquals(0, LongPressSession.INSTANCE.links());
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
        reading();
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

    @Test public void holdImageInViewerOpensShareThenCopiesOnceAfterChoice() throws Exception {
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
        completeSave("https://x.com/test/status/1234/video/3?s=20", 384);
        assertEquals("1234", service.resolved);
        assertEquals("https://video.twimg.com/tweet_video/two.mp4", service.downloaded);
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
        reading();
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
