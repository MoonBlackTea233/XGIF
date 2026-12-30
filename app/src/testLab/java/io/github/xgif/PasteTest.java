package io.github.xgif;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.widget.RadioGroup;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import java.util.ArrayList;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers="zh-rCN")
public class PasteTest {
    private final ClipboardManager clipboard =
            RuntimeEnvironment.getApplication().getSystemService(ClipboardManager.class);

    private static boolean contains(Dialog dialog, String text) {
        ArrayList<View> matches = new ArrayList<>();
        dialog.getWindow().getDecorView().findViewsWithText(matches, text, View.FIND_VIEWS_WITH_TEXT);
        return !matches.isEmpty();
    }

    @Test public void launcherRequiresAnExplicitPaste() {
        clipboard.setPrimaryClip(ClipData.newPlainText("", "https://x.com/abc/status/1234"));
        try (var controller = Robolectric.buildActivity(LabActivity.class).setup()) {
            LabActivity activity = controller.get();
            assertEquals(R.id.official, ((RadioGroup)activity.findViewById(R.id.pages)).getCheckedRadioButtonId());
            assertNull(ShadowDialog.getLatestDialog());
            activity.findViewById(R.id.quick).performClick();
            activity.findViewById(R.id.paste_now).performClick();
            Intent next = shadowOf(activity).getNextStartedActivity();
            assertEquals(PasteActivity.class.getName(), next.getComponent().getClassName());
            assertNull(next.getData());
            assertNull(next.getExtras());
        }
    }

    @Test public void postRequiresChoiceAndClipboardIsReadJustOnce() {
        clipboard.setPrimaryClip(ClipData.newPlainText("","https://x.com/abc/status/987654321/video/1?s=22"));
        try (var controller = Robolectric.buildActivity(PasteActivity.class).setup()) {
            PasteActivity a = controller.get();
            a.onWindowFocusChanged(true);
            Dialog sheet = ShadowDialog.getLatestDialog();
            assertTrue(contains(sheet,"987654321"));
            assertTrue(contains(sheet,"FxTwitter"));
            assertTrue(contains(sheet,a.getString(R.string.small)));
            assertFalse(contains(sheet,"?s=22"));
            a.onWindowFocusChanged(false);
            clipboard.setPrimaryClip(ClipData.newPlainText("", "https://x.com/other/status/22222"));
            a.onWindowFocusChanged(true);
            assertSame(sheet, ShadowDialog.getLatestDialog());
            assertFalse(contains(sheet,"22222"));
            sheet.cancel();
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(a.isFinishing());
        }
    }

    @Test public void directAnimationIsConfirmedWithoutQueryString() {
        clipboard.setPrimaryClip(ClipData.newPlainText("", "https://video.twimg.com/tweet_video/abc-12.mp4?x=secret"));
        try (var controller = Robolectric.buildActivity(PasteActivity.class).setup()) {
            controller.get().onWindowFocusChanged(true);
            Dialog sheet = ShadowDialog.getLatestDialog();
            assertTrue(contains(sheet,"abc-12.mp4"));
            assertFalse(contains(sheet,"secret"));
            assertFalse(contains(sheet,"FxTwitter"));
            sheet.cancel();
        }
    }

    @Test public void invalidClipboardNeverAppearsInDialog() {
        clipboard.setPrimaryClip(ClipData.newPlainText("", "private clipboard text"));
        try (var controller = Robolectric.buildActivity(PasteActivity.class).setup()) {
            controller.get().onWindowFocusChanged(true);
            Dialog error = ShadowDialog.getLatestDialog();
            assertTrue(contains(error, controller.get().getString(R.string.paste_bad)));
            assertFalse(contains(error,"private clipboard text"));
            error.dismiss();
        }
    }

    @Test public void onlyExactTweetVideoCdnUrlsAreAccepted() {
        String valid = "https://video.twimg.com/tweet_video/a_B-1.mp4";
        assertEquals(valid, MediaResolver.directGif(valid).url);
        for (String candidate : new String[]{null, "file:///tmp/movie.mp4", "https://other.com/1.mp4",
                valid.replace("tweet_video","ext_tw_video"), valid.replace(".com/",".com.evil.test/"),
                valid.replace("https:", "http:"), valid.replace("/a_", "/more/a_"),
                valid + "#anchor", valid + " " + valid}) assertNull(MediaResolver.directGif(candidate));
    }
}
