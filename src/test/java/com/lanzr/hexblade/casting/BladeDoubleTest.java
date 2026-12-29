package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.math.HexDir;
import at.petrak.hexcasting.api.casting.math.HexPattern;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

final class BladeDoubleTest {
    @Test void offsetsStayRelativeToFacing() {
        var copy = new BladeDouble(4, new Vec3(3, 1, 5), 50, 100, 400, 0x54f6ab);
        assertEquals(0, copy.displacement(0).distanceTo(new Vec3(-3, 1, 5)), .001);
        assertEquals(0, copy.displacement(90).distanceTo(new Vec3(-5, 1, -3)), .001);
        Vec3 start = new Vec3(14, 64, -100);
        assertEquals(0, copy.position(start, 180).distanceTo(start.add(3, 1, -5)), .001);
    }

    @Test void onlySupportedSlotsDelaysAndFiniteOffsetsAreAccepted() {
        new BladeDouble(0, new Vec3(16, 0, 0), 0, 0, 20, 0);
        assertThrows(IllegalArgumentException.class, () -> new BladeDouble(5, Vec3.ZERO, 0, 0, 20, 0));
        assertThrows(IllegalArgumentException.class, () -> new BladeDouble(0, Vec3.ZERO, 51, 0, 20, 0));
        assertThrows(IllegalArgumentException.class, () -> new BladeDouble(1, Vec3.ZERO, -1, 0, 20, 0));
        assertThrows(IllegalArgumentException.class, () -> new BladeDouble(1, Vec3.ZERO, 20, 0, 301, 0));
        for (double n : new double[]{16.01, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new BladeDouble(1, new Vec3(n, 0, 0), 1, 0, 20, 0));
        }
    }

    @Test void directedMovementUsesTheSummonPointAndPreservesLengths() {
        var forward = new Vec3(0, 0, 1);
        var up = new Vec3(0, 1, 0);
        var feet = new Vec3(21_000_000.1, 70, -5_100_000.25);
        var offset = new Vec3(2, 1, -3);
        assertNull(BladePath.between(forward, forward.scale(5)));
        assertThrows(IllegalArgumentException.class, () -> BladePath.between(forward, Vec3.ZERO));
        assertThrows(IllegalArgumentException.class, () -> BladePath.between(forward, new Vec3(Double.NaN, 0, 1)));
        for (var target : new Vec3[]{up, up.scale(-1), new Vec3(1, 0, 0), forward.scale(-1), new Vec3(2, 3, 5)}) {
            var path = BladePath.between(forward, target).anchored(feet);
            var copy = new BladeDouble(1, offset, 12, 0, 300, 0, path);
            var spawn = feet.add(copy.displacement(0));
            assertEquals(0, spawn.distanceTo(copy.position(feet, 0)), 1e-6);
            assertEquals(0, target.normalize().distanceTo(path.rotate(forward)), 1e-6);
            Vec3 after = feet.add(forward.scale(4));
            var destination = copy.position(after, 0);
            assertEquals(0, spawn.add(target.normalize().scale(4)).distanceTo(destination), 1e-6);
        }
        assertEquals(0, BladePath.between(up, up.scale(-1)).rotate(up).distanceTo(up.scale(-1)), 1e-6);
    }

    @Test void eachStrikeRoundsAfterTheReleaseDiscountInRawMedia() {
        assertEquals(12_000L, BladeDoubles.strikeCost(30_000L, false));
        assertEquals(600L, BladeDoubles.strikeCost(30_000L, true));
        assertEquals(4_000L, BladeDoubles.strikeCost(10_001L, false));
        assertEquals(4_001L, BladeDoubles.strikeCost(10_002L, false));
        assertEquals(201L, BladeDoubles.strikeCost(10_030L, true));
    }

    @Test void patternsAreDistinctAndDrawable() {
        var used = new HashSet<String>();
        for (var technique : KatanaTechnique.values()) {
            assertTrue(used.add(technique.angles));
            assertEquals(technique.angles.length(), HexPattern.fromAngles(technique.angles, HexDir.NORTH_EAST)
                    .serializeToNBT().getByteArray("angles").length);
        }
    }
}
