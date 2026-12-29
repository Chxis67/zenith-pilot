package dev.chxis.stashfinder.core;

/** Receives finds. Always called on the client thread, so implementations must not block. */
@FunctionalInterface
public interface HitSink {
    void onHit(StashHit hit);
}
