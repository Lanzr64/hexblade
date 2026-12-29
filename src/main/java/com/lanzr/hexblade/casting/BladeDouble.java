package com.lanzr.hexblade.casting;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Shared by the server's damage queries and the client projection. Local axes are right, up, forward. */
public record BladeDouble(int index, Vec3 offset, int delay, long start, long end, int tint,
                          BladePath path) {
    public static final int COUNT = 5;
    public static final int RANGE = 16;
    public static final int MAX_DELAY = 50;
    public static final int MAX_SECONDS = 15;

    public BladeDouble(int index, Vec3 offset, int delay, long start, long end, int tint) {
        this(index, offset, delay, start, end, tint, null);
    }

    public BladeDouble {
        if (index < 0 || index >= COUNT || delay < 0 || delay > MAX_DELAY || end <= start
                || end - start > MAX_SECONDS * 20 || !(offset.lengthSqr() <= RANGE * RANGE)) {
            throw new IllegalArgumentException("Invalid blade double");
        }
    }

    public Vec3 displacement(float yaw) {
        return new Vec3(-offset.x, offset.y, offset.z).yRot(-yaw * Mth.DEG_TO_RAD);
    }

    public Vec3 position(Vec3 feet, float yaw) {
        Vec3 base = path == null ? feet : path.rotate(feet).add(path.translation());
        return base.add(displacement(yaw));
    }
}
