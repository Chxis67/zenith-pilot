package dev.chxis.zenithpilot.fly;

import com.zenith.Proxy;
import com.zenith.feature.inventory.actions.MoveToHotbarSlot;
import com.zenith.mc.food.FoodData;
import com.zenith.mc.food.FoodRegistry;
import com.zenith.mc.item.ItemRegistry;
import dev.chxis.zenithpilot.core.Item;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.Hand;
import org.geysermc.mcprotocollib.protocol.data.game.inventory.MoveToHotbarAction;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentType;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.inventory.ServerboundContainerClickPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.inventory.ServerboundContainerClosePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundSetCarriedItemPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundUseItemPacket;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static com.zenith.Globals.CACHE;

/**
 * The account's own inventory. Slots are the ones of the inventory window: 6 chest, 9-35 backpack, 36-44 hotbar, 45 offhand.
 * What we do is put into the cache at once, and the server's answers correct it.
 */
final class Bag {
    static final int HEAD = 5, LEGS = 7, FEET = 8, CHEST = 6, HOTBAR = 36, OFFHAND = 45;
    /** A hit would destroy a chestplate about to break. */
    private static final int CHESTPLATE_LEFT = 10;

    private Bag() { }

    static void send(Packet packet) {
        var client = Proxy.getInstance().getClient();
        if (client != null) client.sendAsync(packet);
    }

    static ItemStack item(int slot) { return CACHE.getPlayerCache().getInventoryCache().getPlayerInventory().getItemStack(slot); }
    static ItemStack worn() { return item(CHEST); }
    static int held() { return HOTBAR + CACHE.getPlayerCache().getHeldItemSlot(); }

    static <T> T component(ItemStack s, DataComponentType<T> type) {
        T own = s.getDataComponentsOrEmpty().get(type);
        if (own != null) return own;
        var item = ItemRegistry.REGISTRY.get(s.getId());
        return item == null ? null : item.components().get(type);
    }

    static int max(ItemStack s) {
        Integer max = component(s, DataComponentTypes.MAX_DAMAGE);
        return max == null ? 0 : max;
    }

    /** Durability left. */
    static int left(ItemStack s) {
        Integer damage = component(s, DataComponentTypes.DAMAGE);
        return max(s) - (damage == null ? 0 : damage);
    }

    static boolean elytra(ItemStack s) { return s != null && s.getId() == ItemRegistry.ELYTRA.id(); }
    /** One with 1 left doesn't glide. */
    static boolean usable(ItemStack s) { return elytra(s) && left(s) > 1; }

    static boolean chestplate(ItemStack s) {
        if (s == null) return false;
        var item = ItemRegistry.REGISTRY.get(s.getId());
        return item != null && item.name().endsWith("_chestplate") && left(s) > CHESTPLATE_LEFT;
    }

    static boolean totem(ItemStack s) { return s != null && s.getId() == ItemRegistry.TOTEM_OF_UNDYING.id(); }

    /** Rockets with stars explode and hurt whoever they push. */
    static boolean rocket(ItemStack s) {
        if (s == null || s.getId() != ItemRegistry.FIREWORK_ROCKET.id()) return false;
        var f = component(s, DataComponentTypes.FIREWORKS);
        return f == null || f.getExplosions().isEmpty();
    }

    static int burnTicks(ItemStack s) {
        var f = component(s, DataComponentTypes.FIREWORKS);
        return 10 * (1 + (f == null ? 1 : f.getFlightDuration()));
    }

    static FoodData food(ItemStack s) { return s == null ? null : FoodRegistry.REGISTRY.get(s.getId()); }

    /** Everything in it, only for looking. */
    static List<Item> all() {
        var all = new ArrayList<Item>();
        for (int i = 5; i <= OFFHAND; i++) {
            var s = item(i);
            if (s != null && s.getAmount() > 0) all.add(Looks.item(i, s));
        }
        return List.copyOf(all);
    }

    /** Whether it can be taken in the hand without a click in the inventory. */
    static boolean atHand(Predicate<ItemStack> what) {
        for (int slot = HOTBAR; slot < OFFHAND; slot++) if (what.test(item(slot))) return true;
        return false;
    }

    static int count(Predicate<ItemStack> what) {
        int n = 0;
        for (int i = 9; i <= OFFHAND; i++) if (what.test(item(i))) n += item(i).getAmount();
        return n;
    }

