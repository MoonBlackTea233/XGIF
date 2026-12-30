package io.github.xgif;

/** Lab-only diagnostics. No post, account, clipboard or node data is retained here. */
final class LongPressSession {
    static final LongPressSession INSTANCE = new LongPressSession();
    private boolean configured, running;
    private int detected, shown, links, diagnostic;
    private boolean receivedX, label;

    void start() {
        configured = running = true;
        detected = shown = links = diagnostic = 0;
        receivedX = label = false;
    }

    void pause() { running = false; }
    void resume() { if (configured) running = true; }
    void clear() { configured = running = false; }
    boolean configured() { return configured; }
    boolean running() { return running; }
    int count() { return detected; }
    int shown() { return shown; }
    int links() { return links; }
    void event() { receivedX = true; }
    void sawLabel() { label = true; }
    boolean labelFound() { return label; }
    boolean receivedX() { return receivedX; }
    void detected() { detected++; diagnostic = 0; }
    void menuShown() { shown++; }
    void linked() { links++; diagnostic = R.string.direct_ready; }
    void note(int resource) { diagnostic = resource; }
    int note() { return diagnostic; }

    android.os.Bundle snapshot() {
        android.os.Bundle b = new android.os.Bundle();
        b.putBoolean("configured", configured);
        b.putBoolean("running", running);
        b.putBoolean("received", receivedX);
        b.putBoolean("label", label);
        b.putInt("detected", detected);
        b.putInt("shown", shown);
        b.putInt("links", links);
        b.putInt("note", diagnostic);
        return b;
    }

    void restore(android.os.Bundle b) {
        configured = b.getBoolean("configured");
        running = b.getBoolean("running");
        receivedX = b.getBoolean("received");
        label = b.getBoolean("label");
        detected = b.getInt("detected");
        shown = b.getInt("shown");
        links = b.getInt("links");
        diagnostic = b.getInt("note");
    }
}
