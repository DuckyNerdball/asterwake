package dev.nxnative.android;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Game settings' Mods row, for every game: a sheet that lists the game's mods (a tap turns one on or off or removes it) and imports a .zip as a
 * new one. The folders and the checks are Mods.java's; this class is the picker and the dialogs. Only &lt;files&gt;/mods/&lt;title ID&gt;/ is written, never a dump or a save.
 */
final class ModsUi {
    private ModsUi() {}

    static final int PICK_MOD = 63;
    private static Game pendingFor;

    static File root(Context c, String titleId) { return Mods.root(c.getFilesDir(), titleId); }

    /** The row, into Game settings' Game options */
    static void row(MainActivity a, Game g, java.util.function.Consumer<Ui.Setting> add, Runnable again) {
        File root = root(a, g.titleId);
        int on = Mods.on(root, Prefs.modsOff(a, g.titleId)), all = Mods.list(root).size();
        add.accept(new Ui.Setting(a, "🧩", Tx.s(R.string.game_mods), v -> sheet(a, g, again))
                .value(all == 0 ? Tx.s(R.string.game_mods_none) : Tx.s(R.string.game_mods_on_of, on, all))
                .badge(Tx.s(R.string.game_experimental)).note(Tx.s(R.string.game_mods_note)).chevron(a));
    }

