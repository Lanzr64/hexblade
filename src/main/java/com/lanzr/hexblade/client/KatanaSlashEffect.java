package com.lanzr.hexblade.client;

import com.lanzr.hexblade.casting.KatanaSlashGeometry;
import com.lanzr.hexblade.casting.VectorMath;
import com.lanzr.hexblade.network.KatanaNetwork.SlashType;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/** A parabolic cut and a circular slash with a trailing amethyst glow. */
public final class KatanaSlashEffect implements BladeEffects.Effect {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private final boolean moon;
    private final int lifetime;
    private final double sweep;
    private final Vec3 center;
    private final KatanaSlashGeometry.Frame moonFrame;
    private final KatanaSlashGeometry.Cleave cut;
    private final Vec3 cutInward;
    private final double radius;
    private final double visualScale;
    private final Band[] wake;
    private final Color crystalLight;
    private final Color crystalDark;
    private final double phase = ThreadLocalRandom.current().nextDouble(Math.PI * 2);

    static int slashTint(int pigment, boolean echo) {
        return echo ? FastColor.ARGB32.lerp(.45f, pigment | 0xff000000, 0xffffffff) : pigment;
    }

    private KatanaSlashEffect(SlashType type, Vec3 center, Vec3 direction, Vec3 swing, double radius,
                              int tint, boolean echo) {
        visualScale = echo ? KatanaSlashGeometry.ECHO_SCALE : 1;
        tint = slashTint(tint, echo);
        moon = type == SlashType.FULL_MOON;
        lifetime = moon ? 8 : 7;
        sweep = moon ? 4.0 : 1.5;
        this.center = center;
        this.radius = radius;
        moonFrame = moon ? KatanaSlashGeometry.moonFrame(direction) : null;
        cut = moon ? null : new KatanaSlashGeometry.Cleave(direction, swing);
        cutInward = moon ? null : cut.normal().scale(-0.92)
                .subtract(VectorMath.normalizeDirection(direction).scale(0.38));
        Band[] palette = moon ? MOON_WAKE : CLEAVE_WAKE;
        if (tint == 0) {
            wake = palette;
        } else {
            wake = new Band[palette.length];
            for (int i = 0; i < palette.length; i++) {
                Band band = palette[i];
                wake[i] = new Band(band.offset, band.color.tinted(tint), band.alpha);
            }
        }
        crystalLight = CRYSTAL_LIGHT.tinted(tint);
        crystalDark = CRYSTAL_DARK.tinted(tint);
    }

    public static void show(SlashType type, Vec3 center, Vec3 direction, Vec3 swing, double radius,
                            int tint, boolean echo) {
        KatanaSlashEffect effect = new KatanaSlashEffect(type, center, direction, swing, radius, tint, echo);
        BladeEffects.add(effect.lifetime, effect);
    }

    private record Edge(Vec3 point, Vec3 inward, double width, float light) {
        Vec3 at(double offset) { return point.add(inward.scale(offset * width)); }
    }

    record Color(float red, float green, float blue) {
        Color(int rgb) {
            this(((rgb >> 16) & 255) / 255F, ((rgb >> 8) & 255) / 255F, (rgb & 255) / 255F);
        }

        Color tinted(int argb) {
            if (argb == 0) return this;
            // Preserve each stop's white and black components, replacing only the violet.
            float low = Math.min(red, Math.min(green, blue));
            float high = Math.max(red, Math.max(green, blue));
            if (low == high) return this;
            float scale = (high - low) / 255F;
            return new Color(low + ((argb >> 16) & 255) * scale, low + ((argb >> 8) & 255) * scale,
                    low + (argb & 255) * scale);
        }
    }

    private static final Color CRYSTAL_LIGHT = new Color(1, 0.9F, 1);
    private static final Color CRYSTAL_DARK = new Color(0.43F, 0.12F, 1);

    private record Band(double offset, Color color, float alpha) {
        Band(double offset, int rgb, float alpha) {
            this(offset, new Color(rgb), alpha);
        }
    }

    private static final Band[] CLEAVE_WAKE = {
            new Band(-0.41, 0x000000, 0),
            new Band(-0.18, 0x8531F6, 0.16F),
            new Band(-0.08, 0x5A14BC, 0.61F),
            new Band(-0.035, 0xC0ACFF, 0.88F),
            new Band(0, 0xFFFFFF, 1),
            new Band(0.055, 0xF5F1FF, 1),
            new Band(0.12, 0xB28BFF, 0.89F),
            new Band(0.26, 0x7735DD, 0.73F),
            new Band(0.52, 0x401184, 0.52F),
            new Band(0.86, 0x8446F2, 0.17F),
            new Band(1, 0xB092FF, 0.41F),
            new Band(1.05, 0x5515AC, 0.12F),
            new Band(1.28, 0x000000, 0)
    };

    // A single bright edge with a continuous falloff towards the caster.
    private static final Band[] MOON_WAKE = {
            new Band(-0.41, 0x000000, 0),
            new Band(-0.18, 0x8531F6, 0.16F),
            new Band(-0.08, 0x5A14BC, 0.61F),
            new Band(-0.035, 0xC0ACFF, 0.88F),
            new Band(0, 0xFFFFFF, 1),
            new Band(0.055, 0xF5F1FF, 1),
            new Band(0.12, 0xB28BFF, 0.89F),
            new Band(0.26, 0x7735DD, 0.67F),
            new Band(0.52, 0x401184, 0.32F),
            new Band(0.86, 0x280854, 0.07F),
            new Band(1, 0x000000, 0)
    };

