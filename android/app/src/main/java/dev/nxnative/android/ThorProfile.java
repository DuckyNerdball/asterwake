package dev.nxnative.android;

import android.content.Context;
import android.os.Build;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** Defaults measured on the Snapdragon 8 Gen 2 Thor with the included Turnip build. */
final class ThorProfile {
    static final String TITLE = "0400486024DEC000";
    static final String DRIVER = "Mesa_Turnip_v27.0.0-20261117-r3";
    private static boolean hardware(String title) {
        return TITLE.equals(title) && "AYN Thor".equals(Build.MODEL) && ("QCS8550".equalsIgnoreCase(Build.SOC_MODEL) || "SM8550".equalsIgnoreCase(Build.SOC_MODEL));
    }
    static boolean testedBuild(String title, long version) { return TITLE.equals(title) && version == 131072; }
    private static boolean present(Context c) {
        File driver = new File(GpuDriver.root(c), DRIVER);
        return new File(driver, "meta.json").isFile() && new File(driver, "libvulkan_freedreno.so").isFile();
    }
    static boolean needsDriver(Context c, String title) {
        return hardware(title) && GpuDriver.choice(c, title) == null
                && !Prefs.of(c).contains("gpu_driver") && !present(c);
    }
    static boolean bundledSelected(Context c, String title) {
        return hardware(title) && !Prefs.of(c).contains("gpu_driver") && present(c);
    }
    static boolean tuned(Context c, String title) {
        return hardware(title) && DRIVER.equals(Prefs.driverChoice(c, title));
    }
    static void installDriver(Context c) throws IOException {
        try (InputStream in = c.getAssets().open("thor/turnip.zip")) {
            GpuDriver.install(c, in, DRIVER);
        }
    }
    static void addDefaults(List<String> env) {
        env.add("DM_VK_PROFILE_EDITS=1");
        env.add("DM_VK_MESH_PAYLOAD_DIRECT=1");
        env.add("DM_VK_OCCLUSION=0");
        env.add("DM_VK_PREWARM=1");
        env.add("DM_VK_PSO_SLOTS=1");
        env.add("DM_MEM_FILEBACK_KINDS=shader,texture");
        env.add("DM_OOT_FOLIAGE_DISTANCE=35");
        env.add("DM_OOT_LOD_SCALE=0.3");
    }
    private ThorProfile() {}
}
