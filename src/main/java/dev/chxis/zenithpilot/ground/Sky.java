package dev.chxis.zenithpilot.ground;

/** What the work in the air has to know on top of {@link Game}. */
public interface Sky extends Game {
    double vy();
    boolean gliding();
    /** Ticks until the server's answer to something is here, about. */
    int answerTicks();

    /**
     * Puts a block where nothing is beside it: a click on the empty place itself, on its middle.
     * @param trust whether it counts as there before the server has said so
     */
    default void putInAir(Cell c, Side side, boolean trust) {
        click(new Reach.Spot(c, side, c.middleX(), c.y() + 0.5, c.middleZ()), trust ? c : null, Kind.OBSIDIAN);
    }
}
