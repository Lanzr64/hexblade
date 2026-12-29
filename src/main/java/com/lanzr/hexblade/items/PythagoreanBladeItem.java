package com.lanzr.hexblade.items;

import at.petrak.hexcasting.api.casting.iota.DoubleIota;
import at.petrak.hexcasting.api.mod.HexConfig;
import com.lanzr.hexblade.network.KatanaNetwork;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;

public final class PythagoreanBladeItem extends KatanaItem {
    public static final int GEMS = 5;
    public static final int TICKS_PER_GEM = 14;
    public static final int HOLDING = -1;

    public static int gems(int ticks) {
        return Math.min(GEMS, Math.max(0, ticks) / TICKS_PER_GEM);
    }

    @Override public int getUseDuration(ItemStack stack) {
        return 72000;
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isAlive() || player.isSpectator() || player.isUsingItem()
                || player.getCooldowns().isOnCooldown(this)
                || player instanceof ServerPlayer server && KatanaCombat.isTransitioning(server)) {
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        if (player instanceof ServerPlayer server && server.getUseItem() == stack) {
            KatanaNetwork.drawPose(server, null, HOLDING);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        if (!(entity instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()
                || player.getUseItem() != stack || player.getItemInHand(player.getUsedItemHand()) != stack
                || player.getCooldowns().isOnCooldown(this)) return;
        int elapsed = Math.max(0, getUseDuration(stack) - timeLeft);
        KatanaNetwork.drawPose(player, null, elapsed);
        level.playSound(null, player, SoundEvents.ARMOR_EQUIP_IRON, SoundSource.PLAYERS, 0.5F, 1.45F);
        if (hasSpell(stack, SpellSlot.SOUL)) {
            player.getCooldowns().addCooldown(this, HexConfig.common().artifactCooldown());
            cast(player, player.getUsedItemHand(), SpellSlot.SOUL, List.of(new DoubleIota(gems(elapsed))));
        }
    }
}
