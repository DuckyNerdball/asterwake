package dev.nxnative.android;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import java.io.File;
import java.nio.ByteBuffer;

/** One session per running game. Runtime calls, including package discovery and guest reads,
 * are serialized on the worker. The view reads only the latest published pixels. */
final class Companion {
    private static Companion session;
    private final HandlerThread thread = new HandlerThread("companion");
    private final Handler worker;
    private final String path, data, build;
    private final long title;
    private int width, height, state;
    private boolean visible;
    private long deadline;
    private volatile boolean failed;

    private Companion(Context c, File dir, String id, String build) {
        this.path = dir.getPath();
        this.data = new File(c.getNoBackupFilesDir(), "companion-data/" + id).getPath();
        this.title = Long.parseUnsignedLong(id, 16);
        this.build = build;
        thread.start();
        worker = new Handler(thread.getLooper());
        arm();
    }

    static void start(GameActivity owner, String id, Pack pack) {
        if (session != null || ThorLowerScreen.presentationDisplay(owner) == null
                || !Prefs.of(owner).getBoolean(Prefs.gameKey("quiet_lower_screen", id), true)) return;
        File dir = CompanionFile.active(owner, id);
        if (dir != null && Prefs.companionMode(owner, id) == Prefs.LOWER_COMPANION)
            session = new Companion(owner, dir, id, BuildCheck.builds(pack).getOrDefault("main", ""));
    }

    static void finish() {
        Companion s = session;
        if (s == null) return;
        session = null;
        s.worker.removeCallbacksAndMessages(null);
        s.worker.post(() -> { close(); s.thread.quit(); });
    }

    static Companion current() { return session; }
    boolean refused() { return failed; }

    void show(int w, int h) {
        if (w < 1 || h < 1) return;
        worker.post(() -> {
            width = w; height = h;
            if (state > 0) panel(w, h);
            if (!visible && !failed) {
                visible = true;
                if (state > 0) present(true);
                else {
                    deadline = SystemClock.elapsedRealtimeNanos();
                    run.run();
                }
            }
        });
    }

    void hide() {
        worker.post(() -> {
            visible = false;
            if (state > 0) present(false);
            else worker.removeCallbacks(run);
        });
    }

    void finger(int id, int x, int y, boolean down) {
        worker.post(() -> { if (visible && state > 0) touch(id, x, y, down); });
    }

    private final Runnable run = new Runnable() {
        @Override public void run() {
            // A loaded module may request ticks while its page is hidden.
            if (!visible && state == 0) return;
            if (state == 0) state = open(path, data, title, build, width, height);
            if (state < 0) { failed = true; return; }
            if (state == 0) { worker.postDelayed(this, 100); return; }
            tick();
            long now = SystemClock.elapsedRealtimeNanos();
            deadline = Math.max(deadline + 1_000_000_000L / 60, now + 2_000_000L);
            worker.postDelayed(this, (deadline - now + 999_999) / 1_000_000);
        }
    };

    private static native void arm();
    private static native int open(String path, String data, long title, String build, int w, int h);
    private static native void close();
    private static native void tick();
    private static native void present(boolean shown);
    private static native void panel(int w, int h);
    private static native void touch(int finger, int x, int y, boolean down);
    static native int haptic();
    static native void battery(int percent, boolean charging);
    static native long size();
    static native boolean frame(ByteBuffer out, int width, int height, boolean refresh);
}
