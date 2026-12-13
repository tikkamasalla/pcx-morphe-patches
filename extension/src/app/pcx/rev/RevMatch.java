package app.pcx.rev;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Product matching: PC Express product (brand, name) against the candidates of an outside source. Pure Java, no Android types.
 * Rule (owner, looser since v7b): the brand must match; then the core product words (flavour plus product noun) must overlap well; zero /
 * diet / sugar-free against regular, cooked against uncooked, soda against sparkling water against pop, size, pack and count are ignored.
 */
final class RevMatch {
    private RevMatch() {}

    static final int REG = 0, ZERO = 1, DIET = 2, SUGARFREE = 3;
    /** Weighted overlap (0.65 recall of PC name tokens + 0.35 precision) needed to accept a candidate. */
    static final double ACCEPT = 0.70;
    /** Share of the PC name tokens (brand, generic words and size removed) that the candidate must contain. */
    static final double MIN_RECALL = 0.60;
    /** At or above this a name match is taken. */
    static final double SURE = 0.75;
    /** A taken candidate must also cover this share of our name words and add few words of its own ("Double Stuf" is not the original OREO). */
    static final double SURE_RECALL = 0.75, SURE_PREC = 0.60;

    static final class Prod {
        String code, brand = "", name = "", size = "";
        int variant = REG;
    }

    static final class Cand {
        String name = "", brand = "", id, url, desc = "";
        double avg;
        int count;
        int variant = REG;
        double score, recall, prec, rank;
        /** Per-star counts (index 1..5) when the search already has them. */
        int[] hist;
    }

    private static final Pattern STRIP_VARIANT = Pattern.compile(
        "zero[\\s-]*(sugar|calories?|cal)\\b|sugar[\\s-]?free|\\bno sugar\\b|\\bsans sucre\\b|\\b0\\s*sugar\\b|\\bzero\\b|\\bdiet\\b");
    private static final Pattern P_ZERO = Pattern.compile(
        "\\bzero\\b(?!\\s+(fat|trans|gluten|lactose|carbs?|waste|plastic|alcohol))|\\b0\\s*sugar\\b");
    /** Loblaw house brands: Walmart never sells them, so a brand-less Walmart candidate must not be taken for one. */
    private static final Pattern STORE_BRAND = Pattern.compile("president|no name|compliments|irresistibles|^pc\\b|blue menu|selection|organics");
    private static final Pattern P_DIET = Pattern.compile("\\bdiet\\b");
    private static final Pattern P_SUGARFREE = Pattern.compile("sugar[\\s-]?free|\\bno sugar\\b(?!\\s*added)|\\bsans sucre\\b");
    private static final Pattern SIZE = Pattern.compile(
        "\\d+(\\.\\d+)?(ml|l|g|kg|oz|lb|lbs|ct|pk|pack|x|mg|cl)?|\\d+x\\d+(\\.\\d+)?(ml|l|g|kg|oz)?|x\\d+|p\\d{2,3}");
    private static final Set<String> STOP = new HashSet<>(Arrays.asList(
        "the", "and", "of", "with", "for", "in", "a", "an", "x", "pk", "pack", "packs", "ct", "count", "ml", "l", "g", "kg", "oz", "lb",
        "can", "cans", "bottle", "bottles", "tin", "jar", "box", "bag", "each", "single", "multipack", "case"));
    /** Words that carry no flavour or product identity; a PC title like "Flavoured Soda Mandarin" keeps only "mandarin". */
    private static final Set<String> GENERIC = new HashSet<>(Arrays.asList(
        "flavoured", "flavored", "flavour", "flavor", "soda", "pop", "drink", "beverage", "original", "classic", "natural", "premium",
        "product", "style", "regular", "plain", "new", "family", "size", "value", "jumbo", "large", "small", "medium", "serve", "sparkling",
        // soda / sparkling water / pop are one thing, cooked / uncooked is no difference (owner)
        "water", "seltzer", "mineral", "carbonated", "cooked", "uncooked", "precooked", "fully", "frozen"));

    static String fold(String s) {
        if (s == null) return "";
        s = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        return s.replace("’", "").replace("'", "").replace("\uFFFD", "").replace("&", " and ");
    }

    static String stem(String t) {
        return t.length() > 3 && t.endsWith("s") && !t.endsWith("ss") ? t.substring(0, t.length() - 1) : t;
    }

