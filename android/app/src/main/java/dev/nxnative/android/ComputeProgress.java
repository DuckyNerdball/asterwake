package dev.nxnative.android;

import android.content.Context;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Last complete checkpoint of the selected driver's offline compute pass. */
final class ComputeProgress {
    final int done, total;
    ComputeProgress(int done, int total) { this.done = done; this.total = total; }

    static File file(Context c, File cache, String title) {
        String choice = Prefs.driverChoice(c, title) + "\n" + Prefs.fp16(c, title);
        // Older imports compiled before the device's global descriptor layouts existed.
        // Keep the driver's cache and learned recipes, but recheck the pipelines with the gameplay layout.
        return new File(cache, "compute-v2-" + UUID.nameUUIDFromBytes(choice.getBytes(StandardCharsets.UTF_8)) + ".progress");
    }

    static ComputeProgress read(File file) {
        if (file == null || !file.isFile() || file.length() > 160) return null;
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line = reader.readLine();
            if (line == null) return null;
            String[] fields = line.split(" ");
            if (fields.length != 5 || !fields[0].equals("1") || !fields[1].matches("[0-9a-f]{16}")) return null;
            int done = Integer.parseInt(fields[2]), total = Integer.parseInt(fields[3]);
            int skipped = Integer.parseInt(fields[4]);
            return total >= 0 && done >= 0 && done <= total && skipped >= 0 && skipped <= done ? new ComputeProgress(done, total) : null;
        } catch (IOException | NumberFormatException e) { return null; }
    }

    static ComputeProgress forBuild(Context c, String title, String build) {
        File root = c.getExternalFilesDir(null);
        return root == null ? null : read(file(c, GpuCacheLease.cacheDirectory(root, title, build), title));
    }

    String percent() {
        return java.text.NumberFormat.getPercentInstance().format(total == 0 ? 1.0 : (done * 100L / total) / 100.0);
    }

    String detail() {
        if (total == 0) return Tx.s(R.string.compute_empty);
        java.text.NumberFormat n = java.text.NumberFormat.getIntegerInstance();
        return Tx.s(R.string.compute_checkpoint, percent(), n.format(done), n.format(total));
    }
}
