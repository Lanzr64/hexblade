package com.lanzr.hexblade.client;

import com.lanzr.hexblade.client.KatanaSlashEffect.Color;
import com.lanzr.hexblade.items.KatanaItem.CastMotion;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A cosmetic gesture, independent of blade withdrawal and combat timing. */
record KatanaCastPose(InteractionHand hand, CastMotion motion, float age, int tint, int heldTicks) {
    static final int DURATION = 8;
    private static final float SMASH_DROP = 2.4F;
    private static final float SMASH_IMPACT = 4.25F;
    private static final float SMASH_REBOUND = 4.7F;
    private static final float SMASH_RETURN = 5.55F;
    static final float SWEEP_START = 1.5F;
    static final float SWEEP_END = 5;
    private static final float DIAGONAL_TILT = 0.52F;
    private static final float GRIP = -0.16F;
    private static final float BLADE_TIP = 1.14F;

    HumanoidArm arm(AbstractClientPlayer player) {
        return hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
    }

    boolean onBelt() {
        return motion == CastMotion.SHEATHED && hand == InteractionHand.MAIN_HAND;
    }

    boolean scabbardCast() {
        return motion == CastMotion.SHEATHED || motion == CastMotion.BOUND;
    }

    static int duration(CastMotion motion) {
        return motion == CastMotion.DRAWN_STRIKE || motion == CastMotion.PYTHAGOREAN_STRIKE ? 6 : DURATION;
    }

    static int strikeRecovery(CastMotion motion) {
        return motion == CastMotion.BOUND_STRIKE ? Mth.ceil(SMASH_IMPACT) : 4;
    }

    float sweepTime() {
        return age * DURATION / duration(motion);
    }

    private static float ramp(float age, float from, float to) {
        return (float) Mth.smoothstep(Mth.clamp((age - from) / (to - from), 0, 1));
    }

    // Rise, check the forward motion briefly, then settle back.
    static float lift(float age) {
        return ramp(age, 0, 2.5F) - 0.06F * ramp(age, 2.5F, 3.5F) - 0.94F * ramp(age, 5, DURATION);
    }

    // Keep accelerating through the cut. Only the windup and recovery ease out.
    static float sweepAngle(float time) {
        float t = Mth.clamp((time - SWEEP_START) / (SWEEP_END - SWEEP_START), 0, 1);
        return Mth.lerp(t * (0.16F + 0.84F * t), -1.22F, 1.22F);
    }

    private static float sweepWeight(float time) {
        return ramp(time, 0, SWEEP_START) * (1 - ramp(time, 5.5F, DURATION));
    }

    void poseArm(PlayerModel<?> model, AbstractClientPlayer player) {
        boolean right = arm(player) == HumanoidArm.RIGHT;
        if (motion == CastMotion.PYTHAGOREAN) {
            new PythagoreanPose(age, heldTicks, tint).poseArm(model, right);
            return;
        }
        float side = right ? 1 : -1;
        var arm = right ? model.rightArm : model.leftArm;
        if (scabbardCast()) {
            float weight = lift(age);
            boolean bound = motion == CastMotion.BOUND;
            // Only a belt cast reaches across to the opposite hip.
            float roll = onBelt() ? -1.12F : (bound ? -0.18F : 0.36F);
            arm.xRot = Mth.lerp(weight, arm.xRot, bound ? -1.12F : -0.68F);
            arm.yRot = Mth.lerp(weight, arm.yRot, onBelt() ? 0 : -side * 0.31F);
            arm.zRot = Mth.lerp(weight, arm.zRot, side * roll);
        } else if (motion == CastMotion.BOUND_STRIKE) {
            smashArm(arm, side);
        } else if (motion == CastMotion.PYTHAGOREAN_STRIKE) {
            diagonalArm(arm, side);
        } else {
            float time = sweepTime();
            float weight = sweepWeight(time);
            arm.xRot = Mth.lerp(weight, arm.xRot, -1.45F);
            arm.yRot = Mth.lerp(weight, arm.yRot, sweepAngle(time) * 0.72F - side * 0.20F);
            arm.zRot = Mth.lerp(weight, arm.zRot, 0);
        }
        (right ? model.rightSleeve : model.leftSleeve).copyFrom(arm);
    }

