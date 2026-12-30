package dev.chxis.zenithpilot.web;

import dev.chxis.zenithpilot.core.Item;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventoryTest {
    @TempDir Path folder;

    static void pack(Path folder, String... names) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(folder.resolve(Inventory.FILE)))) {
            for (String name : names) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(name.getBytes());
            }
        }
    }

    @Test void onlySaysWhatThereIs() {
        var look = new Item.Look("Named", true, 2, List.of(new Item.Enchantment("mending", 1)), null, -1, "gold", 0, List.of(new Item(3, "stone", 5, 0, 0)));
        JsonNode out = new Inventory(folder).list(WebSettings.JSON.createObjectNode(), List.of(new Item(9, "elytra", 1, 253, 432, look), new Item(36, "stone", 64, 0, 0)), 37);
        assertTrue(out.path("pack").isNull());
        assertEquals(37, out.path("held").asInt());
        JsonNode elytra = out.path("items").get(0), stone = out.path("items").get(1);
        assertEquals("Named", elytra.path("called").asString());
        assertEquals(253, elytra.path("left").asInt());
        assertEquals(1, elytra.path("enchantments").path("mending").asInt());
        assertEquals("gold", elytra.path("trim").asString());
        assertTrue(elytra.path("glint").asBoolean());
        assertFalse(elytra.has("color"));
        assertEquals(3, elytra.path("inside").get(0).path("slot").asInt());
        assertEquals(5, stone.size());
    }

    @Test void theVersionFollowsTheFile() throws IOException {
        Inventory inventory = new Inventory(folder);
        assertNull(inventory.version());
        Files.writeString(folder.resolve(Inventory.FILE), "half a file");
        assertNull(inventory.version());
        pack(folder, "index.json", "flat.png");
        assertNull(inventory.version());
        pack(folder, "index.json", "flat.png", "ui.png");
        String first = inventory.version();
        assertNotNull(first);
        assertEquals(first, inventory.version());
        Files.setLastModifiedTime(folder.resolve(Inventory.FILE), FileTime.fromMillis(1000));
        assertNotEquals(first, inventory.version());
        Files.delete(folder.resolve(Inventory.FILE));
        assertNull(inventory.version());
    }
}
