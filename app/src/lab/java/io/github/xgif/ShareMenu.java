package io.github.xgif;

import android.content.res.Resources;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Read-only lookups for two separate X screens. No node survives the lookup. */
final class ShareMenu {
    private static final Pattern SPACE = Pattern.compile("\\p{Zs}+");
    private static final Pattern SHARE = Pattern.compile(
            "分享(?:(?:此|该|这条|這則|這篇)?(?:帖子|贴文|貼文|推文|动图|動圖|影片|视频| ?GIF))?"
            + "|share(?: (?:this )?(?:post|tweet|video|gif))?"
            + "|(?:ポスト|ツイート)を共有|共有|공유(?:하기)?|게시물 공유(?:하기)?|compartir(?: (?:post|publicación))?"
            + "|partager(?: (?:ce |le )?post)?|поделиться(?: постом| твитом)?|مشاركة(?: المنشور| التغريدة)?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern EXIT = Pattern.compile(
            "关闭|關閉|返回|返回上一级|向上导航|向上導覽|退出全屏|離開全螢幕"
            + "|back|go back|close|navigate up|dismiss|exit full ?screen"
            + "|戻る|閉じる|뒤로|닫기|volver|atrás|cerrar|retour|fermer|назад|закрыть|رجوع|عودة|إغلاق",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern MEDIA = Pattern.compile(
            "GIF|动图|動圖|动画 GIF|影片|视频|媒体查看器|媒體檢視器"
            + "|animated GIF|video|video player|media viewer|GIF player|動画|동영상|vídeo|vidéo|видео|فيديو",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern GIF = Pattern.compile("GIF|动图|動圖|动画 GIF|animated GIF|GIF player",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern COPY = Pattern.compile(
            "复制(?:(?:此|该|这条)?(?:帖子|贴文|推文)的?)?链接|複製(?:(?:此|這則|這篇)?(?:貼文|推文)的?)?連結"
            + "|copy (?:(?:post|tweet) link|link(?: to (?:this )?(?:post|tweet))?)"
            + "|(?:(?:ポスト|ツイート)の)?リンクをコピー|(?:게시물 )?링크 복사|copiar (?:el )?enlace(?: del post| de la publicación)?"
            + "|copier le lien(?: du post)?|(?:с)?копировать ссылку(?: на пост| на твит)?|نسخ (?:رابط (?:المنشور|التغريدة)|الرابط)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern COMPANION = Pattern.compile(
            "(?:(?:通过|透過|通過)(?:…|\\.{3})?分享(?:帖子|貼文|推文)?"
            + "|分享(?:帖子|貼文|推文)?(?:至|到|方式)|以私信发送|发送私信|通过私信发送|通过私信分享"
            + "|私信分享|私信发送|通过其他应用分享|通过其他方式分享|透過私訊分享|以私訊傳送|分享推文的方式"
            + "|透過私人訊息發送|傳送私人訊息|以私人訊息傳送|发送到私信"
            + "|send via (?:direct message|dm)|share (?:via|to)|share (?:post|tweet) via"
            + "|(?:ポスト|ツイート)を共有|ダイレクトメッセージで送信|다른 앱으로 공유|쪽지로 보내기|공유하기"
            + "|compartir (?:vía|por|en)|enviar por mensaje directo|partager via|envoyer par message privé"
            + "|поделиться через|отправить в личном сообщении|مشاركة (?:عبر|بواسطة)|إرسال عبر رسالة خاصّة|إرسال عبر رسالة خاصة)(?:…|\\.{3})?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PLACEHOLDER = Pattern.compile(
            "(?:发布你的回复|发布您的回复|發佈你的回覆|發布你的回覆|post your reply|返信をポスト|답글 게시하기|publica tu respuesta|publiez votre réponse|опубликуйте ответ|انشر ردك)(?:…|\\.{3})?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern[] ENGAGEMENT = {
        counted("喜欢|喜歡|点赞|按讚|赞|讚|取消喜欢|like|likes|unlike|いいね|마음에 들어요|me gusta|j’aime|j'aime|нравится|إعجاب"),
        counted("书签|書籤|添加书签|添加到书签|加入書籤|移除书签|bookmark|bookmarks|add bookmark|remove bookmark|ブックマーク|북마크|guardar|marcador|signet|закладки|добавить в закладки|إشارة مرجعية"),
        counted("转帖|转发|轉發|轉貼|轉推|repost|reposts|retweet|retweets|リポスト|재게시|repostear|reposter|репост|إعادة النشر")
    };

    private static Pattern counted(String words) {
        String number = "\\p{Nd}[\\p{Nd}.,٫٬]*[kmb万萬亿億]?";
        return Pattern.compile("(?:" + number + "[ ,，·]*[个次]?)?(?:" + words
                + ")(?:[ ,，·]*" + number + ")?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    private ShareMenu() {}

    static AccessibilityNodeInfo share(AccessibilityNodeInfo root) { return find(root, false, null); }
    static AccessibilityNodeInfo copy(AccessibilityNodeInfo root) { return find(root, true, null); }

    static Rect viewerArea(AccessibilityNodeInfo root) {
        Rect area = new Rect();
        return find(root, false, area) == null ? null : area;
    }

    // The traversal path gives us the nearest clickable Compose wrapper without more IPC.
    private static final class Entry {
        final AccessibilityNodeInfo node;
        final Entry parent;
        final Rect bounds = new Rect();

        Entry(AccessibilityNodeInfo node, Entry parent) {
            this.node = node;
            this.parent = parent;
            node.getBoundsInScreen(bounds);
        }
    }

    private static AccessibilityNodeInfo find(AccessibilityNodeInfo root, boolean copying, Rect area) {
        if (root == null) return null;
        try {
            Entry window = new Entry(root, null);
            if (window.bounds.isEmpty()) return null;
            Pattern wanted = copying ? COPY : SHARE;
            Pattern evidence = copying ? COMPANION : EXIT;
            Entry found = null;
            Rect media = null;
            List<Entry> markers = new ArrayList<>();
            List<Entry> controls = new ArrayList<>();
            List<Entry> visible = visibleTree(window, area != null);
            if (visible == null) return null;
            for (Entry item : visible) {
                AccessibilityNodeInfo n = item.node;
                if (n.isEditable()) continue;
                if (!copying && isMedia(item, window.bounds)) {
                    if (media == null) media = new Rect(item.bounds);
                    else if (!media.intersect(item.bounds)) return null;
                }
                if (labeled(n, wanted)) {
                    Entry candidate = action(item, wanted, copying);
                    if (candidate == null || (found != null && found != candidate)) return null;
                    found = candidate;
                } else if (labeled(n, evidence)) {
                    Entry proof = action(item, evidence, copying);
                    if (proof != null) markers.add(proof);
                } else if (!copying && n.isEnabled() && !item.bounds.isEmpty()
                        && item.bounds.centerY() >= window.bounds.top + window.bounds.height() * .65) {
                    controls.add(item);
                }
            }
            if (found == null || !window.bounds.contains(found.bounds.centerX(), found.bounds.centerY()))
                return null;
            for (Entry marker : markers) {
                if (copying) {
                    if (sameSheet(found, marker)) return found.node;
                    continue;
                }
                if (!viewerControls(found, marker, window.bounds)) continue;
                if (media == null && !engagementRow(found, marker, controls, window.bounds)) continue;
                if (area != null && !clip(area, window.bounds, media, visible)) return null;
                return found.node;
            }
        } catch (IllegalStateException | SecurityException | IndexOutOfBoundsException stale) {
            // The user or X may already have closed the sheet.
        }
        return null;
    }

    private static List<Entry> visibleTree(Entry window, boolean press) {
        List<Entry> visible = new ArrayList<>();
        ArrayDeque<Entry> queue = new ArrayDeque<>();
        queue.add(window);
        int budget = 128;
        while (!queue.isEmpty()) {
            Entry item = queue.removeFirst();
            AccessibilityNodeInfo n = item.node;
            if (!n.isVisibleToUser()) continue;
            if (!"com.twitter.android".equals(n.getPackageName()) || n.isPassword()) return null;
            visible.add(item);
            if (n.isEditable()) {
                CharSequence text = n.getText();
                if (n.isFocused() || (text != null && text.length() > 0
                        && !n.isShowingHintText() && !matches(text, PLACEHOLDER))) return null;
                continue; // Never descend into a reply box.
            }
            if (press && conflicting(n) && !viewerPager(item, window.bounds)) return null;
            int children = n.getChildCount();
            budget -= children;
            if (budget < 0) return null;
            for (int i = 0; i < children; i++) {
                AccessibilityNodeInfo child = n.getChild(i);
                if (child == null) return null;
                queue.addLast(new Entry(child, item));
            }
        }
        return visible;
    }

    // Media viewers can page between attachments. A regular scrollable feed,
    // or a partial-size carousel inside one, must never become a press area.
    private static boolean viewerPager(Entry item, Rect window) {
        String type = String.valueOf(item.node.getClassName());
        if (type.endsWith(".RecyclerView") && item.parent != null
                && String.valueOf(item.parent.node.getClassName()).endsWith(".ViewPager2"))
            return fullContainer(item, window) && fullContainer(item.parent, window);
        return (type.endsWith(".ViewPager") || type.endsWith(".ViewPager2"))
                && fullContainer(item, window);
    }

    private static boolean conflicting(AccessibilityNodeInfo n) {
        String type = String.valueOf(n.getClassName());
        return n.isScrollable() || n.isDismissable() || type.contains("Dialog")
                || type.contains("Popup") || type.contains("BottomSheet") || type.endsWith("RecyclerView")
                || type.endsWith("ListView") || labeled(n, COPY) || labeled(n, COMPANION)
                || GifMenu.isCopyLabel(n.getText()) || GifMenu.isCopyLabel(n.getContentDescription());
    }

    private static boolean fullContainer(Entry item, Rect window) {
        return item.bounds.contains(window.centerX(), window.centerY())
                && item.bounds.width() >= .85 * window.width() && item.bounds.height() >= .75 * window.height()
                && item.node.getChildCount() > 0 && !item.node.isEditable() && !item.node.isCheckable()
                && !String.valueOf(item.node.getClassName()).endsWith("Button");
    }

    private static boolean interactive(AccessibilityNodeInfo n) {
        return n.isClickable() || n.isLongClickable() || n.isEditable() || n.isCheckable()
                || n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
    }

    private static boolean clip(Rect area, Rect window, Rect media, List<Entry> visible) {
        int w = window.width(), h = window.height();
        area.set(window.left + Math.round(.08f * w), window.top + Math.round((media == null ? .24f : .17f) * h),
                window.left + Math.round(.92f * w), window.top + Math.round((media == null ? .65f : .74f) * h));
        if (media != null && !area.intersect(media)) return false;
        int gap = Math.max(1, Math.round(.01f * h));
        for (Entry item : visible) {
            AccessibilityNodeInfo n = item.node;
            Rect r = item.bounds;
            if (!Rect.intersects(r, area) || isMedia(item, window) || fullContainer(item, window)) continue;
            if (!interactive(n)) continue;
            if (r.bottom <= window.centerY()) area.top = Math.max(area.top, r.bottom + gap);
            else if (r.top >= window.centerY()) area.bottom = Math.min(area.bottom, r.top - gap);
            else return false;
        }
        return area.contains(window.centerX(), window.centerY())
                && area.width() >= .40 * w && area.height() >= .12 * h;
    }

    /** Only for a brief controls-hidden transition in a previously verified viewer.
     * Geometry cannot identify a post. A subsequent save still needs fresh menu checks. */
    static boolean sameMedia(AccessibilityNodeInfo root, Rect area) {
        if (root == null || area == null || area.isEmpty()) return false;
        try {
            Entry window = new Entry(root, null);
            Rect w = window.bounds;
            if (!w.contains(area) || !area.contains(w.centerX(), w.centerY())
                    || area.width() < .40 * w.width() || area.height() < .12 * w.height()) return false;
            List<Entry> visible = visibleTree(window, true);
            if (visible == null) return false;
            boolean found = false;
            for (Entry item : visible) {
                AccessibilityNodeInfo n = item.node;
                if (n.isEditable() || n.isCheckable() || labeled(n, SHARE) || labeled(n, EXIT)) return false;
                if (isMedia(item, w) && (surface(n) || labeled(n, GIF))) {
                    Rect overlap = new Rect(item.bounds);
                    if (!overlap.intersect(area) || overlap.width() < .75 * area.width()
                            || overlap.height() < .60 * area.height()) return false;
                    found = true;
                } else if ((interactive(n) || n.isFocusable() || (n.getText() != null && n.getText().length() > 0))
                        && !fullContainer(item, w)) return false;
            }
            return found;
        } catch (IllegalStateException | SecurityException | IndexOutOfBoundsException stale) {
            return false;
        }
    }

    private static boolean matches(CharSequence value, Pattern pattern) {
        if (value == null || value.length() == 0 || value.length() > 48) return false;
        String s = SPACE.matcher(value).replaceAll(" ").replace("\u200f", "").replace("\u200e", "");
        int start = s.startsWith(" ") ? 1 : 0;
        int end = s.endsWith(" ") ? s.length() - 1 : s.length();
        return start < end && pattern.matcher(s).region(start, end).matches();
    }

    private static boolean labeled(AccessibilityNodeInfo n, Pattern pattern) {
        return matches(n.getContentDescription(), pattern) || matches(n.getText(), pattern);
    }

    private static boolean conflicts(CharSequence value, Pattern wanted) {
        return value != null && value.length() > 0 && !matches(value, wanted);
    }

    private static Entry action(Entry label, Pattern expected, boolean sheet) {
        if (label.bounds.isEmpty()) return null;
        Entry item = label;
        for (int i = 0; i <= 3 && item != null; i++, item = item.parent) {
            AccessibilityNodeInfo n = item.node;
            if (!n.isEnabled() || n.isCheckable() || n.isScrollable() || (sheet && n.isLongClickable())
                    || conflicts(n.getContentDescription(), expected) || conflicts(n.getText(), expected))
                return null;
            if (!n.isClickable()) continue;
            if (!n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)) return null;
            Rect r = item.bounds;
            float dp = Resources.getSystem().getDisplayMetrics().density;
            if (!r.contains(label.bounds.centerX(), label.bounds.centerY()) || r.height() < 18 * dp
                    || r.width() < 18 * dp || r.height() > (sheet ? 148 : 96) * dp
                    || (!sheet && r.width() > 128 * dp)) return null;
            return item;
        }
        return null;
    }

    private static boolean isMedia(Entry item, Rect window) {
        Rect r = item.bounds;
        if (item.node.isEditable() || item.node.isCheckable()
                || String.valueOf(item.node.getClassName()).endsWith("Button")
                || !r.contains(window.centerX(), window.centerY())
                || r.width() < window.width() * .55 || r.height() < window.height() * .17) return false;
        return surface(item.node) || labeled(item.node, MEDIA);
    }

    private static boolean surface(AccessibilityNodeInfo node) {
        String type = String.valueOf(node.getClassName());
        return type.equals("android.view.SurfaceView") || type.equals("android.view.TextureView")
                || type.equals("android.widget.VideoView") || type.endsWith(".PlayerView");
    }

    private static boolean viewerControls(Entry share, Entry exit, Rect window) {
        if (Rect.intersects(share.bounds, exit.bounds)) return false;
        // A feed item or embedded player behind a back button is not a full-screen viewer.
        for (Entry p = share.parent; p != null; p = p.parent) {
            if (p.node.isScrollable() && !viewerPager(p, window)) return false;
            if (p.node.isClickable() && (p.bounds.width() < .85 * window.width()
                    || p.bounds.height() < .75 * window.height())) return false;
        }
        return window.contains(exit.bounds.centerX(), exit.bounds.centerY())
                && exit.bounds.centerY() < window.top + window.height() * .30;
    }

    // A Compose viewer may expose all controls but no node for the playing surface.
    private static boolean engagementRow(Entry share, Entry exit, List<Entry> controls, Rect window) {
        Rect row = share.bounds;
        boolean mirrored = exit.bounds.centerX() >= window.left + .70 * window.width()
                && row.centerX() <= window.left + .22 * window.width();
        boolean regular = exit.bounds.centerX() <= window.left + .30 * window.width()
                && row.centerX() >= window.left + .78 * window.width();
        if ((!regular && !mirrored) || row.centerY() < window.top + .68 * window.height()
                || row.width() > .25 * window.width()) return false;
        Entry[] seen = new Entry[ENGAGEMENT.length];
        for (Entry control : controls) {
            Rect r = control.bounds;
            if ((mirrored ? r.centerX() <= row.right : r.centerX() >= row.left) || r.width() > window.width() * .32
                    || Math.abs(r.centerY() - row.centerY()) > .55 * row.height()) continue;
            Entry button = control;
            for (int i = 0; i < 2 && button.parent != null && !button.node.isClickable(); i++)
                button = button.parent;
            if (!button.node.isClickable() || !button.node.isEnabled()
                    || button.bounds.width() > window.width() * .35
                    || button.bounds.height() > 2.5 * row.height()) continue;
            for (int i = 0; i < ENGAGEMENT.length; i++) {
                if (!labeled(control.node, ENGAGEMENT[i])) continue;
                for (int j = 0; j < seen.length; j++) {
                    if (j != i && seen[j] != null && seen[j] != button
                            && !Rect.intersects(seen[j].bounds, button.bounds)) return true;
                }
                seen[i] = button;
                break;
            }
        }
        return false;
    }

    private static boolean sameSheet(Entry copy, Entry other) {
        Rect a = copy.bounds, b = other.bounds;
        if (Rect.intersects(a, b)) return false;
        int h = Math.max(a.height(), b.height());
        boolean vertical = Math.abs(a.left - b.left) <= h && Math.abs(a.centerY() - b.centerY()) <= 4*h;
        boolean horizontal = Math.abs(a.centerY() - b.centerY()) <= h / 2
                && Math.abs(a.centerX() - b.centerX()) <= 5 * Math.max(a.width(), b.width());
        if (!vertical && !horizontal) return false;
        Entry p = copy.parent;
        for (int i = 0; p != null && i < 4; i++, p = p.parent) {
            if (p.node.isClickable()) return false;
            Entry q = other.parent;
            for (int j = 0; q != null && j < 4; j++, q = q.parent) {
                if (q.node.isClickable()) break;
                if (q == p) return true;
            }
        }
        return false;
    }
}
