package com.lanzr.hexblade.client;

import com.lanzr.hexblade.HexBlade;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/** Draw all katana effects in one batch after clouds, with world depth testing. */
@Mod.EventBusSubscriber(modid = HexBlade.ID, value = Dist.CLIENT)
public final class BladeEffects {
    private static final List<TimedEffect> ACTIVE = new ArrayList<>();

    private BladeEffects() {}

    @FunctionalInterface
    interface Effect {
        void draw(BufferBuilder buffer, Vec3 camera, float age);
    }

    private record TimedEffect(long created, int lifetime, Effect effect) {}

    static void add(int lifetime, Effect effect) {
        var level = Minecraft.getInstance().level;
        if (level != null) ACTIVE.add(new TimedEffect(level.getGameTime(), lifetime, effect));
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) ACTIVE.clear();
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER || ACTIVE.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        long tick = level.getGameTime();
        ACTIVE.removeIf(blade -> tick - blade.created >= blade.lifetime || tick < blade.created);
        if (ACTIVE.isEmpty()) return;

        // The weather pass already has the camera transform on the model-view stack.
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        // RGB supplies the emitted light. Alpha attenuates the scene beneath the violet edge.
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        try {
            Tesselator tessellator = Tesselator.getInstance();
            BufferBuilder buffer = tessellator.getBuilder();
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            Vec3 camera = event.getCamera().getPosition();
            for (var blade : ACTIVE) blade.effect.draw(buffer, camera, tick - blade.created + event.getPartialTick());
            tessellator.end();
        } finally {
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }

    static void flare(BufferBuilder buffer, Vec3 center, Vec3 axis, Vec3 side,
                      double length, double width, float light) {
        for (int direction = -1; direction <= 1; direction += 2) {
            Vec3 tip = center.add(axis.scale(direction * length));
            Vec3 left = center.add(side.scale(width));
            Vec3 right = center.subtract(side.scale(width));
            buffer.vertex(tip.x, tip.y, tip.z).color(0, 0, 0, 0).endVertex();
            buffer.vertex(left.x, left.y, left.z).color(0, 0, 0, 0).endVertex();
            buffer.vertex(center.x, center.y, center.z).color(light, light, light, light).endVertex();
            buffer.vertex(right.x, right.y, right.z).color(0, 0, 0, 0).endVertex();
        }
    }
}
