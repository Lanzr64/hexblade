package com.lanzr.hexblade.casting;

import net.minecraft.world.phys.Vec3;

/** Fixed world-space rotation and translation, shared by movement and hit detection. */
public record BladePath(float x, float y, float z, float w, Vec3 translation) {
    // When the directions agree, keep the ordinary formation and its smaller packet.
    static BladePath between(Vec3 look, Vec3 target) {
        Vec3 a = VectorMath.normalizeDirection(look);
        Vec3 b = VectorMath.normalizeDirection(target);
        Vec3 cross = a.cross(b);
        double sin = cross.length(), cos = a.dot(b);
        if (sin < 1e-10) {
            if (cos > 0) return null;
            // A half turn has no unique axis. Prefer upright for a horizontal look.
            Vec3 up = Math.abs(a.y) > .999 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            cross = up.subtract(a.scale(a.dot(up)));
        }
        Vec3 axis = VectorMath.normalizeDirection(cross);
        double half = Math.atan2(sin, cos) * .5;
        Vec3 q = axis.scale(Math.sin(half));
        return new BladePath((float) q.x, (float) q.y, (float) q.z, (float) Math.cos(half), Vec3.ZERO);
    }

    /** Rotate a displacement or a facing vector. Use the same rounded quaternion on both sides. */
    public Vec3 rotate(Vec3 v) {
        double scale = 2.0 / ((double) x * x + (double) y * y + (double) z * z + (double) w * w);
        double tx = (y * v.z - z * v.y) * scale;
        double ty = (z * v.x - x * v.z) * scale;
        double tz = (x * v.y - y * v.x) * scale;
        return new Vec3(v.x + w * tx + y * tz - z * ty, v.y + w * ty + z * tx - x * tz,
                v.z + w * tz + x * ty - y * tx);
    }

    BladePath anchored(Vec3 playerFeet) {
        return new BladePath(x, y, z, w, playerFeet.subtract(rotate(playerFeet)));
    }
}
