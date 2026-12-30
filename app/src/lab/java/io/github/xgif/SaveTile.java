package io.github.xgif;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/** Opens the foreground paste action only after an explicit tap and device unlock. */
public final class SaveTile extends TileService {
    static void request(Activity host) {
        Context app = host.getApplicationContext();
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                StatusBarManager bar = host.getSystemService(StatusBarManager.class);
                if (bar != null) {
                    bar.requestAddTileService(new ComponentName(host, SaveTile.class),
                            host.getString(R.string.tile_label),
                            Icon.createWithResource(host, R.drawable.tile_xgif),
                            host.getMainExecutor(), result -> {
                                if (result != StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED)
                                    manual(app);
                            });
                    return;
                }
            } catch (SecurityException | IllegalArgumentException | UnsupportedOperationException ignored) {
                // Some devices only support adding third-party tiles in the panel editor.
            }
        }
        manual(app);
    }

    private static void manual(Context context) {
        Toast.makeText(context, R.string.tile_manual, Toast.LENGTH_LONG).show();
    }

    @Override public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile == null) return;
        tile.setState(Tile.STATE_INACTIVE);
        tile.setLabel(Languages.wrap(this).getText(R.string.tile_label));
        tile.setContentDescription(tile.getLabel());
        tile.updateTile();
    }

    @Override public void onClick() {
        super.onClick();
        if (isLocked()) unlockAndRun(this::openPaste);
        else openPaste();
    }

    @SuppressWarnings("deprecation")
    private void openPaste() {
        Intent intent = new Intent(this, PasteActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT));
        } else {
            startActivityAndCollapse(intent);
        }
    }
}