    void liftBelt(PoseStack belt, float side, boolean firstPerson) {
        float amount = lift(age);
        if (firstPerson) {
            belt.translate(side * 0.58F * amount, 0.26F * amount, -0.13F * amount);
            belt.mulPose(Axis.ZP.rotationDegrees(-side * 47 * amount));
        } else {
            belt.translate(side * 0.04F * amount, -0.15F * amount, -0.26F * amount);
            belt.mulPose(Axis.XP.rotationDegrees(-48 * amount));
            belt.mulPose(Axis.YP.rotationDegrees(side * 58 * amount));
        }
    }

    // Present the sealed case across the chest, with the three marks facing the viewer.
    static PoseStack boundPose(Matrix4f base, float age, float side, boolean firstPerson) {
        float weight = lift(age);
        Vector3f grip = base.transformPosition(0, GRIP, 0, new Vector3f());
        if (firstPerson) {
            grip.lerp(new Vector3f(side * 0.39F, -0.30F, -0.90F), weight);
        }
        float sign = firstPerson ? side : -side;
        Quaternionf target = new Quaternionf().rotationY(-sign * 0.65F)
                .rotateZ(sign * (firstPerson ? 1.17F : Mth.PI - 1.17F));
        return atGrip(base, grip, target, weight);
    }

    // The wrist leads on the upswing and starts pulling down before the heavy heel turns.
    private static float smashGripWeight(float time) {
        return ramp(time, 0, 1.55F) * (1 - ramp(time, SMASH_RETURN, DURATION));
    }

    private static float smashPull(float time) {
        return ramp(time, 2.05F, SMASH_IMPACT) - 0.07F * ramp(time, SMASH_REBOUND, SMASH_RETURN);
    }

    void smashArm(ModelPart arm, float side) {
        float weight = smashGripWeight(age);
        float pull = smashPull(age);
        arm.xRot = Mth.lerp(weight, arm.xRot, Mth.lerp(pull, -2.19F, -0.78F));
        arm.yRot = Mth.lerp(weight, arm.yRot, Mth.lerp(pull, -0.72F, 0.78F) - side * 0.16F);
        arm.zRot = Mth.lerp(weight, arm.zRot, Mth.lerp(pull, 0.15F, -0.09F));
    }

    private static float smashSwing(float time) {
        float t = Mth.clamp((time - SMASH_DROP) / (SMASH_IMPACT - SMASH_DROP), 0, 1);
        return t * t * (1.55F - 0.55F * t);
    }

    void diagonalArm(ModelPart arm, float side) {
        float time = sweepTime();
        float weight = sweepWeight(time);
        float pull = ramp(time, SWEEP_START, SWEEP_END);
        arm.xRot = Mth.lerp(weight, arm.xRot, Mth.lerp(pull, -2.24F, -0.88F));
        arm.yRot = Mth.lerp(weight, arm.yRot, Mth.lerp(pull, 0.64F, -0.86F) - side * 0.16F);
        arm.zRot = Mth.lerp(weight, arm.zRot, Mth.lerp(pull, -0.12F, 0.09F));
    }

    private static PoseStack diagonalPose(Matrix4f base, float time, boolean firstPerson) {
        // Reverse the sweep on a tilted plane. The model's -X edge leads the descending cut.
        float angle = -sweepAngle(time);
        float weight = sweepWeight(time);
        Vector3f grip = base.transformPosition(0, GRIP, 0, new Vector3f());
        // Dip the grip beneath the tip through the center, where the blade points away from the camera.
        float bank = firstPerson ? 0.12F + 0.20F * Mth.square(Mth.cos(angle)) : -0.04F;
        Quaternionf target = new Quaternionf().rotationZ(DIAGONAL_TILT)
                .rotateY(firstPerson ? -angle : angle)
                .rotateX(-Mth.HALF_PI + bank);
        if (firstPerson) {
            float reach = 0.63F;
            float across = reach * Mth.sin(angle);
            float dip = (BLADE_TIP - GRIP) * base.getScale(new Vector3f()).y * Mth.sin(bank);
            grip.lerp(new Vector3f(across, -dip, -0.45F - reach * Mth.cos(angle)).rotateZ(DIAGONAL_TILT), weight);
        } else {
            target.rotateY(Mth.PI);
        }
        return atGrip(base, grip, target, weight);
    }

