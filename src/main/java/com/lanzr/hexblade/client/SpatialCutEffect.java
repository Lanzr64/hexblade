package com.lanzr.hexblade.client;

import com.lanzr.hexblade.HexBlade;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Slice the world color buffer after terrain and particles, before hands and HUD. */
@Mod.EventBusSubscriber(modid = HexBlade.ID, value = Dist.CLIENT)
public final class SpatialCutEffect {
    private static final int MAX_CUTS = 40;
    private static final List<Cut> CUTS = new ArrayList<>();
    static final int STRIDE = 7;
    private static final float[] LINES = new float[MAX_CUTS * STRIDE];
    private static final float[] PIGMENTS = new float[MAX_CUTS * 3];
    private static final float[] STRENGTHS = new float[MAX_CUTS];
    private static ShaderInstance shader;
    private static TextureTarget scene;
    private static long started;

    private record Cut(Vec3 start, Vec3 end, boolean caster, int color) {}

    static void writePigment(float[] colors, int index, int rgb) {
        int offset = index * 3;
        colors[offset] = (rgb >> 16 & 255) / 255f;
        colors[offset + 1] = (rgb >> 8 & 255) / 255f;
        colors[offset + 2] = (rgb & 255) / 255f;
    }

    private SpatialCutEffect() {}

    static void register(RegisterShadersEvent event) {
        shader = null;
        try {
            var id = new ResourceLocation(HexBlade.ID, "spatial_cut");
            event.registerShader(new ShaderInstance(event.getResourceProvider(), id, DefaultVertexFormat.POSITION),
                    loaded -> shader = loaded);
        } catch (IOException | RuntimeException e) {
            LogUtils.getLogger().warn("Spatial cut shader unavailable, keeping world blades", e);
        }
    }

    static float strength(Vec3 player, Vec3 start, Vec3 end, boolean caster) {
        if (caster) return 1;
        Vec3 axis = end.subtract(start);
        double lengthSq = axis.lengthSqr();
        double t = lengthSq == 0 ? 0 : Math.max(0, Math.min(1, player.subtract(start).dot(axis) / lengthSq));
        double distance = player.distanceTo(start.add(axis.scale(t)));
        if (distance <= 16) return 1;
        if (distance >= 32) return 0;
        double fade = (32 - distance) / 16;
        return (float) (fade * fade * (3 - 2 * fade));
    }

