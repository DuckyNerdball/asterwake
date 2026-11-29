package dev.nxnative.android;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.view.WindowManager;
import android.widget.TextView;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/** Convert a picked dump to a standalone NUP in app storage. */
final class NspImport {
    private static final AtomicBoolean busy = new AtomicBoolean();
    private volatile boolean stopped;
    private long shown;

    void stop() { stopped = true; }

    static File keyFile(Context context) { return new File(context.getNoBackupFilesDir(), "prod.keys"); }

    static synchronized void saveKeys(Context context, Uri uri) throws IOException {
        byte[] keys;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("Could not open the selected key file.");
            keys = Streams.readUpTo(in, NspCrypto.MAX_KEY_FILE_SIZE + 1);
        }
        try {
            boolean title = "title.keys".equalsIgnoreCase(PickedNup.displayName(context.getContentResolver(), uri));
            if (title) NspCrypto.validateTitleKeys(new ByteArrayInputStream(keys));
            else NspCrypto.validateKeys(new ByteArrayInputStream(keys));
            Path target = title ? new File(context.getNoBackupFilesDir(), "title.keys").toPath() : keyFile(context).toPath();
            Path staged = target.resolveSibling(target.getFileName() + ".part");
            try {
                Files.write(staged, keys);
                Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(staged);
            }
        } finally {
            Arrays.fill(keys, (byte) 0);
        }
    }

    static NspImport start(MainActivity a, File input) {
        return start(a, input, null);
    }

    static NspImport start(MainActivity a, File input, Uri selectedBase) {
        if (!busy.compareAndSet(false, true)) {
            a.error(Tx.s(R.string.prepare_a_copy_is_already_running));
            return null;
        }
        NspImport job = new NspImport();
        TextView progress = Ui.small(a, Tx.s(R.string.home_decrypted_progress, CopyPlan.gib(0)));
        AlertDialog dialog = Ui.sheet(a, Tx.s(R.string.home_importing_dump, input.getName()), progress)
                .setNegativeButton(R.string.common_stop, null).setCancelable(false).show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
            job.stop();
            v.setEnabled(false);
        });
        a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        File games = CopyPlan.games(AppStorage.root(a));
        new Thread(() -> job.run(a, input, selectedBase, games, dialog, progress), "nsp-import").start();
        return job;
    }

    private void run(MainActivity a, File input, Uri selectedBase, File games, AlertDialog dialog, TextView progress) {
        File part = new File(games, ".nsp-import.part");
        File result = null;
        IOException followup = null;
        String error = null;
        try {
            Files.createDirectories(games.toPath());
            Files.deleteIfExists(part.toPath());   // reclaim a conversion interrupted by process death
            File prod = keyFile(a), titles = new File(a.getNoBackupFilesDir(), "title.keys");
            SharedPreferences originals = Prefs.open(a, "import_sources");
            Nsp.Built built;
            try (InputStream in = prod.isFile() ? Files.newInputStream(prod.toPath()) : null;
                 InputStream title = titles.isFile() ? Files.newInputStream(titles.toPath()) : null) {
                built = NspDump.convert(input, in, title, app -> {
                    if (selectedBase != null) return PickedNup.picked(a, selectedBase);
                    String id = String.format(Locale.ROOT, "%016X", app);
                    String path = originals.getString(id, null);
                    if (path != null) {
                        File file = new File(path);
                        if (file.canRead() || Nup.picked(file)) return file;
                    }
                    for (Game g : Game.load(a)) if (id.equalsIgnoreCase(g.titleId) && g.gameDir.endsWith(".nsp"))
                        return new File(g.gameDir);
                    return null;
                }, part, () -> stopped, written -> {
                    if (written - shown < (32L << 20)) return;
                    shown = written;
                    a.runOnUiThread(() -> progress.setText(Tx.s(R.string.home_decrypted_progress, CopyPlan.gib(written))));
                });
            }
            if (!stopped) {
                File dest = new File(games, UUID.randomUUID() + ".nup");
                Files.move(part.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE);
                result = dest;
                SharedPreferences.Editor edit = originals.edit();
                for (long id : built.applications) edit.putString(String.format(Locale.ROOT, "%016X", id),
                        (id == built.externalApplication && built.baseSource != null ? built.baseSource : input).getPath());
                edit.apply();
            }
        } catch (Nsp.BaseNeeded | NspCrypto.MissingKey e) {
            followup = e;
            error = e.getMessage();
        } catch (IOException | RuntimeException e) {
            error = e.getMessage();
        } finally {
            if (result == null && part.exists() && !part.delete())
                android.util.Log.w("nxnative", "[RED] Could not remove partial NSP import");
            busy.set(false);
        }
        File done = result;
        String why = error;
        IOException action = followup;
        a.runOnUiThread(() -> {
            if (a.isDestroyed() || a.isFinishing()) return;
            dialog.dismiss();
            a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (done != null) a.copied(done);
            else if (!stopped && action instanceof Nsp.BaseNeeded) a.askImportFile(input,
                    Tx.s(R.string.home_update_needs_base, String.format(Locale.ROOT, "%016X", ((Nsp.BaseNeeded) action).application)), true);
            else if (!stopped && action instanceof NspCrypto.MissingKey) a.askImportFile(input, why, false);
            else if (!stopped) a.error(Tx.s(R.string.home_dump_failed, why));
        });
    }
}
