package com.lanzr.hexblade.client;

import com.lanzr.hexblade.client.KatanaSlashEffect.Color;
import com.lanzr.hexblade.items.PythagoreanBladeItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A temporary sheath closes around the drawn blade. Only the release moves them apart. */
record PythagoreanPose(float age, int heldTicks, int tint) {
    private static final float GRIP = -0.16F;
    private static final float TILT = 0.49F;
    private static final float READY = 12;

    private static float ease(float t, float start, float end) {
        return (float) Mth.smoothstep(Mth.clamp((t - start) / (end - start), 0, 1));
    }

    private boolean holding() {
        return heldTicks == PythagoreanBladeItem.HOLDING;
    }

    // A tap still completes the short windup, without adding any time to the spell's input.
    private float windup() {
        return holding() ? age : Math.min(READY, heldTicks + age * 5);
    }

    private float drawTime() {
        return holding() ? 0 : Math.max(0, age - Math.max(0, READY - heldTicks) / 5);
    }

    float opacity() {
        // Keep the steel visible through the moving sheath. Seal it in the final four ticks.
        float closing = reach() * (0.55F + 0.45F * ease(windup(), 8, READY));
        return closing * (1 - ease(drawTime(), 0.7F, 3.6F));
    }

    int gems() {
        return PythagoreanBladeItem.gems(holding() ? (int) age : heldTicks);
    }

    private float reach() {
        // Start moving on press, then ease to rest as the sheath becomes opaque.
        float t = Mth.clamp(windup() / READY, 0, 1);
        return t + t * t * (1 - t);
    }

    private float cut() {
        return ease(drawTime(), 1.65F, 4);
    }

    private float recovery() {
        return holding() ? 0 : ease(age, 6.4F, KatanaCastPose.DURATION);
    }

    void poseArm(PlayerModel<?> model, boolean right) {
        var arm = right ? model.rightArm : model.leftArm;
        float weight = reach() * (1 - recovery());
        float pull = ease(drawTime(), 0, 2.5F);
        float side = right ? 1 : -1;
        arm.xRot = Mth.lerp(weight, arm.xRot, -0.76F - 0.72F * pull - 0.56F * cut());
        arm.yRot = Mth.lerp(weight, arm.yRot, -0.38F + 0.92F * pull + 0.28F * cut());
        arm.zRot = Mth.lerp(weight, arm.zRot, -(right ? 0.96F : -0.22F) * (1 - pull) + side * 0.12F * pull);
        (right ? model.rightSleeve : model.leftSleeve).copyFrom(arm);
    }

    PoseStack transform(Matrix4f base, boolean firstPerson, boolean sheath) {
        // Model X and Y are reversed relative to camera space. The swing plane slopes up to the right.
        float sign = firstPerson ? 1 : -1;
        float pull = ease(drawTime(), 0, 2);
        float arc = sheath ? 0 : cut();
        float weight = reach() * (sheath ? 1 : 1 - recovery());
        Vector3f grip = base.transformPosition(0, GRIP, 0, new Vector3f());
        if (firstPerson) {
            float shift = sheath ? -0.25F * pull : 0.64F * pull;
            // Hold the sheathed blade closer, blending back to the original draw path on release.
            grip.lerp(new Vector3f(-0.115F + shift * Mth.cos(TILT) - 0.12F * arc,
                    Mth.lerp(pull, -0.15F, -0.18F) + shift * Mth.sin(TILT) + 0.07F * arc,
                    Mth.lerp(pull, -0.66F, -0.80F) - 0.13F * arc), weight);
        } else if (sheath) {
            // Keep the mouth behind while the animated arm pulls the hilt across the chest.
            grip.add(1.02F * pull, 0.52F * pull, 0.13F * pull);
        }

        // Start broadside so all five stones are visible, roll the cutting edge into the arc on exit.
        float angle = Mth.lerp(arc, -Mth.HALF_PI, 1.09F);
        float roll = sheath ? 0 : ease(drawTime(), 0.5F, 2);
        Quaternionf aim = new Quaternionf().rotationZ(TILT).rotateY(-sign * angle)
                .rotateX(-Mth.HALF_PI).rotateY(Mth.HALF_PI * (sign + roll));
        Quaternionf rotation = base.getUnnormalizedRotation(new Quaternionf());
        if (firstPerson && windup() < READY) {
            // Carry the grip down first. Turn mostly in the screen plane to avoid foreshortening.
            float turn = Mth.HALF_PI + TILT;
            float dip = Mth.sin(Mth.PI * weight);
            float carry = dip * (1 - weight);
            grip.add(0, -0.20F * carry, 0.04F * carry);
            rotation.slerp(aim.rotateLocalZ(-turn), weight)
                    .rotateLocalX(-0.065F * dip)
                    .rotateLocalZ(turn * weight * (0.4F + 0.6F * weight));
        } else {
            rotation.slerp(aim, weight);
        }
        PoseStack pose = new PoseStack();
        pose.translate(grip.x, grip.y, grip.z);
        pose.mulPose(rotation);
        Vector3f scale = base.getScale(new Vector3f());
        pose.scale(scale.x, scale.y, scale.z);
        pose.translate(0, -GRIP, 0);
        return pose;
    }

    void render(ItemStack stack, PoseStack view, PoseStack hand, MultiBufferSource buffers, int light,
                boolean firstPerson) {
        Matrix4f base = hand.last().pose();
        view.pushPose();
        KatanaClient.applyPose(view, transform(base, firstPerson, false));
        var mc = Minecraft.getInstance();
        mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY,
                view, buffers, mc.level, 0);
        view.popPose();
        if (opacity() > 0) {
            // Draw the steel before the translucent sheath writes to the depth buffer.
            if (buffers instanceof MultiBufferSource.BufferSource source) {
                source.endBatch(Sheets.translucentCullBlockSheet());
            }
            Matrix4f sheath = new Matrix4f(view.last().pose()).mul(transform(base, firstPerson, true).last().pose());
            PhantomScabbard.render(buffers, sheath, opacity(), gems(), tint);
        }
        if (drawTime() > 1.65F && drawTime() < 5.2F) {
            VertexConsumer buffer = buffers.getBuffer(KatanaCastPose.Glow.TYPE);
            Color glow = new Color(0x74FFE2).tinted(tint);
            Matrix4f current = new Matrix4f(view.last().pose()).mul(transform(base, firstPerson, false).last().pose());
            for (int i = 1; i <= 8; i++) {
                float pastAge = age - i * 0.15F;
                var pastPose = new PythagoreanPose(pastAge, heldTicks, tint);
                Matrix4f past = new Matrix4f(view.last().pose()).mul(pastPose.transform(base, firstPerson, false).last().pose());
                float strength = 0.72F * (1 - ease(drawTime(), 4, 5.2F));
                edge(buffer, current, glow, strength * (9 - i) / 8, false);
                edge(buffer, past, glow, strength * (8 - i) / 8, true);
                if (pastPose.drawTime() <= 1.65F) break;
                current = past;
            }
        }
    }

    private static void edge(VertexConsumer buffer, Matrix4f pose, Color color, float a, boolean reverse) {
        buffer.vertex(pose, 0, reverse ? 1.14F : 0.08F, 0)
                .color(color.red(), color.green(), color.blue(), reverse ? a : 0).endVertex();
        buffer.vertex(pose, 0, reverse ? 0.08F : 1.14F, 0)
                .color(color.red(), color.green(), color.blue(), reverse ? 0 : a).endVertex();
    }
}
