package io.github.xgif;

import android.app.Dialog;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowDialog;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "zh-rCN")
public class LabUiTest {
    private static Intent share() {
        return new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "https://x.com/test/status/12345678?s=33");
    }

    @Test public void ordinaryShareShowsPreviewWithoutLoading() {
        try (var c = Robolectric.buildActivity(LabActivity.class, share()).setup()) {
            LabActivity a = c.get();
            assertEquals(R.id.preview, ((RadioGroup)a.findViewById(R.id.pages)).getCheckedRadioButtonId());
            assertEquals("https://x.com/i/status/12345678", ((EditText)a.findViewById(R.id.post)).getText().toString());
            assertEquals(a.getString(R.string.lab_empty), ((TextView)a.findViewById(R.id.playing)).getText());
            assertNull(ShadowAlertDialog.getLatestAlertDialog());
        }
    }

    @Test public void sharingNeverConsumesAPendingCopy() {
        CopyRequest pending = CopyRequest.begin(VideoExporter.Mode.SMALL);
        try (var c = Robolectric.buildActivity(LabActivity.class, share()).setup()) {
            assertNull(shadowOf(c.get()).getNextStartedActivity());
            assertSame(pending, CopyRequest.take(pending.id));
        }
    }

    @Test public void consentIsOptionalAndExplicit() {
        try (var c = Robolectric.buildActivity(LabActivity.class).setup()) {
            LabActivity a = c.get();
            a.findViewById(R.id.official).performClick();
            a.findViewById(R.id.control).performClick();
            assertNotNull(ShadowAlertDialog.getLatestAlertDialog());
            assertNull(shadowOf(a).getNextStartedActivity());
            assertNull(DirectService.current());
        }
    }

    @Test public void authorizationAndSystemConnectionAreDifferentStates() {
        var app = org.robolectric.RuntimeEnvironment.getApplication();
        String target = new android.content.ComponentName(app, ViewerService.class).flattenToString();
        android.provider.Settings.Secure.putString(app.getContentResolver(),
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "other/.Service:" + target);
        try (var c = Robolectric.buildActivity(LabActivity.class).setup()) {
            shadowOf(android.os.Looper.getMainLooper()).idle();
            TextView state = c.get().findViewById(R.id.state);
            assertEquals(app.getString(R.string.reconnecting), state.getText().toString());
            assertNull(DirectService.current());
        }
    }

    @Test public void languageMenuIncludesNineLocalesAndTheSystemDefault() {
        try (var c = Robolectric.buildActivity(LabActivity.class).setup()) {
            c.get().findViewById(R.id.language).performClick();
            var choices = ShadowAlertDialog.getLatestAlertDialog().getListView().getAdapter();
            assertEquals(10, choices.getCount());
            assertEquals("Русский", choices.getItem(7));
            assertEquals("Français", choices.getItem(8));
            assertEquals("العربية", choices.getItem(9));
        }
    }

    @Test public void linkedDialogReturnsOneRealFormat() {
        try (var c = Robolectric.buildActivity(LabActivity.class).setup()) {
            for (String format : new String[]{"gif","small","mp4"}) {
                AtomicReference<String> result = new AtomicReference<>();
                Dialog sheet = FormatSheet.create(c.get(), false, result::set);
                sheet.show();
                int label = format.equals("mp4") ? R.string.mp4 : format.equals("small") ? R.string.small : R.string.gif;
                ArrayList<View> buttons = new ArrayList<>();
                sheet.getWindow().getDecorView().findViewsWithText(buttons, c.get().getString(label), View.FIND_VIEWS_WITH_TEXT);
                assertFalse(buttons.isEmpty());
                buttons.get(0).performClick();
                assertEquals(format, result.get());
                assertFalse(sheet.isShowing());
            }
        }
    }

    @Test public void serviceIgnoresOtherAppsAndCountsOnlyWhileArmed() {
        var controller = Robolectric.buildService(DirectService.class).create();
        DirectService service = controller.get();
        try {
            service.onServiceConnected();
            AccessibilityEvent press = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_VIEW_LONG_CLICKED);
            press.setPackageName("com.twitter.android");
            service.onAccessibilityEvent(press);
            assertFalse(LongPressSession.INSTANCE.running());
            service.enable();
            press.setPackageName("another.app");
            service.onAccessibilityEvent(press);
            assertEquals(0, LongPressSession.INSTANCE.count());
            press.setPackageName("com.twitter.android");
            service.onAccessibilityEvent(press);
            assertTrue(LongPressSession.INSTANCE.receivedX());
            assertEquals(0, LongPressSession.INSTANCE.shown());
            assertNull(ShadowDialog.getLatestDialog());
            service.onInterrupt();
            assertTrue(LongPressSession.INSTANCE.running());
            assertSame(service, DirectService.current());
            service.pause();
            assertFalse(LongPressSession.INSTANCE.running());
        } finally {
            controller.destroy();
        }
        assertNull(DirectService.current());
    }
}
