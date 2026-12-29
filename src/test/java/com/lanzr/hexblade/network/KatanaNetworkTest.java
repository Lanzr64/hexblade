package com.lanzr.hexblade.network;

import com.lanzr.hexblade.casting.BladeDouble;
import com.lanzr.hexblade.casting.BladePath;
import com.lanzr.hexblade.items.KatanaItem.CastMotion;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class KatanaNetworkTest {
    @Test void doublesRoundTripIncludingEmptyFormation() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var owner = java.util.UUID.randomUUID();
            var copies = java.util.stream.IntStream.range(0, BladeDouble.COUNT)
                    .mapToObj(i -> new BladeDouble(i, new Vec3(i, 1.5, -3), i * 12,
                            1L << 34, (1L << 34) + 300, 0x00ff91)).toList();
            var full = new DoublePacket(owner, copies);
            var empty = new DoublePacket(owner, java.util.List.of());
            full.encode(buffer);
            empty.encode(buffer);
            assertEquals(full, DoublePacket.decode(buffer));
            assertEquals(empty, DoublePacket.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    @Test void incrementalUpdatesPreserveOtherSlotsAndCarryDirectedMovement() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var owner = java.util.UUID.randomUUID();
            var a = new BladeDouble(0, Vec3.ZERO, 0, 1, 301, 0);
            var b = new BladeDouble(4, new Vec3(1, 2, 3), 50, 1, 301, 0,
                    new BladePath(.70710677f, 0, 0, .70710677f, new Vec3(31.5, 20, -83)));
            var update = new DoublePacket(owner, 1 << 4, java.util.List.of(b));
            update.encode(buffer);
            var received = DoublePacket.decode(buffer);
            assertEquals(update, received);
            var merged = received.apply(java.util.List.of(a));
            assertEquals(java.util.List.of(a, b), merged);
            new DoublePacket(owner, 1, java.util.List.of()).encode(buffer);
            assertEquals(17, buffer.readableBytes());
            assertEquals(java.util.List.of(b), DoublePacket.decode(buffer).apply(merged));
        } finally {
            buffer.release();
        }
    }

    @Test void slashPreservesBothVectorsOrMoonRadiusAndPigment() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            Vec3 center = new Vec3(20000000.125, -13.1, 0.3);
            Vec3 extension = new Vec3(0, 0, -8);
            var cut = new KatanaNetwork.Slash(KatanaNetwork.SlashType.CLEAVE,
                    center, extension, new Vec3(-1.85, 0.9, 0.2), 0, 0xFF35CDAD, true);
            var moon = new KatanaNetwork.Slash(KatanaNetwork.SlashType.FULL_MOON,
                    center, new Vec3(0, 1, 0), Vec3.ZERO, 3.25, 0, false);
            cut.encode(buffer);
            moon.encode(buffer);
            assertEquals(cut, KatanaNetwork.Slash.decode(buffer));
            assertEquals(moon, KatanaNetwork.Slash.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    @Test
    void castPreservesPlayerHandMotionWorldTickAndPigment() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (var hand : InteractionHand.values()) {
                for (var motion : CastMotion.values()) {
                    for (int tint : new int[]{0, 0xFF000000, 0xFF35CDAD}) {
                        int ticks = motion == CastMotion.PYTHAGOREAN ? (tint == 0 ? -1 : 105) : 0;
                        var sent = new KatanaNetwork.Cast(12345, hand, motion, 1L << 34, tint, ticks);
                        sent.encode(buffer);
                        assertEquals(sent, KatanaNetwork.Cast.decode(buffer));
                        assertEquals(0, buffer.readableBytes());
                    }
                }
            }
        } finally {
            buffer.release();
        }
    }
}
