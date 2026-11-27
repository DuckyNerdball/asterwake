package dev.nxnative.android;

import android.app.AlertDialog;
import android.content.Context;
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
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/** Convert one picked NSP into app storage with the installed prod.keys. */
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
            NspCrypto.validateKeys(new ByteArrayInputStream(keys));
            Path target = keyFile(context).toPath();
            Path staged = target.resolveSibling("prod.keys.part");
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
        if (!busy.compareAndSet(false, true)) {
            a.error(Tx.s(R.string.prepare_a_copy_is_already_running));
            return null;
        }
        NspImport job = new NspImport();
        TextView progress = Ui.small(a, Tx.s(R.string.home_decrypted_progress, CopyPlan.gib(0)));
        AlertDialog dialog = Ui.sheet(a, Tx.s(R.string.home_decrypting_nsp, input.getName()), progress)
                .setNegativeButton(R.string.common_stop, null).setCancelable(false).show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
            job.stop();
            v.setEnabled(false);
        });
        a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        File games = CopyPlan.games(AppStorage.root(a));
        new Thread(() -> job.run(a, input, games, dialog, progress), "nsp-import").start();
        return job;
    }

    private void run(MainActivity a, File input, File games, AlertDialog dialog, TextView progress) {
        File part = new File(games, ".nsp-import.part");
        File result = null;
        String error = null;
        try {
            Files.createDirectories(games.toPath());
            Files.deleteIfExists(part.toPath());   // reclaim a conversion interrupted by process death
            try (InputStream in = Files.newInputStream(keyFile(a).toPath())) {
                Nsp.decrypt(input, in, part, () -> stopped, written -> {
                    if (written - shown < (32L << 20)) return;
                    shown = written;
                    a.runOnUiThread(() -> progress.setText(Tx.s(R.string.home_decrypted_progress, CopyPlan.gib(written))));
                });
            }
            if (!stopped) {
                File dest = new File(games, UUID.randomUUID() + ".nup");
                Files.move(part.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE);
                result = dest;
            }
        } catch (IOException | RuntimeException e) {
            error = e.getMessage();
        } finally {
            if (result == null && part.exists() && !part.delete())
                android.util.Log.w("nxnative", "[RED] Could not remove partial NSP import");
            busy.set(false);
        }
        File done = result;
        String why = error;
        a.runOnUiThread(() -> {
            if (a.isDestroyed() || a.isFinishing()) return;
            dialog.dismiss();
            a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (done != null) a.copied(done);
            else if (!stopped) a.error(Tx.s(R.string.home_decrypt_failed, why));
        });
    }
}
