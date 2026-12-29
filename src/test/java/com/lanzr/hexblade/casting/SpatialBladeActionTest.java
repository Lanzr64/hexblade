package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.math.HexDir;
import at.petrak.hexcasting.api.casting.math.HexPattern;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class SpatialBladeActionTest {
    private static final AABB BOX = new AABB(0, 0, 0, 1, 1, 1);

    @Test void registeredPatternsMatchProvidedNbt() {
        checkPattern(KatanaTechnique.SPATIAL_THOUGHT, 0,1,5,5,5,5,5,4,0,0,0);
        checkPattern(KatanaTechnique.SPATIAL_IAI, 0,0,4,5,4,1,4,5,0,1,2,1,4,5,4,2,0);
        checkPattern(KatanaTechnique.CLEAVE, 0,0,4,4,5,4,1,0);
        assertEquals("iai", KatanaTechnique.CLEAVE.id);
        assertEquals(2, KatanaTechnique.CLEAVE.getArgc());
        checkPattern(KatanaTechnique.FULL_MOON, 0,1,0,1,0,1,0,1,0,1,0,2,5,1,1,1,1,1,2,0);
        checkPattern(KatanaTechnique.VECTOR_BLINK, 4,5,0,4,5,2,0,4,1,2,0,1,2);
        checkPattern(KatanaTechnique.DEVOUR_BLADE, 4,2,4,2,2,0,0,2,1,0,0,4,5,0,0,0,4,5,4,1,2,4,2,4,4,0,0,4);
    }

    private static void checkPattern(KatanaTechnique technique, int... angles) {
        CompoundTag tag = HexPattern.fromAngles(technique.angles, HexDir.NORTH_EAST).serializeToNBT();
        assertEquals(0, tag.getByte("start_dir"));
        byte[] expected = new byte[angles.length];
        for (int i = 0; i < angles.length; i++) expected[i] = (byte) angles[i];
        assertArrayEquals(expected, tag.getByteArray("angles"), technique.id);
    }

    @Test void costUsesSecondVectorLength() {
        assertEquals(150_000L, SpatialBladeAction.costFor(5.0));
        assertEquals(42_427L, SpatialBladeAction.costFor(Math.sqrt(2.0)));
    }

    @Test void onlyCompleteCutsThroughTheInteriorCount() {
        Vec3 start = new Vec3(-1, 0.5, 0.5);
        Vec3 end = new Vec3(2, 0.5, 0.5);
        assertTrue(SpatialBladeAction.fullyCrosses(start, end, List.of(BOX)));
        assertTrue(SpatialBladeAction.fullyCrosses(end, start, List.of(BOX)));
        assertTrue(SpatialBladeAction.fullyCrosses(Vec3.ZERO, new Vec3(1, 1, 1), List.of(BOX)));
        assertFalse(SpatialBladeAction.fullyCrosses(BOX.getCenter(), end, List.of(BOX)));
        assertFalse(SpatialBladeAction.fullyCrosses(start, BOX.getCenter(), List.of(BOX)));
        assertFalse(SpatialBladeAction.fullyCrosses(start, new Vec3(0, 0.5, 0.5), List.of(BOX)));
        assertFalse(SpatialBladeAction.fullyCrosses(new Vec3(-1, 1, 0.5), new Vec3(2, 1, 0.5), List.of(BOX)));
        assertFalse(SpatialBladeAction.fullyCrosses(new Vec3(-1, 1, 0.5), new Vec3(1, -1, 0.5), List.of(BOX)));
    }

    @Test void multipartCutsMustExitEveryPart() {
        List<AABB> parts = List.of(BOX.move(2, 0, 0), BOX, BOX.move(0.5, 0, 0));
        Vec3 start = new Vec3(-1, 0.5, 0.5);
        assertTrue(SpatialBladeAction.fullyCrosses(start, new Vec3(4, 0.5, 0.5), parts));
        assertFalse(SpatialBladeAction.fullyCrosses(start, new Vec3(1.25, 0.5, 0.5), parts));
        assertFalse(SpatialBladeAction.fullyCrosses(start, new Vec3(2.5, 0.5, 0.5), parts));
    }

}
