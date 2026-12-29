package com.lanzr.hexblade.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

import static com.lanzr.hexblade.client.IntentMesh.Y;
import static com.lanzr.hexblade.client.IntentMesh.Z;

/** A frozen player skin or a crystal avatar breaks into the same short-lived fragments. */
final class DoubleTransition {
    static final int ARRIVE = 6, LEAVE = 14;
    private static final Vec3 HEART = new Vec3(0, 1, 0);

    private DoubleTransition() {}

    private static float smooth(double t) {
        return (float) Mth.smoothstep(Mth.clamp(t, 0, 1));
    }

    static float flash(float age) {
        return 1 - smooth((age - 2) / 4);
    }

    // Center and half axes in blocks, relative to the projection's feet, independent of the camera.
    private record Box(Vec3 center, Vec3 x, Vec3 y, Vec3 z) {
        static Box from(Matrix4f pose, ModelPart.Cube cube) {
            var c = pose.transformPosition(new Vector3f(cube.minX + cube.maxX, cube.minY + cube.maxY,
                    cube.minZ + cube.maxZ).mul(1 / 32f));
            return new Box(new Vec3(c.x, c.y, c.z),
                    new Vec3(pose.m00(), pose.m01(), pose.m02()).scale((cube.maxX - cube.minX) / 32),
                    new Vec3(pose.m10(), pose.m11(), pose.m12()).scale((cube.maxY - cube.minY) / 32),
                    new Vec3(pose.m20(), pose.m21(), pose.m22()).scale((cube.maxZ - cube.minZ) / 32));
        }

        void draw(IntentMesh m, Vec3 at, double scale, int face, int side, float alpha) {
            Vec3 a = x.scale(scale), b = y.scale(scale), c = z.scale(scale);
            Vec3 lo = at.subtract(b), hi = at.add(b);
            Vec3 p = lo.subtract(a).subtract(c), q = lo.add(a).subtract(c);
            Vec3 r = lo.add(a).add(c), s = lo.subtract(a).add(c);
            Vec3 P = hi.subtract(a).subtract(c), Q = hi.add(a).subtract(c);
            Vec3 R = hi.add(a).add(c), S = hi.subtract(a).add(c);
            m.face(p, q, r, s, face, alpha);
            m.face(P, Q, R, S, side, alpha);
            m.face(p, q, Q, P, face, alpha);
            m.face(q, r, R, Q, side, alpha);
            m.face(r, s, S, R, face, alpha);
            m.face(s, p, P, S, side, alpha);
        }
    }

    static final class Shape {
        private final List<Box> parts = new ArrayList<>(6);

        Shape(PlayerModel<?> model, PoseStack local) {
            ModelPart.Visitor capture = (pose, name, index, cube) -> parts.add(Box.from(pose.pose(), cube));
            model.head.visit(local, capture);
            model.body.visit(local, capture);
            model.rightArm.visit(local, capture);
            model.leftArm.visit(local, capture);
            model.rightLeg.visit(local, capture);
            model.leftLeg.visit(local, capture);
        }

        private void silhouette(IntentMesh m, float light) {
            for (Box box : parts) {
                box.draw(m, box.center, 1.26, m.body, m.body, .10f * light);
                box.draw(m, box.center, 1.15, m.trim, m.body, .21f * light);
                box.draw(m, box.center, 1.08, 0xffffff, m.core, light);
            }
        }

        void arrive(PoseStack pose, MultiBufferSource buffers, Vec3 relative, int tint, int index, float age, float fade) {
            float light = flash(age);
            if (light <= 0) return;
            pose.pushPose();
            pose.translate(relative.x, relative.y, relative.z);
            var mesh = new IntentMesh(IntentMesh.vertices(buffers), pose.last().pose(), tint, fade);
            silhouette(mesh, light);
            // Fast, asymmetric rays and stray sparks. No ring or persistent geometry.
            double spread = 1 - Math.pow(1 - age / ARRIVE, 3);
            float strength = 1 - smooth((age - 2) / 4);
            for (int i = 0; i < 32; i++) {
                double angle = index * 1.37 + i * 2.399963;
                Vec3 dir = new Vec3(Math.cos(angle), .84 * Math.sin(angle), .63 * Math.sin(i * 3.7)).normalize();
                double reach = (.68 + .78 * ((i * 13) % 31) / 30.0) * spread;
                Vec3 tip = HEART.add(dir.scale(reach));
                Vec3 tail = tip.subtract(dir.scale(Math.min(reach, (.16 + .14 * (i % 4)) * strength)));
                Vec3 side = dir.cross(Z).normalize().scale((.019 + .014 * (i % 3)) * strength);
                Vec3 ridge = tail.lerp(tip, .72);
                mesh.face(tail, ridge.add(side), tip, ridge.subtract(side), mesh.body, .86f * strength);
                side = side.scale(.32);
                mesh.face(tail, ridge.add(side), tip, ridge.subtract(side), mesh.core, strength);
                if (i % 3 == 0) mesh.gem(tip, .024 * strength, .04 * strength, mesh.trim, strength);
            }
            pose.popPose();
        }
    }

    @FunctionalInterface
    private interface Silhouette {
        void draw(IntentMesh mesh, float light);
    }

    // Capture the transformed armor, fingers and blade only once, when the release ends.
    // IntentMesh emits position/color quads. The flash uses its own tint and opacity.
    static final class AvatarSurface implements VertexConsumer {
        private final List<Vec3> points = new ArrayList<>();

        @Override public VertexConsumer vertex(double x, double y, double z) {
            points.add(new Vec3(x, y, z));
            return this;
        }

