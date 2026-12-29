package com.lanzr.hexblade.client;

import com.lanzr.hexblade.intent.IntentClock;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

final class IntentGaugeTest {
    private static final IntentClock.Rules RULES = IntentClock.Rules.of(90, 45, .5, 1.5);

    @Test void fillTracksConfiguredCapacityAndKeepsTheLastSliverVisible() {
        int length = IntentGauge.length(300);
        assertEquals(0, IntentGauge.level(0, RULES.cap(), length));
        assertEquals(1, IntentGauge.level(1, RULES.cap(), length));
        assertEquals(length / 2, IntentGauge.level(RULES.threshold(), RULES.cap(), length));
        assertEquals(length - 1, IntentGauge.level(RULES.cap() - 1, RULES.cap(), length));
        assertEquals(length, IntentGauge.level(RULES.cap(), RULES.cap(), length));
    }

    private static int[] frame(int height, long energy, boolean active, int tint, int tick) {
        int[] pixels = new int[36 * height];
        IntentGauge.draw((x, y, right, bottom, color) -> {
            assertTrue(x >= 0 && x < right && right <= 36);
            assertTrue(y >= 0 && y < bottom && bottom <= height);
            for (int row = y; row < bottom; row++) Arrays.fill(pixels, row * 36 + x, row * 36 + right, color);
        }, height, RULES, energy, active, tint, tick, .5f);
        return pixels;
    }

    @Test void guardLightsAtThresholdButOnlyReleaseAnimates() {
        int height = 300;
        int base = (height + IntentGauge.length(height) - 29) / 2;
        int guard = (base + 2) * 36 + 11;
        int fill = (base - 10) * 36 + 17;
        int[] charging = frame(height, RULES.threshold() - 1, false, 0, 0);
        int[] ready = frame(height, RULES.threshold(), false, 0, 0);
        assertNotEquals(ready[guard], charging[guard]);
        assertEquals(0xff67369a, charging[fill]);
        assertEquals(0xffb881ff, ready[fill]);
        assertEquals(0xff04d4df, frame(height, RULES.threshold() - 1, true, 0x04d4df, 0)[fill]);
        assertArrayEquals(ready, frame(height, RULES.threshold(), false, 0x58abdc, 8));
        int[] active = frame(height, 1, true, 0, 0);
        assertFalse(Arrays.equals(active, frame(height, 1, true, 0, 8)));
        assertFalse(Arrays.equals(active, frame(height, 1, true, 0xaa00ff, 0)));
    }

    @Test void electricityStaysOnScreenAndOutsideTheBladeThroughTheWholeCycle() {
        for (int height : new int[]{120, 240, 540}) {
            for (int tick = 0; tick < 60; tick++) {
                int[] active = frame(height, RULES.cap(), true, 0x00eeff, tick);
                boolean arc = false;
                int base = (height + IntentGauge.length(height) - 29) / 2;
                for (int y = base - IntentGauge.length(height); y < base - 1; y++) {
                    if (active[y * 36 + 5] != 0 || active[y * 36 + 29] != 0) arc = true;
                }
                assertTrue(arc, "No arc at GUI height " + height + ", tick " + tick);
            }
        }
    }
}
