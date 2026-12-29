package com.lanzr.hexblade.items;

import at.petrak.hexcasting.api.casting.eval.env.PackagedItemCastEnv;
import at.petrak.hexcasting.api.casting.iota.BooleanIota;
import at.petrak.hexcasting.api.casting.iota.DoubleIota;
import at.petrak.hexcasting.api.casting.iota.EntityIota;
import at.petrak.hexcasting.api.casting.iota.ListIota;
import at.petrak.hexcasting.api.casting.iota.NullIota;
import at.petrak.hexcasting.api.casting.iota.PatternIota;
import at.petrak.hexcasting.api.casting.mishaps.MishapBadEntity;
import at.petrak.hexcasting.common.lib.HexItems;
import at.petrak.hexcasting.common.lib.hex.HexActions;
import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.casting.KatanaInfusionAction;
import com.lanzr.hexblade.items.KatanaItem.SpellSlot;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder(HexBlade.ID)
@PrefixGameTestTemplate(false)
public final class PythagoreanBladeGameTest {
    @GameTest(template = "empty")
    public static void onlyReleasePassesGemCountToSoul(GameTestHelper helper) {
        var world = helper.getLevel();
        var player = FakePlayerFactory.get(world, new GameProfile(UUID.randomUUID(), "Pythagoras"));
        player.getInventory().setItem(5, new ItemStack(HexItems.AMETHYST_DUST, 3));
        var hand = InteractionHand.MAIN_HAND;
        var item = HexBlade.PYTHAGOREAN_BLADE.get();
        var pos = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 1, 1)));
        player.setPos(pos);
        var drop = new ItemEntity(world, pos.x, pos.y, pos.z, new ItemStack(item));
        world.addFreshEntity(drop);
        var env = new PackagedItemCastEnv(player, hand);
        var write = new PatternIota(HexActions.WRITE.prototype());
        var target = new EntityIota(drop);
        new KatanaInfusionAction(SpellSlot.SOUL).execute(List.of(new ListIota(List.of(write)), target), env)
                .getEffect().cast(env);
        var left = new ListIota(List.of(write));
        new KatanaInfusionAction(SpellSlot.BLADE).execute(List.of(left, target), env).getEffect().cast(env);
        try {
            new KatanaInfusionAction(SpellSlot.SCABBARD).execute(List.of(left, target), env);
            helper.fail("Accepted a scabbard infusion");
        } catch (MishapBadEntity expected) {}

        var blade = drop.getItem().copy();
        drop.discard();
        player.setItemInHand(hand, blade);
        var focus = new ItemStack(HexItems.FOCUS);
        player.setItemInHand(InteractionHand.OFF_HAND, focus);
        KatanaCombat.requestToggle(player);
        KatanaCombat.requestAction(player, true);
        helper.assertTrue(KatanaItem.isDrawn(blade) && !KatanaCombat.isTransitioning(player)
                && KatanaCombat.trySwing(player), "Unexpected toggle or blocked strike");
        KatanaItem.castOnClick(player, true);
        helper.assertTrue(HexItems.FOCUS.readIota(focus, world) instanceof NullIota,
                "Left click did not cast the Blade spell");
        player.getCooldowns().removeCooldown(item);
        blade.use(world, player, hand);
        player.stopUsingItem();
        helper.assertTrue(HexItems.FOCUS.readIota(focus, world) instanceof NullIota, "Canceled hold cast Soul");

        for (int ticks : new int[]{0, 13, 14, 27, 28, 41, 42, 55, 56, 69, 70, 160}) {
            player.getCooldowns().removeCooldown(item);
            HexItems.FOCUS.writeDatum(focus, new BooleanIota(false));
            blade.use(world, player, hand);
            KatanaItem.castOnClick(player, true);
            helper.assertTrue(player.isUsingItem() && !KatanaCombat.trySwing(player)
                    && HexItems.FOCUS.readIota(focus, world) instanceof BooleanIota b && !b.getBool(),
                    "Starting the hold fired a spell or allowed a strike");
            blade.releaseUsing(world, player, blade.getUseDuration() - ticks);
            player.stopUsingItem();
            var value = HexItems.FOCUS.readIota(focus, world);
            helper.assertTrue(value instanceof DoubleIota n && n.getDouble() == Math.min(5, ticks / 14),
                    "Incorrect initial Soul stack after " + ticks + " ticks: " + value);
        }
        KatanaItem.clearSpells(blade);
        helper.assertTrue(!KatanaItem.hasAnySpell(blade), "Erase left an infused slot");
        helper.succeed();
    }
}
