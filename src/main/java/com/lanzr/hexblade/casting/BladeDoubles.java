package com.lanzr.hexblade.casting;

import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.intent.BladeIntent;
import com.lanzr.hexblade.network.DoublePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.TreeMap;

/** Server-only, transient projections. A slot wakes only for its next attack or expiry. */
@Mod.EventBusSubscriber(modid = HexBlade.ID)
public final class BladeDoubles {
    static final int SUMMON_POINTS = 5;
    private static final Map<ServerPlayer, Slot[]> ACTIVE = new HashMap<>();
    private static final TreeMap<Long, LinkedHashSet<Slot>> DUE = new TreeMap<>();

    private BladeDoubles() {}

    private record Strike(long tick, KatanaSlash.Echo slash, Vec3 center, long cost) {}

    private static final class Slot {
        final ServerPlayer player;
        final ArrayDeque<Strike> strikes = new ArrayDeque<>();
        final BladeDouble copy;
        long wake = -1;

        Slot(ServerPlayer player, BladeDouble copy) {
            this.player = player;
            this.copy = copy;
            schedule(copy.end());
        }

        void schedule(long tick) {
            if (tick == wake) return;
            unschedule();
            wake = tick;
            DUE.computeIfAbsent(tick, ignored -> new LinkedHashSet<>()).add(this);
        }

        void unschedule() {
            var slots = DUE.get(wake);
            if (slots != null && slots.remove(this) && slots.isEmpty()) DUE.remove(wake);
            wake = -1;
        }

        void enqueue(long now, KatanaSlash.Echo slash, Vec3 origin, float yaw, long cost) {
            long tick = now + copy.delay();
            if (tick >= copy.end()) return;
            // When the delayed swing lands the projection is replaying this exact pose.
            Vec3 center = copy.position(origin, yaw).add(0, player.getBbHeight() * .5, 0);
            if (copy.delay() == 0) {
                hit(slash, center, cost);
            } else {
                strikes.addLast(new Strike(tick, slash, center, cost));
                if (strikes.size() == 1) schedule(tick);
            }
        }

        void hit(KatanaSlash.Echo slash, Vec3 center, long cost) {
            if (player.isRemoved() || !player.isAlive() || player.isSpectator()) return;
            if (!player.serverLevel().hasChunkAt(BlockPos.containing(center))) return;
            if (!KatanaCastEnv.payDoubleStrike(player, cost)) return;
            slash.repeat(player, center, BladeIntent.of(player).active());
        }

        void run(long now) {
            wake = -1;
            var slots = ACTIVE.get(player);
            int i = copy.index();
            if (slots == null || slots[i] != this) return;
            if (now >= copy.end()) {
                remove(player, i);
                return;
            }
            while (!strikes.isEmpty() && strikes.getFirst().tick <= now) {
                var strike = strikes.removeFirst();
                hit(strike.slash, strike.center, strike.cost);
                if (slots[i] != this) return;
            }
            schedule(strikes.isEmpty() ? copy.end() : strikes.getFirst().tick);
        }
    }

    private static long now(ServerPlayer player) {
        return player.serverLevel().getServer().overworld().getGameTime();
    }

    static BladeDouble get(ServerPlayer player, int index) {
        var slots = ACTIVE.get(player);
        var slot = slots == null ? null : slots[index];
        return slot != null && now(player) < slot.copy.end() ? slot.copy : null;
    }

    static void summon(ServerPlayer player, int index, Vec3 offset, int delay, int seconds) {
        summon(player, index, offset, delay, seconds, null);
    }

    static void summon(ServerPlayer player, int index, Vec3 offset, int delay, int seconds, BladePath rotation) {
        long start = now(player);
        var copy = new BladeDouble(index, offset, delay, start, start + seconds * 20L,
                SpatialBladeAction.bladeColor(player, player.getBoundingBox().getCenter()),
                rotation == null ? null : rotation.anchored(player.position()));
        // Deferred effects can outlive their initial affordability check. Never replace a paid
        // double or mutate the formation until this summon has paid exactly once.
        if (!BladeIntent.of(player).spend(SUMMON_POINTS)) return;
        var slots = ACTIVE.computeIfAbsent(player, ignored -> new Slot[BladeDouble.COUNT]);
        if (slots[index] != null) slots[index].unschedule();
        slots[index] = new Slot(player, copy);
        DoublePacket.update(player, copy);
    }

    static long strikeCost(long baseCost, boolean released) {
        long playerCost = released ? KatanaTechnique.releasedCost(baseCost) : baseCost;
        return Math.round(playerCost * 0.4);
    }

    static void repeat(ServerPlayer player, KatanaSlash.Echo slash, long baseCost, boolean released) {
        var slots = ACTIVE.get(player);
        if (slots == null) return;
        long now = now(player);
        // Freeze the original slash's price, but debit each slot only when it actually fires.
        long cost = strikeCost(baseCost, released);
        var feet = player.position();
        float yaw = player.getYRot();
        for (var slot : slots) if (slot != null) slot.enqueue(now, slash, feet, yaw, cost);
    }

    private static DoublePacket snapshot(ServerPlayer player) {
        var copies = new ArrayList<BladeDouble>();
        var slots = ACTIVE.get(player);
        if (slots != null) {
            long now = now(player);
            for (var slot : slots) if (slot != null && now < slot.copy.end()) copies.add(slot.copy);
        }
        return new DoublePacket(player.getUUID(), copies);
    }

    private static void remove(ServerPlayer player, int index) {
        var slots = ACTIVE.get(player);
        if (slots == null) return;
        boolean any = false;
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == null) continue;
            if (index < 0 || index == i) {
                slots[i].unschedule();
                slots[i] = null;
            } else any = true;
        }
        if (!any) ACTIVE.remove(player);
    }

    static void dismiss(ServerPlayer player, int index) {
        if (!ACTIVE.containsKey(player) || (index >= 0 && get(player, index) == null)) return;
        remove(player, index);
        DoublePacket.clear(player, index);
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || DUE.isEmpty()) return;
        long now = event.getServer().overworld().getGameTime();
        while (!DUE.isEmpty() && DUE.firstKey() <= now) {
            for (var slot : DUE.pollFirstEntry().getValue()) slot.run(now);
        }
    }

    @SubscribeEvent public static void track(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer owner
                && ACTIVE.containsKey(owner)) snapshot(owner).send(viewer);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) remove(player, -1);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) dismiss(player, -1);
    }

    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) dismiss(player, -1);
    }

    @SubscribeEvent public static void clone(PlayerEvent.Clone event) {
        if (event.getOriginal() instanceof ServerPlayer player) remove(player, -1);
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        ACTIVE.clear();
        DUE.clear();
    }
}
