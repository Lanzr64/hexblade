package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.eval.env.StaffCastEnv;
import at.petrak.hexcasting.api.casting.eval.vm.CastingVM;
import at.petrak.hexcasting.api.casting.iota.BooleanIota;
import at.petrak.hexcasting.api.casting.iota.DoubleIota;
import at.petrak.hexcasting.api.casting.iota.PatternIota;
import at.petrak.hexcasting.api.casting.iota.Vec3Iota;
import at.petrak.hexcasting.api.casting.math.HexPattern;
import at.petrak.hexcasting.api.misc.MediaConstants;
import at.petrak.hexcasting.common.items.magic.ItemMediaHolder;
import at.petrak.hexcasting.common.lib.HexItems;
import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.intent.BladeIntent;
import com.lanzr.hexblade.intent.IntentClock;
import com.lanzr.hexblade.items.KatanaItem;
import com.lanzr.hexblade.network.IntentPackets.Motion;
import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder(HexBlade.ID)
@PrefixGameTestTemplate(false)
public final class BladeInsightGameTest {
    static ServerPlayer testPlayer(GameTestHelper helper) {
        // Forge's FakePlayer suppresses both advancement awards and network teleports.
        // Keep this test player outside the world to avoid interfering with neighboring tests.
        var server = helper.getLevel().getServer();
        var player = new ServerPlayer(server, helper.getLevel(), new GameProfile(UUID.randomUUID(), "Intent"));
        new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND), player);
        return player;
    }

    private static ServerPlayer wielder(GameTestHelper helper) {
        var player = testPlayer(helper);
        var blade = new ItemStack(HexBlade.KATANA.get());
        KatanaItem.setDevouredDamage(blade, 9);
        player.setItemInHand(InteractionHand.MAIN_HAND, blade);
        return player;
    }

    @GameTest(template = "empty")
    public static void secondBladeDisqualifiesEvenOnMiss(GameTestHelper helper) {
        var player = wielder(helper);
        var intent = BladeIntent.of(player);
        var env = new KatanaCastEnv(player, InteractionHand.MAIN_HAND, KatanaItem.SpellSlot.SOUL);
        for (boolean extra : List.of(true, false)) {
            var start = Vec3.ZERO;
            for (int i = 0; i < 6; i++) {
                var cow = helper.spawn(EntityType.COW, .6F + i * .35F, 1, 1.5F);
                cow.setHealth(1);
                if (i == 0) start = cow.getBoundingBox().getCenter().add(-1, 0, 0);
            }
            player.setPos(start.add(0, 0, -2));
            var dir = new Vec3Iota(new Vec3(4, 0, 0));
            SpatialBladeAction.record(List.of(new Vec3Iota(start), dir), env, player).getEffect().cast(env);
            if (extra) SpatialBladeAction.record(List.of(new Vec3Iota(start.add(0, 2, 0)), dir),
                    env, player).getEffect().cast(env);
            SpatialBladeAction.release(env, player).getEffect().cast(env);
            helper.assertTrue(intent.unlocked() != extra, "Expected only the single release to unlock");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void introspectionReadsReleaseNotReadiness(GameTestHelper helper) {
        var player = wielder(helper);
        var state = BladeIntent.of(player);
        state.award();
        BladeIntent.spent(player, 10000L * MediaConstants.DUST_UNIT);
        var vm = CastingVM.empty(new StaffCastEnv(player, InteractionHand.MAIN_HAND));
        var actions = List.of(IntentAction.READ, IntentAction.INTROSPECT, IntentAction.OPEN,
                IntentAction.INTROSPECT, IntentAction.CLOSE, IntentAction.INTROSPECT);
        var hex = actions.stream().map(a -> new PatternIota(HexPattern.fromAngles(a.angles, a.startDir))).toList();
        var result = vm.queueExecuteAndWrapIotas(hex, helper.getLevel());
        var stack = vm.getImage().getStack();
        helper.assertTrue(result.getResolutionType().getSuccess() && stack.size() == 4
                && stack.get(0) instanceof DoubleIota points && points.getDouble() == 50
                && stack.get(1) instanceof BooleanIota ready && !ready.getBool()
                && stack.get(2) instanceof BooleanIota active && active.getBool()
                && stack.get(3) instanceof BooleanIota closed && !closed.getBool(),
                "Expected [50, false, true, false], got " + stack);
        helper.assertTrue(state.energy() == 45 * IntentClock.UNIT, "Same-tick release did not cost 5 points");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void endingReleaseOnDeathOrLogoutSettlesExactlyOnce(GameTestHelper helper) {
        for (boolean death : List.of(false, true)) {
            var player = wielder(helper);
            var state = BladeIntent.of(player);
            state.award();
            BladeIntent.spent(player, 10000L * MediaConstants.DUST_UNIT);
            state.toggle(true);
            var saved = state.serializeNBT();
            helper.assertTrue(saved.getLong("Energy") == 45 * IntentClock.UNIT, "Save bypassed the minimum");
            helper.assertTrue(state.active() && state.energy() == 50 * IntentClock.UNIT, "Save changed live release");
            if (death) BladeIntent.death(new LivingDeathEvent(player, player.damageSources().generic()));
            else BladeIntent.logout(new PlayerEvent.PlayerLoggedOutEvent(player));
            helper.assertTrue(!state.active() && state.energy() == 45 * IntentClock.UNIT, "Wrong balance after exit");
            state.deserializeNBT(state.serializeNBT());
            BladeIntent.login(new PlayerEvent.PlayerLoggedInEvent(player));
            helper.assertTrue(!state.active() && state.energy() == 45 * IntentClock.UNIT, "Rejoining charged twice");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void phialChargesOnWholeStepsOnly(GameTestHelper helper) {
        var player = wielder(helper);
        var state = BladeIntent.of(player);
        state.award();
        var env = new StaffCastEnv(player, InteractionHand.MAIN_HAND);
        long step = 5000 * MediaConstants.DUST_UNIT;
        long before = state.energy();
        helper.assertTrue(before == 30 * IntentClock.UNIT, "Wrong initial intent");
        state.toggle(true);
        helper.assertTrue(!state.active(), "Initial intent should be below the threshold");
        player.getInventory().setItem(5, ItemMediaHolder.withMedia(new ItemStack(HexItems.BATTERY), 5 * step, 5 * step));
        env.extractMedia(step, true);
        env.extractMedia(step - 1, false);
        helper.assertTrue(state.energy() == before, "Simulation or incomplete payment gave a reward");
        env.extractMedia(1, false);
        helper.assertTrue(state.energy() == before + 10 * IntentClock.UNIT, "Wrong step reward");
        env.extractMedia(2 * step + 1, false);
        var vm = CastingVM.empty(env);
        for (var action : List.of(IntentAction.OPEN, IntentAction.READ)) {
            var pattern = new PatternIota(HexPattern.fromAngles(action.angles, action.startDir));
            helper.assertTrue(vm.queueExecuteAndWrapIota(pattern, helper.getLevel()).getResolutionType().getSuccess(),
                    "Failed to cast " + action);
        }
        helper.assertTrue(state.active() && vm.getImage().getStack().get(0) instanceof DoubleIota value
                && value.getDouble() == 60, "Read or release failed");
        env.extractMedia(step - 1, false);
        helper.assertTrue(state.serializeNBT().getLong("SpentMedia") == 1, "Release must freeze payment progress");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void discountedDustPrepaymentIsScopedToTechniques(GameTestHelper helper) {
        var player = wielder(helper);
        var state = BladeIntent.of(player);
        state.award();
        BladeIntent.spent(player, 10000L * MediaConstants.DUST_UNIT);
        helper.assertTrue(state.threshold() == 50 * IntentClock.UNIT, "Wrong default release threshold");
        state.toggle(true);
        helper.assertTrue(state.active(), "Release failed at exactly 50 points");
        var env = new KatanaCastEnv(player, InteractionHand.MAIN_HAND, KatanaItem.SpellSlot.BLADE);
        var dust = new ItemStack(HexItems.AMETHYST_DUST, 2);
        player.getInventory().setItem(5, dust);
        long fee = MediaConstants.DUST_UNIT / 10;
        env.payTechnique(fee, true);
        helper.assertTrue(state.credit() == 0 && dust.getCount() == 2, "Simulation changed the balance");
        for (int i = 0; i < 10; i++) {
            helper.assertTrue(env.payTechnique(fee, false) == 0, "Failed payment " + i);
            helper.assertTrue(dust.getCount() == 1, "Overcharged integral dust");
        }
        helper.assertTrue(state.credit() == 0, "Unspent credit after ten casts");
        env.payTechnique(fee, false);
        helper.assertTrue(dust.isEmpty() && env.extractMediaEnvironment(fee, true) > 0,
                "Ordinary spell incorrectly spent prepaid credit");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void echoesUseLiveCenterAndStoredDamageOncePerSlash(GameTestHelper helper) {
        var player = wielder(helper);
        var intent = BladeIntent.of(player);
        intent.award();
        BladeIntent.spent(player, 15000L * MediaConstants.DUST_UNIT);
        intent.toggle(true);
        var cow = helper.spawn(EntityType.COW, 1, 1, 1);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        cow.setHealth(100);
        player.setPos(cow.position().add(0, 0, 12));
        var env = new KatanaCastEnv(player, InteractionHand.MAIN_HAND, KatanaItem.SpellSlot.BLADE);
        var cut = new KatanaSlashGeometry.Cleave(new Vec3(0, 0, -2), new Vec3(1, 0, 0));
        KatanaSlash.cleave(env, cut);
        KatanaSlash.fullMoon(env, new Vec3(0, 1, 0), 1);
        KatanaSlash.cleave(env, cut);
        env.finishCast(Motion.SWEEP);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setYRot(90);
        helper.runAfterDelay(6, () -> {
            helper.assertTrue(cow.getHealth() == 100, "Echo hit before the stroke");
            player.setPos(cow.position().add(0, 0, 1.5));
        });
        helper.runAfterDelay(11, () ->
                helper.assertTrue(cow.getHealth() == 60, "Expected two original-strength cuts and one moon"));
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(cow.getHealth() == 60, "An echo must never trigger another echo");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void oldReleaseCannotStrikeAfterReopening(GameTestHelper helper) {
        var player = wielder(helper);
        var intent = BladeIntent.of(player);
        intent.award();
        BladeIntent.spent(player, 35000L * MediaConstants.DUST_UNIT);
        intent.toggle(true);
        var cow = helper.spawn(EntityType.COW, 1, 1, 1);
        cow.setNoAi(true);
        player.setPos(cow.position().add(0, 0, 12));
        var env = new KatanaCastEnv(player, InteractionHand.MAIN_HAND, KatanaItem.SpellSlot.SOUL);
        KatanaSlash.fullMoon(env, new Vec3(0, 1, 0), 1);
        env.finishCast(Motion.DRAW);
        player.setPos(cow.position().add(0, 0, 1));
        intent.toggle(false);
        intent.toggle(true);
        helper.assertTrue(intent.active(), "Second release failed");
        helper.runAfterDelay(13, () -> {
            helper.assertTrue(cow.getHealth() == cow.getMaxHealth(), "Old release struck during new release");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void releasedSlashesBypassHurtCooldown(GameTestHelper helper) {
        var player = wielder(helper);
        var state = BladeIntent.of(player);
        state.award();
        BladeIntent.spent(player, 15000L * MediaConstants.DUST_UNIT);
        state.toggle(true);
        var cow = helper.spawn(EntityType.COW, 1, 1, 1);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
        cow.setHealth(60);
        player.setPos(cow.position().add(0, 0, 1.5));
        var env = new KatanaCastEnv(player, InteractionHand.MAIN_HAND, KatanaItem.SpellSlot.BLADE);
        var cut = KatanaTechnique.CLEAVE.execute(List.of(new Vec3Iota(new Vec3(0, 0, -2)),
                new Vec3Iota(new Vec3(5, 0, 0))), env);
        var moon = KatanaTechnique.FULL_MOON.execute(List.of(new Vec3Iota(new Vec3(0, 1, 0))), env);
        helper.assertTrue(cut.getCost() == MediaConstants.DUST_UNIT / 20
                && moon.getCost() == 3 * MediaConstants.DUST_UNIT / 20, "Wrong reduced costs");
        cut.getEffect().cast(env);
        moon.getEffect().cast(env);
        cut.getEffect().cast(env);
        helper.assertTrue(cow.getHealth() == 20, "Expected 15 + 10 + 15 damage");
        state.toggle(false);
        cut.getEffect().cast(env);
        helper.assertTrue(cow.getHealth() == 20, "Cooldown still bypassed after release ended");
        helper.succeed();
    }
}
