package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.eval.vm.CastingImage;
import at.petrak.hexcasting.api.casting.eval.vm.SpellContinuation;
import at.petrak.hexcasting.api.casting.iota.Iota;
import at.petrak.hexcasting.api.casting.iota.DoubleIota;
import at.petrak.hexcasting.api.casting.iota.NullIota;
import at.petrak.hexcasting.api.casting.iota.Vec3Iota;
import at.petrak.hexcasting.api.casting.mishaps.MishapInvalidIota;
import at.petrak.hexcasting.api.misc.MediaConstants;
import at.petrak.hexcasting.common.items.magic.ItemMediaHolder;
import at.petrak.hexcasting.common.lib.HexItems;
import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.intent.BladeIntent;
import com.lanzr.hexblade.intent.IntentClock;
import com.lanzr.hexblade.items.KatanaItem;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(HexBlade.ID)
@PrefixGameTestTemplate(false)
public final class BladeDoubleGameTest {
    private static KatanaCastEnv wielder(GameTestHelper helper) {
        var player = BladeInsightGameTest.testPlayer(helper);
        var stack = new ItemStack(HexBlade.CURSEBOUND_BLADE.get());
        KatanaItem.setDevouredDamage(stack, 9);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.setYRot(0);
        BladeIntent.of(player).award();
        player.getInventory().setItem(5, new ItemStack(net.minecraft.world.item.Items.AMETHYST_SHARD, 64));
        return new KatanaCastEnv(player, InteractionHand.MAIN_HAND, KatanaItem.SpellSlot.BLADE);
    }

    // Keep the original slashes above the arena, away from targets in parallel game tests.
    private static final Vec3 OFFSET = new Vec3(0, -6, 0);

