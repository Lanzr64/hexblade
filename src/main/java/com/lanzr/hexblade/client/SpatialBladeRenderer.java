package com.lanzr.hexblade.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class SpatialBladeRenderer implements BladeEffects.Effect {
    private static final int LIFETIME = 14;
    private final Vec3 along, radial, lateral;
    private final double phase;
    private final Vec3 start;
    private final Vec3 axis;
    private final double length;
    private final float rCol, gCol, bCol;

    private SpatialBladeRenderer(Vec3 start, Vec3 end, int pigment) {
        this.start = start;
        axis = end.subtract(start);
        length = axis.length();
        along = axis.normalize();
        radial = along.cross(Math.abs(along.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        lateral = along.cross(radial);
        phase = start.x * 0.71 + start.z * 1.13 + start.y;
        rCol = ((pigment >> 16) & 255) / 255F;
        gCol = ((pigment >> 8) & 255) / 255F;
        bCol = (pigment & 255) / 255F;
    }

    public static void spatialCut(Vec3 start, Vec3 end, int color, boolean caster) {
        SpatialCutEffect.add(start, end, color, caster);
        show(start, end, color);
    }

    static void show(Vec3 from, Vec3 to, int pigment) {
        BladeEffects.add(LIFETIME, new SpatialBladeRenderer(from, to, pigment));
    }

    @Override public void draw(BufferBuilder buffer, Vec3 camera, float ageTicks) {
        Vec3 origin = start.subtract(camera);
        if (length < 0.001) return;
        if (ageTicks > 1) drawShards(buffer, origin, ageTicks);
        if (ageTicks >= 8) return;
        Vec3 side = origin.cross(axis);
        if (side.lengthSqr() < 1.0e-12) return;
        side = side.normalize();
        float flash = 1 - Mth.clamp(ageTicks / 3.5F, 0, 1);
        float fade = 1 - (float) Mth.smoothstep(Mth.clamp((ageTicks - 1) / 7, 0, 1));
        double extent = 1 - Math.pow(Math.max(0, 1 - ageTicks / 1.25), 3) * 0.85;
        double highlight = Math.min(0.98, 0.13 + ageTicks * 0.38);
        double width = Math.min(1, Math.sqrt(length / 2)) * (0.32 + 0.38 * fade + 0.55 * flash);

        int steps = Mth.clamp((int) Math.ceil(length * 5), 16, 48);
        Vec3 from = origin;
        double fromWidth = 0;
        float fromLight = 0;
        for (int i = 1; i <= steps; i++) {
            double u = (double) i / steps;
            double t = u * extent;
            Vec3 to = origin.add(axis.scale(t));
            double taper = Math.sin(Math.PI * u);
            double focus = Math.exp(-180 * (t - highlight) * (t - highlight)) * flash;
            double toWidth = width * Math.sqrt(taper) * (0.78 + 0.22 * taper + focus * 0.4);
            float toLight = fade * (float) Math.min(1, 0.52 + 0.52 * taper + focus);
            section(buffer, from, to, side, fromWidth, toWidth, fromLight, toLight);
            from = to;
            fromWidth = toWidth;
            fromLight = toLight;
        }
        if (flash > 0) {
            Vec3 glint = origin.add(axis.scale(highlight));
            double size = Math.min(1, length / 3) * flash;
            BladeEffects.flare(buffer, glint, side, along, size * 0.32, size * 0.018, flash);
            double room = length * Math.min(highlight, extent - highlight);
            BladeEffects.flare(buffer, glint, along, side, Math.min(room, size * 0.56), size * 0.055, flash);
        }
    }

    // The fragments tumble around the blade's own axis, independent of how the camera turns.
    private void drawShards(BufferBuilder buffer, Vec3 origin, float age) {
        int count = Mth.clamp((int) Math.ceil(length * 1.2), 3, 14);
        for (int i = 0; i < count; i++) {
            double u = (i + 0.5) / count;
            double t = (age - 1.0 - 2.4 * u) / (LIFETIME - 1.0 - 2.4 * u);
            if (t <= 0 || t >= 1) continue;
            double angle = phase + 2.39996 * i;
            double speed = 0.9 + 0.55 * Math.cos(angle * 3);
            Vec3 outward = radial.scale(Math.cos(angle)).add(lateral.scale(Math.sin(angle)));
            Vec3 spinAxis = along.cross(outward);
            Vec3 center = origin.add(axis.scale(u)).add(outward.scale(t * speed * 1.6))
                    .add(along.scale(t * Math.sin(angle))).add(0, -0.55 * t * t, 0);
            double spin = angle + t * (4 + 4 * speed);
            double size = Math.min(1, length) * (0.08 + 0.11 * speed) * Math.sin(t * Math.PI);
            Vec3 tip = along.scale(size * Math.cos(spin)).add(outward.scale(size * Math.sin(spin)));
            Vec3 edge = spinAxis.scale(size * 0.29);
            Vec3 base = center.subtract(tip.scale(0.55));
            float shine = (float) ((0.35 + 0.65 * Math.pow(Math.cos(spin * 1.7), 6)) * Math.sin(t * Math.PI));
            // Two facets share a bright ridge.
            Vec3 ridge = center.add(tip.cross(spinAxis).scale(0.18));
            Vec3 point = center.add(tip);
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 corner = base.add(edge.scale(sign));
                facetVertex(buffer, point, shine);
                facetVertex(buffer, corner, shine * (sign > 0 ? 0.68f : 0.12f));
                facetVertex(buffer, base, shine * 0.25f);
                facetVertex(buffer, ridge, shine);
            }
        }
    }

    private void facetVertex(BufferBuilder buffer, Vec3 point, float light) {
        buffer.vertex(point.x, point.y, point.z).color((0.08f + rCol * 0.92f) * light,
                (0.08f + gCol * 0.92f) * light, (0.08f + bCol * 0.92f) * light, light * 0.8f).endVertex();
    }

    private record Stop(double offset, float pigment, float white, float alpha) {}

    // Keep a white seam and taper the caster's pigment into the halo.
    private static final Stop[] PROFILE = {
            new Stop(-0.31, 0, 0, 0),
            new Stop(-0.15, 0.12F, 0, 0.055F),
            new Stop(-0.068, 0.46F, 0, 0.34F),
            new Stop(-0.037, 0.55F, 0, 0.91F),
            new Stop(-0.023, 0.86F, 0.14F, 0.93F),
            new Stop(-0.012, 0, 1, 1),
            new Stop(0.012, 0, 1, 1),
            new Stop(0.025, 0.82F, 0.18F, 0.9F),
            new Stop(0.045, 0.68F, 0, 0.74F),
            new Stop(0.1, 0.32F, 0, 0.19F),
            new Stop(0.21, 0.1F, 0, 0.04F),
            new Stop(0.36, 0, 0, 0)
    };

    private void section(BufferBuilder buffer, Vec3 from, Vec3 to, Vec3 side, double w0, double w1,
                         float a0, float a1) {
        for (int i = 1; i < PROFILE.length; i++) {
            Stop low = PROFILE[i - 1], high = PROFILE[i];
            vertex(buffer, from, side, w0, a0, low);
            vertex(buffer, from, side, w0, a0, high);
            vertex(buffer, to, side, w1, a1, high);
            vertex(buffer, to, side, w1, a1, low);
        }
    }

    private void vertex(BufferBuilder buffer, Vec3 point, Vec3 side, double width, float light, Stop stop) {
        double offset = width * stop.offset;
        buffer.vertex(point.x + side.x * offset, point.y + side.y * offset, point.z + side.z * offset)
                .color((stop.white + stop.pigment * rCol) * light, (stop.white + stop.pigment * gCol) * light,
                        (stop.white + stop.pigment * bCol) * light, stop.alpha * light).endVertex();
    }
}
