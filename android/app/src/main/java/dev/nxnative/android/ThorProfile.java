package dev.nxnative.android;

import android.content.Context;
import android.os.Build;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;
import java.util.List;

/** Bundled driver selection and per-game rendering defaults for the Snapdragon 8 Gen 2 Thor. */
final class ThorProfile {
    private static final String OOT = "0400486024DEC000";
    private static final String KIRBY_AIR_RIDERS = "040077201BE50000";
    static final String DRIVER = "Mesa_Turnip_v27.0.0-20261117-r3";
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
    /** Ocarina's defaults on the Thor, whichever driver is picked. Until 2026-11-24 they went only with the bundled driver picked, and with any other pick the game ran at a
     *  third of the speed, the bundled driver included when env.txt loaded it (Castle Town market: 6.4 against 19.5 fps, GPU 155 against 50 ms a frame) */
    static boolean tuned(Context c, String title) {
        return OOT.equals(title) && supportsBundledDriver(title);
    }
    static boolean kirbyTuned(Context c, String title) {
        return KIRBY_AIR_RIDERS.equals(title) && supportsBundledDriver(title) && DRIVER.equals(Prefs.driverChoice(c, title));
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
    static void addKirbyDefaults(Context c, String title, List<String> env) {
        env.add("DM_VK_GPL=0");
        env.add("DM_VK_CHUNK=96");
        // Texture backing alone keeps the tested texture detail. The separate RAM saver option also changes detail.
        if (!Prefs.of(c).contains(Prefs.gameKey("ram_saver", title)))
            env.add("DM_MEM_FILEBACK_KINDS=shader,texture");
        if (!Prefs.of(c).contains("fps_cap") && !Prefs.of(c).contains(Prefs.gameKey("fps_cap", title)))
            env.add("DM_FPS_LIMIT=30");
    }
    /** Once: the Thor's distance defaults become Ocarina's own Advanced values (Game settings › Advanced › Foliage distance, Model detail distance), so the rows show what
     *  runs and the player's choice stands, Auto (the game's own) included. Until 0.3.51-aw40 the launcher added the two lines itself whenever a row was on Auto, which
     *  the row did not show. Not with Full vegetation on, which left them out then too */
    static void seedOotDistances(Context c) {
        if (!tuned(c, OOT) || Prefs.of(c).contains("thor_oot_distances")) return;
        if (!Prefs.fullVegetation(c, OOT)) {
            if (AdvancedSettings.effective(c, "DM_OOT_FOLIAGE_DISTANCE", OOT) == null) AdvancedSettings.set(c, "DM_OOT_FOLIAGE_DISTANCE", OOT, "35");
            if (AdvancedSettings.effective(c, "DM_OOT_LOD_SCALE", OOT) == null) AdvancedSettings.set(c, "DM_OOT_LOD_SCALE", OOT, "0.3");
        }
        Prefs.of(c).edit().putBoolean("thor_oot_distances", true).commit();
    }
    /** ownDriver: the phone's own driver is the pick. It keeps the host's pipeline defaults: the prewarm is off for Qualcomm's before 512.800 (vka_pso.c), the Thor's own */
    static void addOotDefaults(List<String> env, boolean ownDriver) {
        env.add("DM_VK_PROFILE_EDITS=1");
        env.add("DM_VK_MESH_PAYLOAD_DIRECT=1");
        if (!ownDriver) { env.add("DM_VK_PREWARM=1"); env.add("DM_VK_PSO_SLOTS=1"); }
        env.add("DM_MEM_FILEBACK_KINDS=shader,texture");
    }
    private ThorProfile() {}
}
