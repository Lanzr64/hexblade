package com.lanzr.hexblade.network;

import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.casting.KatanaCastEnv;
import com.lanzr.hexblade.client.KatanaClient;
import com.lanzr.hexblade.client.SpatialBladeRenderer;
import com.lanzr.hexblade.client.KatanaSlashEffect;
import com.lanzr.hexblade.items.KatanaCombat;
import com.lanzr.hexblade.items.KatanaCombat.Action;
import com.lanzr.hexblade.items.KatanaItem;
import com.lanzr.hexblade.items.KatanaItem.CastMotion;
import com.lanzr.hexblade.items.PythagoreanBladeItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

public final class KatanaNetwork {
    private static final String VERSION = "1";
    private static final double VIEW_DISTANCE_SQR = 96 * 96;
    static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(HexBlade.ID, "katana"), () -> VERSION, VERSION::equals, VERSION::equals);

    public enum SlashType { CLEAVE, FULL_MOON }

    private KatanaNetwork() {}

    public static void init() {
        IntentPackets.register(CHANNEL);
        DoublePacket.register(CHANNEL);
        CHANNEL.registerMessage(9, BladePacket.class, BladePacket::encode, BladePacket::decode, BladePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(0, DrawRequest.class, (msg, buf) -> buf.writeBoolean(msg.quickDraw),
                buf -> new DrawRequest(buf.readBoolean()), (msg, context) -> {
                    var ctx = context.get();
                    ctx.enqueueWork(() -> {
                        ServerPlayer player = ctx.getSender();
                        if (player != null) KatanaCombat.requestAction(player, msg.quickDraw);
                    });
                    ctx.setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, Animation.class, Animation::encode, Animation::decode, (msg, context) -> {
            var ctx = context.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> KatanaClient.play(msg.entity, msg.action, msg.start)));
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, Slash.class, Slash::encode, Slash::decode, (msg, context) -> {
            var ctx = context.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> KatanaSlashEffect.show(msg.type, msg.center, msg.direction, msg.swing, msg.radius, msg.tint, msg.echo)));
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, AirSwing.class, (msg, buf) -> {},
                buf -> new AirSwing(), (msg, context) -> {
                    var ctx = context.get();
                    ctx.enqueueWork(() -> {
                        ServerPlayer player = ctx.getSender();
                        if (player != null && KatanaItem.canDraw(player.getMainHandItem())) KatanaCombat.trySwing(player);
                    });
                    ctx.setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(4, ClickCast.class,
                (msg, buf) -> buf.writeBoolean(msg.attack).writeByte(msg.hotbarSlot),
                buf -> new ClickCast(buf.readBoolean(), buf.readByte()), (msg, context) -> {
                    var ctx = context.get();
                    ctx.enqueueWork(() -> {
                        ServerPlayer player = ctx.getSender();
                        if (player != null && player.getInventory().selected == msg.hotbarSlot) {
                            KatanaItem.castOnClick(player, msg.attack);
                        }
                    });
                    ctx.setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(5, Cast.class, Cast::encode, Cast::decode, (msg, context) -> {
            var ctx = context.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> KatanaClient.playCast(msg.entity, msg.hand, msg.motion, msg.start, msg.tint, msg.heldTicks)));
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void castMotion(ServerPlayer player, InteractionHand hand, CastMotion motion, int tint) {
        // The attacking client starts melee on input. Never echo it back after latency.
        var target = motion.isStrike() ? PacketDistributor.TRACKING_ENTITY
                : PacketDistributor.TRACKING_ENTITY_AND_SELF;
        CHANNEL.send(target.with(() -> player), new Cast(player.getId(), hand, motion, player.level().getGameTime(), tint, 0));
    }

    public static void drawPose(ServerPlayer player, ServerPlayer watcher, int heldTicks) {
        var hand = player.getUsedItemHand();
        var env = new KatanaCastEnv(player, hand, KatanaItem.SpellSlot.SOUL);
        long start = player.level().getGameTime();
        if (heldTicks == PythagoreanBladeItem.HOLDING) start -= player.getTicksUsingItem();
        var target = watcher != null ? PacketDistributor.PLAYER.with(() -> watcher)
                : heldTicks == PythagoreanBladeItem.HOLDING ? PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player)
                : PacketDistributor.TRACKING_ENTITY.with(() -> player);
        CHANNEL.send(target, new Cast(player.getId(), hand, CastMotion.PYTHAGOREAN, start,
                env.bladeTint(player.getBoundingBox().getCenter()), heldTicks));
    }

    record Cast(int entity, InteractionHand hand, CastMotion motion, long start, int tint, int heldTicks) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(entity).writeEnum(hand).writeEnum(motion).writeVarLong(start).writeInt(tint);
            if (motion == CastMotion.PYTHAGOREAN) buf.writeVarInt(heldTicks + 1);
        }

        static Cast decode(FriendlyByteBuf buf) {
            int entity = buf.readVarInt();
            var hand = buf.readEnum(InteractionHand.class);
            var motion = buf.readEnum(CastMotion.class);
            return new Cast(entity, hand, motion, buf.readVarLong(), buf.readInt(),
                    motion == CastMotion.PYTHAGOREAN ? buf.readVarInt() - 1 : 0);
        }
    }

    public static void slash(ServerPlayer player, SlashType type, Vec3 center, Vec3 direction, Vec3 swing,
                             double radius, int tint, boolean echo) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new Slash(type, center, direction, swing, radius, tint, echo));
    }

    record Slash(SlashType type, Vec3 center, Vec3 direction, Vec3 swing, double radius, int tint, boolean echo) {
        void encode(FriendlyByteBuf buf) {
            buf.writeEnum(type);
            buf.writeDouble(center.x).writeDouble(center.y).writeDouble(center.z);
            buf.writeDouble(direction.x).writeDouble(direction.y).writeDouble(direction.z);
            if (type == SlashType.CLEAVE) buf.writeDouble(swing.x).writeDouble(swing.y).writeDouble(swing.z);
            else buf.writeDouble(radius);
            buf.writeInt(tint).writeBoolean(echo);
        }

        static Slash decode(FriendlyByteBuf buf) {
            var type = buf.readEnum(SlashType.class);
            Vec3 center = readVector(buf), direction = readVector(buf);
            Vec3 swing = type == SlashType.CLEAVE ? readVector(buf) : Vec3.ZERO;
            double radius = type == SlashType.FULL_MOON ? buf.readDouble() : 0;
            return new Slash(type, center, direction, swing, radius, buf.readInt(), buf.readBoolean());
        }

        private static Vec3 readVector(FriendlyByteBuf buf) {
            return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        }
    }

    public static void requestToggle() {
        CHANNEL.sendToServer(new DrawRequest(false));
    }

    public static void requestQuickDraw() {
        CHANNEL.sendToServer(new DrawRequest(true));
    }

    public static void swingAtAir() {
        CHANNEL.sendToServer(new AirSwing());
    }

    public static void requestClickCast(boolean attack, int hotbarSlot) {
        CHANNEL.sendToServer(new ClickCast(attack, hotbarSlot));
    }

    public static void broadcast(ServerPlayer player, Action action, long start) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new Animation(player.getId(), action, start));
    }

    public static void send(ServerPlayer watcher, ServerPlayer player, Action action, long start) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), new Animation(player.getId(), action, start));
    }

    private record DrawRequest(boolean quickDraw) {}
    private record AirSwing() {}
    private record ClickCast(boolean attack, int hotbarSlot) {}

    private record Animation(int entity, Action action, long start) {
        private void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(entity).writeEnum(action).writeVarLong(start);
        }

        private static Animation decode(FriendlyByteBuf buf) {
            return new Animation(buf.readVarInt(), buf.readEnum(Action.class), buf.readVarLong());
        }
    }

    public static void sendStraight(ServerLevel level, ServerPlayer caster, Vec3 start, Vec3 end, int color) {
        BladePacket packet = new BladePacket(start, end, color, false);
        Vec3 direction = end.subtract(start);
        double lengthSqr = direction.lengthSqr();
        for (ServerPlayer player : level.players()) {
            double progress = lengthSqr > 0
                    ? Math.max(0, Math.min(1, player.position().subtract(start).dot(direction) / lengthSqr)) : 0;
            if (player == caster)
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new BladePacket(start, end, color, true));
            else if (player.distanceToSqr(start.add(direction.scale(progress))) <= VIEW_DISTANCE_SQR)
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
        }
    }

    private record BladePacket(Vec3 start, Vec3 end, int color, boolean caster) {
        private static final int CASTER_FLAG = 1 << 24;

        private void encode(FriendlyByteBuf buf) {
            buf.writeDouble(start.x);
            buf.writeDouble(start.y);
            buf.writeDouble(start.z);
            buf.writeDouble(end.x);
            buf.writeDouble(end.y);
            buf.writeDouble(end.z);
            buf.writeInt((color & 0xFFFFFF) | (caster ? CASTER_FLAG : 0));
        }

        private static BladePacket decode(FriendlyByteBuf buf) {
            Vec3 start = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3 end = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            int packed = buf.readInt();
            return new BladePacket(start, end, packed & 0xFFFFFF, (packed & CASTER_FLAG) != 0);
        }

        private static void handle(BladePacket message, Supplier<NetworkEvent.Context> context) {
            NetworkEvent.Context ctx = context.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> SpatialBladeRenderer.spatialCut(message.start, message.end, message.color, message.caster)));
            ctx.setPacketHandled(true);
        }
    }
}
