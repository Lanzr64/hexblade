package com.lanzr.hexblade.intent;

import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.HexBladeConfig;
import com.lanzr.hexblade.casting.SpatialBladeAction;
import com.lanzr.hexblade.network.IntentPackets.Gesture;
import com.lanzr.hexblade.network.IntentPackets.Motion;
import com.lanzr.hexblade.network.IntentPackets.Snapshot;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.capabilities.AutoRegisterCapability;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.AdvancementEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Server player state. Saving takes a snapshot without advancing or interrupting the live clock. */
@AutoRegisterCapability
@Mod.EventBusSubscriber(modid = HexBlade.ID)
public final class BladeIntent implements ICapabilitySerializable<CompoundTag> {
    // Player capabilities and advancement progress in existing worlds use this persistent key.
    private static final ResourceLocation ID = new ResourceLocation("hex_ranthought", "blade_insight");
    private static final Capability<BladeIntent> CAP = CapabilityManager.get(new CapabilityToken<>() {});
    private static IntentClock.Rules rules = IntentClock.Rules.DEFAULT;
    private static long nextRelease;
    private final ServerPlayer player;
    private LazyOptional<BladeIntent> handle = LazyOptional.of(() -> this);
    private IntentClock clock = IntentClock.EMPTY;
    private boolean unlocked, initialized, paused = true;
    private long release, sequence, credit;
    private final MediaCharge charge = new MediaCharge();
    private int tint;

    private BladeIntent(ServerPlayer player) {
        this.player = player;
    }

    @SubscribeEvent public static void start(ServerAboutToStartEvent event) {
        rules = HexBladeConfig.intentRules();
    }

    @SubscribeEvent public static void attach(AttachCapabilitiesEvent<Entity> event) {
        if (event.getObject() instanceof ServerPlayer player) {
            var state = new BladeIntent(player);
            event.addCapability(ID, state);
            event.addListener(() -> state.handle.invalidate());
        }
    }

