package dev.chxis.zenithpilot;

public class Config {
    public Fly fly = new Fly();
    public Finds finds = new Finds();

    public static class Finds {
        /** Flies once around each stash and base that is reported, and then goes on where it was. */
        public boolean circle = true;
        /** Discord hears about finds with this score or more, from 1 to 100. The rest is only on the website and in finds.txt. 0 sends all. */
        public int discordFrom = 40;
    }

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
        /** Logs out when it sinks below this after having been well above it. Lower when it is told to fly low. 0 turns it off. */
        public int logOutBelowY = 300;
        /** Logs out when fewer good elytras than this are left. */
        public int fewestElytras = 1;
        /** Logs out when a stranger is closer than this many blocks. 0 turns it off. */
        public int strangerBlocks = 0;
        /** Comes back this long after that. */
        public int strangerMinutes = 10;
        /** Takes the orders to land and to work on the ground, and takes off with few rockets. */
        public boolean ground = false;
        /**
         * With that on, rockets take it up to this height when it has 100 more than it needs. The first glide goes down about 80
         * from there, and stays above 300. 0 leaves all of it to gliding, which gains 12 blocks each time and takes minutes.
         */
        public int climbRocketsTo = 380;
        /** Ticks from one block to the next on the ground, at least. */
        public int groundPace = 6;
        /** Hits back at monsters on the ground with a sword. Without it, it logs out when they come close. */
        public boolean fightMonsters = true;
        /** Ticks from one block of a portal to the next. It puts them all from one place then, some into the air. 0 builds it with corners and steps instead. */
        public int portalPace = 2;
        /** Builds portals in the air, from a block that it puts below itself while it glides. On the ground only when that fails. */
        public boolean skyPortal = true;
        /** Ticks from one such block to the next, at least. Twice as long at each further place. */
        public int skyPace = 10;
        /** With a ghast near it builds elsewhere in the nether, and with one that comes later it closes the portal in at eye height before it lights it. */
        public boolean coverPortals = false;
        /** Out of a cave under the sea it digs up to the water and swims, before it goes back through the portal. */
        public boolean seaUp = false;
        /** Only by day and without thunder, as on the ground. Only needed where there are phantoms: no other monster gets up there. */
        public boolean skyByDay = false;
        /** In the nether it goes on after a totem went off while at least this many are left. -1 leaves after every one. */
        public int netherTotems = 2;
        /**
         * With too little obsidian for a trip it lands first and mines some of the ender chests it carries, eight obsidian each. It needs
         * a pickaxe without Silk Touch for that, and keeps two of them. Only tried on local servers, so it is off at first.
         */
        public boolean enderChests = false;
        /** Overworld blocks from which on it takes a trip through the nether. Lower is only for tests. */
        public int netherFrom = 30_000;
        /**
         * Chooses the way through the nether also by land it saw on earlier trips. It flies only where the server has sent the land, with
         * or without this. Only tried on made-up servers, so it is off at first.
         */
        public boolean netherMemory = false;
        /** Land it saw longer ago than this many days doesn't count for that. */
        public int netherMemoryDays = 30;
        /** The most space that land takes on the disk. The oldest goes first. 0 writes nothing. */
        public int netherMemoryMegabytes = 100;
        /** Blocks of the nether to keep between a landing place and a highway, and around spawn. 0 turns it off. */
        public int highwayBlocks = 300;
        public int spawnBlocks = 2000;
        /** One line about the flight every second, for finding out what went wrong. */
        public boolean logFlight = false;
        /** Writes the last seconds before each move back to a file, without coordinates. */
        public boolean recordMoveBacks = false;
        /** Keeps the last 45 seconds in memory, and writes them to a file when something bad happens. Without coordinates and names of players. */
        public boolean recordBadMoments = true;
    }
}
