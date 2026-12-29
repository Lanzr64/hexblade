package com.lanzr.hexblade.intent;

import java.math.BigDecimal;

/** Immutable baseline shared by the authoritative server and the HUD. All times are game ticks. */
public record IntentClock(long base, long start, long end) {
    public static final long UNIT = 20_000L;
    private static final int MIN_RELEASE_POINTS = 5;
    public static final IntentClock EMPTY = new IntentClock(0, 0, 0);

    public record Rules(long cap, long threshold, long regen, long drain) {
        public static final int DEFAULT_THRESHOLD = 50;
        public static final Rules DEFAULT = of(120, DEFAULT_THRESHOLD, 0.1, 1.0);

        public static Rules of(int max, int minimum, double recovery, double consumption) {
            if (max < MIN_RELEASE_POINTS || minimum < 1 || minimum > max)
                throw new IllegalArgumentException("Expected maxEnergy >= 5 and 0 < activationThreshold <= maxEnergy");
            return new Rules(max * UNIT, Math.max(minimum, MIN_RELEASE_POINTS) * UNIT, rate("regenPerSecond", recovery),
                    rate("drainPerSecond", consumption));
        }

        private static long rate(String key, double value) {
            if (Double.isFinite(value) && value > 0) {
                try {
                    return BigDecimal.valueOf(value).movePointRight(3).longValueExact();
                } catch (ArithmeticException ignored) {
                    // Report the field name below.
                }
            }
            throw new IllegalArgumentException(key + " must be positive with at most three decimal places: " + value);
        }
    }

    public boolean active(long now) {
        return end > now;
    }

    public long energy(long now, Rules rules) {
        if (active(now)) return base - Math.max(0, now - start) * rules.drain;
        long stored = end == 0 ? base : 0;
        long elapsed = Math.max(0, now - (end == 0 ? start : end));
        // Saturate before multiplying, even on a very long-running server.
        if (elapsed > (rules.cap - stored) / rules.regen) return rules.cap;
        return stored + elapsed * rules.regen;
    }

    public IntentClock open(long now, Rules rules) {
        if (active(now)) return this;
        long value = energy(now, rules);
        if (value < rules.threshold) return this;
        return new IntentClock(value, now, now + 1 + (value - 1) / rules.drain);
    }

    public IntentClock charge(long now, long points, Rules rules) {
        if (active(now)) return this;
        long balance = energy(now, rules);
        long gain = Math.min(points, rules.cap / UNIT) * UNIT;
        return new IntentClock(Math.min(rules.cap, balance + gain), Math.max(now, start), 0);
    }

    /** Balance after ending this release. The base already excludes separate costs such as doubles. */
    long settledEnergy(long now, Rules rules) {
        long balance = energy(now, rules);
        return active(now) ? Math.min(balance, Math.max(0, base - MIN_RELEASE_POINTS * UNIT)) : balance;
    }

    /** Spend whole points without using the minimum still owed for this release. */
    public IntentClock spend(long now, int points, Rules rules) {
        long cost = points * UNIT;
        long available = settledEnergy(now, rules);
        if (points <= 0 || available < cost) return this;
        if (!active(now)) return new IntentClock(available - cost, now, 0);
        long remainingBase = base - cost;
        long newEnd = start + 1 + (remainingBase - 1) / rules.drain;
        return newEnd <= now ? new IntentClock(0, now, 0) : new IntentClock(remainingBase, start, newEnd);
    }

    public IntentClock close(long now, Rules rules) {
        if (!active(now)) return this;
        return new IntentClock(settledEnergy(now, rules), now, 0);
    }
}