    @Override public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
        if (cap != CAP) return LazyOptional.empty();
        // The original player can be temporarily revived during PlayerEvent.Clone.
        if (!handle.isPresent()) handle = LazyOptional.of(() -> this);
        return handle.cast();
    }

    public static BladeIntent of(ServerPlayer player) {
        return player.getCapability(CAP).orElseThrow(() -> new IllegalStateException("Missing blade intent"));
    }

    private long now() {
        return player.serverLevel().getServer().overworld().getGameTime();
    }

    public boolean unlocked() { return unlocked; }
    public boolean active() { return unlocked && !paused && clock.active(now()); }
    public long activeRelease() { return active() ? release : 0; }
    public long energy() { return paused ? clock.base() : clock.energy(now(), rules); }
    private long settledEnergy() { return paused ? clock.base() : clock.settledEnergy(now(), rules); }
    public long threshold() { return rules.threshold(); }
    public long credit() { return credit; }
    public void setCredit(long value) { credit = Math.max(0, value); }

    public boolean canSpend(int points) {
        return unlocked && !paused && player.isAlive() && settledEnergy() >= points * IntentClock.UNIT;
    }

    public boolean spend(int points) {
        if (!canSpend(points)) return false;
        long time = now();
        var updated = clock.spend(time, points, rules);
        if (updated == clock) return false;
        boolean broadcast = clock.active(time);
        clock = updated;
        sync(broadcast);
        return true;
    }

    public static void spent(ServerPlayer player, long paid) {
        if (paid <= 0 || player == null || player.isCreative() || !player.isAlive()) return;
        var state = of(player);
        if (!state.unlocked || state.paused) return;
        long now = state.now();
        if (state.clock.active(now)) return;
        long reward = state.charge.recordPayment(paid);
        if (reward == 0 || state.clock.energy(now, rules) == rules.cap()) return;
        state.clock = state.clock.charge(now, reward, rules);
        state.sync(false);
    }

    public void award() {
        if (unlocked) return;
        var advancement = player.serverLevel().getServer().getAdvancements().getAdvancement(ID);
        if (advancement != null) player.getAdvancements().award(advancement, "single_cut");
    }

    public void toggle(boolean open) {
        if (!unlocked || paused || !player.isAlive()) return;
        long time = now();
        var updated = open ? clock.open(time, rules) : clock.close(time, rules);
        if (updated == clock) return;
        clock = updated;
        if (open) {
            release = ++nextRelease;
            sequence = 0;
            tint = color();
        }
        sync(true);
    }

    private int color() {
        return SpatialBladeAction.bladeColor(player, player.getBoundingBox().getCenter());
    }

    public Gesture gesture(Motion motion) {
        if (!active()) return null;
        tint = color();
        var gesture = new Gesture(player.getUUID(), release, ++sequence, now(), motion, tint);
        gesture.broadcast(player);
        return gesture;
    }

    @Override public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        if (initialized) tag.putLong("Energy", settledEnergy());
        if (credit > 0) tag.putLong("Credit", credit);
        if (charge.remainder() > 0) tag.putLong("SpentMedia", charge.remainder());
        return tag;
    }

    @Override public void deserializeNBT(CompoundTag tag) {
        initialized = tag.contains("Energy");
        clock = new IntentClock(Math.max(0, Math.min(rules.cap(), tag.getLong("Energy"))), 0, 0);
        setCredit(tag.getLong("Credit"));
        charge.restore(tag.getLong("SpentMedia"));
        paused = true;
    }

    private void pause() {
        if (paused) return;
        clock = new IntentClock(settledEnergy(), 0, 0);
        paused = true;
    }

    private void resume() {
        if (!unlocked || !paused || !player.isAlive()) return;
        long value = initialized ? clock.base() : Math.min(rules.cap(), 30 * IntentClock.UNIT);
        clock = new IntentClock(value, now(), 0);
        initialized = true;
        paused = false;
    }

    private Snapshot snapshot(boolean self) {
        return new Snapshot(player.getUUID(), now(), release, tint, unlocked,
                paused ? IntentClock.EMPTY : clock, self ? rules : null);
    }

    private void sync(boolean broadcast) {
        if (player.connection == null) return;
        snapshot(true).send(player);
        if (broadcast) snapshot(false).broadcast(player);
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var state = of(player);
        var advancement = player.serverLevel().getServer().getAdvancements().getAdvancement(ID);
        state.unlocked = advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
        state.resume();
        state.sync(false);
    }

    @SubscribeEvent public static void progress(AdvancementEvent.AdvancementProgressEvent event) {
        if (!ID.equals(event.getAdvancement().getId()) || !(event.getEntity() instanceof ServerPlayer player)) return;
        var state = of(player);
        state.unlocked = event.getAdvancementProgress().isDone();
        if (state.unlocked) state.resume();
        else state.pause();
        state.sync(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var state = of(player);
            state.pause();
            if (state.unlocked) state.sync(true);
        }
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) of(player).pause();
    }

    @SubscribeEvent public static void copy(PlayerEvent.Clone event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !(event.getOriginal() instanceof ServerPlayer original)) return;
        original.reviveCaps();
        try {
            var from = of(original);
            var to = of(player);
            to.deserializeNBT(from.serializeNBT());
            to.unlocked = from.unlocked;
            if (!event.isWasDeath() && from.active()) {
                to.clock = from.clock;
                to.paused = false;
                to.release = from.release;
                to.sequence = from.sequence;
                to.tint = from.tint;
            }
        } finally {
            original.invalidateCaps();
        }
    }

    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var state = of(player);
            state.resume();
            state.sync(state.active());
        }
    }

    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var state = of(player);
            state.sync(state.active());
        }
    }

    @SubscribeEvent public static void track(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer player) {
            var state = of(player);
            if (state.active()) state.snapshot(false).send(viewer);
        }
    }
}
