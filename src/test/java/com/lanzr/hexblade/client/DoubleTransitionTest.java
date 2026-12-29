package com.lanzr.hexblade.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class DoubleTransitionTest {
    @Test void flashHoldsForTwoTicksThenYieldsToTheSkin() {
        assertEquals(1f, DoubleTransition.flash(0));
        assertEquals(1f, DoubleTransition.flash(2));
        assertEquals(.5f, DoubleTransition.flash(4));
        float last = 1;
        for (int i = 0; i <= 60; i++) {
            float alpha = DoubleTransition.flash(i / 10f);
            assertTrue(alpha >= 0 && alpha <= last);
            last = alpha;
        }
        assertEquals(0f, last);
        assertEquals(0f, DoubleTransition.flash(300));
    }
}
