package com.lanzr.hexblade.recipe;

import at.petrak.hexcasting.common.lib.hex.HexActions;
import at.petrak.hexcasting.server.ScrungledPatternsSave;
import com.lanzr.hexblade.HexBlade;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(HexBlade.ID)
@PrefixGameTestTemplate(false)
public final class MediaAlchemyGameTest {
    @GameTest(template = "empty")
    public static void alchemyRecipesLoadWithoutOtherAddons(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager();
        for (String id : List.of("katana", "cursebound_blade", "pythagorean_blade", "allay", "quenched_allay",
                "iron_golem", "hoglin", "ghast", "villager", "pig", "cow", "sheep", "chicken")) {
            var key = new ResourceLocation(HexBlade.ID, "media_alchemy/" + id);
            helper.assertTrue(recipes.byKey(key).orElse(null) instanceof MediaAlchemyRecipe, "Missing " + key);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void greatSpellsHaveWorldPatterns(GameTestHelper helper) {
        var save = ScrungledPatternsSave.open(helper.getLevel());
        for (String id : List.of("media_alchemy", "spatial_iai")) {
            var key = ResourceKey.create(HexActions.REGISTRY.key(), new ResourceLocation(HexBlade.ID, id));
            var pattern = save.lookupReverse(key);
            helper.assertTrue(pattern != null && save.lookup(pattern.getFirst()).key().equals(key),
                    "Missing world pattern for " + id);
        }
        helper.succeed();
    }
}
