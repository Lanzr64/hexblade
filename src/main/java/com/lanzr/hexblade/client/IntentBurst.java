package com.lanzr.hexblade.client;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static com.lanzr.hexblade.client.IntentMesh.*;

/** One local-space pulse, timed from the start of the release, independent of weapon gestures. */
final class IntentBurst {
    static final int DURATION = 15;
    private static final int IGNITION = 3;
    private static final Vec3 HEART = new Vec3(0, .035, -.55);

    private IntentBurst() {}

    private static double smooth(double t) {
        return Mth.smoothstep(Mth.clamp(t, 0, 1));
    }

    // Spring upwards from the seal, then settle without moving the player's camera.
    static double lift(float tick) {
        double launch = smooth((tick - IGNITION) / 2.5);
        return -.14 * smooth(tick / IGNITION) * (1 - launch) + .10 * launch * (1 - smooth((tick - 5.5) / 6));
    }

    static void draw(IntentMesh m, float tick, boolean eye) {
        Vec3 center = eye ? new Vec3(0, -.19, -.72) : HEART;
        double scale = eye ? .38 : 1;
        double charge = smooth(tick / IGNITION);
        double elapsed = tick - IGNITION;
        float flash = (float) (charge * (1 - smooth(elapsed / 3.5)));
        if (flash > 0) {
            double size = scale * (.036 + .12 * flash);
            m.gem(center, size * .72, size * 1.65, m.core, flash);
            for (int i = 0; i < 6; i++) {
                double angle = Math.PI / 3 * i + .52 * (eye ? charge - 1 : charge);
                Vec3 dir = new Vec3(Math.cos(angle), Math.sin(angle), 0);
                double r = scale * (.06 + .86 * (1 - charge));
                ray(m, center.add(dir.scale(r + scale * (.34 + .4 * flash))),
                        center.add(dir.scale(r)), .045 * scale * flash, flash);
            }
        }
        if (elapsed <= 0) return;

        double progress = elapsed / (DURATION - IGNITION);
        double spread = 1 - Math.pow(1 - progress, 3);
        float strength = (float) (1 - smooth(progress));
        double radius = (.14 + 2.16 * spread) * scale;
        if (!eye) {
            float flare = (float) (smooth(elapsed) * (1 - smooth((elapsed - 1) / 5)));
            if (flare > 0) {
                Vec3 origin = center.add(0, 0, -.04);
                m.gem(origin, .14 * flare, .46 * flare, m.trim, .46f * flare);
                m.gem(origin, .055 * flare, .32 * flare, m.core, flare);
                double length = .32 + 1.7 * spread;
                for (int side = -1; side <= 1; side += 2) {
                    Vec3 tip = origin.add(side * length, 0, 0);
                    ray(m, tip, origin, .10 * flare, .48f * flare);
                    ray(m, tip, origin, .032 * flare, flare);
                }
            }
        }

        // Stable directions and speeds keep the fragments continuous across frame rates and views.
        for (int i = 0; i < 30; i++) {
            double angle = i * 2.399963;
            double depth = eye ? 0 : .72 * Math.sin(i * 4.1);
            Vec3 dir = new Vec3(Math.cos(angle), Math.sin(angle), depth).normalize();
            double speed = .60 + .65 * ((i * 13) % 17) / 16.0;
            double reach = radius * speed;
            Vec3 drift = new Vec3(0, scale * progress * progress * (.3 + .11 * (i % 5)), 0);
            Vec3 tip = center.add(dir.scale(reach)).add(drift);
            double trail = Math.min(reach * (eye ? .65 : .94), scale * (.22 + .24 * (i % 5)) * strength);
            double width = scale * (.016 + .014 * (i % 3)) * strength;
            Vec3 tail = tip.subtract(dir.scale(trail));
            if (i % 3 == 2) ray(m, tail, tip, width * 2.8, .26f * strength);
            ray(m, tail, tip, width, .86f * strength);
            if (i % 3 == 0) m.gem(tip, width, width * 2.3, m.core, strength);
        }
    }

    private static void ray(IntentMesh m, Vec3 tail, Vec3 tip, double width, float alpha) {
        Vec3 side = tip.subtract(tail).cross(Z).normalize().scale(width);
        Vec3 ridge = tail.lerp(tip, .78);
        m.face(tail, ridge.add(side), tip, ridge.subtract(side), m.body, .66f * alpha);
        Vec3 line = side.scale(.28);
        m.face(tail, ridge.add(line), tip, ridge.subtract(line), m.core, alpha);
    }
}
