package io.github.xgif;

import android.content.res.Resources;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Pure lookup. Never stores nodes between events or performs actions. */
final class GifMenu {
    private static final Pattern SPACE = Pattern.compile("\\p{Zs}+");
    private static final Pattern COPY = Pattern.compile(
            "复制 ?(?:GIF|动图) ?(?:的)?链接|複製 ?(?:GIF|動圖) ?(?:的)?(?:連結|連接)|copy GIF link"
            + "|GIF(?:画像)?のリンクをコピー|GIF 링크 복사|copiar (?:el )?enlace (?:del|de la imagen|de) GIF"
            + "|copier le lien du GIF|скопировать ссылку на GIF(?:-файл|-изображение)?|копировать ссылку на GIF"
            + "|نسخ رابط (?:صورة )?GIF",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern COMPANION = Pattern.compile(
            "发布动图|發布動圖|發佈動圖|发布 ?GIF|發布 ?GIF|發佈 ?GIF|添加到离线视频|添加至离线视频"
            + "|新增至離線影片|加入離線影片|加入至離線影片|post GIF|tweet GIF|add to offline videos"
            + "|GIF(?:画像)?を(?:ポスト|ツイート)(?:する)?|オフライン動画に追加|GIF (?:게시|게시하기|트윗하기)|오프라인 동영상에 추가"
            + "|publicar (?:el |un )?GIF|añadir a (?:los )?vídeos sin conexión|publier (?:le |un |ce )?GIF"
            + "|ajouter aux vidéos hors ligne|опубликовать GIF(?:-файл)?|добавить в (?:офлайн-видео|видео офлайн)"
            + "|نشر (?:صورة )?GIF|إضافة إلى (?:مقاطع )?الفيديو (?:دون اتصال|بلا اتصال)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final int MAX_NODES = 96;

    private GifMenu() {}

    private static boolean matches(CharSequence text, Pattern pattern) {
        if (text == null || text.length() == 0 || text.length() > 48) return false;
        String label = SPACE.matcher(text).replaceAll(" ").replace("\u200f", "").replace("\u200e", "");
        int start = label.startsWith(" ") ? 1 : 0;
        int end = label.endsWith(" ") ? label.length() - 1 : label.length();
        return start < end && pattern.matcher(label).region(start, end).matches();
    }

    static boolean isCopyLabel(CharSequence text) { return matches(text, COPY); }

    private static boolean trusted(AccessibilityNodeInfo node) {
        return node != null && "com.twitter.android".equals(node.getPackageName())
                && node.isVisibleToUser() && node.isEnabled() && !node.isEditable()
                && !node.isPassword() && !node.isCheckable();
    }

    private static boolean labeled(AccessibilityNodeInfo node, Pattern pattern) {
        return matches(node.getText(), pattern) || matches(node.getContentDescription(), pattern);
    }

    static AccessibilityNodeInfo find(AccessibilityNodeInfo root) {
        return find(root, () -> {});
    }

    static AccessibilityNodeInfo find(AccessibilityNodeInfo root, Runnable sawLabel) {
        if (!trusted(root)) return null;
        try {
            List<AccessibilityNodeInfo> hits;
            try {
                hits = root.findAccessibilityNodeInfosByText("GIF");
            } catch (IllegalStateException noTextSearch) {
                hits = null;
            }
            // A timeline may have dozens of generic "GIF" badges behind the menu.
            // Only exact copy actions are candidates.
            if (hits != null && hits.size() > 128) return null;
            if (hits == null || hits.stream().noneMatch(n -> trusted(n) && labeled(n, COPY))) {
                // Some Compose trees expose virtual labels only through child traversal.
                hits = labels(root, COPY, MAX_NODES, null);
            }
            if (hits == null || hits.size() > 128) return null;
            AccessibilityNodeInfo target = null;
            for (AccessibilityNodeInfo hit : hits) {
                if (!trusted(hit) || !labeled(hit, COPY)) continue;
                if (target == null) sawLabel.run();
                AccessibilityNodeInfo row = actionRow(hit, COPY);
                if (row == null || (target != null && !target.equals(row))) return null;
                target = row;
            }
            return target != null && (hasCompanion(target) || inPopup(target)) ? target : null;
        } catch (IllegalStateException | SecurityException | IndexOutOfBoundsException staleTree) {
            return null;
        }
    }

    // A partial scan cannot establish uniqueness. Bound both traversal and queue size.
    private static List<AccessibilityNodeInfo> labels(AccessibilityNodeInfo root, Pattern pattern,
                                                      int budget, AccessibilityNodeInfo skip) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        List<AccessibilityNodeInfo> hits = new ArrayList<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            AccessibilityNodeInfo node = queue.removeFirst();
            if (!trusted(node)) continue;
            if (labeled(node, pattern)) hits.add(node);
            int children = node.getChildCount();
            budget -= children;
            if (budget < 0) return null;
            for (int i = 0; i < children; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null && !child.equals(skip)) queue.addLast(child);
            }
        }
        return hits;
    }

    private static AccessibilityNodeInfo actionRow(AccessibilityNodeInfo node, Pattern pattern) {
        Rect label = bounds(node);
        if (label.isEmpty()) return null;
        for (int depth = 0; depth <= 3 && trusted(node); depth++, node = node.getParent()) {
            if (node.isScrollable() || node.isLongClickable()) return null;
            if (!node.isClickable()) continue;
            if (!node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK))
                return null;
            CharSequence text = node.getText();
            if (text != null && text.length() > 0 && !matches(text, pattern)) return null;
            CharSequence description = node.getContentDescription();
            if (description != null && description.length() > 0 && !matches(description, pattern))
                return null;
            Rect r = bounds(node);
            float density = Resources.getSystem().getDisplayMetrics().density;
            if (!r.contains(label.centerX(), label.centerY()) || r.height() < 20 * density
                    || r.height() > 120 * density || r.width() < r.height()) return null;
            return node;
        }
        return null;
    }

    private static Rect bounds(AccessibilityNodeInfo node) {
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        return r;
    }

    // Some X versions expose only Copy GIF link. In this case require a native
    // popup ancestor, never a timeline card or a lone label in the post body.
    private static boolean inPopup(AccessibilityNodeInfo row) {
        Rect action = bounds(row);
        AccessibilityNodeInfo parent = row.getParent();
        for (int depth = 0; depth < 5 && trusted(parent); depth++, parent = parent.getParent()) {
            if (parent.isClickable() || parent.isLongClickable()) return false;
            String type = String.valueOf(parent.getClassName());
            if (type.equals("android.widget.PopupWindow") || type.equals("android.app.Dialog")
                    || type.equals("android.widget.PopupWindow$PopupBackgroundView")
                    || type.equals("com.google.android.material.bottomsheet.BottomSheetDialog")) {
                Rect box = bounds(parent);
                return box.contains(action) && box.width() <= action.width() * 1.6
                        && box.height() <= action.height() * 8;
            }
        }
        return false;
    }

    // Otherwise require a second matching menu action in the same small group.
    private static boolean hasCompanion(AccessibilityNodeInfo target) {
        Rect row = bounds(target);
        AccessibilityNodeInfo skip = target;
        AccessibilityNodeInfo group = target.getParent();
        for (int depth = 0; depth < 3 && trusted(group); depth++, skip = group, group = group.getParent()) {
            if (group.isClickable()) return false;
            List<AccessibilityNodeInfo> neighbors = labels(group, COMPANION, 24, skip);
            if (neighbors == null) return false;
            for (AccessibilityNodeInfo label : neighbors) {
                AccessibilityNodeInfo other = actionRow(label, COMPANION);
                if (other == null || target.equals(other)) continue;
                Rect sibling = bounds(other);
                int height = Math.max(row.height(), sibling.height());
                if (Rect.intersects(row, sibling)) continue;
                boolean vertical = Math.abs(row.centerY() - sibling.centerY()) <= 2.5 * height
                        && Math.abs(row.left - sibling.left) <= height;
                boolean horizontal = Math.abs(row.centerY() - sibling.centerY()) <= height / 2
                        && Math.abs(row.centerX() - sibling.centerX()) <= 3 * Math.max(row.width(), sibling.width());
                if (vertical || horizontal) return true;
            }
        }
        return false;
    }
}
