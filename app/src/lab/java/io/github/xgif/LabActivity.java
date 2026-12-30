package io.github.xgif;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

public final class LabActivity extends Activity {
    // The settings activity only observes the viewer. Closing it must not stop the service.
    private final LongPressSession session = new LongPressSession();
    private Messenger channel;
    private boolean bound, connected;
    private final Messenger replies = new Messenger(new Handler(Looper.getMainLooper(), message -> {
        if (message.what == ControlService.STATUS && bound && !isDestroyed()) {
            connected = message.arg1 != 0;
            session.restore(message.getData());
            update();
        }
        return true;
    }));
    private final ServiceConnection link = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            if (binder == null || !binder.isBinderAlive()) return;
            channel = new Messenger(binder);
            send(ControlService.STATUS);
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            channel = null;
            connected = false;
            update();
        }
    };

    private void send(int what) {
        if (channel == null) return;
        Message command = Message.obtain(null, what);
        command.replyTo = replies;
        try { channel.send(command); }
        catch (RemoteException unavailable) {
            connected = false;
            channel = null;
            update();
        }
    }

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(Languages.wrap(base));
    }

    @Override protected void onStart() {
        super.onStart();
        bound = bindService(new Intent(this, ControlService.class), link, BIND_AUTO_CREATE);
    }

    @Override protected void onStop() {
        if (bound) unbindService(link);
        channel = null;
        connected = bound = false;
        super.onStop();
    }
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (channel == null) update();
            else send(ControlService.STATUS);
            handler.postDelayed(this, 1000);
        }
    };
    private PreviewPlayer player;
    private RadioGroup pages;
    private EditText post;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.lab);
        View screen = findViewById(R.id.lab_screen);
        screen.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets safe = Build.VERSION.SDK_INT >= 30
                    ? insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                            | WindowInsets.Type.ime()) : insets.getSystemWindowInsets();
            int cap = Math.round(520 * getResources().getDisplayMetrics().density);
            int pad = Math.max(0, (v.getWidth() - cap - safe.left - safe.right) / 2);
            v.setPadding(safe.left + pad, safe.top, safe.right + pad, safe.bottom);
            return insets;
        });
        screen.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (r-l != or-ol) v.requestApplyInsets();
        });
        post = findViewById(R.id.post);
        player = new PreviewPlayer(this);
        pages = findViewById(R.id.pages);
        pages.setOnCheckedChangeListener((group, choice) -> {
            boolean preview = choice == R.id.preview;
            findViewById(R.id.quick_panel).setVisibility(choice == R.id.quick ? View.VISIBLE : View.GONE);
            findViewById(R.id.monitor).setVisibility(choice == R.id.official ? View.VISIBLE : View.GONE);
            findViewById(R.id.player).setVisibility(preview ? View.VISIBLE : View.GONE);
            if (!preview) player.pause();
            else if (post.length() == 0 && !player.hasSource()) player.load(null);
            else player.resume();
        });
        findViewById(R.id.paste_now).setOnClickListener(v -> startActivity(new Intent(this, PasteActivity.class)));
        findViewById(R.id.tile_add).setOnClickListener(v -> SaveTile.request(this));
        findViewById(R.id.to_paste).setOnClickListener(v -> pages.check(R.id.quick));
        findViewById(R.id.language).setOnClickListener(v -> Languages.show(this,
                getString(R.string.language), getString(R.string.system_language),
                () -> send(ControlService.LANGUAGE)));
        findViewById(R.id.background_help).setOnClickListener(v -> backgroundHelp());
        findViewById(R.id.control).setOnClickListener(v -> control());
        findViewById(R.id.remove_ball).setOnClickListener(v -> send(ControlService.REMOVE));
        findViewById(R.id.launch_x).setOnClickListener(v -> openX());
        findViewById(R.id.ordinary).setOnClickListener(v -> {
            String id = PostLink.parse(post.getText().toString());
            if (id == null) startActivity(new Intent(this, MainActivity.class));
            else openSave(id, "gif");
        });
        findViewById(R.id.try_sample).setOnClickListener(v -> {
            boolean loaded = player.hasSource();
            post.setText("");
            pages.check(R.id.preview);
            if (loaded) player.load(null);
        });
        findViewById(R.id.sample).setOnClickListener(v -> player.load(null));
        findViewById(R.id.load).setOnClickListener(v -> {
            String id = PostLink.parse(post.getText().toString());
            if (id == null) {
                post.setError(getString(R.string.invalid));
                return;
            }
            player.load(id);
        });
        pages.check(R.id.official);
        if (state == null && Intent.ACTION_SEND.equals(getIntent().getAction())) {
            CharSequence text = getIntent().getCharSequenceExtra(Intent.EXTRA_TEXT);
            String id = text == null ? null : PostLink.parse(text.toString());
            if (id != null) {
                post.setText("https://x.com/i/status/" + id);
            } else {
                post.setError(getString(R.string.invalid));
            }
            pages.check(R.id.preview);
        }
    }

    private void openSave(String id, String format) {
        // Only our non-exported activity receives this explicit Intent. It waits for confirmation.
        Uri uri = new Uri.Builder().scheme("xgif").authority("save").appendPath(id)
                .appendQueryParameter("format", format).build();
        startActivity(new Intent(Intent.ACTION_VIEW, uri, this, MainActivity.class));
    }

    private void control() {
        if (!connected) {
            new AlertDialog.Builder(this).setTitle(R.string.lab_service)
                    .setMessage(R.string.lab_disclosure)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.lab_ask, (d, i) -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                        } catch (ActivityNotFoundException | SecurityException e) {
                            Toast.makeText(this, R.string.lab_cannot, Toast.LENGTH_LONG).show();
                        }
                    }).show();
        } else if (session.running()) {
            send(ControlService.PAUSE);
        } else {
            send(ControlService.START);
        }
        update();
    }

    private void openX() {
        Intent launch = getPackageManager().getLaunchIntentForPackage("com.twitter.android");
        try {
            if (launch != null) {
                send(ControlService.OPEN);
                startActivity(launch);
                return;
            }
        } catch (ActivityNotFoundException | SecurityException ignored) { }
        Toast.makeText(this, R.string.lab_missing, Toast.LENGTH_LONG).show();
    }

    private boolean authorized() {
        ComponentName target = new ComponentName(this, ViewerService.class);
        try {
            String raw = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (raw != null) for (String item : raw.split(":")) {
                if (target.equals(ComponentName.unflattenFromString(item))) return true;
            }
        } catch (SecurityException restricted) { /* Some systems withhold this information. */ }
        return false;
    }

    private void backgroundHelp() {
        new AlertDialog.Builder(this).setTitle(R.string.background_help)
                .setMessage(R.string.background_note)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.app_settings, (d, i) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", getPackageName(), null)));
                    } catch (ActivityNotFoundException | SecurityException denied) {
                        Toast.makeText(this, R.string.lab_cannot, Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    private void update() {
        boolean active = connected && session.running();
        boolean waiting = !connected && authorized();
        TextView status = findViewById(R.id.state);
        status.setText(active ? R.string.lab_running : waiting ? R.string.reconnecting : !connected ? R.string.lab_waiting
                : session.configured() ? R.string.lab_finished : R.string.lab_ready);
        ((TextView)findViewById(R.id.events)).setText(Integer.toString(session.count()));
        ((TextView)findViewById(R.id.menus)).setText(Integer.toString(session.shown()));
        ((TextView)findViewById(R.id.links)).setText(Integer.toString(session.links()));
        int guide = waiting ? R.string.reconnect_note : R.string.lab_first;
        if (connected && !active) guide = session.configured() ? R.string.float_paused : R.string.direct_armed;
        else if (active && session.note() != 0) guide = session.note();
        else if (active && session.count() == 0 && session.labelFound()) guide = R.string.direct_label;
        else if (active) guide = session.count() > 0 ? R.string.lab_detected
                : session.receivedX() ? R.string.direct_seen : R.string.lab_active;
        ((TextView)findViewById(R.id.guide)).setText(guide);
        Button button = findViewById(R.id.control);
        button.setText(active ? R.string.lab_stop : connected ? R.string.lab_start : waiting ? R.string.lab_ask : R.string.lab_action);
        findViewById(R.id.remove_ball).setVisibility(connected && session.configured() ? View.VISIBLE : View.GONE);
        findViewById(R.id.launch_x).setVisibility(connected && session.configured() ? View.VISIBLE : View.GONE);
    }

    @Override protected void onResume() {
        super.onResume();
        handler.post(tick);
        if (pages.getCheckedRadioButtonId() == R.id.preview) player.resume();
    }
    @Override protected void onPause() {
        handler.removeCallbacks(tick);
        player.pause();
        super.onPause();
    }
    @Override protected void onDestroy() {
        player.close();
        super.onDestroy();
    }
}