        @Override public VertexConsumer color(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer uv(float u, float v) { return this; }
        @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
        @Override public VertexConsumer uv2(int u, int v) { return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { return this; }
        @Override public void endVertex() {}
        @Override public void defaultColor(int r, int g, int b, int a) {}
        @Override public void unsetDefaultColor() {}

        private void silhouette(IntentMesh mesh, float light) {
            for (int i = 0; i < points.size(); i += 4) {
                mesh.face(points.get(i), points.get(i + 1), points.get(i + 2), points.get(i + 3),
                        mesh.core, .58f * light);
            }
        }
    }

    private record Shard(Box box, Vec3 drift, double lift, double waitTicks, double size) {}

    /** Baked once at removal. No reference to a player, live model or history survives. */
    static final class Dissolve {
        private Silhouette silhouette;
        private final List<Shard> shards = new ArrayList<>(128);

        Dissolve(Shape shape, int index) {
            silhouette = shape::silhouette;
            for (Box part : shape.parts) {
                int nx = divisions(part.x), ny = divisions(part.y), nz = divisions(part.z);
                Vec3 x = part.x.scale(1.0 / nx), y = part.y.scale(1.0 / ny), z = part.z.scale(1.0 / nz);
                for (int i = 0; i < nx; i++) for (int j = 0; j < ny; j++) for (int k = 0; k < nz; k++) {
                    Vec3 c = part.center.add(x.scale(2 * i + 1 - nx)).add(y.scale(2 * j + 1 - ny))
                            .add(z.scale(2 * k + 1 - nz));
                    add(new Box(c, x, y, z), index);
                }
            }
        }

        Dissolve(AvatarSurface armor) {
            silhouette = armor::silhouette;
            int faces = armor.points.size() / 4;
            int count = Math.min(180, faces);
            for (int i = 0; i < count; i++) {
                int j = 4 * (i * faces / count);
                var a = armor.points.get(j);
                var b = armor.points.get(j + 1);
                var c = armor.points.get(j + 2);
                var d = armor.points.get(j + 3);
                Vec3 center = a.add(b).add(c).add(d).scale(.25);
                Vec3 x = b.subtract(a).normalize().scale(.048);
                Vec3 y = d.subtract(a).normalize().scale(.065);
                add(new Box(center, x, y, x.cross(y).normalize().scale(.024)), 0);
            }
        }

        private void add(Box box, int index) {
            int n = shards.size() + index * 67;
            double angle = n * 2.399963;
            Vec3 dir = new Vec3(Math.cos(angle), .35 * Math.sin(n * 1.31), Math.sin(angle))
                    .add(box.center.x * 2, 0, box.center.z * 2).normalize();
            Vec3 drift = dir.scale(.19 + .81 * ((n * 17) % 41) / 40);
            shards.add(new Shard(box, drift, .28 + .84 * ((n * 7) % 19) / 18,
                    .85 + .15 * (n % 11), .009 + .004 * (n % 5)));
        }

        private static int divisions(Vec3 axis) {
            return Mth.clamp((int) Math.round(axis.length() * 13), 1, 4);
        }

        void draw(PoseStack pose, MultiBufferSource buffers, Vec3 relative, int tint, float age) {
            if (age < 0 || age >= LEAVE) return;
            float fade = Mth.clamp((float) (relative.add(HEART).length() - .8) * 2, 0, 1);
            if (fade <= 0) return;
            pose.pushPose();
            pose.translate(relative.x, relative.y, relative.z);
            var m = new IntentMesh(IntentMesh.vertices(buffers), pose.last().pose(), tint, fade);
            if (age >= 3) silhouette = null;
            else if (silhouette != null) silhouette.draw(m, 1 - smooth((age - 1) / 2));
            if (age >= 1) {
                int core = FastColor.ARGB32.lerp(smooth((age - 1) / 4), m.core, m.body);
                for (var shard : shards) {
                    double t = Mth.clamp((age - shard.waitTicks) / (6 - shard.waitTicks), 0, 1);
                    double rise = Mth.clamp((age - shard.waitTicks) / (LEAVE - shard.waitTicks), 0, 1);
                    double spread = .77 * (1 - (1 - t) * (1 - t)) + .23 * rise;
                    Vec3 at = shard.box.center.add(shard.drift.scale(spread)).add(Y.scale(shard.lift * rise));
                    float ember = 1 - smooth((age - 6 - shard.waitTicks) / (LEAVE - 6 - shard.waitTicks));
                    if (t < .32) {
                        float intact = 1 - smooth(t / .32);
                        shard.box.draw(m, at, .96 * intact, m.core, m.trim, .74f * intact);
                    }
                    if (t <= 0) continue;
                    double s = shard.size * ember * smooth(t / .16);
                    if (t < 1) {
                        Vec3 velocity = shard.drift.add(0, .28 * shard.lift, 0).normalize();
                        Vec3 side = velocity.cross(Math.abs(velocity.z) > .9 ? Y : Z).normalize().scale(s);
                        Vec3 tail = at.subtract(velocity.scale(s * (3 + 9 * (1 - t))));
                        Vec3 tip = at.add(velocity.scale(s * 1.6));
                        m.face(tail, at.add(side), tip, at.subtract(side), m.body, .78f * (1 - smooth(t)));
                        side = side.scale(.32);
                        m.face(tail, at.add(side), tip, at.subtract(side), m.core, 1 - smooth(t));
                    }
                    m.gem(at, s, s * (1.3 + shard.lift), core, ember);
                    if (shard.size > .019) m.gem(at, s * .55, s * 1.55, m.core, ember);
                }
            }
            pose.popPose();
        }
    }
}
