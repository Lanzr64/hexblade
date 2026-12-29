package com.lanzr.hexblade.casting;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import java.util.ArrayList;

import static com.lanzr.hexblade.casting.VectorMath.normalizeDirection;

/** Shared geometry for the strike volumes and visible trails. */
public final class KatanaSlashGeometry {
    public static final double ECHO_SCALE = 1.2;
    public static final double MAX_EXTENSION = 8;
    public static final double MAX_SWING = 5;
    private static final double CLEAVE_HALF_HEIGHT = 1;
    private static final double BOW = 0.9;
    public static final double FULL_MOON_HALF_HEIGHT = 0.75;

    private KatanaSlashGeometry() {}

    static Vec3 limit(Vec3 vector, double maximum) {
        double length = Math.hypot(Math.hypot(vector.x, vector.y), vector.z);
        if (length > 0 && length <= maximum) return vector;
        // Even a finite vector can have a length larger than Double.MAX_VALUE.
        return normalizeDirection(vector).scale(maximum);
    }

    public static final class Cleave {
        private final Vec3 extension;
        private final Vec3 swing;
        private final Vec3 normal;
        private final double halfHeight;

        public Cleave(Vec3 extension, Vec3 swing) {
            this(extension, swing, CLEAVE_HALF_HEIGHT);
        }

        private Cleave(Vec3 extension, Vec3 swing, double halfHeight) {
            this.halfHeight = halfHeight;
            this.extension = extension;
            this.swing = swing;
            Vec3 forward = normalizeDirection(extension);
            Vec3 cross = normalizeDirection(swing).cross(forward);
            normal = cross.lengthSqr() < 1.0e-24 ? frame(forward).up() : normalizeDirection(cross);
        }

        // Scale the resolved vectors, after the normal spell limits have been applied.
        Cleave enlarged() {
            return new Cleave(extension.scale(ECHO_SCALE), swing.scale(ECHO_SCALE), halfHeight * ECHO_SCALE);
        }

        public Vec3 extension() { return extension; }
        public Vec3 swing() { return swing; }
        public Vec3 normal() { return normal; }

        public Vec3 offset(double u) {
            double t = 2 * u - 1;
            return extension.scale(1 - BOW * t * t).add(swing.scale(t));
        }

        public AABB bounds(Vec3 center) {
            Vec3 half = normal.scale(halfHeight);
            return new AABB(center, center.add(extension)).inflate(
                    Math.abs(swing.x) + Math.abs(half.x), Math.abs(swing.y) + Math.abs(half.y),
                    Math.abs(swing.z) + Math.abs(half.z));
        }

        // At each t the filled cut is a rectangle from t*swing to the luminous edge,
        // extruded along the normal. Intersect the valid t ranges on all separating axes.
        public boolean intersects(Vec3 center, AABB box) {
            var range = new SweepRange(box.getCenter().subtract(center),
                    new Vec3(box.getXsize(), box.getYsize(), box.getZsize()).scale(0.5));
            if (!range.overlaps(normal) || !range.overlaps(extension.cross(normal))) return false;
            for (Vec3 axis : WORLD_AXES) {
                if (!range.overlaps(axis) || !range.overlaps(axis.cross(extension))
                        || !range.overlaps(axis.cross(normal))) return false;
            }
            return true;
        }

        private static final Vec3[] WORLD_AXES = {new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1)};

        private final class SweepRange {
            private final Vec3 delta;
            private final Vec3 half;
            private double low = -1, high = 1;

            SweepRange(Vec3 delta, Vec3 half) {
                this.delta = delta;
                this.half = half;
            }

            boolean overlaps(Vec3 axis) {
                double r = half.x * Math.abs(axis.x) + half.y * Math.abs(axis.y) + half.z * Math.abs(axis.z)
                        + halfHeight * Math.abs(normal.dot(axis));
                double d = delta.dot(axis), a = extension.dot(axis), b = swing.dot(axis);
                return clip(Math.max(0, a), b, d - r) && clip(Math.max(0, -a), -b, -d - r);
            }

