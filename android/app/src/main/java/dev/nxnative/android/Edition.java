package dev.nxnative.android;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * A game's edition: a dump folder that also holds program 1 (a Switch 2 Edition: Super Mario Bros. Wonder's 040015100B514001 beside 010015100B514000, at
 * updates/&lt;v&gt;/program/1/ in the console's layout, DumpLayout.programDir) plays either program from one card. The card keeps the application's title ID; the
 * switch (per application, the game page; asked once at the first Play, MainActivity.launch) picks program 1, which has its own profile and host
 * (libnxhost_&lt;its ID&gt;.so) when this APK has them, else the generic host, and its own pack (pack_android.py --program 1: made on a computer for a profile,
 * on the phone for the generic host, Ondevice.prepareProgram), while the save stays the application's, as on the console (GameActivity save_id). Program 1 is
 * offered whenever the dump has it: with a profile, or without one when the generic host can run it (Profile.canGenerate). A .nup holds program 0 only, so its
 * card has no switch. A dump whose game this APK does not run but whose program 1 it does gets a card of program 1 itself
 * (Pack.playableIdOf), which has no switch either: there is nothing to switch to.
 */
final class Edition {
    private Edition() {}

    private static final Map<String, String> cache = new HashMap<>();   // program 1's main.npdm path and identity → its title ID ("" when unreadable)

    /** Program 1's title ID in a dump folder (upper case, from its main.npdm), null when the dump has none */
    static String program1(File game) {
        File d = DumpLayout.programDir(game, 1);
        if (d == null) return null;
        File npdm = new File(d, "exefs/main.npdm");
        String key = npdm.getAbsolutePath() + ":" + npdm.length() + ":" + npdm.lastModified();
        synchronized (cache) { if (cache.containsKey(key)) { String v = cache.get(key); return v.isEmpty() ? null : v; } }
        String id = "";
        try { id = Pack.programId(npdm); } catch (IOException e) { /* unreadable: no edition offered (Play reports the dump's problem) */ }
        synchronized (cache) { cache.put(key, id); }
        return id.isEmpty() ? null : id;
    }

    /**
     * Whether the card can switch: it is the game's own card (program 0) and its dump has program 1, which this APK runs with its profile or, without one, on the
     * generic host (Profile.canGenerate: registered when the phone prepares it, DumpLayout.find with program 1)
     */
    static boolean offered(Game g) {
        String p1 = program1(new File(g.gameDir));
        return p1 != null && (Profile.of(p1) != null || Profile.canGenerate(p1)) && !p1.equals(g.titleId);
    }

    /** Whether the card is program 1 itself (Pack.playableIdOf: the APK runs the Edition and not the game) */
    static boolean isProgram1(Game g) { return g.titleId.equals(program1(new File(g.gameDir))); }

    /**
     * Program 1's control folder when the card's switch is on and the dump has one (program 1's icon, version and publisher on the Home tile and the game page,
     * GameMeta.loadControl), else null: the card shows the game's own
     */
    static File control(Context c, Game g) {
        if (!isProgram1(g) && (!on(c, g.titleId) || !offered(g))) return null;
        File d = DumpLayout.programDir(new File(g.gameDir), 1), ctl = d == null ? null : new File(d, "control");
        return ctl != null && new File(ctl, "control.nacp").isFile() ? ctl : null;
    }

    /** The switch's state for an application: true = program 1 */
    static boolean on(Context c, String appId) { return Prefs.of(c).getBoolean(Prefs.gameKey("edition_program1", appId), false); }

    /** A choice of the switch (the first Play's question, the game page's switch): it is then the player's, and Play no longer asks (chosen) */
    static void set(Context c, String appId, boolean program1) { Prefs.of(c).edit().putBoolean(Prefs.gameKey("edition_program1", appId), program1).apply(); }

    /**
     * Whether the player chose the switch's state for an application: set wrote it (the first Play's question, or the game page's switch, also before Play asked),
     * so the stored state is the choice and no other key is needed. Until then Play asks which program it starts (MainActivity.launch)
     */
    static boolean chosen(Context c, String appId) { return Prefs.of(c).contains(Prefs.gameKey("edition_program1", appId)); }

    /**
     * The game Play starts for a card: the card itself, or with the switch on, program 1 of its dump as a game of its own (its title ID and name, the same dump
     * folder, its pack: the app's packs/&lt;program 1 ID&gt;, else &lt;program 1 ID&gt;-work/android-pack beside the dump folder, as pack_android.py writes it, else the
     * one the phone's own prepare writes for the generic host, packs/&lt;program 1 ID&gt;-&lt;build&gt; (AppStorage.pack with the dump's registered build; not the wider
     * Folders.packFor, whose Pack.find takes any pack inside the dump folder, program 0's too), null when the switch is on but program 1 has no pack yet
     */
    static Game forPlay(Context c, Game g) {
        if (!on(c, g.titleId) || !offered(g)) return g;
        String p1 = program1(new File(g.gameDir));
        File game = new File(g.gameDir).getAbsoluteFile();
        File[] places = {AppStorage.pack(c, p1), new File(game.getParentFile(), p1 + "-work/android-pack"), AppStorage.pack(c, game, p1)};
        for (File d : places)
            if (new File(d, "pack.tsv").isFile()) return new Game(p1, name(g), g.gameDir, d.getPath());
        return null;
    }

    /** Program 1's name on the card: the game's with the edition */
    static String name(Game g) { return g.name + " - Nintendo Switch 2 Edition"; }
}
