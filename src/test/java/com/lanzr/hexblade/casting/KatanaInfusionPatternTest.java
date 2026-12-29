package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.math.HexDir;
import at.petrak.hexcasting.api.casting.math.HexPattern;
import com.lanzr.hexblade.items.KatanaItem.SpellSlot;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

final class KatanaInfusionPatternTest {
    @Test
    void scabbardMatchesProvidedNbt() {
        assertPattern(SpellSlot.SCABBARD, new byte[] {0, 0, 1, 2, 0, 0, 0, 2, 2, 1, 2});
    }

    @Test
    void bladeMatchesProvidedNbt() {
        assertPattern(SpellSlot.BLADE, new byte[] {1, 2, 0, 0, 0, 0, 1, 2, 0, 0, 0, 2, 2});
    }

    @Test
    void soulMatchesProvidedNbt() {
        assertPattern(SpellSlot.SOUL, new byte[] {1, 2, 0, 0, 0, 0, 1, 2, 0, 0, 0, 2, 2, 1, 2});
    }

    private static void assertPattern(SpellSlot slot, byte[] angles) {
        CompoundTag tag = new CompoundTag();
        tag.putByte("start_dir", (byte) 0);
        tag.putByteArray("angles", angles);
        assertTrue(HexPattern.fromNBT(tag).sigsEqual(HexPattern.fromAngles(slot.infusionAngles, HexDir.NORTH_EAST)));
    }
}