    PoseStack strikePose(Matrix4f base, float time, float side, boolean firstPerson) {
        if (motion == CastMotion.PYTHAGOREAN_STRIKE) return diagonalPose(base, time, firstPerson);
        if (motion != CastMotion.BOUND_STRIKE) return sweepPose(base, time, side, firstPerson);
        float swing = smashSwing(time);
        float angle = firstPerson ? Mth.lerp(swing, -1.43F, 1.45F) : Mth.lerp(swing, -1.33F, 1.14F);
        angle -= 0.13F * ramp(time, SMASH_REBOUND, SMASH_RETURN);
        float weight = ramp(time, 0.40F, 2.05F) * (1 - ramp(time, SMASH_RETURN, DURATION));
        Vector3f grip = base.transformPosition(0, GRIP, 0, new Vector3f());
        // Bow the arc past the camera axis so the case stays visible through the middle of the hit.
        float bank = (firstPerson ? 0.52F : 0.37F) * Mth.square(Mth.cos(angle));
        Quaternionf target = new Quaternionf().rotationZ(firstPerson ? -0.52F : -0.71F)
                .rotateY(firstPerson ? -angle : angle).rotateX(-Mth.HALF_PI + bank)
                .rotateY(firstPerson ? 1.2F : -1.18F);
        if (firstPerson) {
            // Carry the hilt across the screen with the case, following through past the lower right.
            float pull = Mth.lerp(0.75F, smashPull(time), swing);
            float reach = smashGripWeight(time);
            float windup = time < SMASH_DROP ? 1 - weight : 0;
            grip.lerp(new Vector3f(Mth.lerp(pull, -0.52F, 0.73F),
                    Mth.lerp(pull, 0.20F, -0.44F) - 0.32F * windup,
                    Mth.lerp(pull, -0.94F, -1.02F) - 0.68F * windup), reach);
            if (time > SMASH_RETURN) {
                float arc = Mth.sin(Mth.PI * reach);
                grip.add(-0.24F * side * arc, -0.16F * arc, -0.39F * arc);
            }
        }
        return atGrip(base, grip, target, weight);
    }

    static PoseStack sweepPose(Matrix4f base, float time, float side, boolean firstPerson) {
        float angle = sweepAngle(time);
        float weight = sweepWeight(time);
        Vector3f grip = base.transformPosition(0, GRIP, 0, new Vector3f());
        // The OBJ's cutting edge is -X, its spine +X, and the wide faces are +/-Z.
        // Lay the faces flat, with -X tangent to the swing in either coordinate system.
        Quaternionf target = new Quaternionf().rotationY(firstPerson ? -angle : angle).rotateX(-Mth.HALF_PI);
        if (firstPerson) {
            // Camera +X points right, while the player model's +X points left.
            target.rotateY(Mth.PI);
            // Swing the hilt on the same arc as the tip, carrying the cut past both screen edges.
            float radius = 0.63F;
            grip.lerp(new Vector3f(0.03F * side + radius * Mth.sin(angle), -0.27F,
                    -0.45F - radius * Mth.cos(angle)), weight);
        }
        return atGrip(base, grip, target, weight);
    }

    private static PoseStack atGrip(Matrix4f base, Vector3f grip, Quaternionf target, float weight) {
        PoseStack result = new PoseStack();
        result.translate(grip.x, grip.y, grip.z);
        result.mulPose(base.getUnnormalizedRotation(new Quaternionf()).slerp(target, weight));
        Vector3f scale = base.getScale(new Vector3f());
        result.scale(scale.x, scale.y, scale.z);
        result.translate(0, -GRIP, 0);
        return result;
    }

