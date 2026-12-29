package com.lanzr.hexblade.client;

import com.lanzr.hexblade.items.KatanaCombat.Action;
import com.lanzr.hexblade.items.KatanaCombat;
import com.lanzr.hexblade.items.KatanaItem.CastMotion;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.SharedConstants;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class KatanaAnimationTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void firstPersonRetractionStartsDownAndLeftWithoutSwingingIntoTheCamera() {
        var hand = new Matrix4f().translation(0.535F, -0.49F, -0.75F)
                .rotateY((float) Math.toRadians(-80)).rotateZ((float) Math.toRadians(-20)).scale(0.68F);
        var rest = hand.transformPosition(0, 1.14F, 0, new Vector3f());
        for (int i = 1; i <= 120; i++) {
            var pose = new PythagoreanPose(i / 10F, -1, 0);
            var blade = pose.transform(hand, true, false).last().pose();
            var tip = blade.transformPosition(0, 1.14F, 0, new Vector3f());
            assertTrue(tip.z < rest.z);
            assertTrue(tip.x / -tip.z < rest.x / -rest.z);
            assertTrue(tip.y / -tip.z < rest.y / -rest.z);
            assertTrue(pose.opacity() > 0);
            assertTrue(blade.equals(pose.transform(hand, true, true).last().pose(), 1e-5F));
        }
    }

    @Test
    void retractionKeepsTheBladeRigidAndItsProjectedLengthStable() {
        for (float x : new float[]{0.535F, -0.535F}) {
            var hand = new Matrix4f().translation(x, -0.414F, -0.75F)
                    .rotateY((float) Math.toRadians(-80)).rotateZ((float) Math.toRadians(-20)).scale(0.68F);
            float initial = projectedBladeLength(hand);
            for (int i = 0; i <= 120; i++) {
                var pose = new PythagoreanPose(i / 10F, -1, 0);
                var blade = pose.transform(hand, true, false).last().pose();
                float ratio = projectedBladeLength(blade) / initial;
                assertTrue(ratio >= 0.90F && ratio <= 1.10F, "Projected length at " + i / 10F + " ticks: " + ratio);
                assertEquals(0.68F, blade.transformDirection(0, 1, 0, new Vector3f()).length(), 1e-5F);
                assertTrue(blade.equals(pose.transform(hand, true, true).last().pose(), 1e-5F));
            }
        }
    }

    private static float projectedBladeLength(Matrix4f pose) {
        // The FOV factor cancels when comparing projected lengths in the same view.
        var guard = pose.transformPosition(0, 0, 0, new Vector3f());
        var tip = pose.transformPosition(0, 1.14F, 0, new Vector3f());
        return (float) Math.hypot(tip.x / tip.z - guard.x / guard.z, tip.y / tip.z - guard.y / guard.z);
    }

    @Test
    void phantomSheathFadesInDuringRetractionAndFreezesGemsOnRelease() {
        var hand = new Matrix4f().translation(0.52F, -0.5F, -0.72F).rotateY(-1.57F).scale(0.68F);
        float previousOpacity = 0;
        for (int tick = 0; tick <= 125; tick++) {
            var pose = new PythagoreanPose(tick, -1, 0);
            assertEquals(Math.min(5, tick / 14), pose.gems());
            assertEquals(Math.min(5, tick / 14), new PythagoreanPose(3, tick, 0).gems());
            var blade = pose.transform(hand, true, false).last().pose();
            assertTrue(blade.equals(pose.transform(hand, true, true).last().pose(), 1e-5F));
            if (tick == 0) {
                assertTrue(blade.equals(hand, 1e-5F));
                assertEquals(0, pose.opacity());
            } else if (tick < 12) {
                assertTrue(pose.opacity() > previousOpacity && pose.opacity() < 1);
                if (tick <= 8) assertTrue(pose.opacity() < 0.5F);
                assertTrue(blade.m30() < hand.m30());
                assertFalse(pose.transform(hand, false, false).last().pose().equals(hand, 1e-5F));
            } else {
                assertEquals(1, pose.opacity());
                assertTrue(blade.m30() < 0 && blade.m31() < 0);
            }
            previousOpacity = pose.opacity();
        }
        for (int ticks : new int[]{0, 5, 12, 100}) {
            var start = new PythagoreanPose(0, ticks, 0);
            var end = new PythagoreanPose(8, ticks, 0);
            assertEquals(0, end.opacity());
            for (boolean first : new boolean[]{true, false}) {
                var previous = new PythagoreanPose(ticks, -1, 0).transform(hand, first, false);
                assertTrue(start.transform(hand, first, false).last().pose().equals(previous.last().pose(), 1e-5F));
                assertTrue(end.transform(hand, first, false).last().pose().equals(hand, 1e-5F));
                var low = new PythagoreanPose(2, 100, 0).transform(hand, first, false).last().pose();
                var high = new PythagoreanPose(4, 100, 0).transform(hand, first, false).last().pose();
                var travel = high.transformPosition(0, 1.14F, 0, new Vector3f())
                        .sub(low.transformPosition(0, 1.14F, 0, new Vector3f()));
                assertTrue(first ? travel.x > 0 && travel.y > 0 : travel.x < 0 && travel.y < 0);
            }
        }
    }

    @Test
    void sheathedCastLiftsTheWholeBeltAssemblyAndReturnsToRest() {
        for (boolean firstPerson : new boolean[]{true, false}) {
            for (float side : new float[]{-1, 1}) {
                for (int i = 0; i <= 80; i++) {
                    float age = i / 10F;
                    var cast = new KatanaCastPose(InteractionHand.MAIN_HAND, CastMotion.SHEATHED, age, 0, 0);
                    assertTrue(cast.onBelt());
                    var belt = new PoseStack();
                    cast.liftBelt(belt, side, firstPerson);
                    if (i == 0 || i == 80) assertTrue(belt.last().pose().equals(new Matrix4f(), 1e-5F));
                    if (i == 25) {
                        assertTrue(belt.last().pose().m32() < -0.1F);
                        assertTrue(belt.last().pose().m31() * (firstPerson ? 1 : -1) > 0.1F);
                    }
                }
            }
        }
    }

    @Test
    void curseboundCastPresentsTheSealedCaseInHandAndReturnsToRest() {
        for (var hand : InteractionHand.values()) {
            var cast = new KatanaCastPose(hand, CastMotion.BOUND, 4, 0, 0);
            assertTrue(cast.scabbardCast());
            assertFalse(cast.onBelt());
            assertFalse(new KatanaCastPose(hand, CastMotion.DRAWN, 4, 0, 0).scabbardCast());
        }
        for (boolean first : new boolean[]{true, false}) {
            for (float side : new float[]{-1, 1}) {
                float scale = first ? 0.68F : 0.85F;
                var base = new Matrix4f().translation(side * 0.53F, -0.42F, -0.75F)
                        .rotateY(-side * 0.78F).rotateZ(-side * 0.35F).scale(scale);
                var grip = base.transformPosition(0, -0.16F, 0, new Vector3f());
                for (int i = 0; i <= 80; i++) {
                    float age = i / 10F;
                    var pose = KatanaCastPose.boundPose(base, age, side, first).last().pose();
                    if (i == 0 || i == 80) assertTrue(pose.equals(base, 1e-5F));
                    var handle = pose.transformPosition(0, -0.16F, 0, new Vector3f());
                    if (!first) assertTrue(grip.equals(handle, 1e-5F));
                    var axis = pose.transformDirection(0, 1, 0, new Vector3f());
                    assertEquals(scale, axis.length(), 1e-5F);
                    if (KatanaCastPose.ringLight(age) == 1) {
                        float up = first ? 1 : -1;
                        assertTrue(axis.y * up > 0 && axis.x * side * up < 0 && axis.z < 0);
                        var face = pose.transformDirection(0, 0, 1, new Vector3f()).normalize();
                        assertTrue(Math.abs(face.z) > 0.6F);
                        if (first) {
                            var heel = pose.transformPosition(-0.05449F, 1.1725F, 0, new Vector3f());
                            assertTrue(handle.x * side > 0 && heel.x * side < 0 && heel.z < -1);
                        }
                    }
                }
            }
        }
    }

    @Test
    void curseboundSmashTravelsFromUpperLeftToLowerRightAndStopsBeforeRecovery() {
        assertTrue(CastMotion.BOUND_STRIKE.matches(CastMotion.BOUND));
        assertFalse(CastMotion.BOUND_STRIKE.matches(null));
        assertFalse(CastMotion.BOUND_STRIKE.matches(CastMotion.DRAWN));
        assertFalse(CastMotion.BOUND_STRIKE.matches(CastMotion.SHEATHED));
        assertFalse(CastMotion.BOUND_STRIKE.matches(CastMotion.PYTHAGOREAN));
        assertEquals(8, KatanaCastPose.duration(CastMotion.BOUND));
        assertEquals(8, KatanaCastPose.duration(CastMotion.BOUND_STRIKE));
        assertEquals(5, KatanaCastPose.strikeRecovery(CastMotion.BOUND_STRIKE));
        for (boolean first : new boolean[]{true, false}) {
            for (float side : new float[]{-1, 1}) {
                var camera = new Matrix4f().translation(side * .630625F, -.518125F, -.721875F)
                        .rotateY(-Mth.HALF_PI).rotateZ(-.35F).scale(.68F);
                var arm = new ModelPart(List.of(), Map.of());
                var previous = new Vector3f();
                float sign = first ? 1 : -1;
                var gripAtTop = new Vector3f();
                var raised = new Vector3f();
                var impact = new Vector3f();
                for (int i = 0; i <= 160; i++) {
                    var strike = new KatanaCastPose(InteractionHand.MAIN_HAND, CastMotion.BOUND_STRIKE,
                            i / 20F, 0, 0);
                    assertFalse(strike.scabbardCast());
                    // In third person the wrist supplies the first part of the drop, before the case rotates.
                    arm.setRotation(-.31416F, 0, .1F * side);
                    strike.smashArm(arm, side);
                    var base = first ? camera : new Matrix4f().translation(-5 * side / 16, .125F, 0)
                            .rotateZYX(arm.zRot, arm.yRot, arm.xRot).rotateX(-Mth.HALF_PI).rotateY(Mth.PI)
                            .translate(side / 16, .125F, -.625F).translate(0, -.28F / 16, 1.26F / 16)
                            .rotateY(-Mth.HALF_PI).rotateZ(.17453F).scale(.85F);
                    var pose = strike.strikePose(base, strike.sweepTime(), side, first).last().pose();
                    if (i == 0 || i == 160) assertTrue(pose.equals(base, 1e-5F));
                    var tip = pose.transformPosition(-.05449F, 1.1725F, 0, new Vector3f());
                    var grip = pose.transformPosition(0, -.16F, 0, new Vector3f());
                    if (first) {
                        assertTrue(tip.z < -.45F, "The heel swung toward the camera");
                        assertTrue(Math.abs(tip.x / tip.z) < 1.35F, "The heel swung beyond the resting pose");
                        if (i >= 41 && i <= 85) {
                            assertTrue(Math.hypot(tip.x / tip.z - grip.x / grip.z, tip.y / tip.z - grip.y / grip.z)
                                    > .22, "The case pointed straight at the camera");
                        }
                        if (i == 41) {
                            assertTrue(tip.x / -tip.z < -1.18F && tip.y / -tip.z > .62F);
                            assertTrue(grip.x / -grip.z < -.5F && grip.y / -grip.z > .18F);
                        }
                        if (i > 41 && i <= 85) {
                            assertTrue(tip.x / -tip.z > previous.x / -previous.z);
                            assertTrue(tip.y / -tip.z < previous.y / -previous.z);
                        }
                        if (i == 85) {
                            // Follow through beyond the lower-right corner at 70 degrees, 16:9.
                            assertTrue(tip.x / -tip.z > 1.25F && tip.y / -tip.z < -.70F);
                            assertTrue(grip.x / -grip.z > .65F && grip.y / -grip.z < -.40F);
                        }
                    }
                    if (i == 31) {
                        gripAtTop.set(grip);
                        raised.set(tip);
                    }
                    if (i == 41) {
                        assertTrue(tip.x * sign < 0 && tip.y * sign > 0);
                        if (first) {
                            assertEquals(gripAtTop.x, grip.x, 1e-5F);
                            assertTrue(grip.y > gripAtTop.y && grip.z > gripAtTop.z);
                        } else {
                            assertTrue(grip.equals(gripAtTop, 1e-5F));
                            assertTrue(raised.distance(tip) > .12F, "The heel should follow the hand");
                        }
                    }
                    if (i > 41 && i <= 85) {
                        assertTrue((tip.x - previous.x) * sign > 0);
                        assertTrue((tip.y - previous.y) * sign < 0);
                    }
                    if (i == 85) {
                        assertTrue(tip.x * sign > 0 && tip.y * sign < 0);
                        impact.set(tip);
                    }
                    if (i > 85 && i <= 94) assertTrue(tip.equals(impact, 1e-5F));
                    if (i == 111) assertTrue((tip.y - impact.y) * sign > 0, "Missing rebound");
                    previous.set(tip);
                }
            }
        }
    }

    @Test
    void pythagoreanStrikeCutsFromUpperRightToLowerLeftWithTheEdgeLeading() {
        var motion = CastMotion.PYTHAGOREAN_STRIKE;
        assertTrue(motion.isStrike());
        assertTrue(motion.matches(CastMotion.PYTHAGOREAN));
        assertFalse(motion.matches(CastMotion.DRAWN));
        assertFalse(CastMotion.PYTHAGOREAN.isStrike());
        assertEquals(6, KatanaCastPose.duration(motion));
        for (float side : new float[]{-1, 1}) {
            var camera = new Matrix4f().translation(side * .535F, -.41375F, -.75125F)
                    .rotateY(-80 * Mth.DEG_TO_RAD).rotateZ(-20 * Mth.DEG_TO_RAD).scale(.68F);
            var arm = new ModelPart(List.of(), Map.of());
            for (boolean first : new boolean[]{true, false}) {
                var previous = new Vector3f();
                for (int i = 0; i <= 120; i++) {
                    var strike = new KatanaCastPose(InteractionHand.MAIN_HAND, motion, i / 20F, 0, 0);
                    arm.setRotation(-.31416F, 0, .1F * side);
                    strike.diagonalArm(arm, side);
                    var base = first ? camera : new Matrix4f().translation(-5 * side / 16, .125F, 0)
                            .rotateZYX(arm.zRot, arm.yRot, arm.xRot).rotateX(-Mth.HALF_PI).rotateY(Mth.PI)
                            .translate(side / 16, .125F, -.625F).translate(0, -.28F / 16, 1.26F / 16)
                            .rotateY(-Mth.HALF_PI).rotateZ(.17453F).scale(.85F);
                    float time = strike.sweepTime();
                    var pose = strike.strikePose(base, time, side, first).last().pose();
                    if (i == 0 || i == 120) assertTrue(pose.equals(base, 1e-5F));
                    if (time < KatanaCastPose.SWEEP_START || time > KatanaCastPose.SWEEP_END) continue;
                    var tip = pose.transformPosition(0, 1.14F, 0, new Vector3f());
                    if (first) {
                        var grip = pose.transformPosition(0, -.16F, 0, new Vector3f());
                        assertTrue(Math.hypot(tip.x / tip.z - grip.x / grip.z, tip.y / tip.z - grip.y / grip.z) > .22);
                        if (i == 23) assertTrue(tip.x / -tip.z > 1.24F && tip.y / -tip.z > .7F);
                        if (i == 75) assertTrue(tip.x / -tip.z < -1.24F && tip.y / -tip.z < -.7F);
                    }
                    if (i > 23) {
                        var delta = new Vector3f(tip).sub(previous).normalize();
                        // Player model X and Y are reversed relative to the camera.
                        assertTrue(first ? delta.x < 0 && delta.y < 0 : delta.x > 0 && delta.y > 0);
                        var edge = pose.transformDirection(-1, 0, 0, new Vector3f()).normalize();
                        assertTrue(edge.dot(delta) > .9F, "The flat of the blade led the cut at " + i);
                    }
                    previous.set(tip);
                }
            }
        }
    }

    @Test
    void drawnQuartzStrikeSweepsOnceAcrossTheTargetBeforeRecovery() {
        assertTrue(CastMotion.DRAWN_STRIKE.matches(CastMotion.DRAWN));
        assertFalse(CastMotion.DRAWN_STRIKE.matches(CastMotion.BOUND));
        assertFalse(CastMotion.DRAWN_STRIKE.matches(CastMotion.SHEATHED));
        assertEquals(6, KatanaCastPose.duration(CastMotion.DRAWN_STRIKE));
        for (boolean first : new boolean[]{true, false}) {
            for (float side : new float[]{-1, 1}) {
                var base = new Matrix4f().translation(side * .63F, -.52F, -.72F)
                        .rotateY(-1.57F).rotateZ(-.35F).scale(first ? .68F : .85F);
                float lastX = Float.NEGATIVE_INFINITY;
                for (int i = 0; i <= 120; i++) {
                    var strike = new KatanaCastPose(InteractionHand.MAIN_HAND, CastMotion.DRAWN_STRIKE,
                            i / 20F, 0, 0);
                    assertFalse(strike.onBelt());
                    assertFalse(strike.scabbardCast());
                    float time = strike.sweepTime();
                    var pose = strike.strikePose(base, time, side, first).last().pose();
                    if (i == 0 || i == 120) assertTrue(pose.equals(base, 1e-5F));
                    if (time < KatanaCastPose.SWEEP_START || time > KatanaCastPose.SWEEP_END) continue;
                    assertTrue(strike.age() < KatanaCastPose.strikeRecovery(strike.motion()));
                    var tip = pose.transformPosition(0, 1.14F, 0, new Vector3f());
                    assertEquals(0, pose.transformDirection(0, 1, 0, new Vector3f()).y, 1e-5F);
                    float x = first ? tip.x : -tip.x;
                    if (lastX == Float.NEGATIVE_INFINITY) assertTrue(x < 0);
                    assertTrue(x > lastX);
                    lastX = x;
                }
                assertTrue(lastX > 0);
            }
        }
    }

    @Test
    void firstPersonQuartzSweepsCarryTheHiltAcrossTheScreenAndTheTipPastBothEdges() {
        // Project into the hand camera at 70 degrees on a 16:9 screen.
        float halfWidth = (float) Math.tan(Math.toRadians(35)) * 16 / 9;
        for (var motion : new CastMotion[]{CastMotion.DRAWN_STRIKE, CastMotion.DRAWN}) {
            for (float side : new float[]{-1, 1}) {
                var base = new Matrix4f().translation(side * .630625F, -.518125F, -.721875F)
                        .rotateY(-Mth.HALF_PI).rotateZ(-20 * Mth.DEG_TO_RAD).scale(.68F);
                float previous = Float.NEGATIVE_INFINITY;
                for (int i = 0; i <= 70; i++) {
                    float time = KatanaCastPose.SWEEP_START + i / 20F;
                    float age = time * KatanaCastPose.duration(motion) / KatanaCastPose.DURATION;
                    var strike = new KatanaCastPose(InteractionHand.MAIN_HAND, motion, age, 0, 0);
                    var pose = strike.strikePose(base, strike.sweepTime(), side, true).last().pose();
                    var tip = pose.transformPosition(0, 1.14F, 0, new Vector3f());
                    float x = tip.x / -tip.z / halfWidth;
                    assertTrue(x > previous);
                    previous = x;
                    if (i == 0 || i == 70) {
                        float direction = i == 0 ? -1 : 1;
                        var grip = pose.transformPosition(0, -.16F, 0, new Vector3f());
                        assertTrue(direction * x > 1, "The tip should clear the screen edge");
                        assertTrue(direction * grip.x / -grip.z > halfWidth * .65F, "The hilt stayed near the center");
                    }
                }
            }
        }
    }

    @Test
    void scabbardCrystalsLightOneAtATimeBeforeAnyRingAppears() {
        for (int lit = 0; lit <= 3; lit++) {
            float age = 1 + lit;
            assertEquals(0, KatanaCastPose.ringLight(age));
            for (int i = 0; i < 3; i++) {
                assertEquals(i < lit ? 1 : 0, KatanaCastPose.crystalLight(age, i));
            }
        }
    }

    @Test
    void endRingAppearsAfterAllCrystalsLightAndFadesWithThem() {
        assertEquals(1, KatanaCastPose.ringLight(5));
        assertEquals(0, KatanaCastPose.ringLight(6.5F));
        for (int i = 0; i < 3; i++) {
            assertEquals(1, KatanaCastPose.crystalLight(5, i));
            assertEquals(KatanaCastPose.ringLight(6), KatanaCastPose.crystalLight(6, i));
            assertEquals(0, KatanaCastPose.crystalLight(6.5F, i));
        }
    }

    @Test
    void sweepKeepsTheWideFacesFlatAndCutsWithTheEdgeInBothViews() {
        for (boolean firstPerson : new boolean[]{true, false}) {
            for (float side : new float[]{-1, 1}) {
                var base = new Matrix4f().translation(side * 0.35F, -0.5F, -0.7F)
                        .rotateX(0.14F).rotateY(-1.57F).rotateZ(-0.3F).scale(firstPerson ? 0.68F : 0.85F);
                float lastAngle = 0;
                float lastStep = 0;
                Vector3f lastTip = null;
                for (int i = 0; i <= 35; i++) {
                    float time = KatanaCastPose.SWEEP_START + i / 10F;
                    var pose = KatanaCastPose.sweepPose(base, time, side, firstPerson).last().pose();
                    var blade = pose.transformDirection(0, 1, 0, new Vector3f()).normalize();
                    var face = pose.transformDirection(0, 0, 1, new Vector3f()).normalize();
                    var cuttingEdge = pose.transformDirection(-1, 0, 0, new Vector3f()).normalize();
                    var tip = pose.transformPosition(0, 1.14F, 0, new Vector3f());
                    float angle = (float) Math.atan2(firstPerson ? blade.x : -blade.x, -blade.z);
                    assertEquals(0, blade.y, 1e-5F);
                    assertEquals(1, Math.abs(face.y), 1e-5F);
                    if (lastTip == null) {
                        assertTrue(angle < -1);
                    } else {
                        var movement = new Vector3f(tip).sub(lastTip).normalize();
                        assertTrue(cuttingEdge.dot(movement) > 0.99F);
                        assertTrue(angle - lastAngle > lastStep);
                        lastStep = angle - lastAngle;
                    }
                    lastTip = tip;
                    lastAngle = angle;
                }
                assertTrue(lastAngle > 1);
                for (float time : new float[]{0, KatanaCastPose.DURATION}) {
                    var pose = KatanaCastPose.sweepPose(base, time, side, firstPerson);
                    assertTrue(pose.last().pose().equals(base, 1e-5F));
                }
            }
        }
    }

    @Test
    void drawSoulTriggerMatchesTheBladeClearancePoseBeforeAnimationEnds() {
        var animation = new KatanaClient.Animation(Action.DRAW, 100, 0);

        assertTrue(animation.withdrawal(104, 0) < KatanaCombat.BLADE_CLEARANCE);
        assertFalse(Action.DRAW.reachesDrawTrigger(4));
        assertTrue(animation.withdrawal(105, 0) >= KatanaCombat.BLADE_CLEARANCE);
        assertTrue(Action.DRAW.reachesDrawTrigger(5));
        assertFalse(animation.hasSettled(105, true));
        assertFalse(Action.IDLE.reachesDrawTrigger(100));
        assertFalse(Action.DRAW.reachesSheatheTrigger(100));
    }

    @Test
    void sheatheSoulStillWaitsForTheBladeToBeFullySheathed() {
        var animation = new KatanaClient.Animation(Action.SHEATHE, 100, 0);

        assertTrue(animation.withdrawal(109, 0) > 0);
        assertFalse(Action.SHEATHE.reachesSheatheTrigger(9));
        assertEquals(0.0F, animation.withdrawal(110, 0));
        assertTrue(Action.SHEATHE.reachesSheatheTrigger(10));
        assertFalse(Action.SHEATHE.reachesDrawTrigger(100));
    }

    @Test
    void quickDrawReversesAtClearanceAndLocksUntilFullySheathed() {
        var action = Action.QUICK_DRAW;
        var animation = new KatanaClient.Animation(action, 100, 0);
        assertEquals(0, animation.withdrawal(100, 0));
        assertEquals(KatanaCombat.BLADE_CLEARANCE, animation.withdrawal(105, 0));
        for (int i = 0; i < 100; i++) {
            float distance = animation.withdrawal(100 + i / 10, i % 10 / 10f);
            assertTrue(distance >= 0 && distance <= KatanaCombat.BLADE_CLEARANCE);
            assertEquals(distance, action.withdrawal(10 - i / 10f), 0.00001f);
            assertFalse(animation.hasSettled(100 + i / 10, false));
            assertEquals(i >= 50, action.reachesDrawTrigger(i / 10));
            assertFalse(action.reachesSheatheTrigger(i / 10));
        }
        assertTrue(action.reachesSheatheTrigger(10));
        assertTrue(animation.hasSettled(110, false));
        assertEquals(0, animation.withdrawal(110, 0.5F));
    }

    @Test
    void drawHoldsTheHandPoseUntilTheDrawnStackArrives() {
        var animation = new KatanaClient.Animation(Action.DRAW, 100, 0);

        assertFalse(animation.hasSettled(104, true));
        assertTrue(animation.withdrawal(104, 0) < 1);
        assertFalse(animation.hasSettled(110, false));
        assertEquals(1.0F, animation.withdrawal(110, 0.5F));
        assertTrue(animation.hasSettled(111, true));
    }

    @Test
    void sheatheHoldsTheBeltPoseUntilTheSheathedStackArrives() {
        var animation = new KatanaClient.Animation(Action.SHEATHE, 100, 0);

        assertFalse(animation.hasSettled(105, false));
        assertTrue(animation.withdrawal(105, 0) > 0);
        assertFalse(animation.hasSettled(112, true));
        assertEquals(0.0F, animation.withdrawal(112, 0.5F));
        assertTrue(animation.hasSettled(113, false));
    }
}
