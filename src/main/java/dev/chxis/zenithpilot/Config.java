package dev.chxis.zenithpilot;

public class Config {
    public Fly fly = new Fly();

    public static class Fly {
        public boolean enabled = true;
        /** Pulls up here, and swings up to about 110 blocks above. */
        public int lowestY = 460;
        /** Swaps an elytra at or below this. */
        public double elytraLimitPercent = 4;
        /** Keep the chestplate on and only wear the elytra while the glide is restarted. */
        public boolean saveElytra = true;
        public int restartTicks = 8;
        public boolean emergencyRockets = true;
        public boolean climbWithRockets = true;
        /** Climbing never uses the last ones. */
        public int keepRockets = 16;
        public int eatAtFood = 14;
        /** 20 is full. 0 turns it off. */
        public int logOutHealth = 8;
        public boolean logOutOnTotem = true;
        /** Logs out when fewer good elytras than this are left. */
        public int fewestElytras = 1;
        /** Set by a safety logout, and kept over restarts until someone starts the account again. */
        public boolean loggedOut = false;
        public String loggedOutWhy = "";
        /** One line about the flight every second, for finding out what went wrong. */
        public boolean logFlight = false;
    }
}