    /** Variant named in a product title. */
    static int variantOf(String text) {
        String s = fold(text);
        if (P_ZERO.matcher(s).find()) return ZERO;
        if (P_DIET.matcher(s).find()) return DIET;
        if (P_SUGARFREE.matcher(s).find()) return SUGARFREE;
        return REG;
    }

    static String variantLabel(int v) {
        return v == ZERO ? "Zero Sugar" : v == DIET ? "diet" : v == SUGARFREE ? "sugar-free" : "regular";
    }

    /** Identity tokens of a title: variant words, sizes, stop words removed. Generic words removed unless keepGeneric. */
    static List<String> tokens(String raw, boolean keepGeneric) {
        String s = STRIP_VARIANT.matcher(fold(raw)).replaceAll(" ").replace("presidents choice", "pc").replace("p.c.", "pc");
        ArrayList<String> out = new ArrayList<>();
        for (String t : s.split("[^a-z0-9]+")) {
            if (t.isEmpty() || STOP.contains(t) || SIZE.matcher(t).matches()) continue;
            t = stem(t);
            if (!keepGeneric && GENERIC.contains(t)) continue;
            out.add(t);
        }
        return out;
    }

    static boolean same(String a, String b) {
        if (a.equals(b)) return true;
        int m = Math.min(a.length(), b.length());
        if (m < 4) return false;
        int i = 0;
        while (i < m && a.charAt(i) == b.charAt(i)) i++;
        return i >= m - 1 && Math.abs(a.length() - b.length()) <= 2;
    }

    private static boolean has(List<String> hay, String t) {
        for (String h : hay) if (same(h, t)) return true;
        return false;
    }

    private static List<String> minus(List<String> a, List<String> b) {
        ArrayList<String> out = new ArrayList<>();
        for (String t : a) if (!has(b, t)) out.add(t);
        return out;
    }

    /** Search text: brand + the identity words of the name (variant words kept when the title names one). */
    static String query(Prod p) {
        List<String> brand = tokens(p.brand, true);
        StringBuilder sb = new StringBuilder(p.brand.trim());
        for (String t : minus(tokens(p.name, false), brand)) sb.append(' ').append(t);
        String v = variantOf(p.name) != REG ? (variantOf(p.name) == DIET ? " diet" : " zero sugar") : "";
        return sb.append(v).toString().trim();
    }

    /** Query of the community site's search: brand + the first max core words of the name (no variant words, they are ignored). */
    static String queryCore(Prod p, int max) {
        StringBuilder sb = new StringBuilder(p.brand.trim());
        int n = 0;
        for (String t : minus(tokens(p.name, false), tokens(p.brand, true))) {
            if (n++ >= max) break;
            sb.append(' ').append(t);
        }
        return sb.toString().trim();
    }

    /** Less processed fallback query: brand + the full title. */
    static String queryFull(Prod p) {
        String n = fold(p.name), b = fold(p.brand).trim();
        return (n.startsWith(b) ? p.name : p.brand + " " + p.name).trim();
    }

    /** Scores a candidate against the product; returns false when the brand does not match. Fills score, recall, variant. */
    static boolean score(Prod p, Cand c) {
        List<String> brand = tokens(p.brand, true);
        List<String> cBrand = tokens(c.brand, true);
        List<String> cAll = tokens(c.name, true);
        cAll.addAll(cBrand);
        boolean alias = false;
        for (String b : brand) if (!has(cAll, b)) alias = true;
        // PC files some products under another brand (OREO under "Christie"): accept when the candidate's own brand words (its brand, or the
        // first word of its name when Walmart lists no brand) all appear in our name
        List<String> own = cBrand;
        if (alias) {
            if (STORE_BRAND.matcher(fold(p.brand)).find()) return false;
            List<String> pAll = tokens(p.name, true);
            pAll.addAll(brand);
            if (own.isEmpty()) {
                List<String> first = tokens(c.name, true);
                own = first.isEmpty() ? first : first.subList(0, 1);
            }
            if (own.isEmpty()) return false;
            for (String b : own) if (!has(pAll, b)) return false;
        }
        List<String> pn = minus(tokens(p.name, false), brand);
        if (alias) pn = minus(pn, own);
        List<String> cn = minus(minus(minus(tokens(c.name, false), brand), cBrand), own);
        c.variant = variantOf(c.name);
        if (pn.isEmpty()) {
            c.recall = 1;
            c.prec = cn.isEmpty() ? 1 : 0;
            c.score = cn.isEmpty() ? 1 : 0.5;
        } else {
            int hit = 0;
            for (String t : pn) if (has(cn, t)) hit++;
            double recall = (double) hit / pn.size();
            double prec = cn.isEmpty() ? 0 : (double) hit / cn.size();
            c.recall = recall;
            c.prec = prec;
            c.score = 0.65 * recall + 0.35 * prec;
        }
        double r = c.score;
        if (c.variant == p.variant) r += 0.10;
        if (!p.size.isEmpty() && c.name.toLowerCase(Locale.ROOT).replace(" ", "").contains(p.size.toLowerCase(Locale.ROOT).replace(" ", ""))) r += 0.02;
        if (c.count > 0) r += 0.08;
        c.rank = r;
        return true;
    }

