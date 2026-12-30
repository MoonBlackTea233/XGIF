package io.github.xgif;

import android.app.Service;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;

/** App-private commands to the viewer process. Binding never grants accessibility access. */
public final class ControlService extends Service {
    static final int STATUS = 1, START = 2, PAUSE = 3, REMOVE = 4, OPEN = 5, LANGUAGE = 6;
    private final Messenger channel = new Messenger(new Handler(Looper.getMainLooper(), this::handle));

    @Override public IBinder onBind(Intent intent) { return channel.getBinder(); }

    private boolean handle(Message message) {
        DirectService service = DirectService.current();
        if (service != null) {
            switch (message.what) {
                case START -> service.enable();
                case PAUSE -> service.pause();
                case REMOVE -> service.removeBall();
                case OPEN -> service.openingX();
                case LANGUAGE -> service.refreshLanguage();
                case STATUS -> { }
                default -> { return true; }
            }
        }
        if (message.replyTo == null) return true;
        Message state = Message.obtain(null, STATUS, service != null ? 1 : 0, 0);
        state.setData(LongPressSession.INSTANCE.snapshot());
        try {
            message.replyTo.send(state);
        } catch (RemoteException closedScreen) {
            // The launcher may have exited. Its lifetime never controls the viewer.
        }
        return true;
    }
}
