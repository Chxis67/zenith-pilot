package dev.chxis.stashfinder.picture;

import java.io.IOException;

/** Collected on the game thread, and drawn on another one. */
public interface Picture {
    byte[] png() throws IOException;
}
