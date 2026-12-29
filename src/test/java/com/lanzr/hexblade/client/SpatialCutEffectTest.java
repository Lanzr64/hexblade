package com.lanzr.hexblade.client;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class SpatialCutEffectTest {
    private final Matrix4f projection = new Matrix4f().perspective((float) Math.PI / 2, 2, 0.05f, 256);
    private final float[] line = new float[SpatialCutEffect.STRIDE];

    @Test void simultaneousCutsKeepSeparatePigmentsIncludingBlack() {
        float[] colors = new float[9];
        SpatialCutEffect.writePigment(colors, 0, 0xFF8000);
        SpatialCutEffect.writePigment(colors, 1, 0x0000FF);
        SpatialCutEffect.writePigment(colors, 2, 0x000000);
        assertArrayEquals(new float[]{1, 128 / 255f, 0, 0, 0, 1, 0, 0, 0}, colors);
    }

    @Test void observersFadeFrom16To32BlocksFromTheClosestPointOnTheCut() {
        var a = new Vec3(-40, 0, 0);
        var b = new Vec3(40, 0, 0);
        assertEquals(1f, SpatialCutEffect.strength(Vec3.ZERO, a, b, false));
        assertEquals(1f, SpatialCutEffect.strength(new Vec3(0, 16, 0), a, b, false));
        assertEquals(0.5f, SpatialCutEffect.strength(new Vec3(0, 0, 24), a, b, false));
        assertEquals(0f, SpatialCutEffect.strength(new Vec3(0, 0, 32), a, b, false));
        assertEquals(0.5f, SpatialCutEffect.strength(new Vec3(-64, 0, 0), a, b, false));
        assertEquals(0f, SpatialCutEffect.strength(new Vec3(80, 0, 0), a, b, false));
        assertEquals(1f, SpatialCutEffect.strength(new Vec3(80, 0, 0), a, b, true));
    }

    @Test void previewCutsAreInFrontOfTheMinecraftCamera() {
        class TestCamera extends Camera {
            void aim(float yaw, float pitch) { setRotation(yaw, pitch); }
        }
        var camera = new TestCamera();
        for (float yaw : new float[]{0, 35, 90, 180, -127}) {
            for (float pitch : new float[]{0, 16, -60, 90, -90}) {
                camera.aim(yaw, pitch);
                var transform = SpatialCutEffect.worldProjection(projection, camera);
                Vec3 forward = new Vec3(camera.getLookVector()).scale(6);
                Vec3 left = new Vec3(camera.getLeftVector()).scale(3);
                Vec3 mid = forward.add(new Vec3(camera.getUpVector()).scale(1.5));
                assertTrue(SpatialCutEffect.project(transform, mid.add(left), mid.subtract(left), 2, line, 0),
                        "Visible cut rejected at yaw " + yaw + ", pitch " + pitch);
                assertArrayEquals(new float[]{0, 1, 0.125f, 0.5f, -0.25f, 1f/6, 1f/6}, line, 0.0001f);
                assertFalse(SpatialCutEffect.project(transform, left.subtract(forward), left.add(forward).scale(-1),
                        2, line, 0));
            }
        }
    }

    @Test void horizontalAndDiagonalCutsUseScreenHeightUnits() {
        assertTrue(project(new Vec3(-2, 1, -2), new Vec3(2, 1, -2)));
        assertArrayEquals(new float[]{0, 1, 0.25f, 1, -0.5f, 0.5f, 0.5f}, line, 0.0001f);
        assertTrue(project(new Vec3(-1, -1, -2), new Vec3(1, 1, -2)));
        assertEquals(-line[0], line[1], 0.0001f);
        assertEquals(0, line[2], 0.0001f);
    }

    @Test void allPreviewBladesSpanTheViewportAtDifferentDepths() {
        for (float aspect : new float[]{0.75f, 16f / 9, 21f / 9})
            for (int fov : new int[]{30, 70, 110}) checkCoverage(aspect, fov);
    }

    private void checkCoverage(float aspect, int fov) {
        var view = new Matrix4f().perspective((float) Math.toRadians(fov), aspect, 0.05f, 256);
        for (int i = 0; i < 40; i++) {
            var ends = previewBlade(i, new Vec3(0, 0, -1), new Vec3(1, 0, 0),
                    new Vec3(0, 1, 0), aspect, Math.tan(Math.toRadians(fov * 0.5)));
            assertTrue(SpatialCutEffect.project(view, ends[0], ends[1], aspect, line, 0));
            float edge = 0.5f * (aspect * Math.abs(line[1]) + Math.abs(line[0]));
            assertTrue(line[4] < -edge && line[4] + line[3] > edge);
            assertTrue(Math.abs(ends[0].z - ends[1].z) >= 4);
            assertEquals(-1 / ends[0].z, line[5], 0.0001);
            assertEquals(-1 / ends[1].z, line[6], 0.0001);
        }
    }

    @Test void movingCameraProducesMoreParallaxAtNearEnd() {
        var a = new Vec3(-1, 0, -2);
        var b = new Vec3(2, 0, -10);
        assertTrue(project(a, b));
        float start = line[4], end = start + line[3];
        assertTrue(project(a.add(-0.5, 0, 0), b.add(-0.5, 0, 0)));
        assertEquals(0.125f, start - line[4], 0.0001f);
        assertEquals(0.025f, end - (line[4] + line[3]), 0.0001f);
        assertFalse(project(new Vec3(6, 0, -2), new Vec3(7, 0, -2)));
    }

    @Test void clipsAtTheCameraAndSkipsInvisibleOrDegenerateCuts() {
        assertTrue(project(new Vec3(-1, 0, 1), new Vec3(1, 0, -2)));
        for (float value : line) assertTrue(Float.isFinite(value));
        assertFalse(project(new Vec3(-1, 0, 1), new Vec3(1, 0, 1)));
        assertFalse(project(new Vec3(-1, 4, -2), new Vec3(1, 4, -2)));
        assertFalse(project(new Vec3(0, 0, -1), new Vec3(0, 0, -2)));
    }

    // Pick two distinct camera rays and place each endpoint at its own depth, then leave it in world space.
    private static Vec3[] previewBlade(int i, Vec3 forward, Vec3 right, Vec3 up, double aspect, double halfHeight) {
        double angle = -0.12 + i * 1.94;
        double offset = halfHeight * Math.min(aspect, 1) * (i == 0 ? 0.17 : 0.65 * Math.sin(i * 4.12));
        Vec3 axis = right.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
        Vec3 ray = forward.add(up.scale(offset * Math.cos(angle))).subtract(right.scale(offset * Math.sin(angle)));
        double near = 2.2 + (i * 7 % 13) * 0.62;
        double far = near + 4.5 + (i * 5 % 7);
        // Project the viewport corners onto the cut axis and keep both tapered tips off screen.
        double span = 1.5 * halfHeight * (aspect * Math.abs(Math.cos(angle)) + Math.abs(Math.sin(angle)));
        return new Vec3[]{ray.subtract(axis.scale(span)).scale(i % 2 == 0 ? near : far),
                ray.add(axis.scale(span)).scale(i % 2 == 0 ? far : near)};
    }

    private boolean project(Vec3 a, Vec3 b) {
        return SpatialCutEffect.project(projection, a, b, 2, line, 0);
    }
}
