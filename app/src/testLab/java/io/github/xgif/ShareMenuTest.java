package io.github.xgif;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static io.github.xgif.GifMenuTest.group;
import static io.github.xgif.GifMenuTest.node;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "mdpi")
public class ShareMenuTest {
    static AccessibilityNodeInfo icon(String description, int x, int y) {
        AccessibilityNodeInfo button = node(null, y, true);
        button.setContentDescription(description);
        button.setBoundsInScreen(new Rect(x, y, x + 46, y + 46));
        return button;
    }

    static AccessibilityNodeInfo media() {
        AccessibilityNodeInfo surface = node(null, 0, false);
        surface.setClassName("android.view.SurfaceView");
        surface.setBoundsInScreen(new Rect(0, 270, 390, 530));
        return surface;
    }

    @Test public void uniqueFullscreenActionIsReturnedWithoutClicking() {
        for (String label : new String[]{"分享", "分享帖子", "Share post", "Share", "分享貼文"}) {
            AccessibilityNodeInfo action = icon(label, 324, 720);
            AccessibilityNodeInfo viewer = group(icon("关闭", 12, 42), media(), action);
            assertEquals(action, ShareMenu.share(viewer));
            assertTrue(shadowOf(action).getPerformedActions().isEmpty());
        }
    }

    @Test public void composeLabelMayLiveInsideTheButton() {
        AccessibilityNodeInfo action = icon(null, 327, 720);
        AccessibilityNodeInfo text = node("Share", 720, false);
        text.setBoundsInScreen(new Rect(331, 724, 363, 756));
        shadowOf(action).addChild(text);
        AccessibilityNodeInfo gif = media();
        gif.setClassName("android.view.View");
        gif.setContentDescription("GIF");
        assertEquals(action, ShareMenu.share(group(icon("Back", 10, 30), gif, action)));
    }

    @Test public void rejectsFeedsAmbiguityAndUnconfirmedViewers() {
        AccessibilityNodeInfo back = icon("返回", 10, 40);
        AccessibilityNodeInfo share = icon("分享", 330, 730);
        assertNull(ShareMenu.share(group(back, share)));
        assertNull(ShareMenu.share(group(media(), share)));
        assertNull(ShareMenu.share(group(back, media(), share, icon("分享", 330, 240))));
        AccessibilityNodeInfo feed = group(media(), share);
        feed.setScrollable(true);
        assertNull(ShareMenu.share(group(back, feed)));
        assertNull(ShareMenu.share(group(back, media(), node("分享", 670, true))));
        assertNull(ShareMenu.share(group(back, media(), icon("分享给联系人", 330, 730))));
    }

    @Test public void recognizesNativeShareActionsInRowsAndColumns() {
        for (String[] labels : new String[][]{
                {"Copier le lien du post", "Partager via…"},
                {"Скопировать ссылку на пост", "Поделиться через…"},
                {"نسخ رابط المنشور", "مشاركة عبر…"},
                {"复制链接", "通过...分享帖子"}, {"複製貼文連結", "分享方式…"},
                {"复制帖子链接", "以私信发送"}, {"Copy link to post", "Send via Direct Message"},
                {"Copy post link", "Share post via…"}}) {
            AccessibilityNodeInfo copy = node(labels[0], 620, true);
            assertEquals(copy, ShareMenu.copy(group(copy, node(labels[1], 680, true))));
            assertTrue(shadowOf(copy).getPerformedActions().isEmpty());
        }
        AccessibilityNodeInfo copy = icon("Copy link", 16, 640);
        assertEquals(copy, ShareMenu.copy(group(copy, icon("Share via...", 106, 640))));
    }