            // a*(1 - BOW*t²) + b*t >= c. The allowed interval lies between the roots.
            private boolean clip(double a, double b, double c) {
                if (a == 0) {
                    if (b == 0) return c <= 0;
                    if (b > 0) low = Math.max(low, c / b);
                    else high = Math.min(high, c / b);
                } else {
                    double discriminant = b * b - 4 * BOW * a * (c - a);
                    if (discriminant < 0) return false;
                    // Use the product of the roots to avoid cancellation on nearly parallel axes.
                    double q = (b + Math.copySign(Math.sqrt(discriminant), b)) / 2;
                    double first = q / (BOW * a), second = q == 0 ? 0 : (c - a) / q;
                    low = Math.max(low, Math.min(first, second));
                    high = Math.min(high, Math.max(first, second));
                }
                return low <= high;
            }
        }
    }

    public static double moonScale(Vec3 normal) {
        double scale = Math.hypot(Math.hypot(normal.x, normal.y), normal.z);
        if (!Double.isFinite(scale) || scale < 0.1 || scale > 2)
            throw new IllegalArgumentException("Moon normal length must be between 0.1 and 2");
        return scale;
    }

    public static AABB fullMoonBounds(Vec3 center, double radius) {
        return new MoonVolume(new Vec3(0, 1, 0)).bounds(center, radius);
    }

    public static boolean intersectsFullMoon(Vec3 center, double radius, AABB box) {
        return new MoonVolume(new Vec3(0, 1, 0)).intersects(center, radius, box);
    }

    public static Frame moonFrame(Vec3 normal) {
        Frame basis = frame(normal);
        return new Frame(basis.right, basis.forward, basis.forward.cross(basis.right));
    }

    public record MoonVolume(Vec3 normal, double halfHeight) {
        public MoonVolume(Vec3 normal) {
            this(normal, FULL_MOON_HALF_HEIGHT);
        }

        MoonVolume enlarged() {
            return new MoonVolume(normal, halfHeight * ECHO_SCALE);
        }

        public MoonVolume {
            normal = normalizeDirection(normal);
        }

        private double extent(double component, double radius) {
            return radius * Math.sqrt(Math.max(0, 1 - component * component))
                    + halfHeight * Math.abs(component);
        }

        public AABB bounds(Vec3 center, double radius) {
            return new AABB(center, center).inflate(extent(normal.x, radius),
                    extent(normal.y, radius), extent(normal.z, radius));
        }

        /** Clip the box to the axial slab, then test its projection against the filled disc. */
        public boolean intersects(Vec3 center, double radius, AABB box) {
            if (radius <= 0 || !bounds(center, radius).intersects(box)) return false;
            Vec3 halfAxis = normal.scale(halfHeight);
            if (box.contains(center) || box.clip(center.subtract(halfAxis), center.add(halfAxis)).isPresent()) return true;

            Vec3[] corners = new Vec3[8];
            double[] axial = new double[8];
            var projected = new ArrayList<Vec3>();
            for (int i = 0; i < 8; i++) {
                Vec3 point = new Vec3((i & 1) == 0 ? box.minX : box.maxX,
                        (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ).subtract(center);
                corners[i] = point;
                axial[i] = point.dot(normal);
                if (Math.abs(axial[i]) <= halfHeight) projected.add(project(point));
            }
            for (int i = 0; i < 8; i++) {
                for (int bit : new int[]{1, 2, 4}) {
                    if ((i & bit) != 0) continue;
                    int j = i | bit;
                    double span = axial[j] - axial[i];
                    if (Math.abs(span) < 1.0e-14) continue;
                    for (int sign : new int[]{-1, 1}) {
                        double t = (sign * halfHeight - axial[i]) / span;
                        if (t >= 0 && t <= 1) projected.add(project(corners[i].lerp(corners[j], t)));
                    }
                }
            }
            double squaredRadius = radius * radius;
            // All pairs include the boundary edges of the projected convex polygon.
            // Its interior can contain the origin only when the axis segment hits the box (above).
            for (int i = 0; i < projected.size(); i++) {
                Vec3 a = projected.get(i);
                if (a.lengthSqr() <= squaredRadius) return true;
                for (int j = 0; j < i; j++) {
                    Vec3 edge = projected.get(j).subtract(a);
                    double length = edge.lengthSqr();
                    if (length == 0) continue;
                    double t = Math.max(0, Math.min(1, -a.dot(edge) / length));
                    if (a.add(edge.scale(t)).lengthSqr() <= squaredRadius) return true;
                }
            }
            return false;
        }

        private Vec3 project(Vec3 point) {
            return point.subtract(normal.scale(point.dot(normal)));
        }
    }

    public static Frame frame(Vec3 direction) {
        Vec3 forward = normalizeDirection(direction);
        Vec3 right = forward.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1.0e-12) right = forward.cross(new Vec3(0, 0, 1));
        right = right.normalize();
        return new Frame(right, right.cross(forward).normalize(), forward);
    }

    public record Frame(Vec3 right, Vec3 up, Vec3 forward) {}
}
