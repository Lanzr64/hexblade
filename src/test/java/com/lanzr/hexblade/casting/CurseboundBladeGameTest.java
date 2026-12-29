package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.eval.env.PackagedItemCastEnv;
import at.petrak.hexcasting.api.casting.iota.BooleanIota;
import at.petrak.hexcasting.api.casting.iota.EntityIota;
import at.petrak.hexcasting.api.casting.iota.ListIota;
import at.petrak.hexcasting.api.casting.iota.NullIota;
import at.petrak.hexcasting.api.casting.iota.PatternIota;
import at.petrak.hexcasting.api.casting.mishaps.MishapBadEntity;
import at.petrak.hexcasting.common.lib.HexItems;
import at.petrak.hexcasting.common.lib.hex.HexActions;
import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.items.KatanaCombat;
import com.lanzr.hexblade.items.KatanaItem;
import com.lanzr.hexblade.items.KatanaItem.SpellSlot;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder(HexBlade.ID)
@PrefixGameTestTemplate(false)
public final class CurseboundBladeGameTest {
    @GameTest(template = "empty")
    public static void sheathedStrikeMatchesWoodenSword(GameTestHelper helper) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "BoundStrike")) {
            @Override public float getAttackStrengthScale(float partialTick) { return 1; }
        };
        var cow = helper.spawn(EntityType.COW, 1, 1, 1);
        player.getInventory().setItem(5, new ItemStack(HexItems.AMETHYST_DUST));
        player.setPos(cow.position().add(0, 0, 1));
        var blade = new ItemStack(HexBlade.CURSEBOUND_BLADE.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, blade);
        // Fake players don't tick to apply equipment modifiers.
        player.getAttributes().addTransientAttributeModifiers(blade.getAttributeModifiers(EquipmentSlot.MAINHAND));
        player.getCooldowns().addCooldown(blade.getItem(), 10);
        float before = cow.getHealth();
        player.attack(cow);
        double expected = KatanaSlash.weaponDamage(new ItemStack(Items.WOODEN_SWORD), 1);
        helper.assertTrue(before - cow.getHealth() == expected, "Expected wooden sword damage, got " + (before - cow.getHealth()));
        helper.assertTrue(!KatanaItem.isDrawn(blade), "Melee strike drew the blade");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void boundBladeCastsTwoInfusionsWithoutDrawing(GameTestHelper helper) {
        var world = helper.getLevel();
        var player = FakePlayerFactory.get(world, new GameProfile(UUID.randomUUID(), "BoundBlade"));
        player.getInventory().setItem(5, new ItemStack(HexItems.AMETHYST_DUST, 3));
        var pos = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 1, 1)));
        player.setPos(pos);
        var hand = InteractionHand.MAIN_HAND;
        var item = HexBlade.CURSEBOUND_BLADE.get();
        var drop = new ItemEntity(world, pos.x, pos.y, pos.z, new ItemStack(item));
        world.addFreshEntity(drop);
        var env = new PackagedItemCastEnv(player, hand);
        var target = new EntityIota(drop);
        for (SpellSlot slot : List.of(SpellSlot.BLADE, SpellSlot.SCABBARD)) {
            var write = new PatternIota(HexActions.WRITE.prototype());
            var spell = new ListIota(slot == SpellSlot.BLADE ? List.of(write)
                    : List.of(new PatternIota(HexActions.CONST$FALSE.prototype()), write));
            new KatanaInfusionAction(slot).execute(List.of(spell, target), env).getEffect().cast(env);
        }
        try {
            new KatanaInfusionAction(SpellSlot.SOUL).execute(List.of(new ListIota(List.of()), target), env);
            helper.fail("Accepted Soul infusion");
        } catch (MishapBadEntity expected) {}

        var stack = drop.getItem().copy();
        drop.discard();
        stack.getOrCreateTag().putBoolean("Drawn", true);
        player.setItemInHand(hand, stack);
        var focus = new ItemStack(HexItems.FOCUS);
        player.setItemInHand(InteractionHand.OFF_HAND, focus);
        KatanaCombat.requestToggle(player);
        KatanaCombat.requestAction(player, true);
        helper.assertTrue(!KatanaItem.isDrawn(stack) && !KatanaCombat.isTransitioning(player)
                && KatanaCombat.trySwing(player), "An infused blade should strike without drawing");

        KatanaItem.castOnClick(player, true);
        helper.assertTrue(HexItems.FOCUS.readIota(focus, world) instanceof NullIota,
                "Left click did not cast the Blade hex");
        player.getCooldowns().removeCooldown(item);
        KatanaItem.castOnClick(player, false);
        helper.assertTrue(KatanaItem.castMotion(stack) == KatanaItem.CastMotion.BOUND
                        && !KatanaCombat.isTransitioning(player) && !KatanaItem.isDrawn(stack),
                "Right click should lift the sealed blade without drawing it");
        helper.assertTrue(HexItems.FOCUS.readIota(focus, world) instanceof BooleanIota right && !right.getBool(),
                "Right click did not cast the Scabbard hex");
        KatanaItem.clearSpells(stack);
        helper.assertTrue(!KatanaItem.hasAnySpell(stack), "Erase left an infused slot");
        helper.succeed();
    }
}
