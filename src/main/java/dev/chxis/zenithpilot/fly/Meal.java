package dev.chxis.zenithpilot.fly;

import com.zenith.mc.item.ItemRegistry;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.Hand;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;

import static com.zenith.Globals.BOT;
import static com.zenith.Globals.CACHE;

/** Eats in the air. The elytra must stay on for that, because swapping it would stop the meal. */
final class Meal {
    private static final int LONGEST = 80, REST = 20, START_WAIT = 10;
    /** Health only comes back by itself with this much food. */
    private static final int HEALING_FOOD = 18, HURT = 16;

    private boolean wants, eating, begun;
    private int slot = -1, ticks, rest;

    boolean wants() { return wants; }
    boolean eating() { return eating; }
    Hand hand() { return slot == Bag.OFFHAND ? Hand.OFF_HAND : Hand.MAIN_HAND; }

    void stop() {
        wants = eating = false;
        rest = REST;
    }

    /** @param may the elytra is on and no rocket is needed. @return whether to hold right-click this tick */
    boolean tick(boolean may, int eatAt) {
        if (rest > 0) rest--;
        var p = CACHE.getPlayerCache().getThePlayer();
        if (!eating) {
            boolean hungry = p.getFood() <= eatAt || p.getHealth() < HURT && p.getFood() < HEALING_FOOD;
            wants = hungry && rest == 0 && (Bag.inReach(Meal::normal) >= 0 || Bag.inBackpack(Meal::normal) >= 0
                    || Bag.inReach(Meal::any) >= 0 || Bag.inBackpack(Meal::any) >= 0);
            if (!wants || !may) return false;
            slot = Bag.fetch(Meal::normal);
            if (slot < 0) slot = Bag.fetch(Meal::apple);
            if (slot < 0) slot = Bag.fetch(Meal::any);
            if (slot != Bag.OFFHAND) Bag.select(slot);
            eating = true;
            begun = false;
            ticks = 0;
            return true;
        }
        ticks++;
        begun |= BOT.isUsingItem();
        boolean done = begun && !BOT.isUsingItem() || !begun && ticks > START_WAIT || ticks > LONGEST;
        if (may && !done) return true;
        stop();
        return false;
    }

    private static boolean any(ItemStack s) {
        var f = Bag.food(s);
        return f != null && f.isSafeFood();
    }

    /** Before the enchanted ones, which are for lava. */
    private static boolean apple(ItemStack s) { return s != null && s.getId() == ItemRegistry.GOLDEN_APPLE.id(); }

    /** Golden apples are for emergencies. */
    private static boolean normal(ItemStack s) { return any(s) && !Bag.food(s).canAlwaysEat(); }
}
