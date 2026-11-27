package dev.nxnative.android;

import java.util.Locale;
import java.util.Objects;

final class PrepareProgressJvmTest {
    private static void eq(Object want, Object actual) {
        if (!Objects.equals(want, actual)) throw new AssertionError("expected " + want + ", got " + actual);
    }

    public static void main(String[] args) {
        Locale.setDefault(Locale.US);
        var archive = PrepareProgress.parse("progress 1400000000 4600000000 archives 3 18 pakchunk 1-Switch.utoc");
        eq("archives", archive.kind);
        eq("pakchunk 1-Switch.utoc (3 of 18 archives)", PrepareProgress.archiveText(archive.detail));
        eq("1.4 of 4.6 GB", PrepareProgress.byteText(archive.done, archive.total));
        eq("40%", PrepareProgress.parse("progress: 5/60 40%").kind);
        eq("code", PrepareProgress.parse("progress 520 1000 code").kind);
        eq(12_111L, PrepareProgress.parse("progress 12111 50000 translate").done);
        eq(1_234L, PrepareProgress.pack("copying the shader library into the pack: 1,234 of 1,600 MB").done);
        eq("pack-tasks", PrepareProgress.pack("copying the shader library into the pack: 0 of 0 MB").kind);
        eq(2L, PrepareProgress.pack("writing the pack's list of files").done);
        eq(null, PrepareProgress.parse("progress not a count"));
        eq("main", PrepareProgress.module("rewriting main (1 of 3)"));
        eq("main (1 of 3)", PrepareProgress.moduleText("rewriting main (1 of 3)"));
        eq(null, PrepareProgress.module("rewriting ../main (1 of 3)"));
        eq("spin", PrepareProgress.rewritePhase("progress 280 1000 scan\nprogress 702 1000 spin\nnoise\nprogress 990 1000 wri"));
        eq("Checking wait loops", PrepareProgress.rewriteText("spin"));

        var rate = new PrepareProgress.Rate();
        long left = -1;
        for (int s = 0; s <= 30; s += 5) {
            left = rate.update(1000 + s * 1000L, s * 10L, 12_300, "archives");
            if (s < 30) eq(-1L, left);
        }
        eq(1200L, left);
        eq("6 min · about 20 min left", PrepareProgress.timeText(360, left));
        eq("26 s", PrepareProgress.timeText(26, -1));
        eq("about 1 h 5 min left", PrepareProgress.etaText(3900));
        eq("under a minute left", PrepareProgress.etaText(20));
        eq(-1L, PrepareProgress.freshEta(46_000, rate.moved, left));
        eq(-1L, rate.update(47_000, 300, 12_300, "archives"));
        eq(-1L, rate.update(48_000, 301, 12_300, "archives"));
        eq(-1L, rate.update(49_000, 1, 30, "archive-files"));

        var smooth = new PrepareProgress.Rate();
        for (int s = 0; s <= 35; s += 5) smooth.update(s * 1000L, s * 10L, 12_300, "code");
        long afterBurst = smooth.update(40_000, 500, 12_300, "code");
        eq(-1L, afterBurst);   // an abrupt change makes the current estimate unreliable
        eq(-1L, smooth.update(50_000, 600, 12_300, "code"));
        eq(1033L, smooth.update(55_000, 650, 12_300, "code"));
    }
}
