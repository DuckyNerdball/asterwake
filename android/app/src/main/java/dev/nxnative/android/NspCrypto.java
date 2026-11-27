package dev.nxnative.android;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Random-access NCA3 section reader for one import. Positions are absolute within the NSP. */
final class NspCrypto extends Nup.Source {
    static final int MAX_KEY_FILE_SIZE = 1024 * 1024;
    private static final Pattern DERIVED = Pattern.compile("titlekek_[0-9a-f]{2}|key_area_key_(application|ocean|system)_[0-9a-f]{2}");
    private static final String[] AREAS = {"application", "ocean", "system"};
    private final Map<String, byte[]> keys;
    private final Map<String, byte[]> tickets = new HashMap<>();
    private final TreeMap<Long, Section> sections = new TreeMap<>();

    private static final class Section {
        final long nca, end;
        final byte[] key, iv;

        Section(long nca, long end, byte[] key, byte[] iv) {
            this.nca = nca;
            this.end = end;
            this.key = key;
            this.iv = iv;
        }
    }

    NspCrypto(Nup.Source source, InputStream input) throws IOException {
        super(source.ch, source.size, source.key, null);
        keys = input == null ? new HashMap<>() : readKeys(input);
    }

    static void validateKeys(InputStream input) throws IOException {
        Map<String, byte[]> keys = readKeys(input);
        boolean hasHeader = keys.containsKey("header_key");
        clearKeys(keys);
        if (!hasHeader) throw new IOException("The key file is missing header_key");
    }

    private static Map<String, byte[]> readKeys(InputStream input) throws IOException {
        Map<String, byte[]> keys = new HashMap<>();
        BufferedInputStream in = new BufferedInputStream(input);
        byte[] line = new byte[8192];
        try {
            int length = 0, total = 0;
            for (int c; (c = in.read()) >= 0;) {
                if (++total > MAX_KEY_FILE_SIZE) throw new IOException("The key file exceeds 1 MiB");
                if (c == '\n') {
                    parseKey(keys, line, length);
                    length = 0;
                } else {
                    if (length == line.length) throw new IOException("A key-file line is too long");
                    line[length++] = (byte)c;
                }
            }
            parseKey(keys, line, length);
            return keys;
        } catch (IOException e) {
            clearKeys(keys);
            throw e;
        } finally {
            Arrays.fill(line, (byte)0);
        }
    }

    private static void parseKey(Map<String, byte[]> keys, byte[] line, int length) throws IOException {
        int start = 0, equal = -1;
        for (int i = 0; i < length; i++) {
            if (line[i] == '#' || line[i] == ';') { length = i; break; }
            if (line[i] == '=' && equal < 0) equal = i;
        }
        if (equal < 0) return;
        while (start < equal && line[start] <= ' ') start++;
        String name = new String(line, start, equal - start, StandardCharsets.US_ASCII).trim().toLowerCase(Locale.ROOT);
        boolean header = name.equals("header_key");
        if (!header && !DERIVED.matcher(name).matches()) return;
        int value = equal + 1;
        while (value < length && line[value] <= ' ') value++;
        while (length > value && line[length - 1] <= ' ') length--;
        int bytes = header ? 32 : 16;
        if (length - value != 2 * bytes) throw new IOException("Invalid length for " + name);
        byte[] key = new byte[bytes];
        for (int i = 0; i < bytes; i++) {
            int a = Character.digit(line[value++], 16), b = Character.digit(line[value++], 16);
            if ((a | b) < 0) {
                Arrays.fill(key, (byte)0);
                throw new IOException("Invalid hexadecimal key for " + name);
            }
            key[i] = (byte)(a * 16 + b);
        }
        byte[] old = keys.put(name, key);
        if (old != null) Arrays.fill(old, (byte)0);
    }

    private byte[] required(String name) throws IOException {
        byte[] value = keys.get(name);
        if (value == null) throw new IOException("The key file is missing " + name);
        return value;
    }

    private static String rightsId(byte[] bytes, int pos) {
        char[] hex = "0123456789abcdef".toCharArray();
        char[] result = new char[32];
        for (int i = 0; i < 16; i++) {
            int v = bytes[pos + i] & 255;
            result[2 * i] = hex[v >>> 4];
            result[2 * i + 1] = hex[v & 15];
        }
        return new String(result);
    }