    /** Whether more of this fits in. */
    static boolean room(Predicate<ItemStack> what) {
        for (int i = 9; i < OFFHAND; i++) if (item(i) == null || what.test(item(i)) && item(i).getAmount() < max(item(i))) return true;
        return false;
    }

    /** How many more of this fit in, when a stack of it is 64. */
    static int fits(Predicate<ItemStack> what) {
        int n = 0;
        for (int i = 9; i < OFFHAND; i++) if (item(i) == null) n += 64; else if (what.test(item(i))) n += Math.max(0, 64 - item(i).getAmount());
        return n;
    }

    /** The offhand first, then the hotbar, or -1. */
    static int inReach(Predicate<ItemStack> what) {
        if (what.test(item(OFFHAND))) return OFFHAND;
        if (what.test(item(held()))) return held();
        for (int i = HOTBAR; i < OFFHAND; i++) if (what.test(item(i))) return i;
        return -1;
    }

    static int inBackpack(Predicate<ItemStack> what) {
        for (int i = 9; i < HOTBAR; i++) if (what.test(item(i))) return i;
        return -1;
    }

    /** Brings it to the hotbar if it's in the backpack. @return the slot it is in now, or -1 */
    static int fetch(Predicate<ItemStack> what) {
        int slot = inReach(what);
        if (slot >= 0) return slot;
        int from = inBackpack(what);
        if (from < 0) return -1;
        int to = spare();
        click(from, to);
        closeWindow();
        return to;
    }

    /** The same without the offhand, which is kept for the totem. */
    static int fetchHand(Predicate<ItemStack> what) {
        if (what.test(item(held()))) return held();
        for (int i = HOTBAR; i < OFFHAND; i++) if (what.test(item(i))) return i;
        int from = inBackpack(what);
        if (from < 0) return -1;
        int to = spare();
        click(from, to);
        closeWindow();
        return to;
    }

    /** The hotbar slot whose contents can best be moved away. */
    private static int spare() {
        for (int i = HOTBAR; i < OFFHAND; i++) if (item(i) == null) return i;
        for (int i = OFFHAND - 1; i >= HOTBAR; i--) {
            var s = item(i);
            if (!elytra(s) && !chestplate(s) && !rocket(s) && food(s) == null && !totem(s)) return i;
        }
        for (int i = OFFHAND - 1; i >= HOTBAR; i--) if (!elytra(item(i)) && !chestplate(item(i))) return i;
        return OFFHAND - 1;
    }

    static void select(int slot) {
        if (slot == held()) return;
        CACHE.getPlayerCache().setHeldItemSlot(slot - HOTBAR);
        send(new ServerboundSetCarriedItemPacket(slot - HOTBAR));
    }

    /** Right-clicks with what is in this hotbar slot or the offhand. */
    static void use(int slot, float yaw, float pitch) {
        if (slot != OFFHAND) select(slot);
        int sequence;
        try (var prediction = CACHE.getChunkCache().getBlockStatePredictionHandler().startPredicting()) {
            sequence = prediction.currentSequence();
        }
        send(new ServerboundUseItemPacket(slot == OFFHAND ? Hand.OFF_HAND : Hand.MAIN_HAND, sequence, yaw, pitch));
    }

    /** Puts on what is in this hotbar slot or the offhand. What was worn ends up there. */
    static void wear(int slot, float yaw, float pitch) {
        use(slot, yaw, pitch);
        exchange(slot, CHEST);
    }

    private static void exchange(int a, int b) {
        var inventory = CACHE.getPlayerCache().getInventoryCache().getPlayerInventory();
        var before = inventory.getItemStack(a);
        inventory.setItemStack(a, inventory.getItemStack(b));
        inventory.setItemStack(b, before);
    }

    /** Swaps any slot with a hotbar slot or the offhand by clicking. */
    static void click(int slot, int hotbar) {
        if (slot == hotbar) return;
        var action = hotbar == OFFHAND ? MoveToHotbarAction.OFF_HAND : MoveToHotbarAction.from(hotbar - HOTBAR);
        if (!(new MoveToHotbarSlot(slot, action).packet() instanceof ServerboundContainerClickPacket p)) return;
        send(p);
        exchange(slot, hotbar);
    }

    static void closeWindow() { send(new ServerboundContainerClosePacket(0)); }

    /** Swaps the worn elytra with the one in this slot, by clicking. */
    static void changeWorn(int slot) {
        if (slot >= HOTBAR) click(CHEST, slot);
        else {
            int via = held();
            click(slot, via);
            click(CHEST, via);
            click(slot, via);
        }
        closeWindow();
    }
}