    @Test public void plainCopyAndDuplicateOrRemoteActionsAreNotEnough() {
        AccessibilityNodeInfo copy = node("复制帖子链接", 620, true);
        AccessibilityNodeInfo via = node("通过…分享", 680, true);
        assertNull(ShareMenu.copy(group(copy)));
        assertNull(ShareMenu.copy(group(copy, via, node("复制链接", 560, true))));
        assertNull(ShareMenu.copy(group(copy, node("发送私信", 120, true))));
        assertNull(ShareMenu.copy(group(node("复制", 620, true), via)));
        assertNull(ShareMenu.copy(group(node("请复制链接", 620, true), via)));
        assertNull(ShareMenu.copy(group(node("复制链接", 620, false), via)));
        copy.setEnabled(false);
        assertNull(ShareMenu.copy(group(copy, via)));
    }

    @Test public void neverTargetsSystemSharesOrActiveEdits() {
        AccessibilityNodeInfo sheet = group(node("Copy link", 620, true), node("Share via", 680, true));
        sheet.setPackageName("android");
        assertNull(ShareMenu.copy(sheet));
        AccessibilityNodeInfo input = node(null, 510, false);
        input.setEditable(true);
        input.setFocused(true);
        assertNull(ShareMenu.copy(group(node("Copy link", 620, true), node("Share via", 680, true), input)));
        assertNull(ShareMenu.share(group(media(), icon("Back", 10, 40), icon("Share", 330, 730), input)));
        input.setFocused(false);
        input.setText("draft");
        assertNull(ShareMenu.share(group(media(), icon("Back", 10, 40), icon("Share", 330, 730), input)));
    }

    @Test public void viewerWithHiddenSurfaceAndIdleReplyBoxUsesEngagementRow() {
        AccessibilityNodeInfo reply = node("发布你的回复", 716, false);
        reply.setEditable(true);
        shadowOf(reply).addChild(icon("分享", 306, 720));
        AccessibilityNodeInfo share = icon("分享帖子", 329, 644);
        AccessibilityNodeInfo viewer = group(icon("返回", 12, 40), icon("回复", 12, 644),
                icon("转帖，4", 92, 644), icon("喜欢 12", 170, 644), icon("书签", 263, 644), share, reply);
        viewer.setClickable(true);
        assertEquals(share, ShareMenu.share(viewer));
        reply.setText(null);
        assertEquals(share, ShareMenu.share(viewer));
        reply.setFocused(true);
        assertNull(ShareMenu.share(viewer));
        reply.setFocused(false);
        viewer.setScrollable(true);
        assertNull(ShareMenu.share(viewer));
    }

    @Test public void fallbackNeedsTwoDistinctAlignedControlsAndBottomRightShare() {
        AccessibilityNodeInfo back = icon("Back", 20, 35);
        AccessibilityNodeInfo like = icon("3 likes", 150, 651);
        AccessibilityNodeInfo bookmark = icon("Bookmark", 254, 650);
        AccessibilityNodeInfo share = icon("Share post", 335, 650);
        assertEquals(share, ShareMenu.share(group(back, like, bookmark, share)));
        assertNull(ShareMenu.share(group(back, like, icon("Like", 254, 650), share)));
        assertNull(ShareMenu.share(group(back, like, icon("Bookmark", 254, 580), share)));
        assertNull(ShareMenu.share(group(back, like, bookmark, icon("Share", 120, 650))));
        assertNull(ShareMenu.share(group(like, bookmark, share)));
    }

    @Test public void clipsPressAreaToMediaAndExcludesOverlappingControls() {
        AccessibilityNodeInfo share = icon("Share", 330, 478);
        AccessibilityNodeInfo viewer = group(icon("Back", 12, 35), media(), share);
        Rect area = ShareMenu.viewerArea(viewer);
        assertNotNull(area);
        assertTrue(new Rect(0, 270, 390, 530).contains(area));
        assertTrue(area.left > 0 && area.right < 390 && area.bottom < 478);
        assertTrue(area.contains(195, 400));
        assertTrue(shadowOf(share).getPerformedActions().isEmpty());
        shadowOf(viewer).addChild(icon("More", 177, 380));
        assertNull(ShareMenu.viewerArea(viewer));
    }

