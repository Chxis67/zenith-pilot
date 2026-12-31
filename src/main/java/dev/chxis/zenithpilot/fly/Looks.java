package dev.chxis.zenithpilot.fly;

import com.zenith.mc.enchantment.EnchantmentRegistry;
import com.zenith.mc.item.ItemRegistry;
import com.zenith.util.ComponentSerializer;
import dev.chxis.zenithpilot.core.Item;
import dev.chxis.zenithpilot.core.Item.Enchantment;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.Fireworks;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.ItemEnchantments;

import java.util.ArrayList;
import java.util.List;

import static com.zenith.Globals.CACHE;

/** Turns what the server said about an item into what the website shows. */
final class Looks {
    private static final int LONGEST_NAME = 100, BOX = 27, EPIC = 3;
    /** In the order of their numbers in 1.21.4. */
    private static final List<String> POTIONS = List.of("water", "mundane", "thick", "awkward", "night_vision", "long_night_vision", "invisibility", "long_invisibility", "leaping", "long_leaping", "strong_leaping",
        "fire_resistance", "long_fire_resistance", "swiftness", "long_swiftness", "strong_swiftness", "slowness", "long_slowness", "strong_slowness", "turtle_master", "long_turtle_master", "strong_turtle_master",
        "water_breathing", "long_water_breathing", "healing", "strong_healing", "harming", "strong_harming", "poison", "long_poison", "strong_poison", "regeneration", "long_regeneration", "strong_regeneration",
        "strength", "long_strength", "strong_strength", "weakness", "long_weakness", "luck", "slow_falling", "long_slow_falling", "wind_charged", "weaving", "oozing", "infested");

    private Looks() { }

    static Item item(int slot, ItemStack s) { return item(slot, s, true); }

    private static Item item(int slot, ItemStack s, boolean open) {
        var kind = ItemRegistry.REGISTRY.get(s.getId());
        int most = Bag.max(s);
        Item.Look look = Item.Look.PLAIN;
        try {
            look = look(s, open);
        } catch (RuntimeException e) {
            // Anyone can hand it a strange item, and this runs between the steps of flying.
        }
        return new Item(slot, kind == null ? "unknown" : kind.name(), s.getAmount(), most > 0 ? Bag.left(s) : 0, most, look);
    }

    private static Item.Look look(ItemStack s, boolean open) {
        var enchantments = new ArrayList<Enchantment>();
        boolean enchanted = add(Bag.component(s, DataComponentTypes.ENCHANTMENTS), enchantments);
        add(Bag.component(s, DataComponentTypes.STORED_ENCHANTMENTS), enchantments);
        Boolean shines = Bag.component(s, DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE);
        Integer rarity = Bag.component(s, DataComponentTypes.RARITY);
        int rare = rarity == null ? 0 : Math.clamp(rarity, 0, EPIC);
        if (enchanted) rare = rare < 2 ? 2 : EPIC;
        var potion = Bag.component(s, DataComponentTypes.POTION_CONTENTS);
        var rocket = Bag.component(s, DataComponentTypes.FIREWORKS);
        return new Item.Look(called(s), shines == null ? enchanted : shines, rare, List.copyOf(enchantments),
            potion == null || potion.getPotionId() < 0 || potion.getPotionId() >= POTIONS.size() ? null : POTIONS.get(potion.getPotionId()), color(s), trim(s),
            rocket == null ? 0 : rocket.getFlightDuration(), open ? inside(s) : List.of(), rocket != null && !rocket.getExplosions().isEmpty());
    }

    private static boolean add(ItemEnchantments from, List<Enchantment> to) {
        if (from == null) return false;
        from.getEnchantments().forEach((id, level) -> {
            var kind = EnchantmentRegistry.REGISTRY.get(id);
            if (kind != null) to.add(new Enchantment(kind.name(), level));
        });
        return !from.getEnchantments().isEmpty();
    }

    private static String called(ItemStack s) {
        var name = Bag.component(s, DataComponentTypes.CUSTOM_NAME);
        if (name == null) return null;
        String text = ComponentSerializer.serializePlain(name).strip();
        return text.isEmpty() ? null : text.substring(0, Math.min(LONGEST_NAME, text.length()));
    }

    private static int color(ItemStack s) {
        var dye = Bag.component(s, DataComponentTypes.DYED_COLOR);
        if (dye != null) return dye.getRgb() & 0xffffff;
        var potion = Bag.component(s, DataComponentTypes.POTION_CONTENTS);
        if (potion != null && potion.getCustomColor() != -1) return potion.getCustomColor() & 0xffffff;
        Integer map = Bag.component(s, DataComponentTypes.MAP_COLOR);
        if (map != null) return map & 0xffffff;
        Fireworks.FireworkExplosion star = Bag.component(s, DataComponentTypes.FIREWORK_EXPLOSION);
        if (star == null || star.getColors() == null || star.getColors().length == 0) return -1;
        int r = 0, g = 0, b = 0, n = star.getColors().length;
        for (int c : star.getColors()) {
            r += c >> 16 & 255;
            g += c >> 8 & 255;
            b += c & 255;
        }
        return r / n << 16 | g / n << 8 | b / n;
    }

    private static String trim(ItemStack s) {
        var trim = Bag.component(s, DataComponentTypes.TRIM);
        if (trim == null || trim.material() == null) return null;
        if (trim.material().isCustom()) return trim.material().custom().assetName();
        // The server numbers them itself.
        var known = CACHE.getRegistriesCache().getRegistryEntries().get("minecraft:trim_material");
        int id = trim.material().id();
        return known == null || id < 0 || id >= known.size() ? null : known.get(id).getId().replace("minecraft:", "");
    }

    private static List<Item> inside(ItemStack s) {
        var all = Bag.component(s, DataComponentTypes.CONTAINER);
        if (all == null) return List.of();
        var out = new ArrayList<Item>();
        for (int i = 0; i < Math.min(BOX, all.size()); i++) {
            var one = all.get(i);
            if (one != null && one.getAmount() > 0) out.add(item(i, one, false));
        }
        return List.copyOf(out);
    }
}
