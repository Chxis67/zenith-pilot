package dev.chxis.stashfinder.core;

/** The matching place on the other side of a nether portal. */
public final class Portal {
    private Portal() { }

    /** e.g. "Nether: X 100000, Z -80001", or null where portals don't lead anywhere. */
    public static String otherSide(String dimension, double x, double z) {
        return switch (dimension) {
            case "minecraft:overworld" -> text("Nether", x / 8, z / 8);
            case "minecraft:the_nether" -> text("Overworld", x * 8, z * 8);
            default -> null;
        };
    }

    private static String text(String name, double x, double z) {
        return name + ": X " + (long) Math.floor(x) + ", Z " + (long) Math.floor(z);
    }
}
