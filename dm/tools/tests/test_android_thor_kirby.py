"""Thor title defaults, explicit choices, and first-import driver installation."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[3]
JAVA = ROOT / 'android/app/src/main/java/dev/nxnative/android'


@unittest.skipUnless(shutil.which('java') and shutil.which('javac'), 'JDK required')
class KirbyDefaults(unittest.TestCase):
    def test_driver_scope_and_user_choices(self):
        thor = (JAVA / 'ThorProfile.java').read_text()
        up = (JAVA / 'GameUpscaler.java').read_text()
        mode = up[up.index('    static int mode(Context c, String titleId)'):up.index('    static void mode(Context c, String titleId')]
        src = thor[thor.index('import java.io.File;'):] + '''
class Context {
    File dir = new File(".");
    File getFilesDir() { return dir; }
    Context getAssets() { return this; }
    InputStream open(String ignored) { return new java.io.ByteArrayInputStream(new byte[0]); }
}
class Build { static String MODEL = "AYN Thor", SOC_MODEL = "QCS8550"; }
class BuildConfig { static boolean NX_THOR_DRIVER = true; }
class Prefs extends java.util.HashMap<String,Integer> {
    static Prefs in = new Prefs();
    static Prefs of(Context c) { return in; }
    boolean contains(String s) { return containsKey(s); }
    int getInt(String k, int d) { return getOrDefault(k,d); }
    static String gameKey(String k,String title) { return k+title; }
    static String driverChoice(Context c, String id) { return GpuDriver.driver; }
    static String rec(Context c,String id,String k) { return null; }
    static boolean dlssGame(String id) { return false; }
    static boolean full;
    static boolean fullVegetation(Context c, String id) { return full; }
    Prefs edit() { return this; }
    Prefs putBoolean(String k, boolean v) { put(k, 1); return this; }
    boolean commit() { return true; }
}
class AdvancedSettings {
    static java.util.Map<String,String> m = new java.util.HashMap<>();
    static String effective(Context c, String name, String id) { return m.get(name); }
    static void set(Context c, String name, String id, String v) { m.put(name, v); }
}
class GpuDriver {
    static String driver = ThorProfile.DRIVER, selected = null;
    static int installs;
    static File root(Context c) { return c.dir; }
    static String choice(Context c,String id) { return selected; }
    static void install(Context c, InputStream in, String name) throws IOException {
        installs++;
        File d = new File(root(c),name); d.mkdir();
        new File(d, "meta.json").createNewFile();
        new File(d, "libvulkan_freedreno.so").createNewFile();
    }
}
class Recommend {
    static final String[] UPSCALERS = {};
    static final String UPSCALER = "";
    static int index(String[] l,String v) { return -1; }
}
class Fixture {
    static final int MODE_BILINEAR = 1;
    static final String[] MODES = new String[5];
    static int mode(Context c) { return Prefs.of(c).getInt("ndsr_choice2",4); }
''' + mode + '''
    static void check(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        Context c = new Context();
        String k = "040077201BE50000", o = "0400486024DEC000";
        GpuDriver.selected = "system"; ThorProfile.ensureDriver(c,k); check(GpuDriver.installs==0);
        GpuDriver.selected = null; Prefs.in.put("gpu_driver",0); ThorProfile.ensureDriver(c,k); check(GpuDriver.installs==0);
        Prefs.in.clear();
        ThorProfile.ensureDriver(c,k); ThorProfile.ensureDriver(c,k); check(GpuDriver.installs==1);
        check(ThorProfile.kirbyTuned(c,k) && !ThorProfile.tuned(c,k));
        check(!ThorProfile.kirbyTuned(c,o) && ThorProfile.tuned(c,o));
        check(mode(c,k)==1 && mode(c,o)==4);
        Prefs.in.put("ndsr_choice2",2); check(mode(c,k)==2);
        Prefs.in.put("ndsr_choice2"+k,3); check(mode(c,k)==3);
        java.util.List<String> e = new java.util.ArrayList<>();
        e.clear(); ThorProfile.addOotDefaults(e,false);
        check(!e.contains("DM_VK_OCCLUSION=0"));
        check(!e.contains("DM_OOT_FOLIAGE_DISTANCE=35") && !e.contains("DM_OOT_LOD_SCALE=0.3"));   // the distances are the game's own Advanced rows (seedOotDistances), not launcher lines
        check(e.contains("DM_VK_PREWARM=1") && e.contains("DM_VK_PSO_SLOTS=1") && e.contains("DM_VK_PROFILE_EDITS=1"));
        e.clear(); ThorProfile.addOotDefaults(e,true);   // the phone's own driver: the host's pipeline defaults (no prewarm before 512.800), the rest as with any driver
        check(!e.contains("DM_VK_PREWARM=1") && !e.contains("DM_VK_PSO_SLOTS=1") && e.contains("DM_VK_PROFILE_EDITS=1"));
        java.util.Map<String,String> adv = AdvancedSettings.m;
        ThorProfile.seedOotDistances(c);   // once: the Thor's distances become the rows' values, so the page shows what runs
        check("35".equals(adv.get("DM_OOT_FOLIAGE_DISTANCE")) && "0.3".equals(adv.get("DM_OOT_LOD_SCALE")));
        adv.clear(); ThorProfile.seedOotDistances(c); check(adv.isEmpty());   // not again: the player's Auto (the game's own) stands
        Prefs.in.clear(); adv.put("DM_OOT_LOD_SCALE","0.5"); ThorProfile.seedOotDistances(c);
        check("0.5".equals(adv.get("DM_OOT_LOD_SCALE")) && "35".equals(adv.get("DM_OOT_FOLIAGE_DISTANCE")));   // a value the player set is kept
        Prefs.in.clear(); adv.clear(); Prefs.full = true; ThorProfile.seedOotDistances(c); check(adv.isEmpty()); Prefs.full = false;   // Full vegetation left them out before too
        Prefs.in.clear();
        e.clear();
        ThorProfile.addKirbyDefaults(c,k,e);
        check(e.containsAll(java.util.Arrays.asList("DM_VK_CHUNK=96","DM_VK_GPL=0",
              "DM_FPS_LIMIT=30","DM_MEM_FILEBACK_KINDS=shader,texture")));
        check(!e.contains("DM_VK_RAM_SAVER=1"));
        for (String scope : new String[]{"fps_cap","fps_cap"+k}) {
            Prefs.in.clear(); Prefs.in.put(scope,0); Prefs.in.put("ram_saver"+k,0);
            e.clear(); ThorProfile.addKirbyDefaults(c,k,e);
            check(!e.contains("DM_FPS_LIMIT=30") && !e.contains("DM_MEM_FILEBACK_KINDS=shader,texture"));
        }
        GpuDriver.driver = "system"; check(!ThorProfile.kirbyTuned(c,k));
        check(ThorProfile.tuned(c,o));   // Ocarina's defaults do not follow the driver pick: another driver ran it at a third of the speed without them
        GpuDriver.driver = ThorProfile.DRIVER; Build.MODEL = "other"; check(!ThorProfile.kirbyTuned(c,k) && !ThorProfile.tuned(c,o));
    }
}'''
        with tempfile.TemporaryDirectory() as tmp:
            file = Path(tmp) / 'Fixture.java'
            file.write_text(src)
            subprocess.run(['javac', file], cwd=tmp, check=True)
            subprocess.run(['java', '-cp', tmp, 'Fixture'], cwd=tmp, check=True)

    def test_only_the_thor_lower_screen_moves_to_the_top(self):
        lower = (JAVA / 'ThorLowerScreen.java').read_text()
        names = lower[lower.index('    private static final String MODEL'):lower.index('    private static final String TOP')]
        rule = lower[lower.index('    static boolean lowerScreen('):lower.index('    private static boolean onLowerScreen(')]
        src = 'class Display { static final int DEFAULT_DISPLAY = 0; }\nclass Lower {\n' + names + rule + '''
    static void check(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        check(lowerScreen("AYN Thor", 4, "Screen-2"));
        check(!lowerScreen("AYN Thor", 0, "Screen-2"));
        check(!lowerScreen("AYN Thor", 5, "HDMI Screen"));
        check(!lowerScreen("Pixel 8", 4, "Screen-2"));
    }
}'''
        with tempfile.TemporaryDirectory() as tmp:
            file = Path(tmp) / 'Lower.java'
            file.write_text(src)
            subprocess.run(['javac', file], cwd=tmp, check=True)
            subprocess.run(['java', '-cp', tmp, 'Lower'], cwd=tmp, check=True)
