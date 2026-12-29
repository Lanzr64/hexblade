package com.lanzr.hexblade.client;

import com.lanzr.hexblade.network.IntentPackets.Motion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;

/** Capture actual avatar vertices before the GPU, without loading a level or starting Minecraft. */
public final class Preview implements VertexConsumer {
    private record Quad(float[] xyz, int rgba) {}
    private final ArrayList<Quad> faces = new ArrayList<>();
    private float[] xyz = new float[12];
    private int index, rgba;

    @Override public VertexConsumer vertex(double x, double y, double z) {
        xyz[index++] = (float) x;
        xyz[index++] = (float) y;
        xyz[index++] = (float) z;
        return this;
    }
    @Override public VertexConsumer color(int r, int g, int b, int a) {
        rgba = r << 24 | g << 16 | b << 8 | a;
        return this;
    }
    @Override public void endVertex() {
        if (index == 12) {
            if ((rgba & 255) != 0) faces.add(new Quad(xyz, rgba));
            xyz = new float[12];
            index = 0;
        }
    }
    @Override public VertexConsumer uv(float u, float v) { return this; }
    @Override public VertexConsumer uv2(int u, int v) { return this; }
    @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
    @Override public VertexConsumer normal(float x, float y, float z) { return this; }
    @Override public void defaultColor(int r, int g, int b, int a) { color(r,g,b,a); }
    @Override public void unsetDefaultColor() {}

    private void pose(Motion motion, double t) {
        pose(motion, t, -1);
    }

    private void pose(Motion motion, double t, float burst) {
        faces.clear();
        var view = new IntentClient.View();
        view.tint = 0x00c5c8;
        var stack = new PoseStack();
        stack.scale(1, -1, 1);
        float appear = burst < 0 ? 1 : Math.min(1, burst / 8);
        IntentAvatar.draw(stack, this, view, 20, 0, 0, motion, t, 1, appear, appear, burst);
        if (index != 0 || burst != 0 && faces.isEmpty()) throw new IllegalStateException("Incomplete mesh");
    }

    private void release(float tick, boolean eye) {
        if (!eye) {
            pose(null, 0, tick);
            return;
        }
        faces.clear();
        IntentBurst.draw(new IntentMesh(this, new org.joml.Matrix4f(), 0x00c5c8, .76f), tick, true);
        if (index != 0) throw new IllegalStateException("Incomplete release mesh");
    }

    private void eye(Motion motion, double t) {
        faces.clear();
        IntentAvatar.firstPersonEffect(this, new org.joml.Matrix4f(), 0x00c5c8, motion, t);
        if (index != 0) throw new IllegalStateException("Incomplete first person mesh");
    }

    private record Surface(Path2D path, double depth, Color color) {}

    private void snapshot(Path file, double degrees, double centerX, double y, double z, double scale) throws IOException {
        snapshot(file, degrees, 0, centerX, y, z, scale, 1000);
    }

