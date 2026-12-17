package com.kienhoang.dualsubreplay.ui;

import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

/** Only Java 8 and OpenNLP tags already used by the app. Positions are UTF-16 spans. */
public final class SenseBoundaryPlanner {
    static final String TAGS = " ? NOUN PROPN VERB ADJ ADP ADV DET CCONJ SCONJ PRON AUX NUM PART INTJ SYM X ";
    static final String FNS =
        " the a an this that those these all every both each any some my its their his her your our no and or so "
        + "but because when which where while if as since although who whose what whether there how to of for "
        + "from about at on after up into than through before by with out without under over in it i you he she "
        + "they we can do will would have has had is was were are be been not very just really also only like uh "
        + "um well yeah okay ";
    static final String FILL = " um er uh uhm ah hm hmm mm mmhmm eh okay yep yeah you know oh well ";
    static final Pattern ABBR = Pattern.compile(
        "(?i)(?:[a-z]\\.){1,}|(?:mr|mrs|ms|dr|prof|inc|jr|sr|st|gen|no|rep|sen|dept|capt|maj|col|fig)\\.");
    static final Pattern DROP = Pattern.compile("[^\\p{L}\\p{Nd}]");
    static String norm(String s) {
        return DROP.matcher(s.toLowerCase(Locale.ROOT)).replaceAll("");
    }
    static int type(String tag) {
        int n = TAGS.indexOf(" " + tag + " ");
        return n < 0 ? 1 : n + 1;
    }
    static boolean in(String w, String bank) {
        return !w.isEmpty() && bank.contains(" " + w + " ");
    }
    static boolean nominal(String s) {
        return s.equals("NOUN") || s.equals("PROPN") || s.equals("PRON");
    }
    static boolean verb(String s) {
        return s.equals("VERB") || s.equals("AUX");
    }
    static boolean subjectAndCopula(String left, String right) {
        return in(left, " this that these those ") && in(right, " is are was were ");
    }
    static boolean openPreposition(String left) {
        return in(left, " among amongst between amid amidst within without alongside ");
    }
    static final class Node {
        final int index;
        final long t;
        double cost = Double.POSITIVE_INFINITY;
        Node prev;
        Node(int i, long x) {
            index = i;
            t = x;
        }
    }
    public static final class Plan {
        public final int[] cuts, words;
        public final long[] boundaries;
        public final String state;
        Plan(int[] c, int[] w, long[] times, String s) {
            cuts = c;
            words = w;
            boundaries = times;
            state = s;
        }
    }
    public static final class Input {
        final int n, m;
        final String[] s, w, pos;
        final int[] at, offset, punct, shape, common, full;
        final boolean[] base, gram;
        final long start, end;
        final long[] isolatedEnd;
        final long[] t, prev, gap;
        boolean need;
        String fault = "";
        /** The supplied surface and timing arrays are read only. No synthetic words are inserted. */
        public Input(String text, long begin, long finish, String[] word, long[] a, long[] b, int[] tagPos,
            String[] tags, int[][] rules, String[] existing) {
            s = text.split(" ", -1);
            n = s.length;
            m = word.length;
            start = begin;
            end = finish;
            if (n > 320 || m > 1600 || n == 0 || m == 0 || a.length != m || b.length != m
                || tagPos.length != tags.length)
                throw new IllegalArgumentException("input size");
            w = new String[n];
            pos = new String[n];
            Arrays.fill(pos, "?");
            at = new int[n + 1];
            offset = new int[n + 1];
            punct = new int[n];
            shape = new int[n];
            common = new int[n];
            full = new int[n + 1];
            base = new boolean[n + 1];
            gram = new boolean[n + 1];
            t = new long[n + 1];
            prev = new long[n + 1];
            gap = new long[n + 1];
            if (begin < 0 || begin >= finish)
                fault = "time";
            boolean exact = text.replace(" ", "").equals(String.join("", word).replace(" ", ""));
            StringBuilder lhs = new StringBuilder(), rhs = new StringBuilder();
            // A record longer than the listening target cannot be split. A zero-length
            // prefix at the same instant belongs with it, never with a preceding silence.
            isolatedEnd = new long[m];
            for (int j = m - 1; j >= 0; j--) {
                if (b[j] - a[j] > 6000)
                    isolatedEnd[j] = b[j];
                else if (j + 1 < m && a[j] == b[j] && a[j] == a[j + 1])
                    isolatedEnd[j] = isolatedEnd[j + 1];
            }
            int[] chars = new int[m + 1];
            for (int j = 0; j < m; j++) {
                if (a[j] < begin || b[j] > finish || a[j] > b[j] || j > 0 && a[j] < b[j - 1])
                    fault = "malformed";
                rhs.append(exact ? word[j].replace(" ", "") : norm(word[j]));
                chars[j + 1] = rhs.length();
            }
            int j = 0;
            Arrays.fill(offset, -1);
            offset[0] = 0;
            t[0] = begin;
            prev[0] = begin;
            for (int i = 0; i < n; i++) {
                if (s[i].isEmpty()) {
                    fault = "spacing";
                    continue;
                }
                at[i + 1] = at[i] + s[i].length() + 1;
                w[i] = norm(s[i]);
                lhs.append(exact ? s[i] : w[i]);
                int c = lhs.length();
                while (j < m && chars[j] < c) j++;
                if (j < m && chars[j] == c && j > 0 && !w[i].isEmpty() && i + 1 < n) {
                    offset[i + 1] = j;
                    t[i + 1] = a[j];
                    prev[i + 1] = b[j - 1];
                    gap[i + 1] = t[i + 1] - prev[i + 1];
                }
                common[i] = Math.max(0, FNS.indexOf(" " + w[i] + " ") + 1);
                char ch = s[i].charAt(s[i].length() - 1);
                shape[i] = Character.isDigit(s[i].charAt(0)) ? 3
                    : Character.isUpperCase(s[i].charAt(0))  ? 2
                    : w[i].isEmpty()                         ? 4
                                                             : 1;
                punct[i] = ABBR.matcher(s[i]).matches() ? 1
                    : ",;:".indexOf(ch) >= 0          ? 2
                    : ".!?".indexOf(ch) >= 0          ? 3
                    : ch == '-'                         ? 4
                                                        : 0;
            }
            offset[n] = m;
            t[n] = finish;
            prev[n] = b[m - 1];
            if (!lhs.toString().equals(rhs.toString()))
                fault = "mapping";
            if (!fault.isEmpty())
                return;
            for (int i = 1; i < n; i++)
                if (w[i].isEmpty() || w[i - 1].isEmpty()) {
                    if (w[i].isEmpty() && offset[i] >= 0 && offset[i + 1] < 0 && !exact && i + 1 < n
                        && !w[i + 1].isEmpty()) {
                        offset[i + 1] = offset[i];
                        t[i + 1] = t[i];
                        prev[i + 1] = prev[i];
                        gap[i + 1] = gap[i];
                    }
                    if (w[i].isEmpty())
                        offset[i] = -1;
                }
            int p = 0;
            for (int h = 0; h < tags.length; h++) {
                while (p + 1 < n && at[p + 1] <= tagPos[h]) p++;
                if (!"PUNCT".equals(tags[h]) && (pos[p].equals("?") || "PART".equals(pos[p])))
                    pos[p] = tags[h];
            }
            for (int i = 0; i < n; i++) {
                full[i + 1] =
                    full[i] + (in(w[i], FILL) || in(pos[i], " DET ADP AUX PART SCONJ CCONJ PUNCT ") ? 0 : 1);
                for (int[] r : rules)
                    if (r[0] < at[i] && r[1] > at[i])
                        gram[i] = true;
            }
            if (!String.join(" ", existing).equals(text))
                throw new IllegalArgumentException("original");
            int ix = 0;
            for (String q : existing) {
                ix += q.split(" ", -1).length;
                base[ix] = true;
            }
            need = existing.length > 1 || finish - begin > 6000;
        }
        static int fit(long s) {
            return (int) Math.min(30000, Math.max(0, s));
        }
        public int[] features(int i) {
            int[] f = new int[102];
            int k = 0;
            f[k++] = fit(gap[i]);
            f[k++] = fit(t[i] - start);
            f[k++] = fit(end - t[i]);
            f[k++] = fit(end - start);
            f[k++] = n;
            f[k++] = i;
            f[k++] = n - i;
            f[k++] = at[i];
            f[k++] = at[n] - at[i];
            f[k++] = base[i] ? 1 : 0;
            f[k++] = gram[i] ? 1 : 0;
            for (int j = i - 4; j < i + 4; j++) {
                if (j < 0 || j >= n) {
                    k += 8;
                    continue;
                }
                f[k++] = type(pos[j]);
                f[k++] = common[j];
                f[k++] = punct[j];
                f[k++] = shape[j];
                f[k++] = w[j].length();
                f[k++] = w[j].endsWith("ing") ? 1
                    : w[j].endsWith("ed")     ? 2
                    : w[j].endsWith("ly")     ? 3
                    : w[j].endsWith("s")      ? 4
                                              : 0;
                f[k++] = in(w[j], FILL) ? 1 : 0;
                f[k++] = base[j] ? 1 : 0;
            }
            for (int dir : new int[] {-1, 1}) {
                int a = 0, b = 0, c = 0, d = 0, h = 0, r = i;
                for (int j = dir > 0 ? i : i - 1; j >= 0 && j < n; j += dir) {
                    if (a == 0 && verb(pos[j]))
                        a = Math.abs(i - j) + 1;
                    if (b == 0 && nominal(pos[j]))
                        b = Math.abs(i - j) + 1;
                    if (c == 0 && punct[j] > 1)
                        c = Math.abs(i - j) + 1;
                    if (d == 0 && in(pos[j], " CCONJ SCONJ "))
                        d = Math.abs(i - j) + 1;
                    if (h == 0 && base[j] && i != j)
                        h = Math.abs(i - j);
                    if (Math.abs(i - j) <= 3)
                        r = j;
                }
                f[k++] = a;
                f[k++] = b;
                f[k++] = c;
                f[k++] = d;
                f[k++] = h;
                f[k++] = fit(Math.abs(t[i] - t[r]));
                f[k++] = Math.abs(full[i] - full[r]);
            }
            f[k++] = w[i - 1].equals(w[i]) ? 1 : 0;
            f[k++] = pos[i - 1].equals(pos[i]) ? 1 : 0;
            f[k++] = i > 1 && w[i - 2].equals(w[i]) ? 1 : 0;
            f[k++] = fit(t[i + 1] - t[i]);
            f[k++] = fit(t[i] - t[i - 1]);
            f[k++] = full[i];
            f[k++] = full[n] - full[i];
            f[k++] = fit((end - start) / n);
            f[k++] = i * 100 / n;
            f[k++] = i > 1 ? fit(gap[i - 1]) : 0;
            f[k++] = fit(gap[i + 1]);
            f[k++] = i > 1 && i + 1 < n && w[i - 2].equals(w[i]) && w[i - 1].equals(w[i + 1]) ? 1 : 0;
            f[k++] = need ? 1 : 0;
            if (k != f.length)
                throw new IllegalStateException("feature count " + k);
            return f;
        }
        Plan unchanged(String state) {
            return new Plan(new int[] {0, n}, new int[] {0, m}, new long[] {start, end}, state);
        }
        boolean shortSubjectTail(int i, long duration) {
            return i > 0 && i + 2 < n && duration <= 6250 && end - t[i + 1] <= 6000
                && gap[i + 1] < 350 && punct[i] == 0 && subjectAndCopula(w[i], w[i + 1]);
        }
        /** Find the lowest-cost path across actual word starts. Never create new audio boundaries. */
        public Plan plan(Model model) {
            if (!fault.isEmpty())
                return unchanged(fault);
            if (end - start < 900)
                return unchanged("short");
            if (!need)
                return unchanged("ok");
            Node first = new Node(0, start);
            first.cost = 0;
            ArrayList<Node> seen = new ArrayList<>();
            seen.add(first);
            for (int j = 1; j <= n; j++) {
                if (offset[j] < 1)
                    continue;
                double score = 0;
                if (j < n) {
                    score = model.score(features(j));
                    if (punct[j - 1] == 1 && shape[j] == 2)
                        score -= 3;
                    if (punct[j - 1] < 2 && in(pos[j - 1], " DET ADP PART SCONJ CCONJ "))
                        score -= 1.75;
                    if (punct[j - 1] < 2 && (pos[j - 1].equals("ADJ") || pos[j - 1].equals("NUM"))
                        && nominal(pos[j]))
                        score -= 2;
                    if (punct[j - 1] < 2 && pos[j - 1].equals("PROPN") && pos[j].equals("PROPN"))
                        score -= 2;
                    if (punct[j - 1] < 2 && verb(pos[j - 1]) && in(pos[j], " DET PRON ADJ NUM "))
                        score -= 1;
                    if (punct[j - 1] < 2 && nominal(pos[j - 1]) && verb(pos[j]))
                        score += .45;
                    if (gap[j] >= 250)
                        score += .35;
                    String l = w[j - 1], r = w[j];
                    if (punct[j - 1] < 2) {
                        if (gap[j] < 1200 && (openPreposition(l) || subjectAndCopula(l, r)
                            || in(l, " its my your our their ") || pos[j - 1].equals("DET") && nominal(pos[j])))
                            score -= 4.5;
                        // A timed noun from the previous utterance can precede an exclamation.
                        if (j == 1 && pos[0].equals("NOUN") && in(r, " oh wow ah ")
                            && j + 1 < n && in(w[j + 1], " my dear goodness boy man "))
                            score = Math.max(score, 5);
                        if ((s[j - 1].endsWith("'s") || s[j - 1].endsWith("’s") || s[j - 1].endsWith("s'"))
                            && !in(l, " its thats theres whats whos hes shes heres lets ")
                            && !verb(pos[j]))
                            score -= 4.8;
                        if (ABBR.matcher(s[j - 1]).matches() && shape[j] == 2
                            && in(r,
                                " it she he meanwhile his her they we for at in however today the there "
                                + "this that "))
                            score += 7.5;
                        if (shape[j - 1] == 2 && shape[j] == 2 && j > 1 && !in(l, " i im ")
                            && !in(r, " i im ") && nominal(pos[j - 1]))
                            score -= 1.85;
                        if (in(l, " look looks seem seems feel feels sound sounds appears ")
                            && in(r, " like as to "))
                            score -= 4;
                        if (in(l, " into onto ") || verb(pos[j - 1]) && in(r, " into onto "))
                            score -= 2.3;
                        if (in(r, " like that there here too ") && j + 1 < n
                            && in(w[j + 1], " it i they we he she you "))
                            score -= 1.25;
                        if (in(l, " here there too ") && in(r, " it i they we he she you "))
                            score += 1.7;
                        if (in(r, " and or ")) {
                            for (int q = j - 1; q >= Math.max(0, j - 6); q--) {
                                if (punct[q] > 1 || verb(pos[q]))
                                    break;
                                if (in(w[q], " either between both neither "))
                                    score -= 4.5;
                            }
                            if (j + 1 < n && shape[j - 1] == 2 && shape[j + 1] == 2
                                && pos[j - 1].equals("PROPN"))
                                score -= 1.5;
                        }
                        if (j >= 2 && verb(pos[j]) && nominal(pos[j - 1])
                            && in(w[j - 2],
                                " that whose which whether if as where since how once unless what when "
                                + "after before "))
                            score -= 2.6;
                        if (j + 1 < n && pos[j].equals("ADV") && verb(pos[j + 1]) && nominal(pos[j - 1])
                            && j > 1 && in(w[j - 2], " many some each most few "))
                            score -= 2.5;
                        if (j >= 3
                            && in(w[j - 3],
                                " gave gives give giving send sends sent offer offers offered show shows "
                                + "showed ")
                            && nominal(pos[j - 1]) && pos[j].equals("DET"))
                            score -= 3.5;
                    }
                    if (punct[j - 1] == 2 && pos[j - 1].equals("ADJ")
                        && (pos[j].equals("ADJ") || nominal(pos[j])))
                        score -= 1.8;
                    score -= .34;
                    if (punct[j - 1] < 2) {
                        if (w[j].equals("on")
                            && in(w[j - 1],
                                " based depend depends depending rely relies relying concentrate focus "
                                + "focused working "))
                            score -= 3.0;
                        if (pos[j - 1].equals("AUX") && verb(pos[j]))
                            score -= 2.2;
                        if (w[j].equals("of")
                            && in(w[j - 1],
                                " lot lots some kind millions hundreds half all many group number part "
                                + "majority series one two three four "))
                            score -= 2.0;
                        if (w[j].equals("and") && j + 1 < n && pos[j - 1].equals("ADJ")
                            && pos[j + 1].equals("ADJ") && j + 2 < n && nominal(pos[j + 2]))
                            score -= 2;
                        if (w[j].equals("than")
                            && in(w[j - 1], " more fewer less other rather better larger greater "))
                            score -= 2;
                        if (pos[j - 1].equals("NUM")
                            || in(w[j - 1],
                                " just very how too between either such each both last every much more "
                                + "most "))
                            score -= 1.25;
                        if (j > 1 && in(pos[j - 2], " VERB SCONJ CCONJ ADP ")
                            && in(pos[j - 1], " PRON AUX DET "))
                            score -= 1.5;
                        if (w[j].equals("to") && j + 1 < n && pos[j + 1].equals("VERB")
                            && !verb(pos[j - 1]))
                            score += .28;
                        if (j > 1 && w[j - 1].equals("to") && pos[j].equals("VERB"))
                            score -= 1.7;
                    }
                }
                // The next start after a long uncaptioned gap is not the end of this replay.
                boolean silent = gap[j] > 6000;
                long[] opts = j == n || gap[j] < 75 || silent
                    ? new long[] {t[j]}
                    : new long[] {t[j], Math.max(prev[j], t[j] - Math.min(450, gap[j]))};
                int lim = seen.size();
                for (long tm : opts) {
                    Node next = new Node(j, tm);
                    for (int l = lim - 1; l >= 0; l--) {
                        Node last = seen.get(l);
                        int i = last.index;
                        long finish = silent ? prev[j] : tm;
                        long ms = finish - last.t;
                        if (ms < 900 || offset[j] <= offset[i] || i == 0 && j == n)
                            continue;
                        if (ms > 6000 && (isolatedEnd[offset[i]] != finish || last.t != t[i])
                            && !(j == n && shortSubjectTail(i, ms)))
                            continue;
                        double loss = .075 * Math.abs(ms - 3500) / 1000. + .55 * Math.max(0, 1600 - ms) / 1000.
                            + .32 * Math.max(0, ms - 5000) / 1000.;
                        if (j - i == 1)
                            loss += 1.1;
                        if (full[j] - full[i] == 0)
                            loss += 2.0;
                        if (ms < 2250)
                            loss += .92 * (2250 - ms) / 1000.;
                        if (j - i <= 3 && n > 9 && punct[j - 1] < 2)
                            loss += .68;
                        if (j - i < 5
                            && in(w[j - 1],
                                " something thing area case time people place way what when it there they he "
                                + "she we you "))
                            loss += .48;
                        if (j - i < 5 && in(w[i], " in to at of on by for from after before into as with ")
                            && nominal(pos[j - 1]) && j < n && verb(pos[j]))
                            loss += 1.2;
                        if (j - i >= 2) {
                            if (in(w[i], " or and ") && punct[i - 1 < 0 ? 0 : i - 1] == 2 && i + 1 < j - 1
                                && punct[i + 1] == 2)
                                loss += 2;
                            int m = -1;
                            if (i > 0 && punct[i - 1] < 2 && nominal(pos[i - 1])
                                && (pos[i].equals("ADP")
                                    || in(w[i],
                                        " known called located involving including using made based built "
                                        + "written "))) {
                                for (int a = i + 1; a < j; a++)
                                    if (punct[a - 1] > 1)
                                        break;
                                    else if (verb(pos[a]) && !w[a].endsWith("ing") && !w[a].endsWith("ed")) {
                                        m = a;
                                        break;
                                    }
                                if (m > i + 1 && j - m <= 4)
                                    loss += 1.85;
                            }
                            if (j < n && in(pos[j - 1], " NOUN PROPN ") && j - i >= 3 && verb(pos[j])
                                && in(w[i],
                                    " of to for with by in on about around after over at near from during "
                                    + "throughout "))
                                loss -= .45;
                        }
                        double cost = last.cost + loss - score + (t[j] - tm) * .00035;
                        if (cost < next.cost) {
                            next.prev = last;
                            next.cost = cost;
                        }
                    }
                    if (next.prev != null)
                        seen.add(next);
                }
            }
            Node last = seen.get(seen.size() - 1);
            if (last.index != n)
                return unchanged(end - start <= 6000 ? "noSplit" : "unresolved");
            int size = 0;
            for (Node x = last; x != null; x = x.prev) size++;
            int[] cut = new int[size], words = new int[size];
            long[] time = new long[size];
            for (Node x = last; x != null; x = x.prev) {
                cut[--size] = x.index;
                words[size] = offset[x.index];
                time[size] = x.t;
            }
            return new Plan(cut, words, time, "ok");
        }
    }
    public static final class Model {
        final int[] node, feature, left, right;
        final double[] threshold, value;
        final double bias;
        public Model(InputStream in) throws IOException {
            DataInputStream d = new DataInputStream(new BufferedInputStream(in));
            if (d.readInt() != 0x53504731)
                throw new IOException("model");
            bias = d.readDouble();
            int trees = d.readInt(), n = d.readInt();
            if (trees < 1 || trees > 1024 || n < 1 || n > 100000)
                throw new IOException("size");
            node = new int[trees];
            feature = new int[n];
            left = new int[n];
            right = new int[n];
            threshold = new double[n];
            value = new double[n];
            for (int i = 0; i < trees; i++) node[i] = d.readInt();
            for (int i = 0; i < n; i++) {
                feature[i] = d.readInt();
                threshold[i] = d.readDouble();
                value[i] = d.readDouble();
                left[i] = d.readInt();
                right[i] = d.readInt();
                if (feature[i] >= 102 || feature[i] < -1
                    || feature[i] >= 0 && (left[i] <= i || right[i] <= i || left[i] >= n || right[i] >= n))
                    throw new IOException("node");
            }
            if (d.read() != -1)
                throw new IOException("trailing");
        }
        double score(int[] x) {
            double y = bias;
            for (int j : node) {
                while (feature[j] >= 0) j = x[feature[j]] <= threshold[j] ? left[j] : right[j];
                y += value[j];
            }
            return y;
        }
    }
}