    void render(ItemStack stack, PoseStack view, PoseStack base, MultiBufferSource buffers,
                int light, float side, boolean firstPerson) {
        if (motion == CastMotion.PYTHAGOREAN) {
            new PythagoreanPose(age, heldTicks, tint).render(stack, view, base, buffers, light, firstPerson);
            return;
        }
        boolean closed = scabbardCast();
        float time = sweepTime();
        view.pushPose();
        Matrix4f hand = base.last().pose();
        if (firstPerson && !closed) {
            // Blend from the bobbing hand into the attack plane in camera space.
            hand = new Matrix4f(view.last().pose()).mul(hand);
            view.setIdentity();
        }
        Matrix4f rest = new Matrix4f(view.last().pose());
        KatanaClient.applyPose(view, switch (motion) {
            case BOUND -> boundPose(hand, age, side, firstPerson);
            case DRAWN, DRAWN_STRIKE, BOUND_STRIKE, PYTHAGOREAN_STRIKE -> strikePose(hand, time, side, firstPerson);
            default -> base;
        });
        if (motion == CastMotion.SHEATHED && !onBelt()) {
            view.rotateAround(Axis.ZP.rotation((firstPerson ? 0.30F : -0.20F) * lift(age)), 0, GRIP, 0);
        }
        var client = Minecraft.getInstance();
        client.getItemRenderer().renderStatic(stack, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY,
                view, buffers, client.level, 0);

        if (closed && age > 1 && age < RING_FADE_END) {
            // Draw the case before its inlays, so the far face stays hidden.
            if (buffers instanceof MultiBufferSource.BufferSource source) {
                source.endBatch(Sheets.translucentCullBlockSheet());
            }
            scabbardLight(buffers.getBuffer(Glow.TYPE), view.last().pose());
        } else if (!closed && time > SWEEP_START && time < 5.5F) {
            trail(buffers.getBuffer(Glow.TYPE), rest, hand, view.last().pose(), side, firstPerson, time);
        }
        view.popPose();
    }

    // Translucent pixels must not punch holes in the item when its batch is flushed later.
    static final class Glow extends RenderType {
        static final RenderType TYPE = create("hexblade_cast", DefaultVertexFormat.POSITION_COLOR,
                VertexFormat.Mode.QUADS, 1024, false, false, CompositeState.builder()
                        .setShaderState(POSITION_COLOR_SHADER)
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setWriteMaskState(COLOR_WRITE)
                        .createCompositeState(false));

        private Glow() {
            super("hexblade_cast", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                    1024, false, false, () -> {}, () -> {});
        }
    }

    // Inlay centers and face dimensions relative to the item renderer's half-block offset.
    private record Inlay(float x, float y, float z, float halfWidth, float halfHeight) {}
    private static final Inlay[] QUARTZ_CRYSTALS = {
            new Inlay(-0.002F, 0.3096F, 0.037F, 0.017F, 0.052F),
            new Inlay(-0.002F, 0.545975F, 0.037F, 0.017F, 0.052F),
            new Inlay(-0.002F, 0.78235F, 0.037F, 0.017F, 0.052F)
    };
    // The marks on cursebound_blade.obj follow the curve of the case.
    private static final float HEEL_X = -0.05449F;
    private static final float HEEL_Y = 1.1725F;
    private static final Inlay[] BOUND_MARKS = {
            new Inlay(-0.00429F, 0.34F, 0.039F, 0.024F, 0.049F),
            new Inlay(-0.0135F, 0.58F, 0.039F, 0.024F, 0.049F),
            new Inlay(-0.03224F, 0.88F, 0.039F, 0.024F, 0.049F)
    };
    private static final float RELEASE = 4;
    private static final float RING_FADE_END = 6.5F;

    private static float fade(float age) {
        return 1 - ramp(age, 5.5F, RING_FADE_END);
    }

    static float crystalLight(float age, int index) {
        float start = 1 + index;
        return ramp(age, start, start + 0.7F) * fade(age);
    }

    static float ringLight(float age) {
        return ramp(age, RELEASE, RELEASE + 0.5F) * fade(age);
    }

