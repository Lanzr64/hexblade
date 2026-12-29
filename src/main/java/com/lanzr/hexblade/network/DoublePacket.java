package com.lanzr.hexblade.network;

import com.lanzr.hexblade.casting.BladeDouble;
import com.lanzr.hexblade.casting.BladePath;
import com.lanzr.hexblade.client.DoubleRenderer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Only tracking sends a full formation. Movement and expiry need no packets. */
public record DoublePacket(UUID owner, int mask, List<BladeDouble> formation) {
    private static final int ALL = (1 << BladeDouble.COUNT) - 1;

    public DoublePacket(UUID owner, List<BladeDouble> formation) {
        this(owner, ALL, formation);
    }

    public static void update(ServerPlayer player, BladeDouble copy) {
        new DoublePacket(player.getUUID(), 1 << copy.index(), List.of(copy)).broadcast(player);
    }

    public static void clear(ServerPlayer player, int index) {
        new DoublePacket(player.getUUID(), index < 0 ? ALL : 1 << index, List.of()).broadcast(player);
    }

    public List<BladeDouble> apply(List<BladeDouble> previous) {
        if (mask == ALL || previous.isEmpty()) return formation;
        var merged = new java.util.ArrayList<BladeDouble>(BladeDouble.COUNT);
        for (var copy : previous) if ((mask & (1 << copy.index())) == 0) merged.add(copy);
        merged.addAll(formation);
        return List.copyOf(merged);
    }

    void encode(FriendlyByteBuf buf) {
        buf.writeUUID(owner).writeByte(mask | (formation.size() << BladeDouble.COUNT));
        for (var copy : formation) {
            buf.writeByte(copy.index() | (copy.path() == null ? 0 : 16));
            buf.writeDouble(copy.offset().x).writeDouble(copy.offset().y).writeDouble(copy.offset().z);
            buf.writeByte(copy.delay());
            buf.writeVarLong(copy.start()).writeVarInt((int) (copy.end() - copy.start()))
                    .writeInt(copy.tint());
            var path = copy.path();
            if (path != null) {
                buf.writeFloat(path.x()).writeFloat(path.y()).writeFloat(path.z()).writeFloat(path.w());
                var t = path.translation();
                buf.writeDouble(t.x).writeDouble(t.y).writeDouble(t.z);
            }
        }
    }

    static DoublePacket decode(FriendlyByteBuf buf) {
        var owner = buf.readUUID();
        int flags = buf.readUnsignedByte(), n = flags >>> BladeDouble.COUNT;
        int available = flags & ALL;
        if (n > Integer.bitCount(available)) throw new IllegalArgumentException("Too many doubles");
        var copies = new java.util.ArrayList<BladeDouble>(n);
        for (int i = 0; i < n; i++) {
            int header = buf.readUnsignedByte(), index = header & 7;
            if ((available & (1 << index)) == 0) throw new IllegalArgumentException("Unexpected double index");
            available &= ~(1 << index);
            var offset = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            int delay = buf.readUnsignedByte();
            long start = buf.readVarLong(), end = start + buf.readVarInt();
            int tint = buf.readInt();
            BladePath path = (header & 16) == 0 ? null : new BladePath(
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()));
            copies.add(new BladeDouble(index, offset, delay, start, end, tint, path));
        }
        return new DoublePacket(owner, flags & ALL, List.copyOf(copies));
    }

    private void broadcast(ServerPlayer player) {
        KatanaNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), this);
    }

    public void send(ServerPlayer viewer) {
        KatanaNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer), this);
    }

    static void register(SimpleChannel channel) {
        channel.registerMessage(8, DoublePacket.class, DoublePacket::encode, DoublePacket::decode, (msg, context) -> {
            var ctx = context.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> DoubleRenderer.sync(msg)));
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
}