    /** The Mods sheet: one line per mod, then Import */
    static void sheet(MainActivity a, Game g, Runnable again) {
        File root = root(a, g.titleId);
        Set<String> off = Prefs.modsOff(a, g.titleId);
        List<File> mods = Mods.list(root);
        List<String> items = new ArrayList<>();
        for (File f : mods) items.add(f.getName() + "  ·  " + Tx.s(off.contains(f.getName()) ? R.string.game_off : R.string.game_mods_on));
        items.add(Tx.s(R.string.game_mods_import));
        List<File> code = ModVariant.enabled(a, g);
        int build = items.size();
        if (!code.isEmpty()) {
            items.add(Tx.s(R.string.mods_build));
            items.add(Tx.s(R.string.mods_play));
            items.add(Tx.s(R.string.mods_play_normal));
            if (Job.ModBuildService.log(a, g).isFile()) items.add(Tx.s(R.string.common_details));
        }
        new PadFocus.Builder(a).setTitle(Tx.s(R.string.game_mods_title, g.name)).setItems(items.toArray(new String[0]), (d, w) -> {
            if (w == mods.size()) {
                pendingFor = g;
                a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK_MOD);
                return;
            }
            if (w >= build) {
                if (w == build + 2) { a.launch(g); return; }
                if (w == build + 3) { a.error(ExitWatch.tail(Job.ModBuildService.log(a, g), 4096)); return; }
                try {
                    Pack normal = Pack.read(new File(g.packDir));
                    ModVariant variant = new ModVariant(a, g, normal, code);
                    if (w == build) {
                        a.startForegroundService(Job.ModBuildService.intent(a, g, variant));
                        Toast.makeText(a, Tx.s(R.string.prepare_starting), Toast.LENGTH_SHORT).show();
                    } else if (variant.ready()) {
                        a.launch(new Game(g.titleId, g.name, g.gameDir, variant.pack.getPath()));
                    } else a.error(Tx.s(R.string.mods_build_first));
                } catch (IOException | RuntimeException e) { a.error(e.getMessage()); }
                return;
            }
            File f = mods.get(w);
            boolean isOff = off.contains(f.getName());
            new PadFocus.Builder(a).setTitle(f.getName() + " · " + Tx.s(R.string.game_mods_files, Mods.countFiles(f)))
                    .setItems(new String[] {Tx.s(isOff ? R.string.game_mods_turn_on : R.string.game_mods_turn_off), Tx.s(R.string.game_mods_remove)}, (x, k) -> {
                        if (k == 0) { Prefs.modOff(a, g.titleId, f.getName(), !isOff); again.run(); return; }
                        new PadFocus.Builder(a).setTitle(Tx.s(R.string.game_mods_remove_q, f.getName())).setMessage(Tx.s(R.string.game_mods_remove_note))
                                .setPositiveButton(Tx.s(R.string.game_mods_remove), (y, z) -> { Mods.remove(root, f.getName()); Prefs.modOff(a, g.titleId, f.getName(), false); again.run(); })
                                .setNegativeButton(Tx.s(R.string.common_cancel), null).show();
                    }).setNegativeButton(Tx.s(R.string.common_cancel), null).show();
        }).setNegativeButton(Tx.s(R.string.common_close), null).show();
    }

    /** MainActivity.onActivityResult: the zip of Import mod… */
    static boolean documentResult(MainActivity a, int request, Uri doc) {
        if (request != PICK_MOD) return false;
        Game g = pendingFor;
        pendingFor = null;
        if (g == null || doc == null) return true;
        ContentResolver cr = a.getContentResolver();
        try (InputStream in = cr.openInputStream(doc)) {
            if (in == null) throw new IOException("the file cannot be opened");
            Mods.Imported r = Mods.importZip(in, root(a, g.titleId), name(cr, doc));
            Toast.makeText(a, Tx.s(Mods.codeMod(r.dir) ? R.string.mods_imported : R.string.game_mods_imported, r.dir.getName(), r.files), Toast.LENGTH_LONG).show();
        } catch (IOException | RuntimeException e) {
            a.error(Tx.s(R.string.game_mods_refused, String.valueOf(e.getMessage())));
        }
        a.gameSettingsTop();
        return true;
    }

    private static String name(ContentResolver cr, Uri doc) {
        try (Cursor c = cr.query(doc, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getString(0);
        } catch (RuntimeException ignored) { }
        String p = doc.getLastPathSegment();
        return p == null ? "mod" : p;
    }

    /** The overlay folders for a start: the mods that are on, "" when the game has none */
    static String overlay(Context c, String titleId) {
        return Mods.overlay(root(c, titleId), Prefs.modsOff(c, titleId));
    }

    /** The selected code inputs and the identity of the variant built from them. */
    static final class ModVariant {
        final ArrayList<String> args = new ArrayList<>();
        final File pack;
        final String selection;

        static List<File> enabled(Context c, Game game) {
            List<File> mods = new ArrayList<>();
            Set<String> off = Prefs.modsOff(c, game.titleId);
            for (File mod : Mods.list(ModsUi.root(c, game.titleId)))
                if (!off.contains(mod.getName()) && Mods.codeMod(mod)) mods.add(mod);
            return mods;
        }

        ModVariant(Context c, Game game, Pack normal, List<File> mods) throws IOException {
            pack = AppStorage.moddedPack(c, game);
            Map<String, String> builds = BuildCheck.builds(normal);
            StringBuilder id = new StringBuilder(normal.dir.getPath()).append('\n').append(normal.version).append(normal.builds);
            args.add("--modules");
            args.add(String.join(",", normal.modules));
            for (File mod : mods) {
                File installed = new File(mod, ".installation");
                id.append('\n').append(mod.getName());
                if (installed.isFile()) id.append(':').append(new String(Files.readAllBytes(installed.toPath()), StandardCharsets.US_ASCII));
                List<File> payloads = new ArrayList<>(Mods.children(new File(mod, "exefs")));
                for (File entry : Mods.children(new File(mod, "exefs_patches"))) {
                    if (entry.isDirectory()) payloads.addAll(Mods.children(entry));
                    else payloads.add(entry);
                }
                int before = args.size();
                for (File file : payloads) {
                    String module = file.getName();
                    if (Mods.patchFile(file)) {
                        module = target(file, builds);
                        args.add("--mod-patches");
                    } else if (Mods.moduleName(module) && file.getParentFile().getName().equals("exefs") && file.isFile()) {
                        args.add("--mod-exefs");
                    } else continue;
                    String arg = module + "=" + file.getPath();
                    args.add(arg);
                    File sidecar = new File(file.getPath() + ".sha256");
                    id.append('\n').append(arg).append(':').append(file.length()).append(':').append(file.lastModified())
                            .append(':').append(sidecar.length()).append(':').append(sidecar.lastModified());
                }
                if (args.size() == before) throw new IOException(Tx.s(R.string.mods_no_target, mod.getName()));
            }
            selection = Verdict.stamp(id.toString(), BuildConfig.NX_COMMIT + "/" + BuildConfig.NX_DMSH_VK_CHAIN);
        }

        private static String target(File file, Map<String, String> builds) throws IOException {
            String dir = file.getParentFile().getName();
            if (Mods.moduleName(dir)) return dir;
            String name = file.getName().toLowerCase(Locale.ROOT);
            String stem = name.substring(0, name.lastIndexOf('.'));
            String found = null;
            if (!stem.matches("(?:[0-9a-f]{2}){8,32}")) throw new IOException(Tx.s(R.string.mods_no_target, file.getName()));
            String full = stem + "0".repeat(64 - stem.length());
            for (Map.Entry<String, String> entry : builds.entrySet()) {
                if (!full.startsWith(entry.getValue())) continue;
                if (found != null) throw new IOException(Tx.s(R.string.mods_no_target, file.getName()));
                found = entry.getKey();
            }
            if (found == null) throw new IOException(Tx.s(R.string.mods_no_target, file.getName()));
            return found;
        }

        boolean ready() {
            File file = new File(pack, "selection");
            try {
                return new File(pack, "pack.tsv").isFile() && file.length() == selection.length()
                        && Arrays.equals(Files.readAllBytes(file.toPath()), selection.getBytes(StandardCharsets.US_ASCII));
            } catch (IOException e) { return false; }
        }
    }
}
