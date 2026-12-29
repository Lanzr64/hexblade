package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.eval.env.PackagedItemCastEnv;
import at.petrak.hexcasting.api.casting.eval.env.StaffCastEnv;
import at.petrak.hexcasting.api.casting.eval.vm.CastingVM;
import at.petrak.hexcasting.api.casting.iota.PatternIota;
import at.petrak.hexcasting.common.casting.PatternRegistryManifest;
import at.petrak.hexcasting.common.lib.hex.HexActions;
import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.items.KatanaItem;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;

@GameTestHolder(HexBlade.ID)
@PrefixGameTestTemplate(false)
public final class BladeDisarmGameTest {
    private static ServerPlayer enlightenedPlayer(GameTestHelper helper) {
        var player = BladeInsightGameTest.testPlayer(helper);
        var advancement = helper.getLevel().getServer().getAdvancements()
                .getAdvancement(new ResourceLocation("hexcasting", "enlightenment"));
        for (String criterion : advancement.getCriteria().keySet()) player.getAdvancements().award(advancement, criterion);
        return player;
    }

    private static PatternIota pattern(GameTestHelper helper, KatanaTechnique technique) {
        var key = ResourceKey.create(HexActions.REGISTRY.key(), new ResourceLocation(HexBlade.ID, technique.id));
        var strokes = technique == KatanaTechnique.SPATIAL_IAI
                ? PatternRegistryManifest.getCanonicalStrokesPerWorld(key, helper.getLevel())
                : HexActions.REGISTRY.get(key).prototype();
        return new PatternIota(strokes);
    }

    @GameTest(template = "empty")
    public static void nonBladeTechniquesDropOnlyHeldStacks(GameTestHelper helper) {
        var player = enlightenedPlayer(helper);
        var drops = new ArrayList<ItemEntity>();
        player.captureDrops(drops);
        var main = new ItemStack(Items.STICK, 7);
        main.getOrCreateTag().putInt("marker", 42);
        var off = new ItemStack(HexBlade.KATANA.get());
        var spare = new ItemStack(Items.DIAMOND, 3);
        player.getInventory().setItem(7, spare);
        var staff = new StaffCastEnv(player, InteractionHand.MAIN_HAND);
        var item = new PackagedItemCastEnv(player, InteractionHand.MAIN_HAND);
        for (var technique : KatanaTechnique.values()) {
            drops.clear();
            player.setItemInHand(InteractionHand.MAIN_HAND, main.copy());
            player.setItemInHand(InteractionHand.OFF_HAND, off.copy());
            var result = CastingVM.empty(staff).queueExecuteAndWrapIota(pattern(helper, technique), helper.getLevel());
            helper.assertTrue(!result.getResolutionType().getSuccess(), "Accepted " + technique);
            helper.assertTrue(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty(),
                    "Held item remained for " + technique);
            helper.assertTrue(drops.size() == 2 && ItemStack.matches(drops.get(0).getItem(), main)
                    && ItemStack.matches(drops.get(1).getItem(), off), "Drops changed for " + technique);
            helper.assertTrue(player.getInventory().getItem(7) == spare, "Touched a spare slot");
        }
        for (var hand : InteractionHand.values()) {
            drops.clear();
            player.setItemInHand(hand, main.copy());
            CastingVM.empty(item).queueExecuteAndWrapIota(pattern(helper, KatanaTechnique.CLEAVE), helper.getLevel());
            helper.assertTrue(player.getItemInHand(hand).isEmpty() && drops.size() == 1
                    && ItemStack.matches(drops.get(0).getItem(), main), "Wrong single drop for " + hand);
        }
        drops.clear();
        CastingVM.empty(item).queueExecuteAndWrapIota(pattern(helper, KatanaTechnique.CLEAVE), helper.getLevel());
        helper.assertTrue(drops.isEmpty(), "Empty hands produced a drop");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void wrongBladeSlotDoesNotDisarm(GameTestHelper helper) {
        var player = enlightenedPlayer(helper);
        var blade = new ItemStack(HexBlade.KATANA.get());
        var off = new ItemStack(Items.SHIELD);
        player.setItemInHand(InteractionHand.MAIN_HAND, blade);
        player.setItemInHand(InteractionHand.OFF_HAND, off);
        var env = new KatanaCastEnv(player, InteractionHand.MAIN_HAND, KatanaItem.SpellSlot.BLADE);
        var result = CastingVM.empty(env).queueExecuteAndWrapIota(pattern(helper, KatanaTechnique.SPATIAL_IAI), helper.getLevel());
        helper.assertTrue(!result.getResolutionType().getSuccess(), "Spatial Iai accepted the blade slot");
        helper.assertTrue(player.getMainHandItem() == blade && player.getOffhandItem() == off, "Disarmed a blade user");
        helper.succeed();
    }
}
