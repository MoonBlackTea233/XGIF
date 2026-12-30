package io.github.xgif;

import android.graphics.Rect;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "mdpi")
public class GifMenuTest {
    @Test public void recognizesOnlyWholeLabels() {
        for (String s : new String[]{"复制 GIF 链接", "复制GIF链接", "複製　GIF 連結",
                " Copy GIF link ", "COPY GIF  LINK", "复制 gif链接"})
            assertTrue(s, GifMenu.isCopyLabel(s));
        for (String s : new String[]{null, "", " ", "复制链接", "复制 GIF 链接给我", "Post GIF",
                "Copy GIF link\nPost", "Copy GΙF link", "Copy GIF link!", "Copy video link"})
            assertFalse(s, GifMenu.isCopyLabel(s));
    }

    @SuppressWarnings("deprecation")
    static AccessibilityNodeInfo node(String text, int y, boolean action) {
        AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain(new View(RuntimeEnvironment.getApplication()));
        n.setVisibleToUser(true);
        n.setPackageName("com.twitter.android");
        n.setEnabled(true);
        n.setText(text);
        n.setBoundsInScreen(new Rect(10, y, 380, y + 52));
        if (action) {
            n.setClickable(true);
            n.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
        }
        return n;
    }

    static AccessibilityNodeInfo group(AccessibilityNodeInfo... entries) {
        AccessibilityNodeInfo root = node(null, 0, false);
        root.setBoundsInScreen(new Rect(0, 0, 390, 800));
        for (AccessibilityNodeInfo n : entries) shadowOf(root).addChild(n);
        return root;
    }

    @Test public void findsClickableWrapperInThreeRowMenuWithoutClicking() {
        AccessibilityNodeInfo copy = node(null, 620, true);
        shadowOf(copy).addChild(node("复制 GIF 链接", 620, false));
        AccessibilityNodeInfo root = group(node("发布动图", 564, true), copy, node("添加到离线视频", 676, true));
        assertEquals(copy, GifMenu.find(root));
        assertTrue(shadowOf(copy).getPerformedActions().isEmpty());
    }

    @Test public void worksWithMergedDescriptions() {
        AccessibilityNodeInfo copy = node(null, 620, true);
        copy.setContentDescription("Copy GIF link");
        assertEquals(copy, GifMenu.find(group(node("Post GIF", 564, true), copy)));
    }

    @Test public void localizedGifMenusRequireBothLabels() {
        for (String[] pair : new String[][] {
                {"GIFのリンクをコピー", "GIFをポスト"}, {"GIF 링크 복사", "GIF 게시하기"},
                {"Copiar enlace del GIF", "Publicar GIF"}, {"Copier le lien du GIF", "Publier le GIF"},
                {"Скопировать ссылку на GIF", "Опубликовать GIF"},
                {"نسخ رابط \u200eGIF\u200f", "نشر صورة GIF"}}) {
            AccessibilityNodeInfo copy = node(pair[0], 620, true);
            assertNull(GifMenu.find(group(copy)));
            assertEquals(pair[0], copy, GifMenu.find(group(node(pair[1], 564, true), copy)));
        }
    }

    @Test public void refusesCaptionsDuplicatesAndForeignWindows() {
        AccessibilityNodeInfo copy = node("复制GIF链接", 620, true);
        assertNull(GifMenu.find(group(copy)));
        assertNull(GifMenu.find(group(copy, node("发布动图", 100, true))));
        assertNull(GifMenu.find(group(copy, node("发布动图", 564, true), node("复制 GIF 链接", 676, true))));
        AccessibilityNodeInfo fake = group(copy, node("发布动图", 564, true));
        fake.setPackageName("other.app");
        assertNull(GifMenu.find(fake));
    }

    @Test public void singleActionNeedsACompactNativePopup() {
        AccessibilityNodeInfo copy = node("复制动图链接", 620, true);
        AccessibilityNodeInfo root = group(copy);
        root.setClassName("android.widget.PopupWindow");
        assertNull(GifMenu.find(root));
        root.setBoundsInScreen(new Rect(0, 595, 390, 715));
        assertEquals(copy, GifMenu.find(root));
        root.setClassName("android.widget.FrameLayout");
        assertNull(GifMenu.find(root));
    }

    @Test public void recognizesHorizontalMenuWithTwoDistinctActions() {
        AccessibilityNodeInfo copy = node("复制 GIF 的链接", 620, true);
        copy.setBoundsInScreen(new Rect(10, 620, 182, 688));
        AccessibilityNodeInfo other = node("发布动图", 620, true);
        other.setBoundsInScreen(new Rect(200, 620, 380, 688));
        assertEquals(copy, GifMenu.find(group(copy, other)));
    }

    @Test public void rejectsUnusableRows() {
        for (int i = 0; i < 7; i++) {
            AccessibilityNodeInfo copy = node("复制 GIF 链接", 620, true);
            switch (i) {
                case 0 -> copy.setVisibleToUser(false);
                case 1 -> copy.setEnabled(false);
                case 2 -> copy.setPackageName("other.app");
                case 3 -> copy.setBoundsInScreen(new Rect(0, 0, 390, 780));
                case 4 -> copy.setLongClickable(true);
                case 5 -> copy.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
                case 6 -> copy.setEditable(true);
            }
            assertNull(GifMenu.find(group(node("添加到离线视频", 676, true), copy)));
        }
    }
}
