package com.lanzr.hexblade.items;

import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.casting.KatanaCastEnv;
import com.lanzr.hexblade.network.KatanaNetwork;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = HexBlade.ID)
public final class KatanaCombat {
    public static final float BLADE_CLEARANCE = 0.60F;

    public enum Action {
        IDLE(0), DRAW(8), SHEATHE(10), QUICK_DRAW(10);

        public final int duration;

        Action(int duration) {
            this.duration = duration;
        }

        public float withdrawal(float elapsed) {
            if (this == IDLE) return 0;
            if (this == QUICK_DRAW) {
                // bladePose eases the slide and only blends into the hand beyond clearance.
                float phase = Mth.clamp(elapsed / duration, 0, 1);
                return BLADE_CLEARANCE * (1 - Math.abs(2 * phase - 1));
            }
            float progress = (float) Mth.smoothstep(Mth.clamp(elapsed / duration, 0, 1));
            return this == DRAW ? progress : 1 - progress;
        }

        public boolean reachesDrawTrigger(long elapsed) {
            return this == QUICK_DRAW ? elapsed >= duration / 2
                    : this == DRAW && withdrawal(elapsed) >= BLADE_CLEARANCE;
        }

        public boolean reachesSheatheTrigger(long elapsed) {
            return (this == SHEATHE || this == QUICK_DRAW) && elapsed >= duration;
        }
    }

    private record Transition(Action action, ServerLevel level, ItemStack stack, int slot, long start,
                              boolean drawTriggered) {
        Transition afterDrawTrigger() {
            return new Transition(action, level, stack, slot, start, true);
        }
    }

    private static final Map<ServerPlayer, Transition> ACTIVE = new WeakHashMap<>();
    private static final Map<ServerPlayer, ItemStack> PENDING_ATTACKS = new WeakHashMap<>();

    private KatanaCombat() {}

    public static boolean isTransitioning(ServerPlayer player) {
        return ACTIVE.containsKey(player);
    }

    static void beginBladeAttack(ServerPlayer player, ItemStack blade) {
        PENDING_ATTACKS.put(player, blade);
    }

    static boolean finishBladeAttack(ServerPlayer player, ItemStack blade) {
        return PENDING_ATTACKS.remove(player) == blade && player.getMainHandItem() == blade;
    }

    public static void requestToggle(ServerPlayer player) {
        requestAction(player, false);
    }

    public static void requestAction(ServerPlayer player, boolean quickDraw) {
        ItemStack stack = player.getMainHandItem();
        if (!KatanaItem.canDraw(stack) || !canAct(player) || ACTIVE.containsKey(player)) return;
        boolean drawn = KatanaItem.isDrawn(stack);
        if (quickDraw && drawn) return;

        Action action = quickDraw ? Action.QUICK_DRAW : drawn ? Action.SHEATHE : Action.DRAW;
        ServerLevel level = player.serverLevel();
        long start = level.getGameTime();
        ACTIVE.put(player, new Transition(action, level, stack, player.getInventory().selected, start, false));
        if (!quickDraw) KatanaItem.setDrawn(stack, action == Action.DRAW);
        KatanaNetwork.broadcast(player, action, start);
        level.playSound(null, player, SoundEvents.ARMOR_EQUIP_IRON, SoundSource.PLAYERS,
                0.5F, drawn ? 0.75F : 1.35F);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        // Successful melee hits consume the pending attack synchronously in hurtEnemy.
        // A blocked or ineffective strike has no such callback.
        if (PENDING_ATTACKS.remove(player) == player.getMainHandItem()) KatanaItem.castMiss(player);
        Transition transition = ACTIVE.get(player);
        if (transition == null) return;

        if (!canAct(player) || player.level() != transition.level || player.getMainHandItem() != transition.stack
                || player.getInventory().selected != transition.slot) {
            ACTIVE.remove(player);
            KatanaNetwork.broadcast(player, Action.IDLE, player.level().getGameTime());
        } else {
            long elapsed = transition.level.getGameTime() - transition.start;
            var item = (KatanaItem) transition.stack.getItem();
            if (!transition.drawTriggered && transition.action.reachesDrawTrigger(elapsed)) {
                ACTIVE.put(player, transition.afterDrawTrigger());
                item.castSoul(player, true);
            }
            if (elapsed >= transition.action.duration) {
                ACTIVE.remove(player);
                if (transition.action == Action.QUICK_DRAW) {
                    transition.level.playSound(null, player, SoundEvents.ARMOR_EQUIP_IRON, SoundSource.PLAYERS,
                            0.5F, 0.75F);
                }
                if (transition.action.reachesSheatheTrigger(elapsed)) item.castSoul(player, false);
            }
        }
    }

    @SubscribeEvent
    public static void track(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer watcher && event.getTarget() instanceof ServerPlayer wielder) {
            Transition transition = ACTIVE.get(wielder);
            if (transition != null) KatanaNetwork.send(watcher, wielder, transition.action, transition.start);
            if (wielder.getUseItem().getItem() instanceof PythagoreanBladeItem) {
                KatanaNetwork.drawPose(wielder, watcher, PythagoreanBladeItem.HOLDING);
            }
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ACTIVE.remove(player);
            PENDING_ATTACKS.remove(player);
        }
    }

    @SubscribeEvent
    public static void vanillaAttack(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !trySwing(player)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void hitBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START
                && event.getEntity() instanceof ServerPlayer player && !trySwing(player)) event.setCanceled(true);
    }

    public static boolean trySwing(ServerPlayer player) {
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof KatanaItem)) return true;
        if (ACTIVE.containsKey(player) || !canAct(player)) return false;
        if (!KatanaItem.castsOnAttack(stack) && !KatanaItem.isDrawn(stack)) return false;
        if (!KatanaCastEnv.payForAttack(player)) {
            player.displayClientMessage(Component.translatable("hexblade.katana.no_media"), true);
            return false;
        }
        // Entity hits and empty swings both pass here, even with no infusion or during its cooldown.
        var motion = KatanaItem.attackMotion(stack);
        if (motion != null) {
            KatanaNetwork.castMotion(player, InteractionHand.MAIN_HAND, motion, KatanaCastEnv.attackTint(player));
        }
        return true;
    }

    private static boolean canAct(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !player.isUsingItem();
    }
}