    void ticket(long offset, long length) throws IOException {
        if (offset < 0 || length < 4 || offset > size - length) throw new IOException("Invalid ticket range");
        byte[] sig = new byte[4];
        super.read(offset, sig, 0, sig.length);
        int type = ByteBuffer.wrap(sig).order(ByteOrder.LITTLE_ENDIAN).getInt();
        int body;
        switch (type) {
            case 0x10000: case 0x10003: body = 0x240; break;
            case 0x10001: case 0x10004: body = 0x140; break;
            case 0x10002: case 0x10005: body = 0x80; break;
            case 0x10006: body = 0x40; break;
            default: throw new IOException("Unsupported ticket signature format");
        }
        byte[] data = new byte[0x180];
        if (length < body + data.length) throw new IOException("Truncated ticket");
        try {
            super.read(offset + body, data, 0, data.length);
            if (data[0x141] != 0) throw new IOException("Only common title-key tickets are supported");
            String id = rightsId(data, 0x160);
            byte[] value = Arrays.copyOfRange(data, 0x40, 0x50);
            byte[] old = tickets.put(id, value);
            if (old != null) {
                boolean matches = Arrays.equals(old, value);
                Arrays.fill(old, (byte)0);
                if (!matches) throw new IOException("Conflicting tickets for the same rights ID");
            }
        } finally {
            Arrays.fill(data, (byte)0);
        }
    }

