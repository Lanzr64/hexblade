package com.lanzr.hexblade.intent;

import org.junit.jupiter.api.Test;

import static com.lanzr.hexblade.intent.IntentClock.UNIT;
import static org.junit.jupiter.api.Assertions.*;

final class IntentClockTest {
    private static final IntentClock.Rules RULES = IntentClock.Rules.DEFAULT;

    @Test void phialProgressPaysOnlyWholeStepsAndSurvivesSaving() {
        var meter = new MediaCharge();
        assertEquals(50_000_000L, MediaCharge.STEP);
        assertEquals(0, meter.recordPayment(49_990_000L));
        var restored = new MediaCharge();
        restored.restore(meter.remainder());
        assertEquals(0, restored.recordPayment(9_999));
        assertEquals(10, restored.recordPayment(1));
        assertEquals(0, restored.remainder());
        assertEquals(20, restored.recordPayment(2 * MediaCharge.STEP + 2_000_000));
        assertEquals(2_000_000, restored.remainder());
        assertEquals(10, restored.recordPayment(48_000_000L));
        assertEquals(0, restored.remainder());
    }

    @Test void recoveryAndRewardsPreserveFractionalEnergy() {
        var clock = new IntentClock(30 * UNIT, 100, 0);
        assertSame(clock, clock.open(4099, RULES));
        var active = clock.open(4100, RULES);
        assertTrue(active.active(4100));
        assertEquals(50 * UNIT, active.energy(4100, RULES));
        assertEquals(5100, active.end());
        var added = clock.charge(101, 10, RULES);
        assertEquals(40 * UNIT + 100, added.energy(101, RULES));
        assertEquals(41 * UNIT, added.energy(300, RULES));
        assertEquals(RULES.cap(), added.charge(300, 100, RULES).energy(300, RULES));
    }

    @Test void expiryUsesActualEndEvenIfNobodyReadsTheGauge() {
        var active = new IntentClock(80 * UNIT, 1000, 0).open(1000, RULES);
        assertSame(active, active.open(1100, RULES));
        assertSame(active, active.charge(1100, 10, RULES));
        assertEquals(1000, active.energy(2599, RULES));
        assertTrue(active.active(2599));
        assertFalse(active.active(2600));
        assertEquals(0, active.energy(2600, RULES));
        assertEquals(UNIT, active.energy(2800, RULES));
        assertEquals(RULES.cap(), active.energy(Long.MAX_VALUE, RULES));
        assertEquals(2601, new IntentClock(80 * UNIT + 100, 1000, 0).open(1000, RULES).end());
    }

    @Test void eachReleasePaysAtLeastFiveEvenInTheSameTick() {
        var clock = new IntentClock(120 * UNIT, 100, 0);
        for (int i = 1; i <= 3; i++) {
            var active = clock.open(100, RULES);
            assertSame(active, active.open(100, RULES));
            clock = active.close(100, RULES);
            assertSame(clock, clock.close(100, RULES));
            assertEquals((120 - i * 5) * UNIT, clock.energy(100, RULES));
        }
        assertEquals(105 * UNIT + RULES.regen(), clock.energy(101, RULES));
    }

    @Test void earlyCloseOnlyCollectsTheUnpaidDifference() {
        var active = new IntentClock(50 * UNIT, 0, 0).open(0, RULES);
        assertEquals(48 * UNIT, active.energy(40, RULES));
        for (int tick : new int[]{0, 1, 40, 99, 100}) {
            assertEquals(45 * UNIT, active.close(tick, RULES).energy(tick, RULES));
        }
        assertEquals(45 * UNIT - RULES.drain(), active.close(101, RULES).base());
        assertEquals(44 * UNIT, active.close(120, RULES).base());
        assertSame(active, active.close(1000, RULES));
        assertEquals(UNIT, active.settledEnergy(1200, RULES));
        var fast = IntentClock.Rules.of(120, 50, .1, 2.5);
        var burst = new IntentClock(50 * UNIT, 0, 0).open(0, fast);
        assertEquals(45 * UNIT, burst.close(39, fast).base());
        assertEquals(45 * UNIT - fast.drain(), burst.close(41, fast).base());
    }

    @Test void summoningCannotSpendTheReleaseMinimum() {
        var active = new IntentClock(50 * UNIT, 0, 0).open(0, RULES);
        var paid = active.spend(40, 5, RULES);
        assertEquals(43 * UNIT, paid.energy(40, RULES));
        assertEquals(40 * UNIT, paid.close(40, RULES).base());
        var last = paid.spend(40, 40, RULES);
        assertTrue(last.active(40));
        assertSame(last, last.spend(40, 1, RULES));
        assertEquals(0, last.close(40, RULES).base());
        assertEquals(100, last.end());
    }

    @Test void spendingPreservesRecoveryAndShortensAnActiveRelease() {
        var idle = new IntentClock(5 * UNIT, 10, 0);
        assertSame(idle, idle.spend(10, 6, RULES));
        assertEquals(100, idle.spend(11, 5, RULES).energy(11, RULES));
        var active = new IntentClock(80 * UNIT, 100, 0).open(100, RULES);
        var paid = active.spend(120, 5, RULES);
        assertEquals(74 * UNIT, paid.energy(120, RULES));
        assertEquals(active.start(), paid.start());
        assertEquals(active.end() - 100, paid.end());
        assertSame(paid, paid.spend(paid.end() - 99, 5, RULES));
        var empty = paid.spend(paid.end() - 100, 5, RULES);
        assertFalse(empty.active(1500));
        assertEquals(0, empty.energy(1500, RULES));
        assertEquals(UNIT, empty.energy(1700, RULES));
    }

    @Test void customRulesAndInvalidSettings() {
        assertEquals(5 * UNIT, IntentClock.Rules.of(120, 1, .1, 1).threshold());
        assertThrows(IllegalArgumentException.class, () -> IntentClock.Rules.of(4, 1, .1, 1));
        var custom = IntentClock.Rules.of(90, 45, .5, 1.5);
        assertEquals(45 * UNIT, IntentClock.EMPTY.energy(1800, custom));
        assertEquals(4800, IntentClock.EMPTY.open(3600, custom).end());
        assertThrows(IllegalArgumentException.class, () -> IntentClock.Rules.of(90, 120, .5, 1.5));
        assertThrows(IllegalArgumentException.class, () -> IntentClock.Rules.of(90, 45, 0, 1.5));
        assertThrows(IllegalArgumentException.class, () -> IntentClock.Rules.of(90, 45, .5, -1.5));
    }
}