    private void snapshot(Path file, double degrees, double elevation, double centerX, double y, double z,
                          double scale, int h) throws IOException {
        int w = 1280;
        var image = new BufferedImage(w * 2, h * 2, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.scale(2, 2);
        g.setPaint(new GradientPaint(0, 0, new Color(0x102033), 0, h, new Color(0x050914)));
        g.fillRect(0, 0, w, h);
        double c = Math.cos(Math.toRadians(degrees)), s = Math.sin(Math.toRadians(degrees));
        double cp = Math.cos(Math.toRadians(elevation)), sp = Math.sin(Math.toRadians(elevation));
        var polygons = new ArrayList<Surface>();
        for (Quad q : faces) {
            var path = new Path2D.Double();
            double depth = 0;
            for (int i = 0; i < 12; i += 3) {
                double x = q.xyz[i] - centerX, dz = q.xyz[i+2] - z;
                double rotated = x * s + dz * c, dy = q.xyz[i+1] - y;
                double d = rotated * cp - dy * sp;
                depth += d;
                double k = scale / (1 + d / 8);
                double px = w / 2.0 + (x * c - dz * s) * k, py = h / 2.0 - (dy * cp + rotated * sp) * k;
                if (i == 0) path.moveTo(px, py);
                else path.lineTo(px, py);
            }
            path.closePath();
            polygons.add(new Surface(path, depth, new Color(Integer.rotateRight(q.rgba, 8), true)));
        }
        polygons.sort(Comparator.comparingDouble(Surface::depth).reversed());
        for (var surface : polygons) {
            g.setColor(surface.color);
            g.fill(surface.path);
        }
        g.dispose();
        var result = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        var down = result.createGraphics();
        down.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        down.drawImage(image, 0, 0, w, h, null);
        down.dispose();
        ImageIO.write(result, "png", file.toFile());
    }

    private void bladeProfile(Path dir) throws IOException {
        faces.clear();
        var mesh = new IntentMesh(this, new PoseStack().last().pose(), 0x00c5c8, 1);
        double a = Math.toRadians(21);
        IntentAvatar.blade(mesh, Vec3.ZERO, new Vec3(-Math.cos(a), -Math.sin(a), 0),
                new Vec3(Math.sin(a), -Math.cos(a), 0));
        snapshot(dir.resolve("tip.png"), 0, 0, -.953, -.277, 0, 1660, 480);
    }

    // One frame is a face count and a sequence of four signed XYZ triples plus RGBA.
    private void frame(DataOutputStream out) throws IOException {
        out.writeInt(faces.size());
        for (Quad q : faces) {
            for (float v : q.xyz) {
                if (!Float.isFinite(v) || Math.abs(v) >= 8) throw new IllegalArgumentException("Invalid vertex");
                out.writeShort(Math.round(v * 4096));
            }
            out.writeInt(q.rgba);
        }
    }

    public static void main(String[] args) throws IOException {
        var preview = new Preview();
        Path dir = Path.of(args[0]);
        preview.pose(null, 0);
        preview.snapshot(dir.resolve("front.png"), 0, 0, -.34, -.65, 244);
        preview.snapshot(dir.resolve("head.png"), 0, 0, .66, -.5, 926);
        preview.snapshot(dir.resolve("side.png"), 80, 0, -.24, -.82, 258);
        preview.snapshot(dir.resolve("blade.png"), 0, -.55, -.27, -1.87, 510);
        var data = new ByteArrayOutputStream();
        try (var stream = new DataOutputStream(data)) {
            preview.frame(stream);
            for (boolean eye : new boolean[]{false, true}) {
                stream.writeUTF(eye ? "FP_BURST" : "BURST");
                stream.writeByte(IntentBurst.DURATION);
                for (int j = 0; j <= IntentBurst.DURATION * 3; j++) {
                    preview.release(j / 3f, eye);
                    preview.frame(stream);
                }
            }
            for (Motion motion : Motion.values()) {
                for (boolean firstPerson : new boolean[]{false, true}) {
                    stream.writeUTF((firstPerson ? "FP_" : "") + motion.name());
                    stream.writeByte(motion.duration);
                    for (int j = 0; j <= motion.duration * 3; j++) {
                        double t = (double) j / (motion.duration * 3);
                        if (firstPerson) preview.eye(motion, t);
                        else preview.pose(motion, t);
                        preview.frame(stream);
                    }
                }
            }
        }
        String html = Files.readString(Path.of(args[1])).replace("__MESH__", Base64.getEncoder().encodeToString(data.toByteArray()));
        Files.writeString(dir.resolve("index.html"), html);
        preview.release(6, false);
        preview.snapshot(dir.resolve("burst.png"), 0, 0, 0, -.55, 205);
        preview.release(6, true);
        preview.snapshot(dir.resolve("burst-eye.png"), 0, 0, 0, 0, -.72, 720 / (1.4 * .72), 720);
        preview.pose(Motion.SWEEP, .57);
        preview.snapshot(dir.resolve("sweep.png"), -17, 26, -.28, .03, -.8, 184, 1000);
        preview.snapshot(dir.resolve("overhead.png"), 0, 84, -.32, 0, -1.16, 189, 1000);
        preview.pose(Motion.SHEATHE, 1);
        preview.snapshot(dir.resolve("sheathed.png"), 0, 0, -.34, -.65, 244);
        preview.pose(Motion.DRAW, .15);
        preview.snapshot(dir.resolve("slide.png"), 0, 0, -.34, -.65, 244);
        preview.pose(Motion.DRAW, .30);
        preview.snapshot(dir.resolve("clear.png"), 0, 0, -.34, -.65, 244);
        preview.pose(Motion.DRAW, .68);
        preview.snapshot(dir.resolve("draw.png"), -25, -.3, .15, -.8, 177);
        preview.pose(Motion.SEAL, .745);
        preview.snapshot(dir.resolve("seal.png"), 0, 0, -.20, -.76, 252);
        preview.snapshot(dir.resolve("seal-back.png"), 180, 0, -.20, -.76, 252);
        preview.snapshot(dir.resolve("seal-side.png"), 56, 0, -.20, -.76, 252);
        preview.bladeProfile(dir);
    }
}
