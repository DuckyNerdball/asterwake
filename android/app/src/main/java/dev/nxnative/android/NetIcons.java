package dev.nxnative.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A game's icon from the internet, for a game whose own data (GameMeta: the control data's icon, a .nup's meta block) has none. Looked up by title ID:
 * {@link #KNOWN} for titles the community title database blawar/titledb does not carry yet, else tinfoil.media's icon service (that database's pictures, keyed by
 * title ID, no account or key). A request is a plain https GET: the title ID in the path and a fixed User-Agent (not Android's default, which names the phone's
 * model and Android version), no cookies, nothing else about the player. The picture is cut to its middle square and kept in the app's files
 * (net-icons/&lt;title ID&gt;.jpg), so it is fetched once; a title that could not be had (offline, unknown) is not asked again until the app restarts. Runs on
 * GameMeta's loader thread: nothing waits for it, and a game starts without it.
 */
final class NetIcons {
    private NetIcons() {}

    private static final String TAG = "nxicons";
    private static final int MAX_BYTES = 2 << 20, CONNECT_MS = 8000, READ_MS = 10000, EDGE = 512;
    private static final long MAX_PIXELS = 16_000_000L;

    /** Titles blawar/titledb lacks (checked 2026-11-27): a third-party picture by title ID, IGDB's cover art */
    private static final Map<String, String> KNOWN = Map.of(
            "0400486024DEC000", "https://images.igdb.com/igdb/image/upload/t_cover_big_2x/cocv5r.jpg");   // The Legend of Zelda: Ocarina of Time (Switch 2)

    private static final Set<String> missed = new HashSet<>();

    /**
     * The icon for titleId: the kept file, else fetched and kept; null when it can't be had. Blocks, so never on the main thread.
     * ponytail: one lock for every title, so two games without icons fetch one after the other; per-title locks if many games lack icons
     */
    static synchronized Bitmap get(Context c, String titleId) {
        if (titleId == null || !titleId.matches("[0-9A-Fa-f]{16}")) return null;
        String id = titleId.toUpperCase(Locale.ROOT);
        File f = new File(new File(c.getFilesDir(), "net-icons"), id + ".jpg");
        if (f.isFile()) {
            Bitmap b = BitmapFactory.decodeFile(f.getPath());
            if (b != null) return b;
        }
        if (missed.contains(id)) return null;
        for (String url : new String[] {KNOWN.get(id), "https://tinfoil.media/ti/" + id + "/" + EDGE + "/" + EDGE + "/"}) {   // KNOWN first: tinfoil.media can hang ~10 s on a title it lacks
            if (url == null) continue;
            Bitmap b = square(fetch(url));
            if (b == null) continue;
            save(f, b);
            Log.i(TAG, "icon for " + id + " from " + url);
            return b;
        }
        missed.add(id);
        return null;
    }

    /** The answer's bytes when it is a 200 of at most MAX_BYTES, else null (redirects are not followed) */
    private static byte[] fetch(String url) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            try {
                c.setRequestProperty("User-Agent", "BananaNative-icons");
                c.setRequestProperty("Accept", "image/*");
                c.setUseCaches(false);
                c.setConnectTimeout(CONNECT_MS);
                c.setReadTimeout(READ_MS);
                c.setInstanceFollowRedirects(false);
                int code = c.getResponseCode();
                if (code != 200) { Log.i(TAG, "no icon at " + url + ": HTTP " + code); return null; }
                try (InputStream in = c.getInputStream()) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 16);
                    byte[] buf = new byte[1 << 14];
                    for (int k; (k = in.read(buf)) > 0; ) {
                        if (out.size() + k > MAX_BYTES) { Log.i(TAG, "icon at " + url + " is larger than " + MAX_BYTES + " bytes"); return null; }
                        out.write(buf, 0, k);
                    }
                    return out.toByteArray();
                }
            } finally { c.disconnect(); }
        } catch (IOException | RuntimeException e) {
            Log.i(TAG, "no icon at " + url + ": " + e);   // offline or the host is down: the tile keeps its letter
            return null;
        }
    }

    /** The picture's middle square, at most EDGE px; null when data is not an image or has too many pixels */
    private static Bitmap square(byte[] data) {
        if (data == null) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0 || (long) o.outWidth * o.outHeight > MAX_PIXELS) return null;
        Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length);
        if (b == null) return null;
        int s = Math.min(b.getWidth(), b.getHeight());
        Bitmap sq = Bitmap.createBitmap(b, (b.getWidth() - s) / 2, (b.getHeight() - s) / 2, s, s);
        return s > EDGE ? Bitmap.createScaledBitmap(sq, EDGE, EDGE, true) : sq;
    }

    private static void save(File f, Bitmap b) {
        File d = f.getParentFile(), tmp = new File(d, f.getName() + ".tmp");
        if (!d.isDirectory() && !d.mkdirs()) { Log.w(TAG, "cannot make " + d); return; }
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            b.compress(Bitmap.CompressFormat.JPEG, 90, o);
        } catch (IOException e) {
            Log.w(TAG, "cannot keep " + f + ": " + e);   // shown this time, fetched again next start
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(f)) tmp.delete();
    }
}
