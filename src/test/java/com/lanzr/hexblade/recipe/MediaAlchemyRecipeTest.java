package com.lanzr.hexblade.recipe;

import at.petrak.hexcasting.api.casting.math.HexDir;
import at.petrak.hexcasting.api.casting.math.HexPattern;
import com.google.gson.JsonSyntaxException;
import com.lanzr.hexblade.casting.MediaAlchemyAction;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class MediaAlchemyRecipeTest {
    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void patternMatchesProvidedNbt() {
        var tag = HexPattern.fromAngles(MediaAlchemyAction.ANGLES, HexDir.NORTH_EAST).serializeToNBT();
        assertEquals(0, tag.getByte("start_dir"));
        assertArrayEquals(new byte[]{0,5,5,5,5,5,0,4,1,4,1,4,1,4,1,4,1,5,5,0,5,0,5,0,5,0,5,0,5,
                1,4,1,4,2,4,1,4,2,4,1,4,2,4,1,4,2,4,1,4,2,4,1,4}, tag.getByteArray("angles"));
    }

    @Test void quartzBladeRecipe() throws IOException {
        checkBladeRecipe("katana", Map.of("hexcasting:artifact", 3, "minecraft:quartz_block", 2,
                "minecraft:amethyst_shard", 2, "minecraft:netherite_ingot", 1));
        assertNull(getClass().getResource("/data/hexblade/recipes/katana.json"));
        assertNull(getClass().getResource("/data/hexblade/advancements/recipes/tools/katana.json"));
    }

    @Test void pythagoreanBladeRecipe() throws IOException {
        checkBladeRecipe("pythagorean_blade", Map.of("hexcasting:artifact", 2, "minecraft:prismarine_shard", 3,
                "minecraft:quartz", 4, "minecraft:amethyst_shard", 5, "minecraft:netherite_ingot", 1));
    }

    private void checkBladeRecipe(String id, Map<String, Integer> expected) throws IOException {
        String path = "/data/hexblade/recipes/media_alchemy/" + id + ".json";
        try (var stream = getClass().getResourceAsStream(path)) {
            assertNotNull(stream);
            var recipe = GsonHelper.parse(new InputStreamReader(stream, StandardCharsets.UTF_8));
            assertEquals("hexblade:media_alchemy", recipe.get("type").getAsString());
            assertEquals(100, recipe.get("dust").getAsInt());
            assertEquals("hexblade:" + id, recipe.getAsJsonObject("result").get("item").getAsString());
            var items = new HashMap<String, Integer>();
            for (var entry : recipe.getAsJsonArray("ingredients")) {
                var stack = entry.getAsJsonObject();
                items.merge(GsonHelper.getAsString(stack, "item"), GsonHelper.getAsInt(stack, "count", 1), Integer::sum);
            }
            assertEquals(expected, items);
        }
    }

    @Test void allayRecipeSurvivesNetworkSync() throws IOException {
        var id = new ResourceLocation("hexblade", "media_alchemy/allay");
        var serializer = new MediaAlchemyRecipe.Serializer();
        try (var stream = getClass().getResourceAsStream("/data/hexblade/recipes/media_alchemy/allay.json")) {
            assertNotNull(stream);
            var json = GsonHelper.parse(new InputStreamReader(stream, StandardCharsets.UTF_8));
            var recipe = serializer.fromJson(id, json);
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                serializer.toNetwork(buffer, recipe);
                var synced = serializer.fromNetwork(id, buffer);
                assertFalse(buffer.isReadable());
                assertSame(EntityType.ALLAY, synced.entityResult());
                assertTrue(synced.getResultItem(RegistryAccess.EMPTY).isEmpty());
                assertEquals(20, synced.dust());
                assertArrayEquals(new int[]{1, 1}, synced.consumption(List.of(
                        new ItemStack(Items.LIGHT_BLUE_DYE, 3), new ItemStack(Items.AMETHYST_BLOCK))));
                assertNull(synced.consumption(List.of(new ItemStack(Items.BLUE_DYE), new ItemStack(Items.AMETHYST_BLOCK))));
            } finally {
                buffer.release();
            }
        }
    }

    @Test void rejectsUnknownUnsummonableAndMixedOutputs() {
        var id = new ResourceLocation("hexblade", "test");
        var serializer = new MediaAlchemyRecipe.Serializer();
        var json = GsonHelper.parse("""
                {"ingredients":[{"item":"minecraft:amethyst_block"}],"dust":20,
                 "result":{"entity":"minecraft:allay","item":"minecraft:stone"}}
                """);
        assertThrows(JsonSyntaxException.class, () -> serializer.fromJson(id, json));
        var output = json.getAsJsonObject("result");
        output.remove("item");
        output.addProperty("entity", "minecraft:player");
        assertThrows(JsonSyntaxException.class, () -> serializer.fromJson(id, json));
        output.addProperty("entity", "hexblade:missing");
        assertThrows(JsonSyntaxException.class, () -> serializer.fromJson(id, json));
    }

    private static MediaAlchemyRecipe recipe() {
        return new MediaAlchemyRecipe(new ResourceLocation("hexblade", "test"),
                List.of(new ItemStack(Items.QUARTZ_BLOCK), new ItemStack(Items.QUARTZ_BLOCK),
                        new ItemStack(Items.AMETHYST_SHARD, 2)), 100, new ItemStack(Items.NETHERITE_INGOT));
    }

    @Test void acceptsTwentyFiveInputSlotsAndRejectsOverflow() {
        var id = new ResourceLocation("hexblade", "large");
        var input = new ItemStack(Items.QUARTZ);
        var result = new ItemStack(Items.QUARTZ_BLOCK);
        var recipe = new MediaAlchemyRecipe(id, Collections.nCopies(25, input), 100, result);
        assertEquals(25, recipe.inputs().size());
        assertArrayEquals(new int[]{25}, recipe.consumption(List.of(new ItemStack(Items.QUARTZ, 32))));
        assertThrows(JsonSyntaxException.class,
                () -> new MediaAlchemyRecipe(id, Collections.nCopies(26, input), 100, result));
    }

    @Test void acceptsSplitAndSurplusStacksInAnyOrderWithoutMutatingInputs() {
        var extra = new ItemStack(Items.AMETHYST_SHARD, 7);
        var stacks = List.of(new ItemStack(Items.AMETHYST_SHARD), new ItemStack(Items.QUARTZ_BLOCK, 4),
                extra, new ItemStack(Items.QUARTZ_BLOCK));
        assertArrayEquals(new int[]{1, 2, 1, 0}, recipe().consumption(stacks));
        assertEquals(7, extra.getCount());
    }

    @Test void rejectsMissingTypesExtraTypesAndInsufficientCounts() {
        var quartz = new ItemStack(Items.QUARTZ_BLOCK, 2);
        var shards = new ItemStack(Items.AMETHYST_SHARD, 2);
        assertNull(recipe().consumption(List.of(quartz)));
        assertNull(recipe().consumption(List.of(quartz, shards, new ItemStack(Items.STICK))));
        assertNull(recipe().consumption(List.of(quartz, new ItemStack(Items.AMETHYST_SHARD))));
        assertNull(recipe().consumption(List.of(new ItemStack(Items.QUARTZ_BLOCK), shards)));
    }
}
