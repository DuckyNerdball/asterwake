package dev.nxnative.android;

import android.content.Context;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;

/** The launcher's own info lines in logcat, under the host's log groups (dm/host/dm.h "Log groups"): they print only while DM_LOG names "launch" or "all", so a
 *  default run writes none. Warnings and errors (Log.w, Log.e) print as before. DM_LOG comes from env.txt when the launcher starts (init) and from the game's
 *  environment at each launch (GameActivity). */
final class Logs {
    private static volatile boolean on;

    private Logs() {}

    static void set(String dmLog) {
        on = false;
        for (String g : dmLog.split("[, ]+")) if (g.equals("launch") || g.equals("all")) on = true;
    }

    static void init(Context c) {
        File f = new File(c.getExternalFilesDir(null), "env.txt");
        if (!f.isFile()) return;
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            for (String l; (l = r.readLine()) != null; ) if (l.trim().startsWith("DM_LOG=")) set(l.trim().substring(7));   // the last line wins, as for the host
        } catch (IOException | RuntimeException e) {
            android.util.Log.w("nxnative", "env.txt for DM_LOG: " + e);
        }
    }

    static void i(String tag, String msg) { if (on) android.util.Log.i(tag, msg); }
}
