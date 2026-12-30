package io.github.xgif;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.app.Dialog;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Opt-in X menu helper. Only a format choice authorizes copying. */
public class DirectService extends AccessibilityService {
    private enum Route { GIF, VIEWER }
    private static final String X = "com.twitter.android";
    private static final String PREF = "ball_enabled";
    private static DirectService connected;
    private final LongPressSession session = LongPressSession.INSTANCE;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private final Runnable scan = this::poll;
    private final Runnable closeSheet = this::dismiss;
    private volatile int generation;
    private boolean busy, latched, copying, longClick;
    private long nextScan, waitingForXUntil, inspectUntil;
    private Dialog sheet;
    private FloatingBall ball;
    private SaveBanner reading;
    private final InlineSave saving = new InlineSave(this);
    private MediaHold hold;
    private Viewer viewer;
    private Resources translated;
    private boolean watchingScreen;
    private final BroadcastReceiver display = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                clear();
                if (ball != null) ball.hide();
            } else resumeDetection();
        }
    };

    @Override public Resources getResources() {
        return translated == null ? super.getResources() : translated;
    }

    private void resumeDetection() {
        if (!available()) return;
        inspectUntil = now() + 2000;
        waitingForXUntil = inspectUntil;
        schedule(200);
    }

    void refreshLanguage() {
        if (connected != this) return;
        clear();
        if (ball != null) ball.hide();
        translated = Build.VERSION.SDK_INT < 33 ? Languages.wrap(getBaseContext()).getResources() : null;
        ball = new FloatingBall(this, this::toggle);
        hold = new MediaHold(this, () -> mediaAction(true), () -> mediaAction(false));
        resumeDetection();
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (connected == this) refreshLanguage();
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        // A swipe from Recents only closes the launcher. Android owns the accessibility binding.
        super.onTaskRemoved(rootIntent);
        resumeDetection();
    }

    // Geometry is valid only in this X window. It is never a saved post identifier.
    private static final class Viewer {
        final int window;
        final Rect area;
        final long seen;
        Viewer(AccessibilityNodeInfo root, Rect area) {
            window = root.getWindowId();
            this.area = new Rect(area);
            seen = now();
        }
        boolean matches(AccessibilityNodeInfo root) {
            return root != null && window == root.getWindowId() && X.equals(root.getPackageName());
        }
        boolean hidden(AccessibilityNodeInfo root) {
            return matches(root) && now() - seen < 30_000 && ShareMenu.sameMedia(root, area);
        }
    }

    SaveJob createJob() { return new SaveJob(this); }

    boolean canPrompt() {
        if (!active() || sheet != null || copying) return false;
        AccessibilityNodeInfo current = root();
        return current != null && X.equals(current.getPackageName());
    }

    boolean leftX() {
        AccessibilityNodeInfo current = root();
        return current != null && !X.equals(current.getPackageName())
                && !getPackageName().equals(current.getPackageName());
    }

    void resumeAfterSave() { schedule(180); }

    MediaHold mediaHold() { return hold; }

    static DirectService current() { return connected; }
    private SharedPreferences prefs() { return getSharedPreferences("direct5", MODE_PRIVATE); }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        connected = this;
        if (!watchingScreen) {
            IntentFilter filter = new IntentFilter(Intent.ACTION_USER_PRESENT);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(display, filter, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(display, filter);
            watchingScreen = true;
        }
        refreshLanguage();
        // A previous installation has no opt-in to persistent use. Reconnection only
        // restores the last state that the user chose in this version.
        if (prefs().contains(PREF)) {
            session.start();
            if (!prefs().getBoolean(PREF, false)) session.pause();
            inspectUntil = now() + 1500;
            schedule(250);
        }
    }

    void enable() {
        if (connected != this) return;
        clear();
        if (session.configured()) session.resume();
        else session.start();
        prefs().edit().putBoolean(PREF, true).apply();
        if (ball.visible()) ball.show(true);
        inspectUntil = now() + 1200;
        if (ball.visible()) schedule(100);
    }

    void pause() {
        if (connected != this || !session.configured()) return;
        clear();
        session.pause();
        prefs().edit().putBoolean(PREF, false).apply();
        if (ball.visible()) ball.show(false);
        schedule(200);
    }

    void removeBall() {
        if (connected != this) return;
        clear();
        session.clear();
        prefs().edit().remove(PREF).apply();
        ball.hide();
    }

    private void toggle() {
        if (!available()) return;
        if (session.running()) pause();
        else enable();
    }

    private static long now() { return SystemClock.elapsedRealtime(); }
    private boolean available() {
        return connected == this && session.configured()
                && getSystemService(PowerManager.class).isInteractive()
                && !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    private boolean active() { return available() && session.running(); }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null || !X.contentEquals(event.getPackageName())
                || !available()) return;
        if (session.running()) {
            session.event();
            inspectUntil = now() + 1350;
            if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED
                    && sheet == null && !copying) longClick = true;
        }
        waitingForXUntil = now() + 1000;
        schedule(110);
    }

    void openingX() {
        if (!available()) return;
        inspectUntil = waitingForXUntil = now() + 4000;
        schedule(280);
    }

    private void hideMedia() {
        viewer = null;
        if (hold != null) hold.hide();
    }

    private void mediaAction(boolean save) {
        Viewer hit = viewer;
        if (!active() || hit == null || !hold.visible() || copying || sheet != null) return;
        hideMedia();
        main.removeCallbacks(scan);
        nextScan = 0;
        longClick = false;
        busy = true;
        int ticket = ++generation; // Cancel any scan started before the finger went down.
        main.postDelayed(() -> inspectHit(ticket, hit, save, 2), 60);
    }

    private void inspectHit(int ticket, Viewer hit, boolean save, int retries) {
        if (!active()) { busy = false; return; }
        inspect(() -> {
            if (ticket != generation) return;
            AccessibilityNodeInfo root = root();
            boolean transitioning = root == null || getPackageName().equals(root.getPackageName());
            Rect area = hit.matches(root) ? ShareMenu.viewerArea(root) : null;
            boolean verified = area != null && area.contains(hit.area.centerX(), hit.area.centerY());
            boolean hidden = area == null && hit.hidden(root);
            AccessibilityNodeInfo share = verified ? ShareMenu.share(root) : null;
            main.post(() -> {
                if (ticket != generation) return;
                if (transitioning && retries > 0) {
                    main.postDelayed(() -> inspectHit(ticket, hit, save, retries - 1), 95);
                    return;
                }
                busy = false;
                if (!active()) return;
                if (!hidden && (!verified || share == null)) {
                    if (save) fail(R.string.float_missing);
                    else schedule(150);
                    return;
                }
                if (save) present(share, Route.VIEWER, hit);
                else {
                    // An ordinary tap still toggles X playback controls. No menu actions.
                    if (tapPlayer(hit.area)) {
                        viewer = hit;
                        inspectUntil = now() + 1500;
                    }
                    schedule(300);
                }
            });
        });
    }

    boolean tapPlayer(Rect verified) {
        if (!active() || verified.isEmpty()) return false;
        Path path = new Path();
        path.moveTo(verified.centerX(), verified.centerY());
        try {
            return dispatchGesture(new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(path, 0, 55))
                    .build(), null, null);
        } catch (IllegalStateException | SecurityException | IllegalArgumentException denied) {
            return false;
        }
    }

    private void schedule(long delay) {
        if (busy || copying || sheet != null || saving.asking() || !available()) return;
        long at = SystemClock.uptimeMillis() + delay;
        if (nextScan != 0 && nextScan <= at) return;
        nextScan = at;
        main.removeCallbacks(scan);
        main.postAtTime(scan, at);
    }

    AccessibilityNodeInfo currentRoot() { return getRootInActiveWindow(); }
    void inspect(Runnable task) {
        if (reader.isShutdown()) return;
        int ticket = generation;
        reader.execute(() -> {
            try { task.run(); }
            catch (RuntimeException staleWindow) {
                // A window changing under the accessibility reader must not crash the service.
                main.post(() -> {
                    if (ticket != generation) return;
                    busy = false;
                    discard();
                    hideMedia();
                    schedule(750);
                });
            }
        });
    }
    private AccessibilityNodeInfo root() {
        try { return currentRoot(); }
        catch (SecurityException | IllegalStateException unavailable) { return null; }
    }

    private void poll() {
        nextScan = 0;
        if (!available()) {
            hideMedia();
            ball.hide();
            saving.inX(false);
            return;
        }
        if (busy || copying || sheet != null || saving.asking()) return;
        Viewer previous = viewer;
        boolean nativeHold = longClick;
        longClick = false;
        boolean search = session.running() && (previous != null || nativeHold || latched || now() <= inspectUntil);
        int ticket = generation;
        busy = true;
        inspect(() -> {
            if (generation != ticket) return;
            AccessibilityNodeInfo root = root();
            boolean inX = root != null && X.equals(root.getPackageName());
            AccessibilityNodeInfo gif = inX && search ? GifMenu.find(root, () -> main.post(() -> {
                if (ticket == generation && active()) session.sawLabel();
            })) : null;
            Rect area = inX && search && gif == null ? ShareMenu.viewerArea(root) : null;
            Viewer found = area != null ? new Viewer(root, area)
                    : gif == null && previous != null && previous.hidden(root) ? previous : null;
            AccessibilityNodeInfo share = nativeHold && found != null && area != null
                    ? ShareMenu.share(root) : null;
            main.post(() -> {
                if (ticket != generation) return;
                busy = false;
                // During a hold Android may briefly report the overlay as the active window.
                // Let the 500 ms timer finish. The actual gesture revalidates X after hiding.
                if (available() && hold.pressing() && (root == null
                        || getPackageName().equals(root.getPackageName()))) {
                    schedule(150);
                    return;
                }
                if (saving.asking()) return;
                saving.inX(active() && inX);
                if (!available() || !inX) {
                    hideMedia();
                    ball.hide();
                    latched = false;
                    if (now() < waitingForXUntil) schedule(250);
                    return;
                }
                if (found != null && session.running()) {
                    if (!hold.visible()) ball.hide(); // Put the switch above the target.
                    if (hold.show(found.area)) viewer = found;
                    else {
                        hideMedia();
                        session.note(R.string.hold_error);
                    }
                } else hideMedia();
                if (!ball.show(session.running())) session.note(R.string.float_error);
                if (session.running()) {
                    session.event();
                    if (search && gif == null) latched = false;
                    if (gif != null && !latched) {
                        latched = true;
                        present(gif, Route.GIF, null);
                    } else if (share != null) present(share, Route.VIEWER, found);
                }
                schedule(longClick ? 60 : found != null ? 430 : 750);
            });
        });
    }

    private void present(AccessibilityNodeInfo target, Route route, Viewer hit) {
        hideMedia();
        if (saving.busy()) {
            Toast.makeText(this, getString(R.string.direct_busy), Toast.LENGTH_SHORT).show();
            schedule(600);
            return;
        }
        session.detected();
        try {
            int notice = route == Route.GIF ? R.string.direct_notice : R.string.float_notice;
            Dialog dialog = FormatSheet.create(this, true, getString(notice), choice -> {
                if (!active() || copying) return;
                copying = true;
                VideoExporter.Mode mode = switch (choice) {
                    case "small" -> VideoExporter.Mode.SMALL;
                    case "mp4" -> VideoExporter.Mode.MP4;
                    default -> VideoExporter.Mode.GIF;
                };
                main.postDelayed(() -> confirm(target, hit, mode, 2, true), 180);
            });
            sheet = dialog;
            dialog.setOnDismissListener(d -> {
                if (sheet != dialog) return;
                sheet = null;
                main.removeCallbacks(closeSheet);
                inspectUntil = now() + 1300;
                schedule(300);
            });
            ball.hide();
            dialog.show();
            session.menuShown();
            main.postDelayed(closeSheet, 12_000);
        } catch (RuntimeException unavailable) {
            sheet = null;
            fail(R.string.lab_window_error);
        }
    }

    private void confirm(AccessibilityNodeInfo expected, Viewer hit, VideoExporter.Mode mode,
                         int retries, boolean allowReveal) {
        if (!active()) { discard(); return; }
        int ticket = generation;
        inspect(() -> {
            if (generation != ticket) return;
            AccessibilityNodeInfo root = root();
            boolean transitioning = root == null || getPackageName().equals(root.getPackageName());
            Rect area = hit != null && hit.matches(root) ? ShareMenu.viewerArea(root) : null;
            AccessibilityNodeInfo target = hit == null ? GifMenu.find(root)
                    : area != null && area.contains(hit.area.centerX(), hit.area.centerY())
                    ? ShareMenu.share(root) : null;
            boolean hidden = hit != null && target == null && hit.hidden(root);
            main.post(() -> {
                if (ticket != generation) return;
                if (!active()) { discard(); return; }
                if ((transitioning || (!allowReveal && hidden)) && retries > 0) {
                    main.postDelayed(() -> confirm(expected, hit, mode, retries - 1, allowReveal), 120);
                } else if (hidden && allowReveal) {
                    // X auto-hid its controls. The user has explicitly chosen a format.
                    // Reveal once on the verified player, then require a fresh share button.
                    if (tapPlayer(hit.area))
                        main.postDelayed(() -> confirm(null, hit, mode, 3, false), 330);
                    else fail(R.string.float_missing);
                } else if (target == null || (expected != null &&
                        (expected.getWindowId() != target.getWindowId() || !expected.equals(target)))) {
                    fail(R.string.direct_changed);
                } else if (hit == null) copy(target, mode);
                else if (!click(target)) fail(R.string.float_share_error);
                else {
                    long deadline = now() + 2300;
                    main.postDelayed(() -> findCopy(mode, deadline), 220);
                }
            });
        });
    }

    // Only after opening the verified X share sheet. Never select a person,
    // another app, or a system share destination.
    private void findCopy(VideoExporter.Mode mode, long deadline) {
        if (!active()) { discard(); return; }
        int ticket = generation;
        inspect(() -> {
            if (generation != ticket) return;
            AccessibilityNodeInfo root = root();
            boolean foreign = root != null && !X.equals(root.getPackageName());
            AccessibilityNodeInfo target = foreign ? null : ShareMenu.copy(root);
            main.post(() -> {
                if (ticket != generation) return;
                if (!active()) { discard(); return; }
                if (foreign || now() > deadline) fail(R.string.float_share_error);
                else if (target == null) main.postDelayed(() -> findCopy(mode, deadline), 180);
                else copy(target, mode);
            });
        });
    }

    private static boolean click(AccessibilityNodeInfo node) {
        try { return node.performAction(AccessibilityNodeInfo.ACTION_CLICK); }
        catch (IllegalStateException | SecurityException stale) { return false; }
    }

    private void copy(AccessibilityNodeInfo target, VideoExporter.Mode mode) {
        CopyRequest request = CopyRequest.begin(mode);
        if (!click(target)) {
            fail(R.string.direct_click_error);
            return;
        }
        // Allow X to dismiss its native menu and write the new link. Never start
        // another task: only the short, visible receipt banner can read the clipboard.
        main.postDelayed(() -> receive(request, 3), 150);
    }

    private void receive(CopyRequest request, int retries) {
        if (!active() || !copying) { discard(); return; }
        int ticket = generation;
        inspect(() -> {
            if (ticket != generation) return;
            AccessibilityNodeInfo current = root();
            boolean inX = current != null && X.equals(current.getPackageName());
            main.post(() -> {
                if (ticket != generation || !copying) return;
                if (!active()) { discard(); return; }
                if (!inX && retries > 0 && (current == null
                        || getPackageName().equals(current.getPackageName())
                        || "com.android.systemui".equals(current.getPackageName()))) {
                    main.postDelayed(() -> receive(request, retries - 1), 100);
                    return;
                }
                if (!inX || !request.inTime(now())) { fail(R.string.direct_stale); return; }
                try {
                    session.note(R.string.direct_launch);
                    SaveBanner window = new SaveBanner(this, request, () -> {
                        if (ticket == generation && copying) fail(R.string.direct_cancelled);
                    });
                    reading = window;
                    window.awaitLink(new SaveBanner.Result() {
                        public void received(String id, MediaResolver.Item item, int position) {
                            if (ticket != generation || window != reading) return;
                            discard();
                            if (!active()) return;
                            session.linked();
                            saving.inX(true);
                            saving.start(id, item, position, request.mode);
                            inspectUntil = now() + 1500;
                            schedule(200);
                        }
                        public void rejected(int reason) {
                            if (ticket == generation && window == reading) fail(reason);
                        }
                    });
                } catch (RuntimeException unavailable) {
                    fail(R.string.lab_window_error);
                }
            });
        });
    }

    private void fail(int message) {
        discard();
        session.note(message);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        schedule(450);
    }

    private void discard() {
        if (reading != null) reading.dismiss();
        reading = null;
        copying = false;
    }

    private void dismiss() {
        if (sheet != null) sheet.dismiss();
    }

    private void clear() {
        generation++;
        saving.inX(false);
        main.removeCallbacksAndMessages(null);
        hideMedia();
        busy = latched = longClick = false;
        nextScan = waitingForXUntil = inspectUntil = 0;
        discard();
        dismiss();
        sheet = null;
    }

    private void disconnect() {
        if (watchingScreen) {
            unregisterReceiver(display);
            watchingScreen = false;
        }
        clear();
        if (ball != null) ball.hide();
        if (connected == this) {
            session.clear();
            connected = null;
        }
    }

    @Override public void onInterrupt() {
        clear();
        if (ball != null) ball.hide();
        resumeDetection();
    }
    @Override public boolean onUnbind(Intent intent) {
        disconnect();
        return super.onUnbind(intent);
    }
    @Override public void onDestroy() {
        disconnect();
        saving.close();
        reader.shutdownNow();
        super.onDestroy();
    }
}
