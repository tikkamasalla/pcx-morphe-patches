package app.pcx.rev;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/**
 * The star index of the ChickAdvisor mirror, shipped inside the app (assets/pcxrev/chick-index.bin, gzip text; built by tools/ChickIndexBuild.java):
 * one entry per mirrored product with its name, average (tenths), review count and slug (left out when it is the name's own slug). Entries are
 * found by the first three identity words of their name (the brand comes first on ChickAdvisor), and a product of ours is matched against those
 * entries with RevMatch.loose, so tile stars and the product-page row need no network. Loaded once, lazily, on a low-priority thread after the app
 * has started drawing (never on the main thread); until it is loaded nothing here answers and the callers behave as if the source were paused.
 * Memory: the name bytes stay as they are (decoded only for the few entries a match looks at), plus one int offset per entry and the word index.
 */
final class RevIndex {
    private RevIndex() {}

    private static final String TAG = "PCXREV";
    static final String ASSET = "pcxrev/chick-index.bin";
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int[] NONE = new int[0];
    /** At most this many pre-filtered candidates go through RevMatch.loose (best word overlap first). */
    private static final int MAX_LOOSE = 80;

    static final class Hit {
        String slug, name;
        double avg;
        int count;
        double rank;
    }

    // ---- the loaded index ----
    private byte[] data;
    private int[] off;
    private HashMap<String, int[]> words;
    /** Words that mostly start the names they occur in: brands (see ChickIndexBuild). */
    private java.util.HashSet<String> brands;
    private int n;
    private int postings;
    private static volatile RevIndex inst;
    private static volatile boolean started;
    /** Milliseconds the load took (log, report). */
    static volatile long loadMs = -1;
    private static final ConcurrentHashMap<String, Object> MEMO = new ConcurrentHashMap<>();
    private static final Object MISS = new Object();

    static boolean ready() {
        return inst != null;
    }

