package com.lanzr.hexblade.items;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class HexBladeResourcesTest {
    private static final List<String> BLADES = List.of("katana", "cursebound_blade", "pythagorean_blade");
    private static final String BOOK = "/assets/hexcasting/patchouli_books/thehexbook/en_us/entries/";

    @Test void allBladesOptOutOfBetterCombatAttackPresets() throws IOException {
        for (String id : BLADES) {
            var data = json("/data/hexblade/weapon_attributes/" + id + ".json");
            assertFalse(data.has("parent"), id);
            assertEquals(new JsonObject(), data.get("attributes"), id);
        }
    }

    @Test void allBladesAppearTogetherBeforeTheirInfusions() throws IOException {
        var infusion = json(BOOK + "patterns/hexblade_katana/infusion.json");
        for (String id : BLADES) {
            var entry = json(BOOK + "items/hexblade_" + id + ".json");
            assertEquals(infusion.get("category"), entry.get("category"), id);
            assertTrue(entry.get("sortnum").getAsInt() < infusion.get("sortnum").getAsInt(), id);
        }
    }

    @Test void bladeInsightCluesAreVisibleBeforeTheAbilityIsUnlocked() throws IOException {
        String path = BOOK + "patterns/hexblade_katana/";
        var clues = json(path + "blade_insight_clues.json");
        var ability = json(path + "blade_insight.json");
        assertEquals("hexcasting:patterns/hexblade_katana", clues.get("category").getAsString());
        assertEquals("hexcasting:root", clues.get("advancement").getAsString());
        assertEquals("hex_ranthought:blade_insight", ability.get("advancement").getAsString());
        assertTrue(clues.get("sortnum").getAsInt() < ability.get("sortnum").getAsInt());
    }

    private JsonObject json(String path) throws IOException {
        try (var stream = getClass().getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
