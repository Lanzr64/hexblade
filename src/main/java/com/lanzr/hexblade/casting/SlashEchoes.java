package com.lanzr.hexblade.casting;

import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.intent.BladeIntent;
import com.lanzr.hexblade.network.IntentPackets.Gesture;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** One transient batch per successful infusion, ordered by the avatar's impact tick. */
@Mod.EventBusSubscriber(modid = HexBlade.ID)
public final class SlashEchoes {
    private static final TreeMap<Long, List<Batch>> PENDING = new TreeMap<>();

    private SlashEchoes() {}

    private record Batch(ServerPlayer player, long release, List<KatanaSlash.Echo> slashes) {
        void replay() {
            if (player.isRemoved() || !player.isAlive() || player.isSpectator()) return;
            BladeIntent state = BladeIntent.of(player);
            // Capture the live origin once for this strike, even if a hit moves the caster.
            var center = player.getBoundingBox().getCenter();
            for (var slash : slashes) {
                if (state.activeRelease() != release || !player.isAlive() || player.isRemoved()) break;
                slash.replay(player, center);
            }
        }
    }

    static void schedule(ServerPlayer player, Gesture gesture, List<KatanaSlash.Echo> slashes) {
        long due = gesture.motion().impactTick(gesture.time());
        PENDING.computeIfAbsent(due, ignored -> new ArrayList<>())
                .add(new Batch(player, gesture.release(), List.copyOf(slashes)));
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) return;
        long now = event.getServer().overworld().getGameTime();
        while (!PENDING.isEmpty() && PENDING.firstKey() <= now) {
            var ready = PENDING.pollFirstEntry();
            for (var batch : ready.getValue()) batch.replay();
        }
    }

    private static void cancel(ServerPlayer player) {
        if (PENDING.isEmpty()) return;
        PENDING.values().removeIf(batches -> {
            batches.removeIf(batch -> batch.player == player);
            return batches.isEmpty();
        });
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) cancel(player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) cancel(player);
    }

    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) cancel(player);
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        PENDING.clear();
    }
}
