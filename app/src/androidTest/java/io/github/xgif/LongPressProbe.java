package io.github.xgif;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Bundle;
import android.os.SystemClock;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.view.accessibility.AccessibilityEvent;
import java.util.concurrent.atomic.AtomicInteger;

/** ADB-only experiment. Never query nodes, store screen content, or inject input. */
public final class LongPressProbe extends Instrumentation {
    private static final String X = "com.twitter.android";
    private int seconds = 20;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        if (args != null) {
            try { seconds = Math.max(1, Math.min(60, Integer.parseInt(args.getString("seconds", "20")))); }
            catch (NumberFormatException ignored) { }
        }
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        AtomicInteger count = new AtomicInteger();
        int outcome = Activity.RESULT_CANCELED;
        try {
            UiAutomation automation = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            AccessibilityServiceInfo info = automation.getServiceInfo();
            info.packageNames = new String[]{X};
            info.eventTypes = AccessibilityEvent.TYPE_VIEW_LONG_CLICKED;
            info.notificationTimeout = 0;
            automation.setServiceInfo(info);
            automation.setOnAccessibilityEventListener(event -> {
                if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED
                        && X.equals(event.getPackageName())) count.incrementAndGet();
            });
            SystemClock.sleep(seconds * 1000L);
            automation.setOnAccessibilityEventListener(null);
            result.putInt("longClicks", count.get());
            outcome = Activity.RESULT_OK;
        } catch (RuntimeException ex) {
            result.putString("error", ex.getClass().getSimpleName());
        }
        finish(outcome, result);
    }
}
