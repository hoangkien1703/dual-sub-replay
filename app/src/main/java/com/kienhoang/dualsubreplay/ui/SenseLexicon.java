package com.kienhoang.dualsubreplay.ui;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
/** English to Chinese lexical evidence. No network, model, log or original transcript storage. */
public final class SenseLexicon {
    private final ByteBuffer buf;
    private final int count, base;
    private static final Pattern WORD = Pattern.compile("[a-z][a-z-]{2,29}");
    // Conversational markers have literal dictionary senses that often refer to another line.
    private static final Pattern DISCOURSE = Pattern.compile("\\b(?:i\\s+mean|you\\s+know)\\b");
    private static final String STOP =
        " for with and but the are your his her have has had their our was been you that they can could would "
        + "will shall should did does like just where there here how what now some when who then also those which "
        + "this him them these more very all not she very from why get out may one because its into any even "
        + "right only said say says ";
    public SenseLexicon(ByteBuffer b) {
        buf = b.asReadOnlyBuffer().order(ByteOrder.BIG_ENDIAN);
        if (buf.limit() < 8 || buf.getInt(0) != 0x4c583031)
            throw new IllegalArgumentException("header");
        count = buf.getInt(4);
        base = 8 + 12 * count;
        if (count < 1 || count > 1000000 || base >= buf.limit())
            throw new IllegalArgumentException("size");
    }
    private String[] find(String w) {
        long hash = 0xcbf29ce484222325L;
        for (int j = 0; j < w.length(); j++) hash = (hash ^ w.charAt(j)) * 1099511628211L;
        int l = 0, r = count;
        while (l < r) {
            int m = (l + r) >>> 1;
            long k = buf.getLong(8 + 12 * m);
            if (k < hash)
                l = m + 1;
            else
                r = m;
        }
        if (l == count || buf.getLong(8 + 12 * l) != hash)
            return null;
        int a = base + buf.getInt(16 + 12 * l), z = l + 1 < count ? base + buf.getInt(28 + 12 * l) : buf.limit();
        if (a < base || z > buf.limit() || z <= a || z - a > 4096)
            throw new IllegalArgumentException("offset");
        byte[] data = new byte[z - a];
        ByteBuffer b = buf.duplicate();
        b.position(a);
        b.get(data);
        String[] parts = new String(data, StandardCharsets.UTF_8).split(" ");
        return parts[0].equals(w) ? parts : null;
    }
    private static void remember(Map<String, Integer> seen, String s, int i) {
        Integer p = seen.get(s);
        seen.put(s, p == null || p == i ? i : -1);
    }

    private static int place(String[] opts, String[] text, int expected, Map<String, Integer> owner) {
        int pos = -1;
        for (int j = 1; j < opts.length; j++) {
            String m = opts[j];
            if (owner.get(m) != expected)
                continue;
            for (int i = 0; i < text.length; i++)
                if (text[i].contains(m)) {
                    if (pos >= 0 && pos != i)
                        return -1;
                    pos = i;
                }
        }
        return pos;
    }

    /** Count distinct source words whose unambiguous gloss occurs only on a different row. */
    public int displacedWords(String[] english, String[] chinese) {
        if (english.length != chinese.length)
            throw new IllegalArgumentException("Mismatched row counts");
        Map<String, Integer> loc = new HashMap<>(), owner = new HashMap<>();
        Map<String, String[]> dict = new HashMap<>();
        for (int j = 0; j < english.length; j++) {
            Matcher m = WORD.matcher(DISCOURSE.matcher(english[j].toLowerCase(Locale.ROOT)).replaceAll(" "));
            while (m.find()) {
                String w = m.group();
                if (STOP.contains(" " + w + " "))
                    continue;
                String[] d = find(w);
                if (d == null)
                    continue;
                remember(loc, w, j);
                dict.put(w, d);
                for (int i = 1; i < d.length; i++) remember(owner, d[i], j);
            }
        }
        int displaced = 0;
        for (Map.Entry<String, String[]> entry : dict.entrySet()) {
            int expected = loc.get(entry.getKey());
            if (expected < 0)
                continue;
            int actual = place(entry.getValue(), chinese, expected, owner);
            if (actual >= 0 && actual != expected)
                displaced++;
        }
        return displaced;
    }
}
