package io.github.xgif;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.Consumer;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Only the lab build contains this sheet. The caller owns its lifetime and timeout. */
final class FormatSheet {
    private static final int INDIGO = 0xff5445df;
    private static final int INK = 0xff24243d;
    private static final int PALE = 0xfff2f1fa;
    private static final int LIME = 0xffdbff76;

    private FormatSheet() {}

    static Dialog create(Context context, boolean overlay, Consumer<String> onChoose) {
        return create(context, overlay, null, onChoose);
    }

    static Dialog create(Context context, boolean overlay, String notice, Consumer<String> onChoose) {
        Dialog dialog = new Dialog(context, android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        Context c = dialog.getContext();
        Window window = dialog.getWindow();
        if (overlay) window.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setTitle(c.getString(R.string.sheet_save));

        ScrollView scroll = new ScrollView(c);
        scroll.setBackground(round(c, Color.WHITE, 24));
        scroll.setClipToOutline(true);
        LinearLayout content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(c, 18), dp(c, 18), dp(c, 18), dp(c, 6));
        scroll.addView(content, MATCH_PARENT, WRAP_CONTENT);

        LinearLayout heading = new LinearLayout(c);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand = text(c, 14, Color.WHITE);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setText("XGIF");
        brand.setPadding(dp(c, 9), dp(c, 4), dp(c, 9), dp(c, 4));
        brand.setBackground(round(c, INDIGO, 9));
        heading.addView(brand);
        TextView title = text(c, 21, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setText(R.string.sheet_save);
        title.setAccessibilityHeading(true);
        title.setPaddingRelative(dp(c, 10), 0, 0, 0);
        heading.addView(title);
        content.addView(heading, MATCH_PARENT, WRAP_CONTENT);

        TextView hint = text(c, 14, 0xff595971);
        if (notice != null) hint.setText(notice);
        else hint.setText(R.string.sheet_direct);
        hint.setLineSpacing(dp(c, 2), 1f);
        hint.setPadding(0, dp(c, 8), 0, dp(c, 6));
        content.addView(hint, MATCH_PARENT, WRAP_CONTENT);

        addChoice(content, dialog, onChoose, "gif", R.string.gif, R.drawable.sheet_download, true);
        addChoice(content, dialog, onChoose, "small", R.string.small, R.drawable.sheet_smaller, false);
        addChoice(content, dialog, onChoose, "mp4", R.string.mp4, R.drawable.sheet_play, false);
        Button cancel = button(c, R.string.cancel, Color.WHITE, 0xff595971);
        cancel.setGravity(Gravity.CENTER);
        cancel.setOnClickListener(v -> dialog.cancel());
        content.addView(cancel, MATCH_PARENT, WRAP_CONTENT);

        dialog.setContentView(scroll);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(0.42f);
        window.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        WindowManager.LayoutParams p = window.getAttributes();
        p.y = dp(c, 10);
        p.width = Math.min(dp(c, 464), c.getResources().getDisplayMetrics().widthPixels - dp(c, 20));
        p.height = WRAP_CONTENT;
        window.setAttributes(p);
        return dialog;
    }

    private static void addChoice(LinearLayout parent, Dialog dialog, Consumer<String> onChoose,
                                  String format, int label, int icon, boolean main) {
        Context c = parent.getContext();
        Button action = button(c, label, main ? INDIGO : PALE, main ? Color.WHITE : INK);
        Drawable image = c.getDrawable(icon).mutate();
        image.setTint(main ? LIME : INDIGO);
        action.setCompoundDrawablesRelativeWithIntrinsicBounds(image, null, null, null);
        action.setCompoundDrawablePadding(dp(c, 14));
        action.setOnClickListener(v -> {
            if (!dialog.isShowing()) return;
            dialog.dismiss();
            onChoose.accept(format);
        });
        LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        row.topMargin = dp(c, 8);
        parent.addView(action, row);
    }

    private static Button button(Context c, int label, int fill, int ink) {
        Button button = new Button(c, null, 0);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(ink);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x24242165), round(c, fill, 15), null));
        button.setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10));
        button.setMinHeight(dp(c, 52));
        return button;
    }

    private static TextView text(Context c, int size, int color) {
        TextView view = new TextView(c);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private static GradientDrawable round(Context c, int fill, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(c, radius));
        return drawable;
    }

    private static int dp(Context c, int units) {
        return Math.round(units * c.getResources().getDisplayMetrics().density);
    }
}
