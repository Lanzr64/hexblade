package com.lanzr.hexblade.casting;

import net.minecraft.world.phys.Vec3;

public final class VectorMath {
    private VectorMath() {}

    public static Vec3 normalizeDirection(Vec3 direction) {
        // Scale first so squaring a very large or very small axis does not lose its direction.
        double scale = Math.max(Math.abs(direction.x), Math.max(Math.abs(direction.y), Math.abs(direction.z)));
        if (!Double.isFinite(scale) || scale == 0) throw new IllegalArgumentException("Invalid direction");
        Vec3 scaled = new Vec3(direction.x / scale, direction.y / scale, direction.z / scale);
        return scaled.scale(1 / scaled.length());
    }
}
