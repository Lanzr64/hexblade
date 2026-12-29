package com.lanzr.hexblade.client;

import com.lanzr.hexblade.items.KatanaItem;
import com.lanzr.hexblade.network.IntentPackets.Motion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static com.lanzr.hexblade.client.IntentMesh.*;

/** A floating, articulated suit of crystal armor. Local X is the wielder's right, Y is up. */
final class IntentAvatar extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final float SCALE = 1.28f;
    private static final double BEHIND = .9;
    private static final Vec3 LEFT = new Vec3(-.72, -.36, -.78);
    private static final double FOREARM = .64;
    private static final double GRIP_TO_GUARD = .16;
    private static final Vec3 READY_ELBOW = new Vec3(1.02, -.47, -.36);
    private static final Vec3 READY_ARM = new Vec3(-.34, .09, -.92).normalize();
    private static final Vec3 REST = new Vec3(-.64, .18, -.75).normalize();
    private static final Vec3 SCABBARD = new Vec3(-.56, -.37, .76).normalize();
    private static final Pose READY = new Pose(LEFT, READY_ELBOW, READY_ARM, REST, SCABBARD, Math.PI / 2, .08, -.06, 0, 1, 0);
    private static final Vec3 HIP = new Vec3(-.44, -.39, -.75);
    private static final Vec3 RETRACTED = new Vec3(-.94, -.39, -.43);
    private static final Vec3 INSERTION = new Vec3(-.88, -.26, .40).normalize();
    private static final double SLIDE_END = .30, CUT_START = .43, CUT_END = .77;

    IntentAvatar(PlayerRenderer renderer) { super(renderer); }

    @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                                 float walk, float amount, float partial, float age, float yaw, float pitch) {
        if (player.isInvisible() || player.isSpectator() || !player.isAlive()) return;
        var view = IntentClient.view(player);
        if (view == null || ended(player, view, partial)) return;
        float fade = Mth.clamp(view.age(view.appeared, partial) / 8, 0, 1);
        if (fade <= 0) return;
        float facing = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
        Vec3 center = player.getPosition(partial).add(Mth.sin(facing) * BEHIND, 2.4, -Mth.cos(facing) * BEHIND);
        double distance = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(center);
        float near = Mth.clamp((float) (distance - .45 * SCALE), 0, 1);
        if (near <= 0) return;
        prepareStance(player, view);
        var motion = view.motion(partial);
        double t = motion == null ? 0 : view.age(IntentClient.startTick(view.gesture), partial) / motion.duration;
        float appear = motion == null ? fade : Math.max(fade, .62f);
        pose.pushPose();
        pose.translate(0, height(age, player.isCrouching()), BEHIND);
        draw(pose, vertices(buffers), view, age, yaw, pitch, motion, t, near, fade, appear,
                view.burstAge(view.time(), partial));
        pose.popPose();
    }

    private static double height(float age, boolean crouching) {
        return -.99 - .035 * Math.sin(age * .09) + (crouching ? .24 : 0);
    }

    private static void prepareStance(AbstractClientPlayer player, IntentClient.View view) {
        if (view.gesture == null && view.startPose == null) {
            view.startPose = KatanaItem.castMotion(player.getMainHandItem()) == KatanaItem.CastMotion.SHEATHED
                    ? slide(0) : READY;
        }
    }

    // Both camera modes share one frozen armor pose for the dissolve.
    static boolean ended(AbstractClientPlayer player, IntentClient.View view, float partial) {
        if (view.vanished <= 0) return true;
        long now = view.time();
        if (now < view.vanished) return false;
        if (player.isInvisible() || player.isSpectator() || !view.beginDeparture(now)) return true;
        float body = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
        float yaw = Mth.wrapDegrees(Mth.rotLerp(partial, player.yHeadRotO, player.yHeadRot) - body);
        float age = player.tickCount + partial;
        var local = new PoseStack();
        local.mulPose(Axis.YP.rotationDegrees(180 - body));
        local.scale(-.9375f, -.9375f, .9375f);
        local.translate(0, height(age, player.isCrouching()), 0);
        prepareStance(player, view);
        var motion = view.motionAt(view.vanished - 1, .999f);
        double t = motion == null ? 0 : (view.vanished - IntentClient.startTick(view.gesture)) / (double) motion.duration;
        var surface = new DoubleTransition.AvatarSurface();
        draw(local, surface, view, age, yaw, player.getViewXRot(partial), motion, t, 1, 1, 1, -1);
        float facing = body * Mth.DEG_TO_RAD;
        var origin = player.getPosition(partial).add(Mth.sin(facing) * BEHIND * .9375,
                1.501 * .9375 - (player.isCrouching() ? .125 : 0), -Mth.cos(facing) * BEHIND * .9375);
        DoubleRenderer.dissolveAvatar(origin, view.tint, surface,
                player.level().getGameTime() - (now - view.vanished));
        return true;
    }

    // Both the player layer and the offline viewer emit the same local-space mesh.
    static void draw(PoseStack pose, VertexConsumer out, IntentClient.View view, float age, float yaw, float pitch,
                     Motion motion, double t, float near, float fade, float appear, float burst) {
        pose.scale(-SCALE, -SCALE, SCALE);
        if (burst >= 0) pose.translate(0, IntentBurst.lift(burst), 0);
        var mesh = new IntentMesh(out, pose.last().pose(), view.tint, near);
        mesh.ring(new Vec3(0, -.34, .12), Z, .31, .038, mesh.trim, .72f * fade);
        mesh.ring(new Vec3(0, -.34, .12), Z, .24, .012, mesh.core, .68f * fade);
        float weight = Mth.clamp((appear - .12f) * 1.4f, 0, 1);
        if (weight > 0) {
            Pose stance = currentPose(view, motion, t);
            Matrix4f body = bodyMatrix(stance.turn, stance.lean + .015f * Mth.sin(age * .09f), stance.roll);
            pose.pushPose();
            pose.mulPoseMatrix(body);
            torso(new IntentMesh(out, pose.last().pose(), view.tint, weight * near), weight, motion, age);
            pose.translate(0, .46, -.28);
            pose.mulPose(Axis.YP.rotation(-Mth.clamp(yaw, -50, 50) * .45f * Mth.DEG_TO_RAD - (float) stance.turn * .7f));
            pose.mulPose(Axis.ZP.rotation((float) -stance.roll * .5f));
            pose.mulPose(Axis.XP.rotationDegrees(-Mth.clamp(pitch, -45, 50) * .4f - 10));
            helmet(new IntentMesh(out, pose.last().pose(), view.tint, weight * near), motion);
            pose.popPose();
            arms(new IntentMesh(out, pose.last().pose(), view.tint, weight * near), stance, body, motion, t, weight);
        }
        if (burst >= 0) IntentBurst.draw(mesh, burst, false);
    }

    private static void torso(IntentMesh m, float size, Motion motion, float age) {
        m.prism(new Vec3(0, -.54, .16), new Vec3(0, .2, -.09), .07, .46, m.shadow, .33f);
        m.prism(new Vec3(0, .12, -.1), new Vec3(0, .42, -.24), .23, .14, m.shadow, .57f);
        double flare = .035 * Math.sin(age * .09);
        for (int s : new int[]{-1, 1}) {
            // Tall backswept collar, then a fan of shorter blades over the deltoid.
            Vec3 collar = new Vec3(.22 * s, .05, -.17);
            m.crest(collar, new Vec3(.78 * s, .49, .19),
                    new Vec3((.34 + flare) * s, .87, .21), .132, s, 9);
            m.crest(collar, new Vec3(.72 * s, .32, .04),
                    new Vec3(.69 * s, .73 + flare, .31), .083, s, 6);
            Vec3 shoulder = new Vec3(s * .56 * size, .12, -.04);
            m.prism(shoulder.add(-.19 * s, .07, 0), shoulder.add(.19 * s, -.08, 0),
                    .185, .21, m.body, .39f);
            for (int i = 0; i < 3; i++) {
                m.crest(shoulder.add(-.19 * s, .04 - .09 * i, -.14),
                        shoulder.add(.28 * s, .06 - .11 * i, -.29),
                        shoulder.add((.4 + .072 * i) * s, .47 - .215 * i + flare, .23),
                        .143 - i * .018, s, 6);
            }
            // Interlocking ribs wrap around the core and meet again on the spine.
            for (int i = 0; i < 4; i++) {
                Vec3 sternum = new Vec3(0, -.075 - .106 * i, -.44 + .099 * i);
                Vec3 fold = sternum.add(s * (.23 - .033 * i), .056, .025);
                Vec3 side = new Vec3(s * (.54 - .082 * i), .24 - .167 * i, -.16 + .064 * i);
                Vec3 top = side.add(-.1 * s, .063, .02);
                Vec3 ridge = fold.add(-s * .044, .111 - .012 * i, -.037);
                m.face(sternum, fold, ridge, sternum.add(0, .11, -.035), m.body, .64f);
                m.face(fold, side, top, ridge, m.trim, .47f);
                m.prism(sternum, fold, .009, .014, m.core, .68f);
                m.prism(fold, side, .014, .001, m.trim, .85f);
                Vec3 spine = new Vec3(0, -.09 - .102 * i, .32 - .027 * i);
                m.crest(spine, spine.add(.34 * s, .06, .12), side.add(0, .07, .19), .074, s, 4);
            }
        }
        m.ring(new Vec3(0, .035, -.475), Z, .143, .014, m.trim, .86f);
        m.gem(new Vec3(0, .035, -.5), .065, .134, motion == null ? m.body : m.core, .91f);
        m.gem(new Vec3(0, .035, -.547), .017, .096, m.core, .94f);
        m.gem(new Vec3(0, .075, .35), .057, .21, m.trim, .72f);
        // Embers stay in model space so a teleport cannot leave a trail in the world.
        for (int i = 0; i < 18; i++) {
            double t = (age * .016 + i * .618) % 1;
            double x = (.29 + .73 * Math.abs(Math.sin(i * 2.4)) + t * .16) * (i % 2 == 0 ? 1 : -1);
            Vec3 mote = new Vec3(x, -.36 + 1.16 * t, .19 + .27 * Math.cos(i + t * 3));
            m.gem(mote, .009, .018 + .022 * (i % 3), m.trim, (float) (.64 * Math.sin(Math.PI * t)));
        }
    }

    private static void helmet(IntentMesh m, Motion motion) {
        boolean soul = motion == Motion.DRAW || motion == Motion.SHEATHE;
        m.prism(new Vec3(0, -.205, -.09), Vec3.ZERO, .059, .216, m.shadow, .82f);
        m.prism(Vec3.ZERO, new Vec3(0, .204, .077), .216, .12, m.shadow, .68f);
        for (int s : new int[]{-1, 1}) {
            Vec3 temple = new Vec3(.173 * s, .007, -.124);
            Vec3 chin = new Vec3(.038 * s, -.215, -.149);
            Vec3 brow = new Vec3(.018 * s, -.026, -.247);
            // Local -Z is forward. The tips hook over the brow.
            m.crest(new Vec3(.185 * s, .012, -.034), new Vec3(.36 * s, .405, -.105),
                    new Vec3(.153 * s, .415, -.563), .087, s, 9);
            m.crest(temple, new Vec3(.135 * s, -.136, -.185), chin, .052, -s, 4);
            m.crest(brow, new Vec3(.096 * s, .197, -.196), new Vec3(.052 * s, .247, .13), .086, s, 5);
            Vec3 eye = new Vec3(.134 * s, -.009, -.19);
            Vec3 inner = brow.add(.016 * s, -.034, .01);
            m.face(brow, temple.add(0, .075, 0), temple, eye, m.shadow, .91f);
            m.face(brow, chin, new Vec3(0, -.19, -.193), new Vec3(0, -.097, -.237), m.body, .6f);
            m.face(inner.add(0, .012, 0), eye.add(0, .004, 0), eye.add(0, -.004, 0),
                    inner.add(0, -.012, 0), m.core, 1);
            // The tear starts on the eye slit and follows the cheek down toward the jaw.
            Vec3 tearStart = inner.lerp(eye, .32);
            Vec3 tearEnd = inner.lerp(eye, .60);
            Vec3 bend = new Vec3(.078 * s, -.119, -.213);
            Vec3 end = new Vec3(.058 * s, -.201, -.173);
            Vec3 thin = X.scale(.009 * s);
            m.face(tearStart, tearEnd, bend.add(thin), bend.subtract(thin), m.core, .98f);
            m.face(bend.subtract(thin), bend.add(thin), end, end, soul ? m.core : m.trim, .98f);
        }
        m.gem(new Vec3(0, .074, -.233), .023, .149, m.core, soul ? 1 : .72f);
    }

    private static double ease(double v) {
        return Mth.smoothstep(Mth.clamp(v, 0, 1));
    }

    private static Matrix4f bodyMatrix(double turn, double lean, double roll) {
        return new Matrix4f().translation(0, -.4f, .1f).rotateY((float) turn).rotateZ((float) roll)
                .rotateX((float) lean).translate(0, .4f, -.1f);
    }

    private static Vec3 shoulder(Matrix4f body, float size, int side) {
        Vector3f anchor = body.transformPosition(side * .56f * size, .12f, -.04f, new Vector3f());
        return new Vec3(anchor.x, anchor.y, anchor.z);
    }

    record Pose(Vec3 left, Vec3 elbow, Vec3 forearm, Vec3 dir, Vec3 sheath, double bank,
                        double turn, double lean, double roll, double exposed, double sign) {
        Vec3 right() {
            return elbow.add(forearm.scale(FOREARM));
        }

        Vec3 guard() {
            return right().add(dir.scale(GRIP_TO_GUARD));
        }

        Pose blend(Pose next, double amount) {
            if (exposed < 1 || next.exposed < 1) {
                // Both poses are constrained by the mouth. Re-solve contact after blending.
                return seated(left.lerp(next.left, amount), dir.lerp(next.dir, amount).normalize(),
                        Mth.lerp(amount, exposed, next.exposed), Mth.lerp(amount, turn, next.turn),
                        Mth.lerp(amount, lean, next.lean), Mth.lerp(amount, roll, next.roll),
                        Mth.lerp(amount, sign, next.sign));
            }
            return new Pose(left.lerp(next.left, amount), elbow.lerp(next.elbow, amount),
                    forearm.lerp(next.forearm, amount).normalize(),
                    dir.lerp(next.dir, amount).normalize(), sheath.lerp(next.sheath, amount).normalize(),
                    Mth.lerp(amount, bank, next.bank), Mth.lerp(amount, turn, next.turn),
                    Mth.lerp(amount, lean, next.lean), Mth.lerp(amount, roll, next.roll), 1, 0);
        }

        // Roll the edge around the grip, from edge-down at rest to leading the cut.
        Vec3 edge() {
            return edgeDirection(dir, bank);
        }
    }

    private static Vec3 edgeDirection(Vec3 dir, double bank) {
        Vec3 lateral = dir.cross(Y).normalize();
        return lateral.scale(Math.cos(bank)).add(dir.cross(lateral).scale(Math.sin(bank)));
    }

    static Pose atGestureStart(IntentClient.View view, long time) {
        if (view.gesture == null) return view.startPose;
        Motion old = view.gesture.motion();
        double t = Mth.clamp((double) (time - IntentClient.startTick(view.gesture)) / old.duration, 0, 1);
        return currentPose(view, old, t);
    }

    private static Pose currentPose(IntentClient.View view, Motion motion, double t) {
        Pose start = view.startPose;
        if (motion == null) {
            if (view.gesture == null) return start == null ? READY : start;
            Motion last = view.gesture.motion();
            return last == Motion.SHEATHE || last == Motion.SEAL ? slide(0) : READY;
        }
        if (start == null) return stance(motion, t);
        if (motion == Motion.DRAW && t < SLIDE_END) {
            // A second draw from open guard needs a short return to the scabbard first.
            if (start.exposed == 1) {
                if (t < .09) return start.blend(slide(1), ease(t / .09));
                if (t < .18) return slide(1 - ease((t - .09) / .09));
                return slide(ease((t - .18) / (SLIDE_END - .18)));
            }
            return start.blend(slide(1), ease(t / SLIDE_END));
        }
        if (t >= .23) return stance(motion, t);
        if (motion == Motion.SEAL) {
            if (start.exposed == 1) {
                if (t < .08) return start.blend(slide(1), ease(t / .08));
                if (t < .16) return slide(1 - ease((t - .08) / .08));
                return slide(0).blend(stance(motion, t), ease((t - .16) / .07));
            }
            return start.blend(stance(motion, t), ease(t / .23));
        }
        if (start.exposed < 1) {
            if (t < .12) return start.blend(slide(1), ease(t / .12));
            return slide(1).blend(stance(motion, t), ease((t - .12) / .11));
        }
        return start == READY ? stance(motion, t) : start.blend(stance(motion, t), ease(t / .23));
    }

    private static double phase(double t) {
        double u = Mth.clamp((t - .23) / .46, 0, 1);
        return u * u * u * (4 - 3 * u);
    }

    private static double strokeTime(Motion motion, double t) {
        if (motion == Motion.SWEEP) return t;
        double q = motion == Motion.SHEATHE ? 1 - t : t;
        return q < CUT_END ? .23 + .46 * (q - CUT_START) / (CUT_END - CUT_START)
                : .69 + .31 * (q - CUT_END) / (1 - CUT_END);
    }

    private static Pose stance(Motion motion, double t) {
        if (motion == null) return READY;
        if (motion == Motion.SWEEP) return stroke(true, t);
        if (motion == Motion.SEAL) return sealPose(t);
        // Both directions use the same path. Do not start rotating until the point clears the throat.
        double q = motion == Motion.SHEATHE ? 1 - t : t;
        if (q <= SLIDE_END) return slide(ease(q / SLIDE_END));
        if (q < CUT_START)
            return slide(1).blend(stroke(false, .23), ease((q - SLIDE_END) / (CUT_START - SLIDE_END)));
        return stroke(false, strokeTime(motion, t));
    }

    private static final double RELEASE = .66;
    private static final Vec3 RAISED = new Vec3(.30, .065, -1.02);
    private static final Vec3 UNDER_ARM = new Vec3(-.86, -.51, .04).normalize();
    private static final Vec3 SEAL_HAND = new Vec3(.62, -.22, -.93);
    private static final Vec3 EYE_MOUTH = new Vec3(.24, .025, -.83);
    private static final Vec3 EYE_TIP = new Vec3(-.43, -.35, -.86);

    private static double lift(double t) {
        return ease((t - .10) / .30) * ease((1 - t) / .24);
    }

    private static Pose sealPose(double t) {
        // The left hand carries the scabbard up and across the chest, with the cap below the elbow.
        double sign = ease((t - .04) / .23) * ease((1 - t) / .17);
        double raise = lift(t);
        double press = ease((t - .50) / (RELEASE - .50)) * ease((.82 - t) / (.82 - RELEASE));
        Vec3 mouth = HIP.lerp(RAISED, raise).add(0, .018 * press, -.08 * press);
        Vec3 dir = INSERTION.lerp(UNDER_ARM, raise).normalize();
        return seated(mouth, dir, 0, Mth.lerp(raise, .32, -.30), -.14 + .09 * raise - .07 * press,
                -.12 + .14 * raise, sign);
    }

    private static Pose slide(double u) {
        return seated(HIP.lerp(RETRACTED, u), INSERTION, u, .32 - .38 * u, -.14 - .08 * u, -.12, 0);
    }

    private static Pose seated(Vec3 mouth, Vec3 dir, double u, double turn, double lean, double roll, double sign) {
        double bank = -.52;
        Vec3 edge = edgeDirection(dir, bank);
        // Keep the centre of the actual blade section at the mouth, including the curved kissaki.
        Vec3 section = bladeBack(Vec3.ZERO, dir, edge, u).add(edge.scale(bladeWidth(u) / 2));
        Vec3 guard = mouth.subtract(section);
        Vec3 hand = guard.subtract(dir.scale(GRIP_TO_GUARD));
        Vec3 shoulder = shoulder(bodyMatrix(turn, lean, roll), 1, 1);
        Vec3 elbow = bentElbow(shoulder, hand, 1);
        Vec3 arm = hand.subtract(elbow).normalize();
        Vec3 sheath = dir.subtract(edge.scale((.109 * (1 + u) + .0095) / BLADE_LENGTH)).normalize();
        return new Pose(mouth, hand.subtract(arm.scale(FOREARM)), arm, dir, sheath, bank, turn, lean, roll, u, sign);
    }

    private static Pose stroke(boolean sweep, double t) {
        double turn = phase(t + .085), arm = phase(t + .038), cut = phase(t);
        double bodyWeight = ease(t / .19) * ease((1 - t) / .32);
        double yaw = Mth.lerp(bodyWeight, READY.turn, (sweep ? .64 : .43) - (sweep ? 1.08 : .87) * turn);
        double lean = READY.lean - bodyWeight * (.12 + .14 * Math.sin(Math.PI * turn));
        double roll = bodyWeight * (sweep ? .09 - .18 * turn : -.24 + .42 * turn);

        // Drive the elbow from the shoulder. The forearm, hilt and blade share one axis throughout the cut.
        Vec3 shoulder = shoulder(bodyMatrix(yaw, lean, roll), 1, 1);
        double swing = sweep ? -.88 + 1.92 * arm : -.32 + 1.29 * arm;
        double dy = (sweep ? -.055 : .015 + .2 * arm) - shoulder.y;
        double radius = Math.sqrt(Math.max(0, .62 * .62 - dy * dy));
        Vec3 elbow = shoulder.add(Math.sin(swing) * radius, dy, -Math.cos(swing) * radius);
        double theta = (cut - .5) * 2.44;
        double rise = sweep ? 0 : .76;
        Vec3 axis = new Vec3(Math.sin(theta) * Math.cos(rise), Math.sin(theta) * Math.sin(rise), -Math.cos(theta));
        double bank = -Math.atan2(Math.sin(rise) * Math.cos(theta), Math.cos(rise));
        Vec3 left = sweep ? LEFT.add(-.15 * turn, .12 * turn, .38 * turn)
                : RETRACTED.lerp(new Vec3(-.87, -.37, -.19), turn);
        Vec3 sheath = sweep ? SCABBARD : INSERTION.lerp(SCABBARD, turn).normalize();

        double weight = ease(t / .23) * ease((1 - t) / .31);
        Vec3 forearm = axis, dir = axis;
        if (weight < 1) {
            // Recover on a low arc, easing the wrist back into the raised guard.
            double azimuth = Mth.lerp(weight, Math.atan2(REST.x, -REST.z), Math.atan2(axis.x, -axis.z));
            double pitch = Mth.lerp(weight, Math.asin(REST.y), Math.asin(axis.y));
            pitch -= (sweep ? .27 : .37) * Math.sin(Math.PI * weight);
            dir = new Vec3(Math.sin(azimuth) * Math.cos(pitch), Math.sin(pitch), -Math.cos(azimuth) * Math.cos(pitch));
            forearm = READY_ARM.lerp(axis, weight).normalize();
        }
        return new Pose(LEFT.lerp(left, weight), READY_ELBOW.lerp(elbow, weight), forearm, dir,
                SCABBARD.lerp(sheath, weight).normalize(), Mth.lerp(weight, READY.bank, bank), yaw, lean, roll, 1, 0);
    }

    private static final double BLADE_LENGTH = 1.32;
    private static final double BASE_WIDTH = .082;
    private static final double YOKOTE = .925;

    private static Vec3 bladeBack(Vec3 guard, Vec3 dir, Vec3 edge, double u) {
        // Center the blade on the hilt. Only the spine determines the shallow curvature and tip path.
        return guard.add(dir.scale(BLADE_LENGTH * u)).subtract(edge.scale(BASE_WIDTH / 2 + .109 * u * u));
    }

    private static void trail(IntentMesh m, Motion motion, double t, Pose current) {
        double start = motion == Motion.SWEEP ? .23 : motion == Motion.DRAW ? CUT_START : 1 - CUT_END;
        double end = motion == Motion.SWEEP ? .81 : motion == Motion.DRAW ? .87 : 1 - SLIDE_END;
        if (t <= start || t >= end || current.exposed < 1) return;
        // Sample the same moving hand and curved spine as the blade, including the return stroke.
        Vec3 outer = null, inner = null, rim = null;
        double span = Math.min(t - start, motion == Motion.SWEEP ? .23 : .18);
        float fade = (float) (ease((t - start) / .12) * ease((end - t) / .12));
        for (int i = 0; i <= 18; i++) {
            double f = i / 18.0, time = t - span * f;
            Pose sample = i == 0 ? current : stance(motion, time);
            Vec3 guard = sample.guard();
            Vec3 edge = sample.edge();
            Vec3 tip = bladeBack(guard, sample.dir, edge, 1);
            Vec3 base = bladeBack(guard, sample.dir, edge, .83 + .17 * f);
            Vec3 lip = tip.lerp(base, .11);
            if (i > 0) {
                float alpha = fade * (1 - (float) f);
                m.face(outer, tip, base, inner, m.body, .46f * alpha);
                m.face(outer, tip, lip, rim, m.core, .86f * alpha);
            }
            rim = lip;
            outer = tip;
            inner = base;
        }
    }

    private static void arms(IntentMesh m, Pose pose, Matrix4f body, Motion motion, double t, float size) {
        Vec3 left = pose.left, right = pose.right(), dir = pose.dir, sheath = pose.sheath;
        if (motion != null && motion != Motion.SEAL) trail(m, motion, t, pose);
        Vec3 leftShoulder = shoulder(body, size, -1);
        Vec3 holding = left.add(sheath.scale(.118));
        Vec3 leftElbow = bentElbow(leftShoulder, holding, -1);
        Vec3 leftPalm = sheath.cross(Y).normalize().scale(-1);
        Vec3 edge = pose.edge();
        Vec3 hand = right, elbow = pose.elbow, grip = dir, palm = edge.cross(dir);
        Vec3 rightShoulder = shoulder(body, size, 1);
        if (pose.sign > 0) {
            // Lead with the elbow so the sheath travels below the forearm throughout the lift.
            double lifted = pose.sign * ease(.56 + (left.x - HIP.x) / (RAISED.x - HIP.x));
            leftElbow = leftElbow.lerp(holding.add(-.565, .19, .23), lifted);
            double roll = 2.44 * lifted;
            leftPalm = leftPalm.scale(Math.cos(roll)).subtract(sheath.cross(leftPalm).scale(Math.sin(roll)));
            // The hilt stays fixed to the scabbard when the right hand lets go to form the seal.
            hand = right.lerp(SEAL_HAND, pose.sign);
            elbow = elbow.lerp(bentElbow(rightShoulder, hand, 1), pose.sign);
            grip = dir.lerp(X.scale(-1), pose.sign).normalize();
            palm = palm.lerp(grip.cross(Y).normalize(), pose.sign).normalize();
        }
        arm(m, -1, leftShoulder, leftElbow, holding, sheath, leftPalm, 0);
        arm(m, 1, rightShoulder, elbow, hand, grip, palm, pose.sign);
        Vec3 tip = left.add(sheath.scale(BLADE_LENGTH + .055));
        // Short sections keep the translucent sheath from sorting in front of its own crystals.
        int sections = motion == Motion.SEAL ? 4 : 1;
        for (int i = 0; i < sections; i++) {
            double from = (double) i / sections, to = (double) (i + 1) / sections;
            m.prism(left.lerp(tip, from), left.lerp(tip, to), .094 - .016 * from, .094 - .016 * to,
                    m.shadow, .72f);
        }
        m.ring(left, sheath, .114, .032, m.trim, .85f);
        for (double d : new double[]{.16, .21, BLADE_LENGTH - .07}) {
            double radius = .102 - .012 * d;
            m.prism(left.add(sheath.scale(d)), left.add(sheath.scale(d + .026)), radius, radius, m.trim, .8f);
        }
        m.prism(tip, tip.add(sheath.scale(.055)), .086, .064, m.trim, .85f);
        if (motion == Motion.SEAL && pose.exposed == 0) {
            Vec3 front = sheath.cross(Y).normalize();
            for (int i = 0; i < 3; i++) {
                Vec3 jewel = left.add(sheath.scale(.33 + .36 * i));
                m.prism(jewel, jewel.add(sheath.scale(.056)), .103, .103, m.body, .8f);
                m.gem(jewel.add(sheath.scale(.028)).add(front.scale(.105)), .044, .079,
                        charged(t, i) ? m.core : m.trim, .98f);
            }
            if (t > RELEASE) {
                // Leave the ring at the release point as the arm returns to the hip.
                Pose cast = sealPose(RELEASE);
                Vec3 origin = cast.left.add(cast.sheath.scale(BLADE_LENGTH + .11));
                double spread = (t - RELEASE) / (1 - RELEASE);
                m.ring(origin.add(0, 0, -.42 * spread), Z, .1 + .55 * spread,
                        .043, m.core, (float) (1 - spread));
            }
        }
        Vec3 guard = pose.guard();
        m.prism(right.subtract(dir.scale(.27)), guard, .038, .034, m.shadow, .83f);
        m.ring(guard, dir, .147, .046, m.core, .87f);
        // The wide face lies flat through the horizontal cut. Its bright lip leads to the right.
        blade(m, guard, dir, edge, pose.exposed);
    }

    private record BladeSide(Vec3 spine, Vec3 ridge, Vec3 bevel, Vec3 edge) {
        void join(IntentMesh m, BladeSide next, boolean point) {
            m.face(spine, next.spine, next.ridge, ridge, m.shadow, .74f);
            m.face(ridge, next.ridge, next.bevel, bevel, point ? m.trim : m.body, .56f);
            m.face(bevel, next.bevel, next.edge, edge, m.core, .85f);
        }
    }

    private static double bladeWidth(double u) {
        double t = Math.max(0, (u - YOKOTE) / (1 - YOKOTE));
        return (BASE_WIDTH - .019 * u) * (1 - .5 * t * t * (1 + t * t));
    }

    static void blade(IntentMesh m, Vec3 guard, Vec3 dir, Vec3 edge) {
        blade(m, guard, dir, edge, 1);
    }

    private static void blade(IntentMesh m, Vec3 guard, Vec3 dir, Vec3 edge, double exposed) {
        if (exposed <= 0) return;
        Vec3 normal = dir.cross(edge);
        BladeSide front = null, rear = null;
        // More samples per unit length at the kissaki, where the edge turns up to meet the spine.
        int bodySteps = 12, tipSteps = 12;
        for (int i = 0; i <= bodySteps + tipSteps; i++) {
            // Clip the last section at the mouth without rescaling the blade.
            double u = Math.min(exposed, i <= bodySteps ? YOKOTE * i / bodySteps
                    : Mth.lerp((i - bodySteps) / (double) tipSteps, YOKOTE, 1));
            double t = Math.max(0, (u - YOKOTE) / (1 - YOKOTE));
            double width = bladeWidth(u);
            double thickness = .11 * width;
            Vec3 back = bladeBack(guard, dir, edge, u);
            Vec3 ridge = back.add(edge.scale(width * .29 * Math.max(0, 1 - 1.65 * t * t)));
            Vec3 bevel = back.add(edge.scale(width * (.84 - .15 * t)));
            Vec3 lip = back.add(edge.scale(width));
            Vec3 spineOffset = normal.scale(.59 * thickness);
            Vec3 ridgeOffset = normal.scale(thickness);
            Vec3 bevelOffset = normal.scale(.28 * thickness);
            BladeSide a = new BladeSide(back.add(spineOffset), ridge.add(ridgeOffset), bevel.add(bevelOffset), lip);
            BladeSide b = new BladeSide(back.subtract(spineOffset), ridge.subtract(ridgeOffset), bevel.subtract(bevelOffset), lip);
            if (i > 0) {
                front.join(m, a, i > bodySteps);
                rear.join(m, b, i > bodySteps);
                m.face(front.spine, a.spine, b.spine, rear.spine, m.shadow, .92f);
            }
            if (u >= exposed) break;
            front = a;
            rear = b;
        }
    }

    private static Vec3 bentElbow(Vec3 shoulder, Vec3 wrist, int side) {
        Vec3 reach = wrist.subtract(shoulder);
        Vec3 axis = reach.normalize();
        Vec3 pole = new Vec3(side, -.85, .45);
        Vec3 bend = pole.subtract(axis.scale(pole.dot(axis))).normalize();
        double offset = Math.sqrt(Math.max(.008, .66 * .66 - .25 * reach.lengthSqr()));
        return shoulder.lerp(wrist, .48).add(bend.scale(offset));
    }

    private static void arm(IntentMesh m, int side, Vec3 shoulder, Vec3 elbow, Vec3 wrist, Vec3 grip, Vec3 palm, double sign) {
        m.prism(shoulder, elbow, .174, .105, m.shadow, .51f);
        for (int i = 0; i < 5; i++) {
            double t = .25 + .135 * i;
            m.prism(shoulder.lerp(elbow, t), shoulder.lerp(elbow, t + .082),
                    .184 - .057 * t, .168 - .057 * t, m.body, .56f);
        }
        Vec3 axis = wrist.subtract(elbow).normalize();
        Vec3 outside = axis.cross(Y).normalize().scale(side);
        Vec3 up = outside.cross(axis).scale(side);
        m.prism(elbow, wrist, .146, .083, m.shadow, .55f);
        for (int i = 0; i < 3; i++) {
            Vec3 root = wrist.lerp(elbow, .17 + .13 * i).add(up.scale(-.055 * i));
            Vec3 bow = elbow.add(outside.scale(.36)).add(up.scale(-.22 - .055 * i)).add(axis.scale(.32));
            Vec3 peak = elbow.add(outside.scale(.31 - .06 * i)).add(up.scale(.30 - .16 * i)).subtract(axis.scale(.14));
            m.crest(root, bow, peak, .101, -side, 5);
        }
        Vec3 cuff = wrist.lerp(elbow, .2);
        m.ring(cuff, wrist.subtract(elbow), .143, .024, m.trim, .89f);
        // Grip runs from the little finger at the pommel to the index finger beside the guard.
        m.prism(wrist.subtract(grip.scale(.096)), wrist.add(grip.scale(.097)), .086, .097, m.shadow, .86f);
        Vec3 curl = grip.cross(palm).scale(side);
        for (int i = 0; i < 4; i++) {
            Vec3 joint = wrist.add(grip.scale(.078 - .05 * i));
            Vec3 knuckle = joint.add(palm.scale(.071)).add(curl.scale(.06));
            Vec3 end = joint.add(curl.scale(.084)).subtract(palm.scale(.034));
            if (sign > 0 && i < 2) {
                // Index and middle fingers straighten together, the last two stay curled.
                Vec3 base = joint.add(.016, .06, -.018);
                Vec3 mid = base.add(.009, .116, -.012);
                knuckle = knuckle.lerp(mid, sign);
                end = end.lerp(mid.add(.008, .112 + .014 * i, -.008), sign);
                m.prism(joint.add(palm.scale(.092)).lerp(base, sign), knuckle, .032, .026, m.trim, .9f);
            } else {
                m.prism(joint.add(palm.scale(.092)), knuckle, .032, .027, m.trim, .78f);
            }
            m.prism(knuckle, end, .028, .021, sign > 0 && i < 2 ? m.core : m.body, .85f);
        }
        Vec3 thumb = wrist.add(grip.scale(.096)).subtract(palm.scale(.074));
        m.prism(wrist.subtract(curl.scale(.082)), thumb, .049, .041, m.body, .92f);
        m.prism(thumb, wrist.add(grip.scale(.045)).subtract(palm.scale(.077)).add(curl.scale(.059)),
                .041, .028, m.trim, .91f);
    }

    static void firstPerson(PoseStack pose, MultiBufferSource buffers, IntentClient.View view, float partial) {
        var motion = view.motion(partial);
        float burst = view.burstAge(view.time(), partial);
        if (burst >= 0) {
            var mesh = new IntentMesh(vertices(buffers), pose.last().pose(), view.tint, .76f);
            IntentBurst.draw(mesh, burst, true);
        }
        if (motion == null) return;
        double t = view.age(IntentClient.startTick(view.gesture), partial) / motion.duration;
        firstPersonEffect(vertices(buffers), pose.last().pose(), view.tint, motion, t);
    }

    private static boolean charged(double t, int index) {
        return t >= .40 + .10 * index && t < .80;
    }

    static void firstPersonEffect(VertexConsumer out, Matrix4f matrix, int tint, Motion motion, double t) {
        float alpha = (float) ((motion == Motion.SEAL ? .72 : .96) * Math.sin(Math.PI * t));
        var m = new IntentMesh(out, matrix, tint, alpha);
        if (motion == Motion.SEAL) {
            double raise = lift(t);
            Vec3 base = new Vec3(-.34, -.56, -.76).lerp(EYE_MOUTH, raise);
            Vec3 tip = new Vec3(-1.06, -.78, -.79).lerp(EYE_TIP, raise);
            Vec3 axis = tip.subtract(base).normalize();
            m.prism(base.subtract(axis.scale(.21)), base, .023, .026, m.shadow, .86f);
            m.prism(base, tip, .047, .035, m.shadow, .71f);
            m.ring(base, axis, .085, .022, m.trim, .85f);
            for (int i = 0; i < 3; i++) {
                Vec3 gem = base.lerp(tip, .22 + .27 * i).add(0, 0, .036);
                m.gem(gem, .016, .031, charged(t, i) ? m.core : m.body, .94f);
            }
            if (t > RELEASE) {
                double spread = (t - RELEASE) / (1 - RELEASE);
                m.ring(EYE_TIP.add(0, 0, -.25 * spread), Z,
                        .045 + .21 * spread, .014, m.core, (float) (1 - spread));
            }
            return;
        }
        firstPersonCut(m, motion, t);
    }

    // Define the cut in camera slopes so the closest part brushes the reticle at any FOV.
    private static Vec3 cutPoint(boolean sweep, double u) {
        double q = 2 * u - 1;
        double depth = .38 + .24 * q * q;
        double x = (sweep ? 1.43 : .86) * q;
        double y = .008 + (sweep ? -.14 * q * q : .67 * q - .065 * q * q);
        return new Vec3(x * depth, y * depth, -depth);
    }

    private static void firstPersonCut(IntentMesh m, Motion motion, double t) {
        boolean sweep = motion == Motion.SWEEP;
        double head = phase(strokeTime(motion, t));
        double tail = phase(strokeTime(motion, t - (sweep ? .27 : .17)));
        if (!sweep) {
            double flash = 1 - ease(head / .23);
            if (flash > 0) {
                Vec3 mouth = cutPoint(false, .065);
                m.ring(mouth, new Vec3(.8, .7, .65), .041, .005, m.trim, (float) flash);
                m.gem(mouth, .008, .033, m.core, (float) flash);
            }
        }
        double length = Math.abs(head - tail);
        if (length < .001) return;
        double size = Math.min(1, length * 4);
        Vec3 previous = cutPoint(sweep, tail);
        Vec3 rim = previous, lip = previous, filament = previous, inner = previous;
        // The bright cutting edge and its translucent wake taper together at both ends.
        for (int i = 1; i <= 24; i++) {
            double f = i / 24.0;
            double u = Mth.lerp(f, tail, head);
            Vec3 point = cutPoint(sweep, u);
            // Use the projected tangent, independent of the changing distance to the eye.
            Vec3 normal = Z.cross(point.scale(-previous.z).add(previous.scale(point.z))).normalize();
            double taper = Math.sin(Math.PI * f) * (.4 + f) * size;
            Vec3 offset = normal.scale(taper * (sweep ? .041 : .036));
            Vec3 nextRim = point.add(offset);
            Vec3 nextLip = point.add(offset.scale(.14));
            Vec3 nextFilament = point.add(offset.scale(1.34));
            Vec3 nextInner = point.add(offset.scale(1.28));
            m.face(previous, point, nextRim, rim, m.body, .42f);
            m.face(previous, point, nextLip.lerp(nextRim, .21), lip.lerp(rim, .21), m.trim, .55f);
            m.face(previous, point, nextLip, lip, m.core, 1);
            m.face(filament, nextFilament, nextInner, inner, m.trim, .75f);
            previous = point;
            rim = nextRim;
            lip = nextLip;
            filament = nextFilament;
            inner = nextInner;
        }
    }
}
