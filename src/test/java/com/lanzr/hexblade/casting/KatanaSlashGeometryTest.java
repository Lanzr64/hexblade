package com.lanzr.hexblade.casting;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class KatanaSlashGeometryTest {
    @Test void fullMoonScaleUsesMagnitudeAndEnforcesItsRange() {
        assertEquals(0.1, KatanaSlashGeometry.moonScale(new Vec3(0, 0.1, 0)));
        assertEquals(0.5, KatanaSlashGeometry.moonScale(new Vec3(0.3, 0.4, 0)));
        assertEquals(2, KatanaSlashGeometry.moonScale(new Vec3(0, -2, 0)));
        for (Vec3 invalid : List.of(Vec3.ZERO, new Vec3(0, 0.0999, 0), new Vec3(2.0001, 0, 0),
                new Vec3(Double.NaN, 0, 0), new Vec3(0, Double.POSITIVE_INFINITY, 0))) {
            assertThrows(IllegalArgumentException.class, () -> KatanaSlashGeometry.moonScale(invalid));
        }
    }

    @Test void fullMoonRotatesItsDiscAndThicknessAlongTheNormal() {
        Vec3 center = new Vec3(10, 5, -10);
        for (Vec3 normal : List.of(new Vec3(0, 1, 0), new Vec3(0, 0, 1),
                new Vec3(1, 1, 1), new Vec3(0, -100, 0))) {
            var volume = new KatanaSlashGeometry.MoonVolume(normal);
            var frame = KatanaSlashGeometry.moonFrame(normal);
            assertEquals(0, frame.right().dot(volume.normal()), 1.0e-12);
            assertEquals(0, frame.forward().dot(volume.normal()), 1.0e-12);
            assertTrue(volume.intersects(center, 3,
                    box(center.add(frame.forward().scale(2.9)).add(volume.normal().scale(0.65)))));
            assertTrue(volume.intersects(center, 3,
                    box(center.add(frame.right().scale(1.5)))));
            assertFalse(volume.intersects(center, 3,
                    box(center.add(volume.normal().scale(0.9)))));
            assertFalse(volume.intersects(center, 3,
                    box(center.subtract(volume.normal().scale(0.9)))));
            assertFalse(volume.intersects(center, 3,
                    box(center.add(frame.forward().add(frame.right()).scale(2.8)))));
            assertFalse(volume.intersects(center, 3,
                    box(center.add(frame.forward().scale(3.2)))));
        }
    }

    @Test void fullMoonFillsTheCircleWithOneAndAHalfBlocksOfThickness() {
        Vec3 center = new Vec3(10, 5, -10);
        assertEquals(1.5, KatanaSlashGeometry.fullMoonBounds(center, 3).getYsize());
        assertTrue(KatanaSlashGeometry.intersectsFullMoon(center, 3, box(center)));
        assertTrue(KatanaSlashGeometry.intersectsFullMoon(center, 3,
                box(center.add(2.99, 0.72, 0))));
        assertTrue(KatanaSlashGeometry.intersectsFullMoon(center, 3,
                box(center.add(0, -0.74, 0))));
        assertFalse(KatanaSlashGeometry.intersectsFullMoon(center, 3,
                box(center.add(0, 0.8, 0))));
        assertFalse(KatanaSlashGeometry.intersectsFullMoon(center, 3,
                box(center.add(0, -0.8, 0))));
        assertFalse(KatanaSlashGeometry.intersectsFullMoon(center, 3,
                box(center.add(2.8, 0, 2.8))));
        assertFalse(KatanaSlashGeometry.intersectsFullMoon(center, 3,
                box(center.add(3.1, 0, 0))));
        assertTrue(KatanaSlashGeometry.intersectsFullMoon(center, 3,
                new AABB(12.9, 4, -10.2, 13.5, 6, -9.8)));
        assertFalse(KatanaSlashGeometry.intersectsFullMoon(center, 0, box(center)));
    }

    @Test void cleaveCostsUseClampedReachOnlyAndMoonScalesQuadratically() {
        Vec3 swing = new Vec3(3, 4, 0);
        for (double reach : new double[]{0.2, 1, 2, 2.5, 4, 8, 12, 1.0e300}) {
            Vec3 a = KatanaSlashGeometry.limit(new Vec3(0, 0, -reach), KatanaSlashGeometry.MAX_EXTENSION);
            assertEquals(Math.min(reach, 8), a.length(), 1e-12);
            assertEquals(Math.round(Math.min(4, Math.max(1, reach / 2)) * 10000),
                    KatanaTechnique.cleaveCost(new KatanaSlashGeometry.Cleave(a, swing)));
        }
        assertEquals(7500, KatanaTechnique.moonCost(0.5));
        assertEquals(30000, KatanaTechnique.moonCost(1));
        assertEquals(120000, KatanaTechnique.moonCost(2));
    }

    @Test void capsKeepDirectionEvenAtExtremeMagnitudes() {
        Vec3 b = KatanaSlashGeometry.limit(new Vec3(30, -40, 0), KatanaSlashGeometry.MAX_SWING);
        assertEquals(0, b.distanceTo(new Vec3(3, -4, 0)), 1e-12);
        double n = Double.MAX_VALUE;
        Vec3 huge = KatanaSlashGeometry.limit(new Vec3(n, n, -n), 8);
        assertEquals(0, huge.distanceTo(new Vec3(1, 1, -1).normalize().scale(8)), 1e-12);
        for (var invalid : List.of(Vec3.ZERO, new Vec3(Double.NaN, 0, 0), new Vec3(1, Double.POSITIVE_INFINITY, 0))) {
            assertThrows(IllegalArgumentException.class, () -> KatanaSlashGeometry.limit(invalid, 5));
        }
    }

    @Test void crescentStartsNearPlayerAndReversesWhenSwingIsNegated() {
        var a = new Vec3(0, 0, -8);
        var b = new Vec3(1.85, 0.9, 0);
        var cut = new KatanaSlashGeometry.Cleave(a, b);
        var reverse = new KatanaSlashGeometry.Cleave(a, b.scale(-1));
        assertEquals(0, cut.offset(0).distanceTo(a.scale(0.1).subtract(b)), 1e-12);
        assertEquals(0, cut.offset(0.5).distanceTo(a), 1e-12);
        assertEquals(0, cut.offset(1).distanceTo(a.scale(0.1).add(b)), 1e-12);
        for (int i = 0; i <= 48; i++) {
            double u = i / 48.0;
            assertEquals(0, cut.offset(u).distanceTo(reverse.offset(1 - u)), 1e-12);
        }
    }

    @Test void arcFillsTheSweepButExcludesFarCornersAndTargetsBehind() {
        var cut = new KatanaSlashGeometry.Cleave(new Vec3(0, 0, -8), new Vec3(3, 0, 0));
        assertTrue(cut.intersects(Vec3.ZERO, box(new Vec3(0, 0.99, -4))));
        assertFalse(cut.intersects(Vec3.ZERO, box(new Vec3(0, 1.1, -4))));
        assertFalse(cut.intersects(Vec3.ZERO, box(new Vec3(0, 0, 0.1))));
        assertFalse(cut.intersects(Vec3.ZERO, box(new Vec3(0, 0, -8.1))));
        assertFalse(cut.intersects(Vec3.ZERO, box(new Vec3(3.1, 0, -0.5))));
        assertTrue(cut.intersects(Vec3.ZERO, box(new Vec3(1.5, 0, -6.2))));
        assertFalse(cut.intersects(Vec3.ZERO, box(new Vec3(1.5, 0, -6.4))));
        assertTrue(cut.intersects(Vec3.ZERO, new AABB(-5, -2, -9, 5, 2, -7.99)));
        var vertical = new KatanaSlashGeometry.Cleave(new Vec3(0, 0, -8), new Vec3(0, -3, 0));
        assertTrue(vertical.intersects(Vec3.ZERO, box(new Vec3(0, 2, -3))));
        assertFalse(vertical.intersects(Vec3.ZERO, box(new Vec3(2, 0, -3))));
    }

    @Test void volumeIncludesVisibleTrailAcrossArbitraryOrientations() {
        Vec3 origin = new Vec3(123, 0.9, -99);
        for (Vec3 a : List.of(new Vec3(0, 0, -8), new Vec3(0, 4, 0), new Vec3(1, 1, 1),
                new Vec3(1.0e-8, 1, 0), new Vec3(2, -4, 6))) {
            for (Vec3 b : List.of(new Vec3(0, 3, 0), new Vec3(1, -2, 1), new Vec3(3, 4, 0))) {
                var cut = new KatanaSlashGeometry.Cleave(a, b);
                for (int i = 0; i <= 48; i++) {
                    Vec3 point = origin.add(cut.offset(i / 48.0));
                    assertTrue(cut.bounds(origin).inflate(1.0e-7).contains(point));
                    assertTrue(cut.intersects(origin, box(point)), a + " " + b + " " + i);
                    assertTrue(cut.intersects(origin, box(point.add(cut.normal().scale(0.98)))));
                    assertFalse(cut.intersects(origin, box(point.add(cut.normal().scale(1.1)))));
                }
            }
        }
    }

    @Test void echoPreservesCurvePastTheInputLimitsAndUsesTheNewCenter() {
        var original = new KatanaSlashGeometry.Cleave(new Vec3(0, 0, -8), new Vec3(5, 0, 0));
        var echo = original.enlarged();
        Vec3 center = new Vec3(17, 3, 5);
        assertEquals(9.6, echo.extension().length(), 1e-10);
        assertEquals(6, echo.swing().length(), 1e-10);
        for (int i = 0; i <= 48; i++) {
            double u = i / 48.0;
            assertEquals(0, echo.offset(u).distanceTo(original.offset(u).scale(1.2)), 1e-10);
        }
        AABB target = box(center.add(0, 1.15, -9.45));
        assertTrue(echo.bounds(center).intersects(target));
        assertTrue(echo.intersects(center, target));
        assertFalse(echo.intersects(Vec3.ZERO, target));
        assertFalse(original.intersects(center, target));
        assertFalse(echo.intersects(center, box(center.add(0, 1.25, -5))));
        assertFalse(echo.intersects(center, box(center.add(0, 0, 1))));
    }

    @Test void echoScalesBothMoonRadiusAndThicknessAroundItsOriginalNormal() {
        var normal = new Vec3(1, 2, -3).normalize();
        var original = new KatanaSlashGeometry.MoonVolume(normal);
        var echo = original.enlarged();
        var center = new Vec3(6, 9, 2);
        Vec3 radial = KatanaSlashGeometry.moonFrame(normal).forward();
        var target = box(center.add(radial.scale(3.5)).add(normal.scale(.85)));
        assertEquals(0, normal.distanceTo(echo.normal()), 1e-10);
        assertFalse(original.intersects(center, 3, target));
        assertTrue(echo.intersects(center, 3.6, target));
        assertFalse(echo.intersects(center, 3.6, box(center.add(normal.scale(.96)))));
        assertFalse(echo.intersects(center, 3.6, box(center.add(radial.scale(3.7)))));
    }

    private static AABB box(Vec3 center) { return new AABB(center, center).inflate(0.02); }
}