    /** Starts the background load once (the first tile or product page that needs it calls this; the app is drawing by then). */
    static void ensure() {
        if (started) return;
        synchronized (RevIndex.class) {
            if (started) return;
            started = true;
        }
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                long t0 = SystemClock.elapsedRealtime();
                try {
                    Context c = RevStore.ctx();
                    if (c == null) {
                        started = false;
                        return;
                    }
                    RevIndex x = parse(c.getAssets().open(ASSET));
                    inst = x;
                    loadMs = SystemClock.elapsedRealtime() - t0;
                    Log.d(TAG, "index loaded " + x.n + " entries, " + x.words.size() + " words in " + loadMs + " ms, about " + x.memory() / 1024 + " KB (names " + x.data.length / 1024 + " KB)");
                    PcxRev.indexReady();
                } catch (Throwable e) {
                    Log.w(TAG, "index load failed: " + e);
                }
            }
        }, "pcx-rev-index");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** Header line "PCXIDX1 n k datalen", then n entry lines "name TAB slug-or-empty TAB avg*10 TAB count", then k lines "word TAB id;id;id". */
    static RevIndex parse(InputStream raw) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw, 32768), 32768));
        try {
            String head = line(in);
            String[] h = head.split("\t");
            if (h.length < 4 || !h[0].equals("PCXIDX1")) throw new IOException("bad index header");
            RevIndex x = new RevIndex();
            x.n = Integer.parseInt(h[1]);
            int k = Integer.parseInt(h[2]);
            x.data = new byte[Integer.parseInt(h[3])];
            in.readFully(x.data);
            x.off = new int[x.n + 1];
            int e = 0;
            x.off[0] = 0;
            for (int i = 0; i < x.data.length && e < x.n; i++) if (x.data[i] == '\n') x.off[++e] = i + 1;
            if (e != x.n) throw new IOException("index entries " + e + " of " + x.n);
            x.words = new HashMap<>(k * 2);
            x.brands = new java.util.HashSet<>();
            BufferedReader br = new BufferedReader(new InputStreamReader(in, UTF8), 32768);
            String l;
            while ((l = br.readLine()) != null) {
                int t = l.indexOf('\t');
                if (t <= 0) continue;
                int end = l.indexOf('	', t + 1);
                if (end < 0) end = l.length();
                else x.brands.add(l.substring(0, t));
                int cnt = 1;
                for (int i = t + 1; i < end; i++) if (l.charAt(i) == ';') cnt++;
                int[] ids = new int[cnt];
                int v = 0, j = 0;
                for (int i = t + 1; i <= end; i++) {
                    char ch = i < end ? l.charAt(i) : ';';
                    if (ch == ';') {
                        ids[j++] = v;
                        v = 0;
                    } else {
                        v = v * 10 + (ch - '0');
                    }
                }
                x.postings += ids.length;
                x.words.put(l.substring(0, t), ids);
            }
            return x;
        } finally {
            in.close();
        }
    }

    private static String line(DataInputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int b;
        while ((b = in.read()) >= 0 && b != '\n') sb.append((char) b);
        return sb.toString();
    }

    // ---- matching ----

    /** The best mirrored product for ours (RevMatch.loose rules), or null: no match, or the index is not loaded yet. Memoised per product. */
    static Hit match(RevMatch.Prod p) {
        RevIndex x = inst;
        if (x == null || p == null || p.brand.trim().isEmpty()) return null;
        String key = p.code + "|" + p.variant + "|" + p.brand + "|" + p.name;
        Object m = MEMO.get(key);
        if (m != null) return m == MISS ? null : (Hit) m;
        long t0 = SystemClock.elapsedRealtime();
        Hit h = x.find(p);
        Log.d(TAG, "index " + p.code + " [" + p.brand + " | " + p.name + "] -> " + (h == null ? "none" : h.name + " " + h.avg + " (" + h.count + ") " + h.slug) + " in " + (SystemClock.elapsedRealtime() - t0) + " ms");
        if (MEMO.size() > 3000) MEMO.clear();
        MEMO.put(key, h == null ? MISS : h);
        return h;
    }

    private static boolean has(List<String> hay, String t) {
        for (String s : hay) if (RevMatch.same(s, t)) return true;
        return false;
    }

    private Hit find(RevMatch.Prod p) {
        List<String> brand = RevMatch.tokens(p.brand, true);
        List<String> all = RevMatch.tokens(p.name, true);
        ArrayList<String> core = new ArrayList<>();
        for (String t : RevMatch.tokens(p.name, false)) if (!has(brand, t)) core.add(t);
        // candidates: the smallest list of a brand word (every brand word must be in the name), plus the entries that start like our title (OREO filed as "Christie OREO")
        int[] a = brand.isEmpty() ? NONE : null;
        for (String b : brand) {
            int[] l = words.get(b);
            if (l == null) {
                a = NONE;
                break;
            }
            if (a == null || l.length < a.length) a = l;
        }
        // (a name stands in for a brand it does not spell out only when its first word is a brand word: the list of a plain first word such as "milk" is never looked at)
        int[] f = all.isEmpty() || !brands.contains(all.get(0)) ? NONE : words.get(all.get(0));
        if (f == null) f = NONE;
        if (a == null) a = NONE;
        int need = core.size() >= 3 ? core.size() - 2 : core.size() >= 2 ? 1 : 0;
        String[] needles = new String[core.size()];
        for (int i = 0; i < needles.length; i++) {
            String t = core.get(i);
            needles[i] = t.length() > 4 ? t.substring(0, t.length() - 1) : t;
        }
        // pre-filter on the lower-cased name (a few substring tests per entry), then keep the best-overlapping ones for the exact rules
        int[] pick = new int[MAX_LOOSE];
        int[] pickHits = new int[MAX_LOOSE];
        int np = 0;
        int last = -1;
        for (int pass = 0; pass < 2; pass++) {
            int[] src = pass == 0 ? a : f;
            for (int id : src) {
                if (pass == 1 && has(id, a)) continue;
                String nm = fast(name(id));
                int hits = 0;
                for (String nd : needles) if (nm.contains(nd)) hits++;
                if (hits < need) continue;
                if (np < MAX_LOOSE) {
                    pick[np] = id;
                    pickHits[np++] = hits;
                } else {
                    int worst = 0;
                    for (int i = 1; i < np; i++) if (pickHits[i] < pickHits[worst]) worst = i;
                    if (hits > pickHits[worst]) {
                        pick[worst] = id;
                        pickHits[worst] = hits;
                    }
                }
            }
        }
        Hit best = null;
        RevMatch.Cand c = new RevMatch.Cand();
        for (int i = 0; i < np; i++) {
            int id = pick[i];
            c.name = name(id);
            c.brand = "";
            if (!RevMatch.loose(p, c)) continue;
            // a name that does not spell out our brand stands in for it only when its first word is itself a brand (OREO, Cheerios), not a plain word
            // ("Pizza Buns"); the old brand listing had that check built in (the first word had to be a brand page)
            List<String> ct = RevMatch.tokens(c.name, true);
            boolean full = true;
            for (String b : brand) if (!has(ct, b)) full = false;
            if (!full && (ct.isEmpty() || !brands.contains(ct.get(0)))) continue;
            int count = count(id);
            if (best == null || c.rank > best.rank + 1e-9 || (Math.abs(c.rank - best.rank) <= 1e-9 && count > best.count)) {
                if (best == null) best = new Hit();
                best.rank = c.rank;
                best.name = c.name;
                best.count = count;
                best.avg = avg(id);
                best.slug = slug(id);
            }
        }
        return best;
    }

    private static boolean has(int id, int[] sorted) {
        int lo = 0, hi = sorted.length - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (sorted[mid] < id) lo = mid + 1;
            else if (sorted[mid] > id) hi = mid - 1;
            else return true;
        }
        return false;
    }

    private static String fast(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) > 127) return RevMatch.fold(s);
        return s.toLowerCase(Locale.ROOT).replace("'", "");
    }

    // ---- entry fields (decoded on demand) ----

    private int tab(int id, int k) {
        int p = off[id];
        for (int i = 0; i < k; i++) {
            while (data[p] != '\t') p++;
            p++;
        }
        return p;
    }

    String name(int id) {
        int s = off[id], e = s;
        while (data[e] != '\t') e++;
        return new String(data, s, e - s, UTF8);
    }

    String slug(int id) {
        int s = tab(id, 1), e = s;
        while (data[e] != '\t') e++;
        return e == s ? slugify(name(id)) : new String(data, s, e - s, UTF8);
    }

    double avg(int id) {
        int s = tab(id, 2), v = 0;
        while (data[s] != '\t') v = v * 10 + (data[s++] - '0');
        return v / 10.0;
    }

    int count(int id) {
        int s = tab(id, 3), v = 0;
        while (s < data.length && data[s] != '\n') v = v * 10 + (data[s++] - '0');
        return v;
    }

    /** The slug ChickAdvisor gives a plain name (accents and apostrophes dropped, other symbols become one dash). */
    static String slugify(String name) {
        String s = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replace("'", "").replace("’", "");
        return s.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
    }

    /** Rough heap use in bytes: name bytes, entry offsets, word lists, and about 60 bytes per word for its key and map entry. */
    long memory() {
        return data.length + 4L * off.length + 4L * postings + 60L * words.size() + 40L * brands.size();
    }

    /** Test hook: number of entries. */
    int size() {
        return n;
    }

    /** Test hook: the entry text of an id. */
    String describe(int id) {
        return name(id) + " | " + slug(id) + " | " + avg(id) + " (" + count(id) + ")";
    }

    /** Test hook (desktop harness): a loaded index not tied to the app's asset. */
    static void use(RevIndex x) {
        inst = x;
        started = true;
    }
}
