package dev.nxnative.android;

import android.content.Context;
import android.os.Build;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;

/** Bundled driver selection for the Snapdragon 8 Gen 2 Thor. The per-game settings it used to add (addOotDefaults, addKirbyDefaults, until 0.3.51-aw208) are each game's
 *  profile options now, recommended on the Adreno 740 by game.tsv recommend rows and shown in Game settings */
final class ThorProfile {
    private static final String OOT = "0400486024DEC000";
    private static final String KIRBY_AIR_RIDERS = "040077201BE50000";
    /** Our Turnip build of Mesa 944ddb8 (android/tools/thor-turnip): library compiles a draw waits on stop the shader optimizer early. Until 0.3.51-aw186 the
     *  bundled driver was Turnip v27.0.0-20261117-r3 (Mesa 01638af): Ocarina's Hyrule Field ran about 16 fps on that Mesa against 18-20 on 944ddb8
     *  (2026-11-30) */
    static final String DRIVER = "Turnip_944ddb8_aw";
    private static boolean supportsBundledDriver(String title) {
        return (OOT.equals(title) || KIRBY_AIR_RIDERS.equals(title)) && "AYN Thor".equals(Build.MODEL)
                && ("QCS8550".equalsIgnoreCase(Build.SOC_MODEL) || "SM8550".equalsIgnoreCase(Build.SOC_MODEL));
    }
    private static boolean present(Context c) {
        File driver = new File(GpuDriver.root(c), DRIVER);
        return new File(driver, "meta.json").isFile() && new File(driver, "libvulkan_freedreno.so").isFile();
    }
    static boolean needsDriver(Context c, String title) {
        return BuildConfig.NX_THOR_DRIVER && supportsBundledDriver(title) && GpuDriver.choice(c, title) == null
                && !Prefs.of(c).contains("gpu_driver") && !present(c);
    }
    static boolean bundledSelected(Context c, String title) {
        return supportsBundledDriver(title) && !Prefs.of(c).contains("gpu_driver") && present(c);
    }
    // The importer and game run in separate processes and may first request the same archive concurrently.
    static synchronized void ensureDriver(Context c, String title) throws IOException {
        if (!needsDriver(c, title)) return;
        try (RandomAccessFile lock = new RandomAccessFile(new File(c.getFilesDir(), "thor-driver-install.lock"), "rw");
             FileLock held = lock.getChannel().lock()) {
            if (needsDriver(c, title)) try (InputStream in = c.getAssets().open("thor/turnip.zip")) {
                GpuDriver.install(c, in, DRIVER);
            }
        }
    }
    /** ownDriver: the phone's own driver is the pick. It keeps the host's pipeline defaults: the prewarm is off for Qualcomm's before 512.800 (vka_pso.c), the Thor's own */
    private ThorProfile() {}
}
