package com.lanzr.hexblade.items;

import at.petrak.hexcasting.api.casting.iota.EntityIota;
import at.petrak.hexcasting.api.casting.iota.IotaType;
import at.petrak.hexcasting.api.casting.iota.NullIota;
import at.petrak.hexcasting.api.casting.iota.PatternIota;
import at.petrak.hexcasting.api.misc.MediaConstants;
import at.petrak.hexcasting.api.mod.HexConfig;
import at.petrak.hexcasting.common.items.magic.ItemMediaHolder;
import at.petrak.hexcasting.common.lib.HexItems;
import at.petrak.hexcasting.common.lib.hex.HexActions;
import com.lanzr.hexblade.HexBlade;
import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder(HexBlade.ID)
@PrefixGameTestTemplate(false)
public final class KatanaCastGameTest {
    @GameTest(template = "empty")
    public static void allBladesUseInventoryBeforeHealth(GameTestHelper helper) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "BladeCost")) {
            @Override public boolean isInvulnerableTo(DamageSource source) { return false; }
        };
        long cost = MediaConstants.DUST_UNIT / 2;
        double rate = HexConfig.common().mediaToHealthRate();
        for (var item : List.of(HexBlade.KATANA.get(), HexBlade.CURSEBOUND_BLADE.get(),
                HexBlade.PYTHAGOREAN_BLADE.get())) {
            var stack = new ItemStack(item);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            var battery = ItemMediaHolder.withMedia(new ItemStack(HexItems.BATTERY), cost * 2, cost * 2);
            player.getInventory().setItem(5, battery);
            float health = player.getHealth();
            if (KatanaItem.canDraw(stack)) {
                helper.assertTrue(KatanaItem.attackMotion(stack) == null, "Sheathed quartz must keep quick draw");
                helper.assertTrue(!KatanaCombat.trySwing(player), "Sheathed quartz swing accepted");
                KatanaItem.setDrawn(stack, true);
                helper.assertTrue(KatanaItem.attackMotion(stack) == KatanaItem.CastMotion.DRAWN_STRIKE,
                        "Drawn quartz should sweep");
                helper.assertTrue(KatanaCombat.trySwing(player), "Quartz swing failed");
            } else {
                var expected = item == HexBlade.CURSEBOUND_BLADE.get()
                        ? KatanaItem.CastMotion.BOUND_STRIKE : KatanaItem.CastMotion.PYTHAGOREAN_STRIKE;
                helper.assertTrue(KatanaItem.attackMotion(stack) == expected, "Wrong melee motion for " + item);
                player.getCooldowns().addCooldown(item, 10);
                KatanaItem.castOnClick(player, true);
                player.getCooldowns().removeCooldown(item);
            }
            helper.assertTrue(HexItems.BATTERY.getMedia(battery) == cost && player.getHealth() == health,
                    "Expected half a dust for a miss without an infusion on " + item);
            HexItems.BATTERY.setMedia(battery, cost / 2);
            helper.assertTrue(KatanaCombat.trySwing(player), "Partial payment failed for " + item);
            health -= (float) Math.max(0.5, (cost / 2) / rate);
            helper.assertTrue(HexItems.BATTERY.getMedia(battery) == 0 && player.getHealth() == health,
                    "Expected battery then health for " + item + ", health " + player.getHealth());
            helper.assertTrue(KatanaCombat.trySwing(player), "No-media swing failed for " + item);
            health -= (float) Math.max(0.5, cost / rate);
            helper.assertTrue(player.getHealth() == health, "Wrong health payment for " + item);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void leftClickWritesHitEntityOrNull(GameTestHelper helper) {
        var world = helper.getLevel();
        var player = FakePlayerFactory.get(world, new GameProfile(UUID.randomUUID(), "BladeHit"));
        var end = new TickEvent.PlayerTickEvent(TickEvent.Phase.END, player);
        var spell = new ListTag();
        spell.add(IotaType.serialize(new PatternIota(HexActions.WRITE.prototype())));
        for (var item : List.of(HexBlade.CURSEBOUND_BLADE.get(), HexBlade.PYTHAGOREAN_BLADE.get())) {
            long cost = MediaConstants.DUST_UNIT / 2;
            var battery = ItemMediaHolder.withMedia(new ItemStack(HexItems.BATTERY), cost * 4, cost * 4);
            player.getInventory().setItem(5, battery);
            var stack = new ItemStack(item);
            KatanaItem.writeSpell(stack, KatanaItem.SpellSlot.BLADE, spell);
            var focus = new ItemStack(HexItems.FOCUS);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            player.setItemInHand(InteractionHand.OFF_HAND, focus);
            var cow = helper.spawn(EntityType.COW, 1, 1, 1);
            player.setPos(cow.position().add(0, 0, 1));
            float before = cow.getHealth();
            player.attack(cow);
            helper.assertTrue(cow.getHealth() < before, "Blade spell prevented normal damage");
            player.getCooldowns().removeCooldown(item);
            KatanaCombat.tick(end);
            helper.assertTrue(HexItems.BATTERY.getMedia(battery) == 3 * cost, "Hit charged incorrectly");
            helper.assertTrue(HexItems.FOCUS.readIota(focus, world) instanceof EntityIota hit && hit.getEntity() == cow,
                    "Missing or overwritten melee target for " + item);

            KatanaItem.castOnClick(player, true);
            helper.assertTrue(HexItems.BATTERY.getMedia(battery) == 2 * cost, "Miss charged incorrectly");
            helper.assertTrue(HexItems.FOCUS.readIota(focus, world) instanceof NullIota,
                    "Miss did not replace previous hit with null for " + item);

            player.getCooldowns().removeCooldown(item);
            HexItems.FOCUS.writeDatum(focus, new EntityIota(cow));
            cow.setInvulnerable(true);
            player.attack(cow);
            KatanaCombat.tick(end);
            helper.assertTrue(HexItems.BATTERY.getMedia(battery) == cost, "Blocked hit charged incorrectly");
            helper.assertTrue(HexItems.FOCUS.readIota(focus, world) instanceof NullIota,
                    "Ineffective attack supplied a target for " + item);
            cow.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void rightClickKeepsBladeStateAndDoesNotStartDraw(GameTestHelper helper) {
        var world = helper.getLevel();
        var player = FakePlayerFactory.get(world, new GameProfile(UUID.randomUUID(), "QuartzCast"));
        var item = HexBlade.KATANA.get();
        var spell = new ListTag();
        spell.add(IotaType.serialize(new PatternIota(HexActions.CONST$TRUE.prototype())));
        for (var hand : InteractionHand.values()) {
            for (boolean drawn : new boolean[]{false, true}) {
                var stack = new ItemStack(item);
                KatanaItem.setDrawn(stack, drawn);
                player.setItemInHand(hand, stack);
                player.getCooldowns().removeCooldown(item);
                helper.assertTrue(stack.use(world, player, hand).getResult() == InteractionResult.FAIL,
                        "An empty slot accepted a cast");
                KatanaItem.writeSpell(stack, drawn ? KatanaItem.SpellSlot.BLADE : KatanaItem.SpellSlot.SCABBARD, spell);
                helper.assertTrue(stack.use(world, player, hand).getResult() == InteractionResult.CONSUME,
                        "Expected a cast without a vanilla swing");
                var motion = drawn ? KatanaItem.CastMotion.DRAWN : KatanaItem.CastMotion.SHEATHED;
                helper.assertTrue(KatanaItem.castMotion(stack) == motion && !KatanaCombat.isTransitioning(player),
                        "Right click changed the draw state");
                player.getCooldowns().addCooldown(item, 10);
                helper.assertTrue(stack.use(world, player, hand).getResult() == InteractionResult.FAIL,
                        "A cast bypassed cooldown");
            }
        }
        helper.succeed();
    }
}
