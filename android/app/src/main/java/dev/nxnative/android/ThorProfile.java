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
    /** The same Mesa without our patch (android/tools/thor-turnip/build.sh plain, NX_THOR_DRIVER_PLAIN): in every game's driver picker to compare against, never a default */
    static final String PLAIN = "Turnip_944ddb8";
    /** DRIVER without the wait for idle after each occlusion query end (build.sh oq, NX_THOR_DRIVER_OQ): a risky test pick, it hung the GPU in an Ocarina walk */
    static final String OQ = "Turnip_944ddb8_aw_oqnowfi";
    /** DRIVER with sparse residency images on the A740 (build.sh sparse, NX_THOR_DRIVER_SPARSE): Mesa keeps them to A750+, though they never use UBWC. Without them a large
     *  sparse texture (Mario Kart World's 8192x8192 terrain arrays) is a dense image with its finest levels left out (vka_tex.c dense_floor); with them it gets every level
     *  and memory only behind the tiles the game maps (vka_sparse.c). A pick in every game's picker, not a default yet */
    static final String SPARSE = "Turnip_944ddb8_aw_sparse";
    /** Kirby Air Riders' default (NX_THOR_DRIVER_R3): Turnip v27.0.0-20261117-r3 (Mesa 01638af, the bundled driver until 0.3.51-aw186). Its menus' one-time lighting
     *  bake comes out faded on the Mesa 944ddb8 builds and right on this one (2026-12-05); no host or profile cause found, the host's pool fixes check no driver */
    static final String R3 = "Mesa_Turnip_v27.0.0-20261117-r3";
    /** The bundled driver a game starts on when nothing is picked: R3 for Kirby when the APK has it, DRIVER otherwise */
    static String driverFor(String title) { return KIRBY_AIR_RIDERS.equals(title) && BuildConfig.NX_THOR_DRIVER_R3 ? R3 : DRIVER; }
    private static String assetOf(String name) { return R3.equals(name) ? "thor/turnip-r3.zip" : "thor/turnip.zip"; }
    /** What the driver picker shows for the builds bundled beside DRIVER, null for any other folder (DRIVER keeps its own name). Their folders stay the IDs a game's pick stores */
    static String label(String folder) {
        return PLAIN.equals(folder) ? Tx.s(R.string.thor_driver_stock) : OQ.equals(folder) ? Tx.s(R.string.thor_driver_oq)
                : SPARSE.equals(folder) ? Tx.s(R.string.thor_driver_sparse) : null;
    }
    private static boolean onThor() {
        return "AYN Thor".equals(Build.MODEL) && ("QCS8550".equalsIgnoreCase(Build.SOC_MODEL) || "SM8550".equalsIgnoreCase(Build.SOC_MODEL));
    }
    /** An Adreno GPU behind Qualcomm's KGSL kernel driver, the interface the bundled builds open. Tested and tuned on the Thor only; an Adreno that this Mesa
     *  does not know fails at the driver's readiness check. kgsl is its device node, a field so the tests can point it at a file of their own */
    static String kgsl = "/dev/kgsl-3d0";
    private static boolean onAdreno() { return new File(kgsl).exists(); }
    private static boolean supportsBundledDriver(String title) {
        return (OOT.equals(title) || KIRBY_AIR_RIDERS.equals(title)) && onThor();
    }
    private static boolean present(Context c, String name) {
        File driver = new File(GpuDriver.root(c), name);
        return new File(driver, "meta.json").isFile() && new File(driver, "libvulkan_freedreno.so").isFile();
    }
    static boolean needsDriver(Context c, String title) {
        return BuildConfig.NX_THOR_DRIVER && supportsBundledDriver(title) && GpuDriver.choice(c, title) == null
                && !Prefs.of(c).contains("gpu_driver") && !present(c, driverFor(title));
    }
    static boolean bundledSelected(Context c, String title) {
        return supportsBundledDriver(title) && !Prefs.of(c).contains("gpu_driver") && present(c, driverFor(title));
    }
    // The importer and game run in separate processes and may first request the same archive concurrently.
    static synchronized void ensureDriver(Context c, String title) throws IOException {
        if (needsDriver(c, title)) installOnce(c, driverFor(title), assetOf(driverFor(title)));
    }
    /** The bundled builds on any Adreno phone, so every game's driver picker lists them (only on the Thor does Ocarina pick DRIVER by default, Kirby R3); a
     *  removed one comes back at the next start, as the bundled companions do. Reads files: off the UI thread */
    static synchronized void ensureBundled(Context c) throws IOException {
        if (!onAdreno()) return;
        if (BuildConfig.NX_THOR_DRIVER) installOnce(c, DRIVER, "thor/turnip.zip");
        if (BuildConfig.NX_THOR_DRIVER_PLAIN) installOnce(c, PLAIN, "thor/turnip-plain.zip");
        if (BuildConfig.NX_THOR_DRIVER_OQ) installOnce(c, OQ, "thor/turnip-oq.zip");
        if (BuildConfig.NX_THOR_DRIVER_SPARSE) installOnce(c, SPARSE, "thor/turnip-sparse.zip");
        if (BuildConfig.NX_THOR_DRIVER_R3) installOnce(c, R3, assetOf(R3));
    }
    private static void installOnce(Context c, String name, String asset) throws IOException {
        try (RandomAccessFile lock = new RandomAccessFile(new File(c.getFilesDir(), "thor-driver-install.lock"), "rw");
             FileLock held = lock.getChannel().lock()) {
            if (!present(c, name)) try (InputStream in = c.getAssets().open(asset)) {
                GpuDriver.install(c, in, name);
            }
        }
    }
    /** ownDriver: the phone's own driver is the pick. It keeps the host's pipeline defaults: the prewarm is off for Qualcomm's before 512.800 (vka_pso.c), the Thor's own */
    private ThorProfile() {}
}
