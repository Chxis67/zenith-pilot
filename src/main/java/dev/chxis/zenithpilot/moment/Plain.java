package dev.chxis.zenithpilot.moment;

import java.util.Set;
import java.util.regex.Pattern;

/** Takes out of a text what must not be in a recording: who is there, and every number that could say where that is. */
public final class Plain {
    private static final Pattern NAME = Pattern.compile("\\w+"),
        ADDRESS = Pattern.compile("/?\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?|\\[?[0-9a-fA-F]{0,4}(:[0-9a-fA-F]{0,4}){3,7}]?(:\\d+)?"),
        ID = Pattern.compile("\\p{XDigit}{8}-\\p{XDigit}{4}-\\p{XDigit}{4}-\\p{XDigit}{4}-\\p{XDigit}{12}"),
        THREE = Pattern.compile("-?\\d+(\\.\\d+)?([ ,/;]+-?\\d+(\\.\\d+)?){1,2}"),
        AXIS = Pattern.compile("\\b([xzXZ])( ?[:=]? ?)-?\\d+([.,]\\d+)*"),
        LONG = Pattern.compile("-?\\d[\\d,]*\\d{3}(\\.\\d+)?");

    private Plain() { }

    /** @param players names of everyone who is there, and of the account */
    public static String text(String s, Set<String> players) {
        if (s == null || s.isEmpty()) return "";
        s = s.replaceAll("\u00a7.", ""); // colours
        s = NAME.matcher(s).replaceAll(m -> players.contains(m.group()) ? "a player" : m.group());
        s = ID.matcher(s).replaceAll("a player");
        s = ADDRESS.matcher(s).replaceAll("an address");
        s = AXIS.matcher(s).replaceAll("$1$2#");
        s = THREE.matcher(s).replaceAll("#");
        return LONG.matcher(s).replaceAll("#").replaceAll("\\s+", " ").strip();
    }
}
