package com.lanzr.hexblade.client;

import com.lanzr.hexblade.intent.IntentClock;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

/** Pixel art in scaled GUI coordinates. The usable blade runs from the collar to the point. */
final class IntentGauge {
    private static final int X = 17;
    private static final int HILT = 29;
    private static final int TIP = 9;
    // Distance from the blade axis along a stepped lightning path, in GUI pixels.
    private static final int[] BOLT = {
            4, 6, 7, 7, 8, 8, 9, 11, 11, 12, 7, 7, 8, 8, 8, 9, 10, 10,
            11, 13, 12, 11, 11, 9, 10, 11, 7, 8, 8, 6, 5, 4
    };
    private static final int INK = 0xff100e20;
    private static final int STEEL = 0xff786f97;
    private static final int QUARTZ = 0xffe6ddfa;
    private static final int DARK_AMETHYST = 0xff67369a;
    private static final int AMETHYST = 0xffb881ff;

    @FunctionalInterface
    interface Canvas {
        void fill(int left, int top, int right, int bottom, int argb);
    }

    private IntentGauge() {}

    static int length(int height) {
        return Mth.clamp(height / 3, 42, 94);
    }

    static int level(long value, long cap, int length) {
        if (value <= 0) return 0;
        if (value >= cap) return length;
        return Mth.clamp((int) (length * value / cap), 1, length - 1);
    }

    static void draw(Canvas g, int height, IntentClock.Rules rules, long energy, boolean active,
                     int pigment, long ticks, float partial) {
        int length = length(height);
        int base = (height + length - HILT) / 2;
        int filled = level(energy, rules.cap(), length);
        int mark = level(rules.threshold(), rules.cap(), length);
        boolean charging = !active && energy < rules.threshold();
        int tint = active ? pigment | 0xff000000 : charging ? DARK_AMETHYST : AMETHYST;
        // Very dark pigments still need a clear boundary against the empty steel channel.
        if (active && Math.max(FastColor.ARGB32.red(tint), Math.max(FastColor.ARGB32.green(tint),
                FastColor.ARGB32.blue(tint))) < 96) tint = FastColor.ARGB32.lerp(.26f, tint, 0xffffffff);
        int light = FastColor.ARGB32.lerp(charging ? .16f : .47f, tint, 0xffffffff);
        int glint = FastColor.ARGB32.lerp(charging ? .48f : .82f, tint, 0xffffffff);
        int shade = FastColor.ARGB32.lerp(.32f, tint, INK);
        int rim = charging ? 0xff72548c : glint;
        int edge = active ? glint : charging ? 0xffa59bbd : QUARTZ;
        if (active) {
            // Separate the two discharges so that one is always visible, even at low energy.
            arc(g, base, length, -1, ticks, partial, light, glint);
            arc(g, base, length, 1, ticks + 10, partial, light, glint);
        }

        // Match the drawn quartz blade: straight edge, oblique point and inset amethyst spine.
        int shoulder = length - TIP;
        int split = Math.min(filled, shoulder);
        if (split < shoulder) blade(g, base - shoulder, base - split, 9, false, active, shade, tint, light, edge);
        if (split > 0) blade(g, base - split, base, 9, true, active, shade, tint, light, edge);
        for (int i = 0; i < TIP; i++) {
            blade(g, base - length + i, base - length + i + 1, 3 + i * 6 / (TIP - 1),
                    length - i <= filled, active, shade, tint, light, edge);
        }
        g.fill(X + 2, base - length + TIP + 4, X + 3, base - 1, active ? light : charging ? rim : 0xff9868c9);
        if (filled > 0) {
            int w = Math.min(7, 1 + (length - filled) * 6 / (TIP - 1));
            g.fill(X - 3, base - filled, X - 3 + w, base - filled + 1, glint);
        }
        // Paired crystal notches sit outside the fill, including at a full-capacity threshold.
        for (int side = -1; side <= 1; side += 2) {
            int x = X + side * 7, y = base - mark;
            g.fill(x - 1, y - 2, x + 2, y + 3, INK);
            g.fill(x - 2, y - 1, x + 3, y + 2, INK);
            g.fill(x, y - 1, x + 1, y + 2, rim);
            g.fill(x - 1, y, x + 2, y + 1, rim);
            g.fill(x, y, x + 1, y + 1, charging ? glint : light);
        }
        hilt(g, base, rim, charging ? shade : tint, active ? glint : light);
    }