    private void scabbardLight(VertexConsumer buffer, Matrix4f pose) {
        Color glow = new Color(0xA153FF).tinted(tint);
        Color core = new Color(0xE2BBFF).tinted(tint);
        boolean bound = motion == CastMotion.BOUND;
        Inlay[] marks = bound ? BOUND_MARKS : QUARTZ_CRYSTALS;
        for (int i = 0; i < marks.length; i++) {
            float light = crystalLight(age, i);
            if (light <= 0) continue;
            Inlay mark = marks[i];
            for (int face = -1; face <= 1; face += 2) {
                float z = face * mark.z;
                point(buffer, pose, mark.x - mark.halfWidth, mark.y, z, glow, light);
                point(buffer, pose, mark.x, mark.y - mark.halfHeight, z, core, light);
                point(buffer, pose, mark.x + mark.halfWidth, mark.y, z, glow, light);
                point(buffer, pose, mark.x, mark.y + mark.halfHeight, z, core, light);
            }
        }
        float alpha = ringLight(age);
        if (alpha > 0) {
            float expansion = ramp(age, RELEASE, 5.5F);
            // Center the ring on the heel fitting, including the bound case's lateral offset.
            ring(buffer, pose, bound ? HEEL_X : 0, bound ? HEEL_Y : 1.15F,
                    0.105F + 0.19F * expansion, 0.014F + 0.008F * expansion, glow, alpha);
        }
    }

    private static void ring(VertexConsumer buffer, Matrix4f pose, float x, float y, float radius, float width,
                             Color color, float alpha) {
        for (int i = 0; i < 6; i++) {
            float a = i * Mth.PI / 3;
            float b = (i + 1) * Mth.PI / 3;
            point(buffer, pose, x + Mth.cos(a) * radius, y, Mth.sin(a) * radius, color, alpha);
            point(buffer, pose, x + Mth.cos(b) * radius, y, Mth.sin(b) * radius, color, alpha);
            point(buffer, pose, x + Mth.cos(b) * (radius - width), y, Mth.sin(b) * (radius - width), color, alpha);
            point(buffer, pose, x + Mth.cos(a) * (radius - width), y, Mth.sin(a) * (radius - width), color, alpha);
        }
    }

    private static void point(VertexConsumer buffer, Matrix4f pose, float x, float y, float z, Color color, float alpha) {
        buffer.vertex(pose, x, y, z).color(color.red(), color.green(), color.blue(), alpha).endVertex();
    }

    private void trail(VertexConsumer buffer, Matrix4f rest, Matrix4f base, Matrix4f current, float side,
                       boolean firstPerson, float sweepTime) {
        boolean smash = motion == CastMotion.BOUND_STRIKE;
        float start = smash ? SMASH_DROP : SWEEP_START;
        float flash = ramp(sweepTime, start, 3.5F)
                * (1 - ramp(sweepTime, smash ? SMASH_IMPACT : SWEEP_END, smash ? SMASH_REBOUND : 5.5F));
        if (flash <= 0) return;
        // Trace the accelerating arc without drawing the windup or the return stroke.
        for (int i = 1; i <= 10; i++) {
            float time = Math.max(start, sweepTime - (smash ? 0.10F : 0.15F) * i);
            Matrix4f past = new Matrix4f(rest).mul(strikePose(base, time, side, firstPerson).last().pose());
            edge(buffer, current, 1 - (i - 1) / 10F, flash, false);
            edge(buffer, past, 1 - i / 10F, flash, true);
            current = past;
            if (time == start) break;
        }
    }

    private void edge(VertexConsumer buffer, Matrix4f pose, float strength, float flash, boolean reverse) {
        float light = 0.10F + 0.56F * strength * strength * strength;
        Color color = new Color(0.55F + 0.4F * light, light, 1).tinted(tint);
        // Both normal attacks leave a short tip trail. Only a drawn cast lights the full edge.
        boolean bound = motion == CastMotion.BOUND_STRIKE;
        float alpha = (motion.isStrike() ? 0.6F : 0.9F) * strength * flash;
        float x = bound ? BOUND_MARKS[2].x : 0, y = motion.isStrike() ? BOUND_MARKS[2].y : 0.06F;
        float tipX = bound ? HEEL_X : 0, tipY = bound ? HEEL_Y : BLADE_TIP;
        buffer.vertex(pose, reverse ? tipX : x, reverse ? tipY : y, 0)
                .color(color.red(), color.green(), color.blue(), reverse ? alpha : alpha / 5).endVertex();
        buffer.vertex(pose, reverse ? x : tipX, reverse ? y : tipY, 0)
                .color(color.red(), color.green(), color.blue(), reverse ? alpha / 5 : alpha).endVertex();
    }
}