    static void add(Vec3 start, Vec3 end, int color, boolean caster) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || mc.player == null || shader == null) return;
        if (strength(mc.player.position(), start, end, caster) <= 0) return;
        long tick = level.getGameTime();
        if (CUTS.isEmpty() || tick - started > 1 || tick < started) {
            CUTS.clear();
            started = tick;
        }
        if (CUTS.size() < MAX_CUTS) CUTS.add(new Cut(start, end, caster, color));
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        CUTS.clear();
        if (scene != null) {
            scene.destroyBuffers();
            scene = null;
        }
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || CUTS.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        float age = mc.level.getGameTime() - started + event.getPartialTick();
        if (age < 0 || age >= 14 || shader == null) {
            CUTS.clear();
            return;
        }
        var target = mc.getMainRenderTarget();
        int w = target.width, h = target.height;
        if (w <= 0 || h <= 0 || GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) != target.frameBufferId
                || GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING) != target.frameBufferId) return;
        var transform = worldProjection(event.getProjectionMatrix(), event.getCamera());
        Vec3 camera = event.getCamera().getPosition();
        Vec3 viewer = mc.player.getPosition(event.getPartialTick());
        int count = 0;
        for (Cut cut : CUTS) {
            float amount = strength(viewer, cut.start, cut.end, cut.caster);
            if (amount > 0 && project(transform, cut.start.subtract(camera), cut.end.subtract(camera),
                    (float) w / h, LINES, count * STRIDE)) {
                writePigment(PIGMENTS, count, cut.color);
                STRENGTHS[count++] = amount;
            }
        }
        if (count == 0) return;

        if (scene == null || scene.width != w || scene.height != h || scene.isStencilEnabled() != target.isStencilEnabled()) {
            if (scene != null) scene.destroyBuffers();
            scene = new TextureTarget(w, h, true, Minecraft.ON_OSX);
            if (target.isStencilEnabled()) scene.enableStencil();
        }
        // Snapshot both attachments. A foreground block must also occlude the distorted image and halo.
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, scene.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, w, h, 0, 0, w, h,
                GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        target.bindWrite(true);
        var previous = RenderSystem.getShader();
        int texture = RenderSystem.getShaderTexture(0);
        int depth = RenderSystem.getShaderTexture(1);
        RenderSystem.setShaderTexture(0, scene.getColorTextureId());
        RenderSystem.setShaderTexture(1, scene.getDepthTextureId());
        RenderSystem.setShader(() -> shader);
        shader.safeGetUniform("Frame").set((float) w, (float) h, age, (float) count);
        var projection = event.getProjectionMatrix();
        // Cancel view bobbing baked into the perspective matrix before reconstructing 1/w.
        float scale = -projection.m22() / projection.m23();
        shader.safeGetUniform("DepthProjection").set(scale, projection.m32() + scale * projection.m33());
        shader.safeGetUniform("Pigments").set(PIGMENTS);
        shader.safeGetUniform("Cuts").set(LINES);
        shader.safeGetUniform("Strengths").set(STRENGTHS);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableBlend();
        try {
            var tess = Tesselator.getInstance();
            var buffer = tess.getBuilder();
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            buffer.vertex(-1, -1, 0).endVertex();
            buffer.vertex(1, -1, 0).endVertex();
            buffer.vertex(1, 1, 0).endVertex();
            buffer.vertex(-1, 1, 0).endVertex();
            tess.end();
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.setShaderTexture(1, depth);
            RenderSystem.setShader(() -> previous);
        }
    }

    static Matrix4f worldProjection(Matrix4f projection, Camera camera) {
        // In 1.20.1 camera-local +X points left and +Z forward. OpenGL expects right and backward.
        return new Matrix4f(projection).scale(-1, 1, -1)
                .rotate(new Quaternionf(camera.rotation()).conjugate());
    }

    // Clip at the camera before dividing by w. Coordinates are centered and measured in screen heights.
    static boolean project(Matrix4f transform, Vec3 start, Vec3 end, float aspect, float[] out, int index) {
        Vector4f a = transform.transform(new Vector4f((float) start.x, (float) start.y, (float) start.z, 1));
        Vector4f b = transform.transform(new Vector4f((float) end.x, (float) end.y, (float) end.z, 1));
        float near = 0.05f;
        if (a.w < near && b.w < near) return false;
        if (a.w < near) a.lerp(b, (near - a.w) / (b.w - a.w));
        if (b.w < near) b.lerp(a, (near - b.w) / (a.w - b.w));
        float ax = aspect * a.x / (2 * a.w), ay = a.y / (2 * a.w);
        float bx = aspect * b.x / (2 * b.w), by = b.y / (2 * b.w);
        float length = (float) Math.hypot(bx - ax, by - ay);
        if (!Float.isFinite(length) || length < 0.002f) return false;
        float nx = (ay - by) / length, ny = (bx - ax) / length;
        float offset = nx * ax + ny * ay;
        if (Math.abs(offset) > 0.5f * (aspect * Math.abs(nx) + Math.abs(ny))
                || Math.min(ax, bx) > aspect * 0.5f || Math.max(ax, bx) < -aspect * 0.5f
                || Math.min(ay, by) > 0.5f || Math.max(ay, by) < -0.5f) return false;
        out[index] = nx;
        out[index + 1] = ny;
        out[index + 2] = offset;
        out[index + 3] = length;
        out[index + 4] = ny * ax - nx * ay;
        // Reciprocal depth is affine along the projected segment.
        out[index + 5] = 1 / a.w;
        out[index + 6] = 1 / b.w;
        return true;
    }
}
