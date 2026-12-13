package app.pcx.rev;

import android.util.Log;
import java.lang.reflect.Constructor;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ProductTileDetails constructor hooks (search, category and carousel tiles): tileKey sees the product, tileRatings may replace the tile's
 * ratings, tileTitle adds the Zero / Diet suffix.
 *
 * A tile gets outside ratings only when PC shows none of its own AND the cache holds a confident result with at least one outside review; it
 * is filled into the app's own Ratings (average + count, no display text), so the app draws its normal stars and "(207)". PC's own numbers
 * are never touched, and ours are marked (answered_questions = MARK, a field no screen reads) so copy() and a JSON round trip that hand them
 * back to the constructor are passed through and never taken for PC's.
 */
final class RevTiles {
    private RevTiles() {}

    static final int MARK = -7;
    /** PC's own tile ratings seen since the app started (product code -> {average, count}), for the product page's combined rating. */
    static final ConcurrentHashMap<String, double[]> PC = new ConcurrentHashMap<>();
    private static final ThreadLocal<RevMatch.Prod> TILE = new ThreadLocal<>();
    private static Constructor<?> ctor;

    static void key(String productId, String brand, String title, String size) {
        RevMatch.Prod p = new RevMatch.Prod();
        // the app's loading placeholders (ids xyz1, xyz2 ... with a made-up title) are not products
        p.code = productId != null && productId.startsWith("xyz") ? null : productId;
        p.brand = brand == null ? "" : brand;
        p.name = title == null ? "" : title;
        p.size = size == null ? "" : size;
        int v = RevMatch.variantOf(p.name);
        p.variant = v != RevMatch.REG ? v : RevStore.zero(productId);
        TILE.set(p);
    }

    static Object ratings(Object r) {
        RevMatch.Prod p = TILE.get();
        if (p == null || p.code == null || p.code.isEmpty()) return r;
        try {
            if (r != null) {
                String s = r.toString();
                if (num(s, "answeredQuestions=") == MARK) return r;
                double avg = num(s, "averageRating=");
                double rc = num(s, "ratingCount="), rv = num(s, "reviewCount=");
                if (avg > 0 && (rc > 0 || rv > 0)) {
                    PC.put(p.code, new double[] {avg, rc > 0 ? rc : rv});
                    Log.d("PCXREV", "tilepc " + p.code + " " + avg + " (" + (int) (rc > 0 ? rc : rv) + ")");
                    return r;
                }
            }
            if (!PcxRev.on()) return r;
            RevIndex.ensure();
            RevResult c = RevStore.get(p.code);
            RevPrefetch.offer(p, c != null && !RevLookup.refillable(c));
            // the star index answers at once; the cache only adds the slower sources' numbers
            c = RevLookup.withIndex(c, p);
            if (RevLookup.usable(c)) {
                Log.d("PCXREV", "tilestars " + p.code + " " + c.avg + " (" + c.count + ")");
                return build(c, r);
            }
            Log.d("PCXREV", "tilenone " + p.code + (c == null ? " nocache" : c.none ? " cachednone" : " few"));
        } catch (Throwable ignored) {
        }
        return r;
    }

    /** The tile's Ratings with the outside average and count (the app's own class, built by reflection); the original on any failure. */
    private static Object build(RevResult c, Object orig) {
        try {
            if (ctor == null) {
                Class<?> k = Class.forName("com.loblaw.sdui.sdk.uicomponent.data.ProductTileDetails$Ratings");
                ctor = k.getConstructor(Float.class, Integer.class, Integer.class, Integer.class, String.class);
            }
            Integer n = Integer.valueOf(c.count);
            return ctor.newInstance(Float.valueOf((float) c.avg), n, n, Integer.valueOf(MARK), null);
        } catch (Throwable t) {
            return orig;
        }
    }

    static String title(String title) {
        RevMatch.Prod p = TILE.get();
        TILE.remove();
        try {
            if (p == null || p.code == null || title == null || !PcxRev.zeroOn()) return title;
            int k = RevStore.zero(p.code);
            if (k == RevMatch.REG || RevMatch.variantOf(title) != RevMatch.REG) return title;
            return title + " · " + PcxRev.label(k);
        } catch (Throwable e) {
            return title;
        }
    }

    /** The number after key= in a Kotlin data class toString, or 0 (also for "null"). */
    private static double num(String s, String key) {
        int i = s.indexOf(key);
        if (i < 0) return 0;
        i += key.length();
        int j = i;
        while (j < s.length() && (Character.isDigit(s.charAt(j)) || s.charAt(j) == '.' || (j == i && s.charAt(j) == '-'))) j++;
        try {
            return j > i ? Double.parseDouble(s.substring(i, j)) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