    @GameTest(template = "empty", batch = "blade_doubles")
    public static void lifecycleCancelsAllPendingStrikes(GameTestHelper helper) {
        var env = wielder(helper);
        var player = env.getCaster();
        var cow = helper.spawn(EntityType.COW, 1, 1, 1);
        cow.setNoAi(true);
        player.setPos(cow.position().subtract(OFFSET).add(0, 0, -1));
        float health = cow.getHealth();
        for (int i = 0; i < 3; i++) {
            BladeDoubles.summon(player, 0, OFFSET, 4, 10);
            BladeDoubles.summon(player, 4, OFFSET, 6, 10);
            KatanaSlash.fullMoon(env, new Vec3(0, 1, 0), 1);
            switch (i) {
                case 0 -> BladeDoubles.death(new LivingDeathEvent(player, player.damageSources().generic()));
                case 1 -> BladeDoubles.dimension(new PlayerEvent.PlayerChangedDimensionEvent(player, Level.OVERWORLD, Level.NETHER));
                case 2 -> BladeDoubles.logout(new PlayerEvent.PlayerLoggedOutEvent(player));
            }
            helper.assertTrue(BladeDoubles.get(player, 0) == null && BladeDoubles.get(player, 4) == null,
                    "Lifecycle event " + i + " did not remove all doubles");
        }
        helper.runAfterDelay(9, () -> {
            helper.assertTrue(cow.getHealth() == health, "Removed double attacked after cleanup");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "blade_doubles")
    public static void summonRequiresIntentAndOnlyPaysOnSuccess(GameTestHelper helper) {
        var env = wielder(helper);
        var player = env.getCaster();
        var state = BladeIntent.of(player);
        var args = List.<Iota>of(new Vec3Iota(Vec3.ZERO), new DoubleIota(0), new DoubleIota(0), new DoubleIota(1));
        long before = state.energy();
        for (int i = 1; i <= 6; i++) {
            var result = KatanaTechnique.SUMMON_DOUBLE.execute(args, env);
            helper.assertTrue(state.energy() == before, "Evaluation spent intent");
            result.getEffect().cast(env);
            before -= 5 * IntentClock.UNIT;
            helper.assertTrue(state.energy() == before, "Incorrect payment on summon or replacement");
        }
        var original = BladeDoubles.get(player, 0);
        helper.assertTrue(original != null && state.energy() == 0, "Exact balance rejected");
        try {
            KatanaTechnique.SUMMON_DOUBLE.execute(args, env);
            helper.fail("Accepted summon without enough intent");
        } catch (at.petrak.hexcasting.api.casting.mishaps.MishapDisallowedSpell expected) {
            helper.assertTrue(original == BladeDoubles.get(player, 0), "Failed summon lost existing double");
        }
        BladeDoubles.dismiss(player, -1);
        helper.assertTrue(state.energy() == 0, "Recall refunded intent");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "blade_doubles")
    public static void fiveSlotsCostReplacementAndRecall(GameTestHelper helper) {
        var env = wielder(helper);
        var player = env.getCaster();
        for (int i = 0; i < 5; i++) {
            var result = KatanaTechnique.SUMMON_DOUBLE.execute(List.of(new Vec3Iota(new Vec3(i, 0, 0)),
                    new DoubleIota(i), new DoubleIota(50), new DoubleIota(15)), env);
            helper.assertTrue(result.getCost() == 45L * MediaConstants.DUST_UNIT, "Wrong price");
            result.getEffect().cast(env);
        }
        try {
            KatanaTechnique.SUMMON_DOUBLE.execute(List.of(new Vec3Iota(Vec3.ZERO),
                    new DoubleIota(0), new DoubleIota(1.5), new DoubleIota(1)), env);
            helper.fail("Fractional tick accepted");
        } catch (MishapInvalidIota expected) {
            // Expected.
        }
        var dismiss = KatanaTechnique.DISMISS_DOUBLE.execute(List.of(new DoubleIota(0)), env);
        helper.assertTrue(dismiss.getCost() == 0, "Dismissal must be free");
        dismiss.getEffect().cast(env);
        helper.assertTrue(BladeDoubles.get(player, 0) == null, "Index not removed");
        for (int i = 1; i < 5; i++) helper.assertTrue(BladeDoubles.get(player, i) != null, "Other slot removed");
        KatanaTechnique.DISMISS_DOUBLE.execute(List.of(new NullIota()), env).getEffect().cast(env);
        for (int i = 0; i < 5; i++) helper.assertTrue(BladeDoubles.get(player, i) == null, "Dismiss all failed");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "blade_doubles")
    public static void summonConsumesOnlyItsOptionalDirection(GameTestHelper helper) {
        var env = wielder(helper);
        var player = env.getCaster();
        var action = KatanaTechnique.SUMMON_DOUBLE;
        var marker = new Vec3Iota(new Vec3(4, 3, 2));
        List<Iota> base = List.of(new Vec3Iota(Vec3.ZERO), new DoubleIota(0), new DoubleIota(12), new DoubleIota(15));
        var args = new java.util.ArrayList<>(base);
        for (Iota direction : new Iota[]{null, new NullIota(), new Vec3Iota(player.getLookAngle()),
                new Vec3Iota(new Vec3(0, 1, 0))}) {
            args.clear();
            args.add(marker);
            args.addAll(base);
            if (direction != null) args.add(direction);
            var image = new CastingImage().copy(args, 0, List.of(), false, 0, new net.minecraft.nbt.CompoundTag());
            var result = action.operate(env, image, SpellContinuation.Done.INSTANCE);
            helper.assertTrue(result.getNewImage().getStack().equals(List.of(marker)), "Optional input corrupted the stack");
            var spell = action.execute(args.subList(1, args.size()), env);
            spell.getEffect().cast(env);
            boolean angled = direction instanceof Vec3Iota v && v.getVec3().y == 1;
            helper.assertTrue((BladeDoubles.get(player, 0).path() != null) == angled, "Wrong rotation mode");
        }
        for (var invalid : List.of(List.<Iota>of(base.get(0), base.get(1), base.get(2), new DoubleIota(16)),
                List.of(base.get(0), base.get(1), base.get(2), base.get(3), new Vec3Iota(Vec3.ZERO)))) {
            try {
                action.execute(invalid, env);
                helper.fail("Accepted overlong lifetime or zero direction");
            } catch (MishapInvalidIota expected) {
                // Invalid inputs must fail before payment.
            }
        }
        BladeDoubles.dismiss(player, -1);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "blade_doubles")
    public static void directedDoubleRisesButCleaveStillTravelsForward(GameTestHelper helper) {
        var env = wielder(helper);
        var player = env.getCaster();
        player.setXRot(0);
        var cow = helper.spawn(EntityType.COW, 1, 1, 1);
        cow.setNoAi(true);
        var start = cow.position().add(0, 3, -1.65);
        player.setPos(start);
        var spell = KatanaTechnique.SUMMON_DOUBLE.execute(List.of(new Vec3Iota(OFFSET), new DoubleIota(0),
                new DoubleIota(5), new DoubleIota(15), new Vec3Iota(new Vec3(0, 5, 0))), env);
        spell.getEffect().cast(env);
        var copy = BladeDoubles.get(player, 0);
        player.setPos(start.add(0, 0, 3));
        helper.assertTrue(copy.position(player.position(), 0).distanceTo(cow.position().add(0, 0, -1.65)) < .001,
                "Forward movement did not lift the double");
        KatanaSlash.cleave(env, new KatanaSlashGeometry.Cleave(new Vec3(0, 0, 2), new Vec3(1, 0, 0)));
        helper.assertTrue(cow.getHealth() == 10, "Premature or original attack hit");
        player.setPos(start);
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(!cow.isAlive(), "The delayed cut was redirected or missed the raised origin");
            BladeDoubles.dismiss(player, -1);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "blade_doubles")
    public static void differentDelaysKeepTheSameStrikePositionAfterMovingAndTurning(GameTestHelper helper) {
        var env = wielder(helper);
        var player = env.getCaster();
        var cow = helper.spawn(EntityType.COW, 1, 1, 1);
        cow.setNoAi(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        cow.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        cow.setHealth(100);
        player.setPos(cow.position().subtract(OFFSET));
        player.setYRot(90);
        var offset = OFFSET.add(1, 0, 0);
        BladeDoubles.summon(player, 0, offset, 0, 10);
        BladeDoubles.summon(player, 1, offset, 6, 10);
        BladeDoubles.summon(player, 2, offset, 50, 10);
        BladeIntent.spent(player, 30_000L * MediaConstants.DUST_UNIT);
        BladeIntent.of(player).toggle(true);
        KatanaSlash.cleave(env, new KatanaSlashGeometry.Cleave(new Vec3(0, 0, 2), new Vec3(.25, 0, 0)));
        helper.assertTrue(cow.getHealth() == 85, "Instant double missed or delayed double struck early");
        player.setYRot(0);
        player.setPos(player.position().add(0, 0, 6));
        helper.runAfterDelay(3, () -> helper.assertTrue(cow.getHealth() == 85, "Six-tick strike fired early"));
        helper.runAfterDelay(9, () -> helper.assertTrue(cow.getHealth() == 70, "Six-tick strike missed"));
        helper.runAfterDelay(47, () -> helper.assertTrue(cow.getHealth() == 70, "Fifty-tick strike fired early"));
        helper.runAfterDelay(55, () -> {
            helper.assertTrue(cow.getHealth() == 55, "Fifty-tick strike missed");
            BladeDoubles.dismiss(player, -1);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "blade_doubles")
    public static void delayedCleaveUsesOriginalPoseAndDamage(GameTestHelper helper) {
        var env = wielder(helper);
        var player = env.getCaster();
        var cow = helper.spawn(EntityType.COW, 1, 1, 1);
        cow.setNoAi(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        cow.setHealth(100);
        var offset = OFFSET.add(3, 0, 0);
        player.setPos(cow.position().subtract(OFFSET).add(3, 0, -1));
        BladeDoubles.summon(player, 0, offset, 6, 2);
        KatanaSlash.cleave(env, new KatanaSlashGeometry.Cleave(new Vec3(0, 0, 2), new Vec3(1, 0, 0)));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(cow.getHealth() == 100, "Early strike");
            player.setPos(cow.position().subtract(OFFSET).add(3, 0, -5));
            player.setYRot(180);
        });
        helper.runAfterDelay(9, () -> {
            helper.assertTrue(cow.getHealth() == 85, "Wrong origin or damage " + cow.getHealth());
            BladeDoubles.dismiss(player, -1);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "blade_doubles")
    public static void copiesPaySeparatelyAtImpactAndKeepOriginalDiscount(GameTestHelper helper) {
        var env = wielder(helper);
        var player = env.getCaster();
        var state = BladeIntent.of(player);
        var battery = ItemMediaHolder.withMedia(new ItemStack(HexItems.BATTERY), 100_000, 100_000);
        player.getInventory().setItem(5, battery);
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new net.minecraft.core.BlockPos(1, 1, 1))).add(0, 10, 0));
        BladeDoubles.summon(player, 0, Vec3.ZERO, 0, 5);
        BladeDoubles.summon(player, 1, Vec3.ZERO, 6, 5);
        BladeDoubles.summon(player, 2, Vec3.ZERO, 6, 5);
        // Invoke the original strike directly so only the copies debit the battery.
        KatanaSlash.fullMoon(env, new Vec3(0, 1, 0), 1);
        helper.assertTrue(HexItems.BATTERY.getMedia(battery) == 88_000, "Wrong immediate or prepaid delayed fee");
        BladeIntent.spent(player, 30_000L * MediaConstants.DUST_UNIT);
        state.toggle(true);
        helper.assertTrue(state.active(), "Release failed");
        long beforeSummon = state.energy();
        BladeDoubles.summon(player, 3, Vec3.ZERO, 0, 5);
        helper.assertTrue(state.energy() == beforeSummon - 5 * IntentClock.UNIT, "Release discounted the 5 intent cost");
        KatanaSlash.fullMoon(env, new Vec3(0, 1, 0), 1);
        KatanaSlash.cleave(env, new KatanaSlashGeometry.Cleave(new Vec3(0, 0, 2), new Vec3(1, 0, 0)));
        helper.assertTrue(HexItems.BATTERY.getMedia(battery) == 86_400, "Wrong discount on two immediate copies");
        BladeDoubles.dismiss(player, 2);
        state.toggle(false);
        helper.runAfterDelay(9, () -> {
            helper.assertTrue(HexItems.BATTERY.getMedia(battery) == 73_600, "Delayed price changed or canceled slot charged");
            BladeDoubles.dismiss(player, -1);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "blade_doubles")
    public static void insufficientMediaSkipsOnlyThatReplay(GameTestHelper helper) {
        var env = wielder(helper);
        var player = env.getCaster();
        var cow = helper.spawn(EntityType.COW, 1, 1, 1);
        cow.setNoAi(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        cow.setHealth(100);
        player.setPos(cow.position().subtract(OFFSET).add(0, 0, -1));
        var battery = ItemMediaHolder.withMedia(new ItemStack(HexItems.BATTERY), 11_999, 12_000);
        player.getInventory().setItem(5, battery);
        float health = player.getHealth();
        BladeDoubles.summon(player, 0, OFFSET, 0, 5);
        KatanaSlash.fullMoon(env, new Vec3(0, 1, 0), 1);
        helper.assertTrue(cow.getHealth() == 100 && player.getHealth() == health
                && HexItems.BATTERY.getMedia(battery) == 11_999, "Unfunded replay hit, overcast or partly paid");
        KatanaSlash.cleave(env, new KatanaSlashGeometry.Cleave(new Vec3(0, 0, 2), new Vec3(1, 0, 0)));
        helper.assertTrue(cow.getHealth() == 85 && HexItems.BATTERY.getMedia(battery) == 7_999,
                "Next affordable slash failed or paid the wrong price");
        helper.assertTrue(BladeIntent.of(player).serializeNBT().getLong("SpentMedia") == 4000, "Incorrect charge progress");
        BladeDoubles.dismiss(player, -1);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "blade_doubles")
    public static void zeroDelayHitsAndReplacementCancelsPendingMoon(GameTestHelper helper) {
        var env = wielder(helper);
        var player = env.getCaster();
        var cow = helper.spawn(EntityType.COW, 1, 1, 1);
        cow.setNoAi(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        cow.setHealth(100);
        player.setPos(cow.position().subtract(OFFSET).add(0, 0, -1));
        BladeDoubles.summon(player, 0, OFFSET, 0, 1);
        BladeDoubles.summon(player, 1, OFFSET, 14, 2);
        BladeDoubles.summon(player, 2, OFFSET, 14, 2);
        BladeDoubles.summon(player, 3, OFFSET, 20, 1);
        KatanaSlash.fullMoon(env, new Vec3(0, 1, 0), 1);
        helper.assertTrue(cow.getHealth() == 90, "Zero delay did not land immediately");
        BladeDoubles.summon(player, 1, OFFSET, 0, 1);
        BladeDoubles.dismiss(player, 2);
        helper.runAfterDelay(23, () -> {
            helper.assertTrue(cow.getHealth() == 90, "Recalled, expired or replaced double hit");
            helper.assertTrue(BladeDoubles.get(player, 1) == null, "Should have expired");
            helper.succeed();
        });
    }
}
