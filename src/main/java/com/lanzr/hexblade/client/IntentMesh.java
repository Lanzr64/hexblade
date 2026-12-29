package com.lanzr.hexblade.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.FastColor;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Low-poly crystal facets, all drawn into one depth-tested, translucent batch. */
final class IntentMesh {
    private static final class Glass extends RenderType {
        private static final RenderType TYPE = create("hexblade_intent", DefaultVertexFormat.POSITION_COLOR,
                VertexFormat.Mode.QUADS, 65536, false, true, CompositeState.builder()
                        .setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).createCompositeState(false));

        private Glass() {
            super("hexblade_intent", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                    65536, false, true, () -> {}, () -> {});
        }
    }

    static final Vec3 X = new Vec3(1, 0, 0), Y = new Vec3(0, 1, 0), Z = new Vec3(0, 0, 1);
    private final VertexConsumer out;
    private final Matrix4f pose;
    private final float opacity;
    final int body, shadow, trim, core;

    static VertexConsumer vertices(MultiBufferSource buffers) {
        return buffers.getBuffer(Glass.TYPE);
    }

    static int avatarTint(int pigment) {
        return FastColor.ARGB32.lerp(.18f, pigment | 0xff000000, 0xffffffff);
    }

    IntentMesh(VertexConsumer out, Matrix4f pose, int pigment, float opacity) {
        int color = avatarTint(pigment);
        this.out = out;
        this.pose = pose;
        this.opacity = opacity;
        this.body = FastColor.ARGB32.lerp(.09f, color, 0xffffff);
        this.shadow = FastColor.ARGB32.lerp(.56f, color, 0x060b25);
        this.trim = FastColor.ARGB32.lerp(.42f, color, 0xffffff);
        this.core = FastColor.ARGB32.lerp(.82f, color, 0xffffff);
    }

    private void vertex(Vec3 v, int color, float alpha) {
        out.vertex(pose, (float) v.x, (float) v.y, (float) v.z)
                .color(color >> 16 & 255, color >> 8 & 255, color & 255, (int) (255 * alpha * opacity)).endVertex();
    }

    void face(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, float alpha) {
        vertex(a, color, alpha);
        vertex(b, color, alpha);
        vertex(c, color, alpha);
        vertex(d, color, alpha);
    }

    // Curved crystal plate. The two bevels share a raised spine and a fine luminous edge.
    void crest(Vec3 root, Vec3 bow, Vec3 tip, double width, int side, int steps) {
        Vec3 outer = root, inner = root, ridge = root, line = root;
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            Vec3 a = root.lerp(bow, t), b = bow.lerp(tip, t);
            Vec3 center = a.lerp(b, t);
            double radius = width * (1 - t) * (.54 + 2.4 * t);
            Vec3 across = b.subtract(a).cross(Z).normalize().scale(radius * side);
            Vec3 nextOuter = center.add(across);
            Vec3 nextInner = center.subtract(across);
            Vec3 nextRidge = center.add(0, 0, -.62 * radius);
            Vec3 nextLine = center.add(across.scale(.88));
            face(inner, nextInner, nextRidge, ridge, shadow, .71f);
            face(ridge, nextRidge, nextOuter, outer, body, .66f);
            face(line, nextLine, nextOuter, outer, core, .83f);
            outer = nextOuter;
            inner = nextInner;
            ridge = nextRidge;
            line = nextLine;
        }
    }

    // Six-sided tapered section with alternating light and dark facets.
    void prism(Vec3 from, Vec3 to, double r0, double r1, int color, float alpha) {
        Vec3 axis = to.subtract(from).normalize();
        Vec3 side = axis.cross(Math.abs(axis.z) < .9 ? Z : X).normalize();
        Vec3 up = axis.cross(side);
        Vec3 last = side;
        for (int i = 1; i <= 6; i++) {
            Vec3 edge = side.scale(Math.cos(i * Math.PI / 3)).add(up.scale(Math.sin(i * Math.PI / 3)));
            face(from.add(last.scale(r0)), to.add(last.scale(r1)), to.add(edge.scale(r1)), from.add(edge.scale(r0)),
                    i % 3 == 0 ? shadow : color, alpha);
            last = edge;
        }
    }

    void ring(Vec3 center, Vec3 normal, double radius, double thickness, int color, float alpha) {
        Vec3 side = normal.cross(Math.abs(normal.y) > .9 ? X : Y).normalize();
        Vec3 up = normal.normalize().cross(side);
        Vec3 last = up;
        for (int i = 1; i <= 6; i++) {
            Vec3 edge = side.scale(Math.sin(i * Math.PI / 3)).add(up.scale(Math.cos(i * Math.PI / 3)));
            face(center.add(last.scale(radius)), center.add(edge.scale(radius)),
                    center.add(edge.scale(radius - thickness)), center.add(last.scale(radius - thickness)), color, alpha);
            last = edge;
        }
    }

    void gem(Vec3 center, double width, double height, int color, float alpha) {
        Vec3 left = center.add(-width, 0, 0), right = center.add(width, 0, 0);
        Vec3 top = center.add(0, height, 0), bottom = center.add(0, -height, 0);
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 tip = center.add(0, 0, sign * width * .7);
            face(left, top, tip, bottom, color, alpha);
            face(right, top, tip, bottom, trim, alpha);
        }
    }
}
