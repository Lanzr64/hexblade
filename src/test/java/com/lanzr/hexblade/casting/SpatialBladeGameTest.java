package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.iota.Vec3Iota;
import at.petrak.hexcasting.api.casting.mishaps.MishapDisallowedSpell;
import at.petrak.hexcasting.api.misc.MediaConstants;
import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.intent.BladeIntent;
import com.lanzr.hexblade.items.KatanaItem;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder(HexBlade.ID)
@PrefixGameTestTemplate(false)
public final class SpatialBladeGameTest {
    @GameTest(template = "empty")
    public static void sharedPatternsAcceptEveryBladeButSpatialIaiRequiresSoul(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "BladePatterns"));
        player.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))));
        var hand = InteractionHand.MAIN_HAND;
        var origin = new Vec3Iota(player.position());
        var unit = new Vec3Iota(new Vec3(0, 1, 0));
        for (var item : List.of(HexBlade.KATANA.get(), HexBlade.CURSEBOUND_BLADE.get(),
                HexBlade.PYTHAGOREAN_BLADE.get())) {
            var stack = new ItemStack(item);
            player.setItemInHand(hand, stack);
            for (var slot : KatanaItem.SpellSlot.values()) {
                var env = new KatanaCastEnv(player, hand, slot);
                boolean supported = KatanaItem.supportsSlot(stack, slot);
                if (supported) {
                    KatanaTechnique.SPATIAL_THOUGHT.execute(List.of(origin, unit), env);
                    KatanaTechnique.FULL_MOON.execute(List.of(unit), env);
                    KatanaTechnique.VECTOR_BLINK.execute(List.of(unit), env);
                }
                boolean canRelease = supported && slot == KatanaItem.SpellSlot.SOUL;
                try {
                    var release = KatanaTechnique.SPATIAL_IAI.execute(List.of(), env);
                    helper.assertTrue(canRelease, "Unexpected Spatial Iai from " + item + " " + slot);
                    helper.assertTrue(release.getCost() == 0, "Empty Spatial Iai charged media");
                } catch (MishapDisallowedSpell ex) {
                    helper.assertTrue(!canRelease, "Spatial Iai rejected " + item + " " + slot);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void spatialIaiAlwaysBypassesHurtCooldown(GameTestHelper helper) {
        var player = BladeInsightGameTest.testPlayer(helper);
        var blade = new ItemStack(HexBlade.KATANA.get());
        KatanaItem.setDevouredDamage(blade, 9);
        player.setItemInHand(InteractionHand.MAIN_HAND, blade);
        var env = new KatanaCastEnv(player, InteractionHand.MAIN_HAND, KatanaItem.SpellSlot.SOUL);
        var cow = helper.spawn(EntityType.COW, 1, 1, 1);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        cow.setHealth(100);
        player.setPos(cow.position().add(0, 0, 2));
        var start = cow.getBoundingBox().getCenter().add(-1, 0, 0);
        var args = List.of(new Vec3Iota(start), new Vec3Iota(new Vec3(2, 0, 0)));
        var normal = player.damageSources().playerAttack(player);
        cow.hurt(normal, 10);
        helper.assertTrue(cow.getHealth() == 90 && !cow.hurt(normal, 10), "Expected normal hurt cooldown");

        var intent = BladeIntent.of(player);
        for (int i = 0; i < 4; i++) {
            if (i == 2) {
                intent.award();
                BladeIntent.spent(player, 10000L * MediaConstants.DUST_UNIT);
                intent.toggle(true);
            }
            if (i == 3) intent.toggle(false);
            helper.assertTrue(intent.active() == (i == 2), "Unexpected release state");
            var record = KatanaTechnique.SPATIAL_THOUGHT.execute(args, env);
            long cost = 6L * MediaConstants.DUST_UNIT;
            helper.assertTrue(record.getCost() == (intent.active() ? cost / 20 : cost), "Spatial Thought cost changed");
            record.getEffect().cast(env);
            var release = KatanaTechnique.SPATIAL_IAI.execute(List.of(), env);
            helper.assertTrue(release.getCost() == 0, "Spatial Iai charged media on cast " + (i + 1));
            release.getEffect().cast(env);
            helper.assertTrue(cow.getHealth() == 80 - i * 10, "Spatial Iai lost damage on cast " + (i + 1));
        }
        helper.assertTrue(!cow.hurt(normal, 10), "Spatial Iai cleared cooldown for normal attacks");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void enchantedCutsStackPerTarget(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SpatialBlade"));
        var first = helper.spawn(EntityType.COW, 0.7f, 1, 1.5f);
        var second = helper.spawn(EntityType.COW, 2.3f, 1, 1.5f);
        for (var cow : List.of(first, second)) {
            cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
            cow.setHealth(60);
        }
        var a = first.getBoundingBox().getCenter();
        var b = second.getBoundingBox().getCenter();
        var direction = b.subtract(a).normalize();
        var start = a.subtract(direction);
        player.setPos(start.add(0, 0, -2));
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, new ItemStack(HexBlade.KATANA.get()));
        var env = new KatanaCastEnv(player, hand, KatanaItem.SpellSlot.SOUL);
        for (var end : List.of(b.add(direction), b)) {
            var args = List.of(new Vec3Iota(start), new Vec3Iota(end.subtract(start)));
            SpatialBladeAction.record(args, env, player).getEffect().cast(env);
        }

        // Release with a different blade. Base 1 + devoured 9 + Sharpness III 2 = 12.
        var sword = new ItemStack(HexBlade.KATANA.get());
        KatanaItem.setDevouredDamage(sword, 9);
        sword.enchant(Enchantments.SHARPNESS, 3);
        sword.enchant(Enchantments.FIRE_ASPECT, 1);
        player.setItemInHand(hand, sword);
        var soul = new KatanaCastEnv(player, hand, KatanaItem.SpellSlot.SOUL);
        var release = SpatialBladeAction.release(soul, player);
        helper.assertTrue(release.getCost() == 0, "Multi-cut Spatial Iai charged media");
        release.getEffect().cast(soul);
        helper.assertTrue(first.getHealth() == 36, "Expected two stacked hits, health " + first.getHealth());
        helper.assertTrue(second.getHealth() == 48, "Expected one complete hit, health " + second.getHealth());
        helper.assertTrue(first.isOnFire() && second.isOnFire(), "Missing Fire Aspect");
        helper.succeed();
    }
}
