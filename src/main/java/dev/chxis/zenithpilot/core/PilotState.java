package dev.chxis.zenithpilot.core;

/** What the account is doing right now. Safe to read from any thread. */
public record PilotState(String account, boolean online, boolean inQueue, int queuePosition, boolean playerInControl, boolean gliding,
                         boolean paused, String dimension, double x, double y, double z, float yaw, double blocksPerSecond, float health, int food,
                         int goodElytras, int elytraDurability, int rockets, int totems, String doing, String warning) {}
