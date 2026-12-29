package com.lanzr.hexblade.intent;

import at.petrak.hexcasting.api.misc.MediaConstants;

/** Tracks only the remainder. Complete steps are never banked past the energy cap. */
final class MediaCharge {
    // The phial tooltip divides raw media by DUST_UNIT.
    static final long STEP = 5_000L * MediaConstants.DUST_UNIT;
    private long remainder;

    long remainder() { return remainder; }

    void restore(long value) {
        remainder = Math.max(0, value % STEP);
    }

    long recordPayment(long paid) {
        if (paid <= 0) return 0;
        if (paid < STEP - remainder) {
            remainder += paid;
            return 0;
        }
        // Split first so even a very large withdrawal cannot overflow.
        long partial = remainder + paid % STEP;
        long steps = paid / STEP + partial / STEP;
        remainder = partial % STEP;
        return steps * 10;
    }
}