    @Override public void draw(BufferBuilder buffer, Vec3 camera, float age) {
        Vec3 origin = center.subtract(camera);
        double head = Math.min(1, (age + 0.12) / sweep);
        double decay = Mth.clamp((age - sweep) / (lifetime - sweep), 0, 1);
        float fade = (float) (1 - Mth.smoothstep(decay));
        int segments = (int) Math.ceil(head * (moon ? 128 : 48));
        Edge previous = edge(origin, 0, head, decay, fade);
        for (int i = 1; i <= segments; i++) {
            Edge next = edge(origin, head * i / segments, head, decay, fade);
            for (int j = 1; j < wake.length; j++) {
                Band a = wake[j - 1], b = wake[j];
                vertex(buffer, previous.at(a.offset), a, previous.light);
                vertex(buffer, next.at(a.offset), a, next.light);
                vertex(buffer, next.at(b.offset), b, next.light);
                vertex(buffer, previous.at(b.offset), b, previous.light);
            }
            previous = next;
        }
        float flash = moon ? (float) Mth.smoothstep(Math.min(1, (1 - head) * 8))
                : (float) Math.max(0, 1 - decay * 4);
        if (flash > 0) {
            Vec3 tip = previous.point;
            Vec3 normal = tip.normalize();
            Vec3 across = normal.cross(UP).normalize();
            BladeEffects.flare(buffer, tip, across, UP, 0.31 * visualScale, 0.046 * visualScale, flash);
            BladeEffects.flare(buffer, tip, UP, across, 0.21 * visualScale, 0.028 * visualScale, flash);
        }
        shards(buffer, origin, age);
    }

    private Edge edge(Vec3 origin, double u, double head, double decay, float fade) {
        double taper = Math.sqrt(Math.max(0, Math.sin(Math.PI * u)));
        double thickness = 1 - 0.72 * decay;
        if (!moon) {
            Vec3 point = origin.add(cut.offset(u));
            double tip = Math.sqrt(Mth.clamp((head - u) * 7, 0, 1));
            return new Edge(point, cutInward, 0.34 * visualScale * taper * thickness * tip, fade * (float) Math.min(1, taper * 2));
        }
        double angle = u * Math.PI * 2 - 1.16;
        Vec3 radial = moonFrame.forward().scale(Math.cos(angle)).add(moonFrame.right().scale(Math.sin(angle)));
        double behind = head - u;
        // Let the moving tip fade into the existing trail instead of relighting the ring.
        double trail = (1 - Mth.smoothstep(Mth.clamp(behind * 1.6, 0, 1)))
                * Mth.smoothstep(Math.min(1, (1 - head) * 5));
        double brightness = 0.65 + 0.35 * trail;
        double width = 0.62 + 0.38 * trail;
        // Open gaps between the fading pieces as the crystals scatter.
        double breakup = Mth.clamp((decay - 0.32) * 2.2, 0, 1);
        double fracture = 0.5 + 0.5 * Math.cos(17 * angle + phase + Math.sin(9 * angle));
        brightness *= 1 - breakup * Math.min(1, fracture * 1.9);
        Vec3 point = origin.add(radial.scale(radius * (1 + 0.07 * decay * decay + 0.017 * breakup * fracture)));
        return new Edge(point, radial.scale(-1).add(moonFrame.up().scale(-0.21)),
                Math.min(0.68 * visualScale, radius * 0.23) * thickness * width, fade * (float) brightness);
    }

    private static void vertex(BufferBuilder buffer, Vec3 point, Band band, float light) {
        float a = band.alpha * light;
        float brightness = Math.min(light, a * 1.23F);
        Color color = band.color;
        buffer.vertex(point.x, point.y, point.z).color(color.red * brightness, color.green * brightness,
                color.blue * brightness, a).endVertex();
    }

    private void shards(BufferBuilder buffer, Vec3 origin, double age) {
        int count = moon ? 44 : 13;
        for (int i = 0; i < count; i++) {
            double seed = i * 2.39996 + phase;
            double u = (i + 0.5 + 0.39 * Math.sin(seed * 4)) / count;
            double time = (age - u * sweep) / (lifetime - u * sweep);
            if (time <= 0 || time >= 1) continue;
            Edge base = edge(origin, u, 1, 0, 1);
            double height = (0.18 + 0.39 * Math.sin(seed * 3)) * time - 0.18 * time * time;
            Vec3 p = base.point.add(base.inward.scale((moon ? -0.52 : 0.32) * visualScale * time * (1 + Math.cos(seed))))
                    .add((moon ? moonFrame.up() : UP).scale(height * visualScale));
            Vec3 horizontal = p.cross(UP).normalize();
            double spin = seed + time * 3;
            double size = (moon ? 0.048 : 0.024) * visualScale * (1 + 0.5 * Math.sin(seed)) * Math.sin(time * Math.PI);
            Vec3 longAxis = UP.scale(Math.cos(spin)).add(horizontal.scale(Math.sin(spin))).scale(size);
            Vec3 shortAxis = longAxis.cross(p.normalize()).scale(0.33);
            float light = (float) Math.sin(time * Math.PI);
            crystal(buffer, p.add(longAxis), light, crystalLight);
            crystal(buffer, p.add(shortAxis), light, crystalDark);
            crystal(buffer, p.subtract(longAxis), light, crystalDark);
            crystal(buffer, p.subtract(shortAxis), light, crystalLight);
        }
    }

    private static void crystal(BufferBuilder buffer, Vec3 p, float light, Color color) {
        buffer.vertex(p.x, p.y, p.z).color(color.red * light, color.green * light, color.blue * light, light).endVertex();
    }
}