    /** Scored candidates best first; only brand-matching ones with score of at least minScore. */
    static List<Cand> rank(Prod p, List<Cand> in, double minScore) {
        ArrayList<Cand> out = new ArrayList<>();
        for (Cand c : in) if (score(p, c) && c.score >= minScore && c.recall >= MIN_RECALL * (minScore / ACCEPT)) out.add(c);
        java.util.Collections.sort(out, new java.util.Comparator<Cand>() {
            @Override public int compare(Cand a, Cand b) {
                int c = Double.compare(b.rank, a.rank);
                return c != 0 ? c : b.count - a.count;
            }
        });
        return out;
    }

    /** A candidate that is good enough to take: well matched, brand and flavour words covered, it has reviews (the variant is ignored). */
    static boolean sure(Prod p, Cand c) {
        return c.score >= SURE && c.recall >= SURE_RECALL && c.prec >= SURE_PREC && c.count >= 1 && c.avg > 0;
    }

    private static final Pattern LOBLAW = Pattern.compile(
        "president|^pc\\b|^p\\.c\\.|no name|nonname|^compliments|^irresistibles|^selection$|^organics$|^sensations|^blue menu|^life brand|^joe fresh");

    /** Any Loblaw house brand (PC, No Name, Compliments, Irresistibles ...): the other stores never sell these. */
    static boolean loblaw(String brand) {
        return LOBLAW.matcher(fold(brand).trim()).find();
    }

    /** Share of our core words a candidate must have, and share of its core words that must be ours ("Chicken Nuggets" is not "Pub Style Strips"). */
    static final double LOOSE_RECALL = 0.50, LOOSE_PREC = 0.60;

    /**
     * Match for a candidate known only by its name (c.name): the brand must be in the name (PC and President's Choice are one brand; a title that
     * starts with another brand word, like OREO filed under Christie, counts when the candidate starts with that word too), the core words must
     * overlap (recall and precision above) and the two titles may not each have words the other lacks ("Strips" against "Nuggets", "TakeAlongs"
     * against "Brilliance" sharing only "food storage containers"): one side may differ, never both, and at most one of our words may be missing
     * ("14 Grains Whole Wheat Bread" is not "100% Whole Wheat"). Fills score, recall, prec, variant, rank.
     */
    static boolean loose(Prod p, Cand c) {
        List<String> brand = tokens(p.brand, true);
        List<String> cAll = tokens(c.name, true);
        List<String> own = new ArrayList<>(brand);
        boolean ok = !brand.isEmpty();
        for (String b : brand) if (!has(cAll, b)) ok = false;
        if (!ok) {
            List<String> pFirst = tokens(p.name, true);
            if (cAll.isEmpty() || pFirst.isEmpty() || STORE_BRAND.matcher(fold(p.brand)).find() || cAll.get(0).length() < 3 || !same(cAll.get(0), pFirst.get(0))) return false;
            own.add(cAll.get(0));
        }
        List<String> pn = minus(tokens(p.name, false), own), cn = minus(tokens(c.name, false), own);
        int hit = 0;
        for (String t : pn) if (has(cn, t)) hit++;
        c.recall = pn.isEmpty() ? 1 : (double) hit / pn.size();
        c.prec = cn.isEmpty() ? (pn.isEmpty() ? 1 : 0) : pn.isEmpty() ? 0 : (double) hit / cn.size();
        c.score = 0.65 * c.recall + 0.35 * c.prec;
        c.variant = variantOf(c.name);
        c.rank = c.score + (c.variant == p.variant ? 0.02 : 0);
        int missing = pn.size() - hit, extra = cn.size() - hit;
        return (missing == 0 || extra == 0) && missing <= 1 && c.recall >= LOOSE_RECALL && c.prec >= LOOSE_PREC;
    }
}
