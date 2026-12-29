package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.iota.EntityIota;
import at.petrak.hexcasting.api.casting.mishaps.MishapDisallowedSpell;
import at.petrak.hexcasting.api.misc.MediaConstants;
import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.items.KatanaItem.SpellSlot;
import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder(HexBlade.ID)
@PrefixGameTestTemplate(false)
public final class DevourBladeGameTest {
    @GameTest(template = "empty")
    public static void onlyAvailableSoulAndScabbardCanDevour(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "DevourSlots"));
        var hand = InteractionHand.MAIN_HAND;
        var quartz = HexBlade.KATANA.get();
        var bound = HexBlade.CURSEBOUND_BLADE.get();
        var pythagorean = HexBlade.PYTHAGOREAN_BLADE.get();
        for (var item : List.of(quartz, bound, pythagorean)) {
            for (var slot : SpellSlot.values()) {
                var blade = new ItemStack(item);
                if (item == quartz && slot == SpellSlot.SOUL) blade.getOrCreateTag().putBoolean("Drawn", true);
                player.setItemInHand(hand, blade);
                var env = new KatanaCastEnv(player, hand, slot);
                var drop = helper.spawnItem(Items.DIAMOND_AXE, 1, 1, 1);
                player.setPos(drop.position().add(0, 0, 1));
                boolean allowed = slot == SpellSlot.SOUL && item != bound
                        || slot == SpellSlot.SCABBARD && item != pythagorean;
                try {
                    var result = KatanaTechnique.DEVOUR_BLADE.execute(List.of(new EntityIota(drop)), env);
                    helper.assertTrue(allowed, "Unexpected slot " + item + " " + slot);
                    helper.assertTrue(result.getCost() == 64L * MediaConstants.SHARD_UNIT, "Devour cost changed");
                    result.getEffect().cast(env);
                    helper.assertTrue(drop.isRemoved() && KatanaSlash.weaponDamage(blade, 1)
                            == KatanaSlash.weaponDamage(new ItemStack(Items.DIAMOND_AXE), 1), "Failed to devour");
                } catch (MishapDisallowedSpell ex) {
                    helper.assertTrue(!allowed && drop.isAlive(), "Rejected " + item + " " + slot);
                    drop.discard();
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void swappingBladesCancelsDevour(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "DevourSwap"));
        var drop = helper.spawnItem(Items.DIAMOND_AXE, 1, 1, 1);
        player.setPos(drop.position().add(0, 0, 1));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(HexBlade.PYTHAGOREAN_BLADE.get()));
        var env = new KatanaCastEnv(player, InteractionHand.MAIN_HAND, SpellSlot.SOUL);
        var result = KatanaTechnique.DEVOUR_BLADE.execute(List.of(new EntityIota(drop)), env);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(HexBlade.PYTHAGOREAN_BLADE.get()));
        result.getEffect().cast(env);
        helper.assertTrue(drop.isAlive(), "Swapping blades consumed the drop");
        drop.discard();
        helper.succeed();
    }
}