    private static Cipher ecb(byte[] key, int offset, int mode) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/ECB/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, offset, 16, "AES"));
        return cipher;
    }

    private static boolean nca3(byte[] h) {
        return h[0x200] == 'N' && h[0x201] == 'C' && h[0x202] == 'A' && h[0x203] == '3';
    }

    byte[] header(long offset) throws IOException {
        byte[] h = new byte[0xc00];
        super.read(offset, h, 0, h.length);
        if (nca3(h)) return h;
        byte[] key = required("header_key");
        try {
            Cipher data = ecb(key, 0, Cipher.DECRYPT_MODE);
            Cipher tweaks = ecb(key, 16, Cipher.ENCRYPT_MODE);
            // Six 512-byte XTS data units. NCA encodes the sector number in big-endian order.
            for (int s = 0; s < 6; s++) {
                byte[] unit = new byte[16];
                unit[15] = (byte)s;
                byte[] tweak = tweaks.doFinal(unit);
                for (int p = s * 512; p < (s + 1) * 512; p += 16) {
                    for (int i = 0; i < 16; i++) h[p+i] ^= tweak[i];
                    data.doFinal(h, p, 16, h, p);
                    int carry = 0;
                    for (int i = 0; i < 16; i++) {
                        h[p+i] ^= tweak[i];
                        int doubled = ((tweak[i] & 255) << 1) | carry;
                        tweak[i] = (byte)doubled;
                        carry = doubled >>> 8;
                    }
                    if (carry != 0) tweak[0] ^= (byte)0x87;
                }
                Arrays.fill(tweak, (byte)0);
            }
        } catch (GeneralSecurityException e) {
            throw new IOException("Could not decrypt NCA header", e);
        }
        if (!nca3(h)) throw new IOException("Incorrect header_key or unsupported NCA format (expected NCA3)");
        return h;
    }

    private static boolean nonzero(byte[] b, int off, int n) {
        for (int i = 0; i < n; i++) if (b[off + i] != 0) return true;
        return false;
    }

    private byte[] sectionKey(byte[] h) throws IOException, GeneralSecurityException {
        int generation = Math.max(h[0x206] & 255, h[0x220] & 255);
        String revision = String.format(Locale.ROOT, "%02x", Math.max(0, generation - 1));
        if (nonzero(h, 0x230, 16)) {
            byte[] wrapped = tickets.get(rightsId(h, 0x230));
            if (wrapped == null) throw new IOException("No common ticket matches the NCA rights ID");
            return ecb(required("titlekek_" + revision), 0, Cipher.DECRYPT_MODE).doFinal(wrapped);
        }
        int area = h[0x207] & 255;
        if (area >= AREAS.length) throw new IOException("Unsupported NCA key area");
        byte[] key = required("key_area_key_" + AREAS[area] + "_" + revision);
        return ecb(key, 0, Cipher.DECRYPT_MODE).doFinal(h, 0x320, 16);
    }

    void section(byte[] header, int fs, long nca, long offset, long span, String name) throws IOException {
        if (offset < nca || nca < 0 || span <= 0 || offset > size - span) throw new IOException("Invalid NCA section range");
        if (nonzero(header, fs + 0x170, 2)) throw new IOException("Sparse NCA sections are unsupported: " + name);
        if (nonzero(header, fs + 0x180, 8)) throw new IOException("Compressed NCA sections are unsupported: " + name);
        if (nonzero(header, fs + 0x108, 8) || nonzero(header, fs + 0x128, 8))
            throw new IOException("BKTR patch sections are unsupported: " + name);
        int mode = header[fs + 4] & 255;
        if (mode != 1 && mode != 3) throw new IOException("Unsupported NCA section encryption " + mode + ": " + name);
        Map.Entry<Long, Section> previous = sections.floorEntry(offset);
        Long next = sections.ceilingKey(offset);
        if ((previous != null && previous.getValue().end > offset) || (next != null && next < offset + span))
            throw new IOException("Overlapping NCA sections");
        byte[] iv = new byte[16];
        for (int i = 0; i < 8; i++) iv[i] = header[fs + 0x147 - i];
        try {
            sections.put(offset, new Section(nca, offset + span, mode == 3 ? sectionKey(header) : null, iv));
        } catch (GeneralSecurityException e) {
            throw new IOException("Could not decrypt NCA section key", e);
        }
    }

    @Override void read(long pos, byte[] b, int off, int n) throws IOException {
        if (pos < 0 || n < 0 || pos > size - n) throw new IOException("Invalid NSP read range");
        if (n == 0) return;
        Map.Entry<Long, Section> entry = sections.floorEntry(pos);
        Section s = entry == null ? null : entry.getValue();
        if (s == null || pos >= s.end) {
            Long next = sections.ceilingKey(pos);
            if (next != null && next < pos + n) throw new IOException("Read crosses an NCA section boundary");
            super.read(pos, b, off, n);
            return;
        }
        if (pos + n > s.end) throw new IOException("Read crosses an NCA section boundary");
        super.read(pos, b, off, n);
        if (s.key == null) return;
        long relative = pos - s.nca;
        byte[] iv = s.iv.clone();
        long counter = relative >>> 4;
        int skip = (int)(relative & 15);
        try {
            if (skip != 0) {
                // ECB encrypts the counter to produce the keystream for the partial first block.
                ByteBuffer.wrap(iv).putLong(8, counter++);
                byte[] stream = ecb(s.key, 0, Cipher.ENCRYPT_MODE).doFinal(iv);
                int first = Math.min(16 - skip, n);
                for (int i = 0; i < first; i++) b[off + i] ^= stream[skip + i];
                Arrays.fill(stream, (byte)0);
                n -= first;
                off += first;
            }
            if (n > 0) {
                ByteBuffer.wrap(iv).putLong(8, counter);
                Cipher ctr = Cipher.getInstance("AES/CTR/NoPadding");
                ctr.init(Cipher.DECRYPT_MODE, new SecretKeySpec(s.key, "AES"), new IvParameterSpec(iv));
                ctr.doFinal(b, off, n, b, off);
            }
        } catch (GeneralSecurityException e) {
            throw new IOException("Could not decrypt NCA section", e);
        }
    }

    private static void clearKeys(Map<String, byte[]> keys) {
        for (byte[] value : keys.values()) Arrays.fill(value, (byte)0);
        keys.clear();
    }

    private void clear() {
        clearKeys(keys);
        for (byte[] value : tickets.values()) Arrays.fill(value, (byte)0);
        for (Section s : sections.values()) if (s.key != null) Arrays.fill(s.key, (byte)0);
        tickets.clear();
        sections.clear();
    }

    @Override public void close() { clear(); } // Underlying source remains owned by the importer.
}
