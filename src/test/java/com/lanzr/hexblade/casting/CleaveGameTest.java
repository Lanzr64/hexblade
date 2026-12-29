package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.iota.Vec3Iota;
import at.petrak.hexcasting.api.casting.mishaps.MishapDisallowedSpell;
import at.petrak.hexcasting.api.misc.MediaConstants;
import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.items.KatanaItem;
import com.lanzr.hexblade.items.KatanaItem.SpellSlot;
import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder(HexBlade.ID)
@PrefixGameTestTemplate(false)
public final class CleaveGameTest {
    @GameTest(template = "empty")
    public static void cleaveUsesEveryAvailableSlot(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "CleaveSlots"));
        var args = List.of(new Vec3Iota(new Vec3(0, 0, -16)), new Vec3Iota(new Vec3(1, 0, 0)));
        for (var item : List.of(HexBlade.KATANA.get(), HexBlade.CURSEBOUND_BLADE.get(),
                HexBlade.PYTHAGOREAN_BLADE.get())) {
            var stack = new ItemStack(item);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            for (var slot : SpellSlot.values()) {
                var env = new KatanaCastEnv(player, InteractionHand.MAIN_HAND, slot);
                boolean supported = KatanaItem.supportsSlot(stack, slot);
                try {
                    var result = KatanaTechnique.CLEAVE.execute(args, env);
                    helper.assertTrue(supported, "Unexpected slot " + item + " " + slot);
                    helper.assertTrue(result.getCost() == 4 * MediaConstants.DUST_UNIT, "Wrong capped cost");
                } catch (MishapDisallowedSpell ex) {
                    helper.assertTrue(!supported, "Rejected " + item + " " + slot);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void cleaveHitsOnceAndChargesOnlyForExtension(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "CleaveStrike"));
        var cow = helper.spawn(EntityType.COW, 1, 1, 1);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
        cow.setHealth(60);
        player.setPos(cow.position().add(0, 0, 1.5));
        var blade = new ItemStack(HexBlade.KATANA.get());
        KatanaItem.setDevouredDamage(blade, 9);
        player.setItemInHand(InteractionHand.MAIN_HAND, blade);
        var env = new KatanaCastEnv(player, InteractionHand.MAIN_HAND, SpellSlot.SCABBARD);
        var args = List.of(new Vec3Iota(new Vec3(0, 0, -2)), new Vec3Iota(new Vec3(12, 0, 0)));
        var result = KatanaTechnique.CLEAVE.execute(args, env);
        helper.assertTrue(result.getCost() == MediaConstants.DUST_UNIT, "Wrong minimum cost");
        result.getEffect().cast(env);
        helper.assertTrue(cow.getHealth() == 45, "Expected 15 damage, health " + cow.getHealth());
        var moon = KatanaTechnique.FULL_MOON.execute(List.of(new Vec3Iota(new Vec3(0, 1, 0))), env);
        helper.assertTrue(moon.getCost() == 3 * MediaConstants.DUST_UNIT, "Wrong Full Moon base cost");
        helper.succeed();
    }
}
