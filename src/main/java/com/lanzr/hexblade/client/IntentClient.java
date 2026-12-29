package com.lanzr.hexblade.client;

import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.intent.IntentClock;
import com.lanzr.hexblade.items.KatanaItem;
import com.lanzr.hexblade.network.IntentPackets.Gesture;
import com.lanzr.hexblade.network.IntentPackets.Motion;
import com.lanzr.hexblade.network.IntentPackets.Snapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = HexBlade.ID, value = Dist.CLIENT)
public final class IntentClient {
    private static final Map<UUID, View> VIEWS = new HashMap<>();

    private IntentClient() {}

    // The packet timestamp is the successful cast, independent of packet arrival and camera mode.
    static long startTick(Gesture gesture) {
        return gesture.time() + Motion.DELAY_TICKS;
    }

    static final class View {
        Snapshot state;
        Gesture gesture;
        private final ArrayDeque<Gesture> pending = new ArrayDeque<>(2);
        IntentAvatar.Pose startPose;
        long appeared, vanished;
        private boolean departed;
        int tint;

        long time() {
            var level = Minecraft.getInstance().level;
            return level == null ? state.time() : Math.max(state.time(), level.getGameTime());
        }

        float age(long start, float partial) {
            return (time() - start) + partial;
        }

        float burstAge(long now, float partial) {
            long elapsed = now - appeared;
            if (now >= vanished || elapsed < 0 || elapsed >= IntentBurst.DURATION) return -1;
            return elapsed + partial;
        }

        boolean beginDeparture(long now) {
            if (departed || vanished <= appeared || now < vanished) return false;
            departed = true;
            // Freeze the last visible gesture without starting one scheduled after closing.
            advance(vanished - 1);
            pending.clear();
            return now - vanished < DoubleTransition.LEAVE;
        }

        void schedule(Gesture msg, long now) {
            if (msg.release() != state.release() || now >= vanished || startTick(msg) >= vanished
                    || now - startTick(msg) >= msg.motion().duration) return;
            Gesture last = pending.isEmpty() ? gesture : pending.getLast();
            if (last != null && msg.sequence() <= last.sequence()) return;
            // Keep only the delay window even when this player is outside the camera frustum.
            advance(now);
            pending.addLast(msg);
        }

        private void advance(long now) {
            while (!pending.isEmpty() && startTick(pending.getFirst()) <= now) {
                Gesture next = pending.removeFirst();
                startPose = IntentAvatar.atGestureStart(this, startTick(next));
                gesture = next;
                tint = next.tint();
            }
        }

        Motion motion(float partial) {
            if (gesture == null && pending.isEmpty()) return null;
            return motionAt(time(), partial);
        }

        Motion motionAt(long now, float partial) {
            if (now >= vanished) {
                pending.clear();
                return null;
            }
            advance(now);
            if (gesture == null) return null;
            float age = (now - startTick(gesture)) + partial;
            return age >= 0 && age < gesture.motion().duration ? gesture.motion() : null;
        }
    }

    static View view(AbstractClientPlayer player) {
        return VIEWS.get(player.getUUID());
    }

    public static void sync(Snapshot msg) {
        var old = VIEWS.get(msg.player());
        if (!msg.unlocked()) {
            VIEWS.remove(msg.player());
            return;
        }
        VIEWS.put(msg.player(), updated(old, msg));
    }

    static View updated(View old, Snapshot msg) {
        boolean same = old != null && old.state.release() == msg.release();
        View view = same ? old : new View();
        view.state = msg;
        view.tint = msg.tint();
        if (msg.clock().active(msg.time())) {
            if (!same) view.appeared = msg.clock().start();
            view.vanished = msg.clock().end();
        } else if (view.vanished > msg.time()) {
            view.vanished = msg.time();
        }
        return view;
    }

    public static void play(Gesture msg) {
        View view = VIEWS.get(msg.player());
        if (view != null) view.schedule(msg, view.time());
    }

    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof AbstractClientPlayer player
                && player != Minecraft.getInstance().player) VIEWS.remove(player.getUUID());
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        VIEWS.clear();
    }

    public static IntentClock.Rules rules() {
        var player = Minecraft.getInstance().player;
        var current = player == null ? null : view(player);
        return current == null || current.state.rules() == null ? IntentClock.Rules.DEFAULT : current.state.rules();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void hand(RenderHandEvent event) {
        var player = Minecraft.getInstance().player;
        if (player == null || !player.isAlive() || event.getHand() != InteractionHand.MAIN_HAND) return;
        View view = view(player);
        if (view != null && !IntentAvatar.ended(player, view, event.getPartialTick()))
            IntentAvatar.firstPerson(event.getPoseStack(), event.getMultiBufferSource(), view, event.getPartialTick());
    }

    static void hud(ForgeGui gui, GuiGraphics graphics, float partial, int width, int height) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (mc.options.hideGui || player == null || !player.isAlive() || player.isSpectator()) return;
        View view = view(player);
        if (view == null || view.state.rules() == null) return;
        var rules = view.state.rules();
        var clock = view.state.clock();
        long now = view.time();
        boolean active = clock.active(now);
        if (!active && !(player.getMainHandItem().getItem() instanceof KatanaItem)
                && !(player.getOffhandItem().getItem() instanceof KatanaItem)) return;
        // Send the whole gauge through one GUI batch, including the individual lightning pixels.
        var matrix = graphics.pose().last().pose();
        var out = graphics.bufferSource().getBuffer(RenderType.gui());
        IntentGauge.draw((x1, y1, x2, y2, argb) -> {
            out.vertex(matrix, x1, y1, 0).color(argb).endVertex();
            out.vertex(matrix, x1, y2, 0).color(argb).endVertex();
            out.vertex(matrix, x2, y2, 0).color(argb).endVertex();
            out.vertex(matrix, x2, y1, 0).color(argb).endVertex();
        }, height, rules, clock.energy(now, rules), active, view.tint, Math.max(0, now - clock.start()), partial);
        graphics.flush();
    }
}