    @Test public void knownBottomRowGivesACentralFallbackRelativeToWindow() {
        AccessibilityNodeInfo viewer = group(icon("返回", 56, 60), icon("喜欢", 200, 680),
                icon("书签", 294, 680), icon("分享帖子", 376, 680));
        viewer.setBoundsInScreen(new Rect(40, 30, 430, 830));
        assertEquals(new Rect(71, 222, 399, 550), ShareMenu.viewerArea(viewer));
        viewer.setScrollable(true);
        assertNull(ShareMenu.viewerArea(viewer));
        assertNull(ShareMenu.viewerArea(group(icon("Back", 20, 35), icon("Share", 335, 650))));
        assertNull(ShareMenu.viewerArea(group(media())));
    }

    @Test public void arabicViewerCanMirrorTheEntireBottomRow() {
        AccessibilityNodeInfo viewer = group(icon("إغلاق", 325, 45), icon("٢ إعجاب", 185, 680),
                icon("إشارة مرجعية", 95, 680), icon("مشاركة المنشور", 16, 680));
        assertTrue(ShareMenu.viewerArea(viewer).contains(195, 400));
    }

    @Test public void rejectsMenusAndNonViewerContextsEvenWithUnderlyingMedia() {
        Rect area = new Rect(31, 270, 359, 530);
        for (int i = 0; i < 6; i++) {
            AccessibilityNodeInfo obstacle = node(null, 660, false);
            switch (i) {
                case 0 -> obstacle.setClassName("android.app.Dialog");
                case 1 -> obstacle.setPackageName("another.app");
                case 2 -> obstacle.setText("复制 GIF 链接");
                case 3 -> obstacle.setText("Copy link");
                case 4 -> obstacle.setClassName("androidx.recyclerview.widget.RecyclerView");
                case 5 -> { obstacle.setEditable(true); obstacle.setFocused(true); }
            }
            assertNull(ShareMenu.viewerArea(group(icon("Back", 12, 35), media(),
                    icon("Share", 330, 720), obstacle)));
            assertFalse(ShareMenu.sameMedia(group(media(), obstacle), area));
        }
    }

    @Test public void hiddenControlsRequireStrongOverlappingPlayerOrGif() {
        Rect area = ShareMenu.viewerArea(group(icon("Back", 12, 35), media(), icon("Share", 330, 720)));
        assertNotNull(area);
        Rect original = new Rect(area);
        assertTrue(ShareMenu.sameMedia(group(media()), area));
        assertFalse(ShareMenu.sameMedia(group(media(), icon("Share", 330, 720)), area));
        assertFalse(ShareMenu.sameMedia(group(media(), icon("Unrelated", 30, 250)), area));
        AccessibilityNodeInfo gif = media();
        gif.setClassName("android.view.View");
        assertFalse(ShareMenu.sameMedia(group(gif), area));
        gif.setContentDescription("动图");
        assertTrue(ShareMenu.sameMedia(group(gif), area));
        gif.setBoundsInScreen(new Rect(0, 20, 390, 220));
        assertFalse(ShareMenu.sameMedia(group(gif), area));
        assertFalse(ShareMenu.sameMedia(group(media()), new Rect(0, 0, 390, 800)));
        assertEquals(original, area);
    }

    @Test public void fullSizeMediaPagerSupportsShareWithTooltipButFeedDoesNot() {
        AccessibilityNodeInfo share = icon("分享", 330, 720);
        share.setLongClickable(true);
        AccessibilityNodeInfo pager = group(icon("返回", 12, 35), media(), share);
        pager.setClassName("androidx.viewpager.widget.ViewPager");
        pager.setScrollable(true);
        assertNotNull(ShareMenu.viewerArea(pager));
        pager.setClassName("androidx.recyclerview.widget.RecyclerView");
        assertNull(ShareMenu.viewerArea(pager));
    }
}
