package io.github.xgif;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.LocaleManager;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Android 13+ uses the OS language picker state. Older versions share one atomic
 * choice across the two app processes, with the settings screen as the only writer. */
final class Languages {
    private static final String[] TAGS = {"", "en", "zh-Hans", "zh-Hant", "ja", "ko", "es", "ru", "fr", "ar"};
    private Languages() {}

    private static AtomicFile file(Context context) {
        return new AtomicFile(new File(context.getFilesDir(), "display-language"));
    }

    static String selected(Context context) {
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleManager manager = context.getSystemService(LocaleManager.class);
            if (manager == null) return "";
            LocaleList list = manager.getApplicationLocales();
            return list.isEmpty() ? "" : list.get(0).toLanguageTag();
        }
        try {
            return new String(file(context).readFully(), StandardCharsets.UTF_8);
        } catch (IOException unset) { return ""; }
    }

    static Context wrap(Context context) {
        if (Build.VERSION.SDK_INT >= 33) return context;
        String tag = selected(context);
        if (tag.isEmpty()) return context;
        Configuration config = new Configuration();
        config.setLocale(Locale.forLanguageTag(tag));
        return context.createConfigurationContext(config);
    }

    static boolean select(Context context, int index) {
        String tag = TAGS[index];
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleManager manager = context.getSystemService(LocaleManager.class);
            if (manager == null) return false;
            manager.setApplicationLocales(LocaleList.forLanguageTags(tag));
            return true;
        }
        AtomicFile target = file(context);
        FileOutputStream out = null;
        try {
            out = target.startWrite();
            out.write(tag.getBytes(StandardCharsets.UTF_8));
            target.finishWrite(out);
            return true;
        } catch (IOException error) {
            if (out != null) target.failWrite(out);
            return false;
        }
    }

    static void show(Activity activity, String title, String auto, Runnable applied) {
        String[] names = {auto, "English", "简体中文", "繁體中文", "日本語", "한국어", "Español", "Русский", "Français", "العربية"};
        String tag = selected(activity);
        int current = 0;
        for (int i = 1; i < TAGS.length; i++)
            if (tag.startsWith(TAGS[i])) current = i;
        new AlertDialog.Builder(activity).setTitle(title)
                .setSingleChoiceItems(names, current, (dialog, index) -> {
                    dialog.dismiss();
                    if (select(activity, index)) {
                        applied.run();
                        if (Build.VERSION.SDK_INT < 33) activity.recreate();
                    }
                }).setNegativeButton(android.R.string.cancel, null).show();
    }
}
