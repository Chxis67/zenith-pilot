package dev.chxis.zenithpilot.measure;

import com.google.gson.Gson;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Puts the numbers of two versions side by side: the file of the old one and of the new one. Ends with 0 when the new one isn't
 * clearly worse in anything, 1 when it is, and 2 when they couldn't be compared.
 */
public final class Compare {
    private static final int SHUFFLES = 20_000;
    private static final double LUCK = 0.001, SMALLEST = 0.01;
    private static final String RULE = """
        Both versions flew the same made-up worlds, and each world is compared with itself. "Better" and "worse" are only said when
        luck alone makes such a difference less than once in 1000 times, and when it is at least 1%% of the old number. "Not sure" is
        a difference that may just as well be luck. It counts as "same", and more worlds could tell.%n""";

    private record Pairs(double old, double now, int count, int differ, double luck) { }

    public static void main(String[] a) throws Exception {
        Numbers old = read(a[0]), now = read(a[1]);
        System.exit(compare(old, now));
    }

    private static Numbers read(String file) throws Exception { return new Gson().fromJson(Files.readString(Path.of(file)), Numbers.class); }

    private static int compare(Numbers old, Numbers now) {
        List<String> better = new ArrayList<>(), worse = new ArrayList<>(), unsure = new ArrayList<>();
        int compared = 0;
        System.out.printf("%nold: %s%nnew: %s%n%n%-50s %9s %9s  %-13s %s%n", old.version, now.version, "", "old", "new", "worlds that", "");
        System.out.printf("%-50s %9s %9s  %-13s %s%n", "what was measured", "", "", "differ", "the new one is");
        for (Numbers.Row n : now.rows) {
            Numbers.Row o = old.rows.stream().filter(r -> r.what.equals(n.what)).findFirst().orElse(null);
            if (o == null) continue;
            Pairs p = pairs(o.bySeed, n.bySeed);
            // Nothing broke, as it should be.
            if (n.what.endsWith("error") && p.old == 0 && p.now == 0) continue;
            String said = "same";
            if (p.count == 0) said = "nothing to compare";
            else if (p.differ > 0 && Math.abs(p.now - p.old) >= SMALLEST * Math.abs(p.old)) {
                boolean good = p.now > p.old == n.moreIsBetter, sure = p.luck < LUCK;
                said = !sure ? "same (not sure)" : good ? "better" : "WORSE";
                (!sure ? unsure : good ? better : worse).add(n.what);
            }
            if (p.count > 0) compared++;
            System.out.printf("%-50s %9s %9s  %-13s %s%n", n.what, text(p.old, n.unit), text(p.now, n.unit), p.differ + " of " + p.count, said);
        }
        System.out.println();
        System.out.printf(RULE);
        for (Numbers v : List.of(old, now)) for (String e : v.errors) System.out.printf("%nAn error in the %s version. %s%n", v == old ? "old" : "new", e);
        boolean lost = false;
        for (String part : now.cant) {
            boolean both = old.cant.contains(part);
            lost |= !both;
            System.out.printf("%nNOT MEASURED: %s. The measuring code doesn't fit the %s.%n", part, both ? "old and the new version" : "new version, only the old one");
        }
        for (String part : old.cant) if (!now.cant.contains(part)) System.out.printf("%nNOT MEASURED: %s. The old version doesn't have it, or has it in another form.%n", part);
        System.out.println();
        if (compared == 0) {
            System.out.println("RESULT: nothing could be compared.");
            return 2;
        }
        String result = !worse.isEmpty() ? "the new version is clearly WORSE in " + of(worse, compared) + (better.isEmpty() ? "" : ", and better in " + of(better, compared))
            : !better.isEmpty() ? "the new version is clearly better in " + of(better, compared) + ", and worse in none"
            : unsure.isEmpty() ? "the new version is the same as the old one in all " + compared + " things" : "the new version is clearly neither better nor worse in any of " + compared + " things";
        System.out.println("RESULT: " + result + (unsure.isEmpty() ? "." : ". Not sure about " + unsure.size() + "."));
        List<String> missing = now.cant.isEmpty() ? old.cant : now.cant;
        if (!missing.isEmpty()) System.out.println("Not measured: " + String.join(", ", missing) + ".");
        return !worse.isEmpty() ? 1 : lost ? 2 : 0;
    }

    private static String of(List<String> some, int all) { return some.size() + " of " + all + " things (" + String.join("; ", some) + ")"; }

    /** Only worlds where both have a number. */
    private static Pairs pairs(double[] old, double[] now) {
        int count = 0, differ = 0;
        double sumOld = 0, sumNow = 0;
        double[] by = new double[old.length];
        for (int i = 0; i < Math.min(old.length, now.length); i++) {
            if (Double.isNaN(old[i]) || Double.isNaN(now[i])) continue;
            sumOld += old[i];
            sumNow += now[i];
            count++;
            if (Math.abs(now[i] - old[i]) > 1e-9) by[differ++] = now[i] - old[i];
        }
        return new Pairs(sumOld / count, sumNow / count, count, differ, luck(by, differ));
    }

    /**
     * How often a difference as large as this comes by luck. If the versions were equally good, old and new could change places in each
     * world. So they do that at random, many times, and we count.
     */
    private static double luck(double[] by, int differ) {
        if (differ == 0) return 1;
        double real = 0;
        for (int i = 0; i < differ; i++) real += by[i];
        Random r = new Random(1);
        int asLarge = 1;
        for (int k = 0; k < SHUFFLES; k++) {
            double sum = 0;
            for (int i = 0; i < differ; i++) sum += r.nextBoolean() ? by[i] : -by[i];
            if (Math.abs(sum) >= Math.abs(real) - 1e-9) asLarge++;
        }
        return (double) asLarge / (SHUFFLES + 1);
    }

    private static String text(double v, String unit) {
        double size = Math.abs(v);
        return Double.isNaN(v) ? "-" : v == 0 ? "0" + unit : String.format(Locale.ROOT, size >= 99.95 ? "%.0f%s" : size >= 10 ? "%.1f%s" : size >= 1 ? "%.2f%s" : "%.3f%s", v, unit);
    }
}
