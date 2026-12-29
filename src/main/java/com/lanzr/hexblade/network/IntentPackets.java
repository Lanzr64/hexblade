package com.lanzr.hexblade.network;

import com.lanzr.hexblade.client.IntentClient;
import com.lanzr.hexblade.intent.IntentClock;
import com.lanzr.hexblade.intent.IntentClock.Rules;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.UUID;

public final class IntentPackets {
    private IntentPackets() {}

    public enum Motion {
        SWEEP(7, 4), DRAW(10, 6), SHEATHE(10, 4), SEAL(9, 6);

        public static final int DELAY_TICKS = 4;
        public final int duration;
        private final int impact;

        Motion(int duration, int impact) {
            this.duration = duration;
            this.impact = impact;
        }

        public long impactTick(long castTick) {
            return castTick + DELAY_TICKS + impact;
        }
    }

    /** Only the owner receives the player's balance and server rules. */
    public record Snapshot(UUID player, long time, long release, int tint, boolean unlocked,
                           IntentClock clock, Rules rules) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUUID(player).writeVarLong(time).writeVarLong(release).writeInt(tint).writeBoolean(unlocked);
            buf.writeVarLong(clock.end()).writeVarLong(clock.start()).writeBoolean(rules != null);
            if (rules != null) {
                buf.writeVarLong(clock.base());
                buf.writeVarLong(rules.cap()).writeVarLong(rules.threshold())
                        .writeVarLong(rules.regen()).writeVarLong(rules.drain());
            }
        }

        static Snapshot decode(FriendlyByteBuf buf) {
            UUID id = buf.readUUID();
            long time = buf.readVarLong(), release = buf.readVarLong();
            int tint = buf.readInt();
            boolean unlocked = buf.readBoolean();
            long end = buf.readVarLong(), start = buf.readVarLong();
            boolean owner = buf.readBoolean();
            IntentClock clock = new IntentClock(owner ? buf.readVarLong() : 0, start, end);
            Rules rules = owner ? new Rules(buf.readVarLong(), buf.readVarLong(), buf.readVarLong(), buf.readVarLong()) : null;
            return new Snapshot(id, time, release, tint, unlocked, clock, rules);
        }

        public void send(ServerPlayer recipient) {
            KatanaNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> recipient), this);
        }

        public void broadcast(ServerPlayer owner) {
            KatanaNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> owner), this);
        }
    }

    public record Gesture(UUID player, long release, long sequence, long time, Motion motion, int tint) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUUID(player).writeVarLong(release).writeVarLong(sequence).writeVarLong(time)
                    .writeEnum(motion).writeInt(tint);
        }

        static Gesture decode(FriendlyByteBuf buf) {
            return new Gesture(buf.readUUID(), buf.readVarLong(), buf.readVarLong(), buf.readVarLong(),
                    buf.readEnum(Motion.class), buf.readInt());
        }

        public void broadcast(ServerPlayer owner) {
            KatanaNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> owner), this);
        }
    }

    static void register(SimpleChannel channel) {
        channel.registerMessage(6, Snapshot.class, Snapshot::encode, Snapshot::decode, (msg, context) -> {
            var ctx = context.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> IntentClient.sync(msg)));
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        channel.registerMessage(7, Gesture.class, Gesture::encode, Gesture::decode, (msg, context) -> {
            var ctx = context.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> IntentClient.play(msg)));
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
}
