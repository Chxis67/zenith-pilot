package dev.chxis.zenithpilot.ground;

/**
 * What the account does in one tick on foot.
 * @param dig the block it hits, or null
 */
public record Act(float yaw, float pitch, boolean forward, boolean jump, boolean sneak, Cell dig) {
    public static Act look(float yaw, float pitch) { return new Act(yaw, pitch, false, false, false, null); }
    static Act still(Game g) { return look(g.yaw(), g.pitch()); }
    Act withJump() { return new Act(yaw, pitch, forward, true, sneak, dig); }
}