    private static void blade(Canvas g, int top, int bottom, int width, boolean full, boolean active,
                              int shade, int tint, int light, int edge) {
        int left = X - 4, right = left + width;
        if (active) {
            g.fill(left - 2, top, right + 2, bottom, light & 0xffffff | 0x30000000);
            g.fill(left - 1, top, right + 1, bottom, light & 0xffffff | 0x60000000);
        }
        g.fill(left, top, right, bottom, INK);
        if (width > 3) g.fill(left + 2, top, right - 1, bottom, full ? shade : 0xff37354c);
        if (width > 4) g.fill(left + 2, top, right - 2, bottom, full ? tint : 0xff504f67);
        if (width > 5) g.fill(left + 2, top, left + 3, bottom, full ? light : 0xff86849a);
        g.fill(left + 1, top, left + 2, bottom, edge);
    }

    private static void hilt(Canvas g, int y, int rim, int jewel, int facet) {
        // Indigo handle with the five crossed ivory wraps of katana_blade.obj.
        g.fill(X - 3, y, X + 4, y + HILT, INK);
        g.fill(X - 2, y + 6, X + 3, y + 26, 0xff513052);
        for (int row = y + 6; row < y + 26; row += 4) {
            for (int i = 0; i < 4; i++) {
                int dx = Math.abs(i - 2);
                g.fill(X - dx, row + i, X - dx + 1, row + i + 1, i < 2 ? QUARTZ : 0xffb5a7c7);
                g.fill(X + dx, row + i, X + dx + 1, row + i + 1, i < 2 ? 0xffb5a7c7 : QUARTZ);
            }
        }
        g.fill(X - 3, y + 26, X + 4, y + 28, 0xff774d9a);
        g.fill(X - 1, y + 26, X + 2, y + 28, jewel);
        g.fill(X, y + 26, X + 1, y + 27, facet);
        // Flat amethyst guard, collar and inset diamond.
        g.fill(X - 3, y, X + 4, y + 6, STEEL);
        g.fill(X - 8, y + 1, X + 9, y + 5, INK);
        g.fill(X - 7, y + 2, X + 8, y + 4, 0xff684193);
        g.fill(X - 7, y + 2, X + 8, y + 3, rim);
        for (int i = -2; i <= 2; i++) {
            int w = 2 - Math.abs(i), row = y + 3 + i;
            g.fill(X - w - 1, row, X + w + 2, row + 1, INK);
            g.fill(X - w, row, X + w + 1, row + 1, jewel);
        }
        g.fill(X - 1, y + 3, X + 2, y + 4, facet);
        g.fill(X, y + 2, X + 1, y + 5, rim);
    }

    private static void arc(Canvas g, int base, int length, int side, long ticks, float partial,
                            int light, int glint) {
        int span = Math.min(BOLT.length - 1, length / 2);
        int start = (int) ((ticks % 20 + partial) * (length + span) / 20) - span;
        int phase = (int) (ticks / 2 % 3);
        int last = X + side * 4;
        for (int i = 1; i <= span; i++) {
            int offset = start + i;
            if (offset < 0 || offset >= length) continue;
            int u = i * (BOLT.length - 1) / span;
            int distance = BOLT[u] + (u < 10 ? -phase : u < 18 ? phase - 1 : 0);
            // Bring the ends back to the steel instead of clipping the arc at the point.
            int reach = Math.min(offset, length - 1 - offset);
            int next = X + side * Math.min(4 + reach, distance);
            if (side > 0 && length - offset <= TIP) next -= (TIP - length + offset) * 6 / (TIP - 1);
            int y = base - offset - 1;
            int left = Math.min(last, next), right = Math.max(last, next) + 1;
            g.fill(left - 2, y, right + 2, y + 1, light & 0xffffff | 0x36000000);
            g.fill(left - 1, y, right + 1, y + 1, light & 0xffffff | 0x94000000);
            g.fill(left, y, right, y + 1, glint);
            if (reach > 5 && u >= 11 && u <= 16) {
                int fork = X + side * (10 + (u - 11) * 2 / 3 - phase);
                g.fill(fork, y, fork + 1, y + 1, light);
            }
            last = next;
        }
    }
}
