package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.common.lib.hex.HexActions;
import com.lanzr.hexblade.HexBlade;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;

@GameTestHolder(HexBlade.ID)
@PrefixGameTestTemplate(false)
public final class RegisteredPatternGameTest {
    @GameTest(template = "empty")
    public static void intentPatternsMatchNbt(GameTestHelper helper) {
        check(helper, "release_intent", new byte[]{
                1, 2, 0, 0, 0, 0, 1, 2, 0, 0, 0, 2, 2, 1, 2, 0, 0, 0, 2, 2, 1, 2, 0, 2, 0, 2});
        check(helper, "still_intent", new byte[]{
                1, 2, 0, 0, 0, 0, 1, 2, 0, 0, 0, 2, 2, 1, 2, 0, 0, 0, 2, 2});
        check(helper, "read_intent", new byte[]{
                1, 2, 0, 0, 0, 1, 2, 0, 0, 2, 2, 1, 2, 0, 0, 2, 2});
        check(helper, "introspect_intent", new byte[]{
                1, 2, 0, 0, 0, 1, 2, 0, 0, 2, 2, 1, 2, 0, 0, 0, 4, 4});
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void doublePatternsMatchNbt(GameTestHelper helper) {
        check(helper, "dismiss_double", new byte[]{1, 0, 0, 5, 4, 5, 0, 0, 1, 1, 2, 2});
        check(helper, "blade_double", new byte[]{
                1, 1, 0, 0, 5, 4, 5, 0, 0, 1, 4, 0, 4, 1, 0, 0, 5, 4, 5, 0, 0, 1, 1});
        helper.succeed();
    }

    private static void check(GameTestHelper helper, String name, byte[] angles) {
        var registry = HexActions.REGISTRY;
        var id = new ResourceLocation(HexBlade.ID, name);
        var action = registry.getOptional(id).orElseThrow();
        var pattern = action.prototype();
        var tag = pattern.serializeToNBT();
        helper.assertTrue(tag.contains("start_dir", Tag.TAG_BYTE) && tag.getByte("start_dir") == 0
                && Arrays.equals(angles, tag.getByteArray("angles")), "Unexpected pattern for " + id + " " + tag);
        for (var other : registry) {
            if (other != action && pattern.sigsEqual(other.prototype())) {
                helper.fail(id + " duplicates " + registry.getKey(other));
            }
        }
    }
}
