package com.lanzr.hexblade.client;

import com.lanzr.hexblade.client.KatanaSlashEffect.Color;
import com.lanzr.hexblade.items.PythagoreanBladeItem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/** Local +Y runs from the mouth to the tip. Cull the far inlays during the fade. */
final class PhantomScabbard extends RenderType {
    private static final RenderType TYPE = create("hexblade_phantom_scabbard",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 4096, false, true,
            CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY).createCompositeState(false));

    private PhantomScabbard() {
        super("hexblade_phantom_scabbard", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                4096, false, true, () -> {}, () -> {});
    }

    static void render(MultiBufferSource buffers, Matrix4f pose, float alpha, int lit, int tint) {
        var mesh = new Mesh(buffers.getBuffer(TYPE), pose, alpha);
        // A flared jade throat, three separate settings and a long tapered gold inlay.
        mesh.band(0.006F, 0.020F, 0.078F, 0.046F, 0xEFD398, 0xAE834B);
        mesh.band(0.020F, 0.054F, 0.074F, 0.043F, 0x279989, 0x55DAB2);
        mesh.band(0.054F, 0.350F, 0.068F, 0.038F, 0x102535, 0x275360);
        mesh.band(0.350F, 0.367F, 0.065F, 0.040F, 0xD6B678, 0xFFEBB9);
        mesh.band(0.367F, 0.399F, 0.057F, 0.036F, 0x16645F, 0x40B89D);
        mesh.band(0.399F, 1.105F, 0.047F, 0.030F, 0x102633, 0x245764);
        mesh.band(1.105F, 1.122F, 0.049F, 0.032F, 0xDBBD78, 0xB39355);
        mesh.band(1.122F, 1.166F, 0.051F, 0.034F, 0x25897E, 0x51C6AE);
        for (int side : new int[]{-1, 1}) {
            mesh.stripe(side * 0.064F, 0.054F, side * 0.064F, 0.350F, 0.004F, 0.039F, 0x3DAD97);
            mesh.stripe(side * 0.060F, 0.054F, 0, 0.120F, 0.003F, 0.040F, 0xD9B773);
            mesh.stripe(0, 0.284F, side * 0.060F, 0.350F, 0.003F, 0.040F, 0xD9B773);
            mesh.stripe(side * 0.060F, 0.140F, 0, 0.202F, 0.006F, 0.040F, 0x256462);
            mesh.stripe(0, 0.202F, side * 0.060F, 0.264F, 0.006F, 0.040F, 0x256462);
            mesh.stripe(side * 0.043F, 0.399F, 0, 0.532F, 0.004F, 0.031F, 0xCBA96A);
            mesh.stripe(side * 0.041F, 0.452F, side * 0.041F, 1.105F, 0.003F, 0.031F, 0x338C85);
            mesh.stripe(0, 0.980F, side * 0.043F, 1.105F, 0.004F, 0.031F, 0xCBA96A);
        }
        mesh.diamond(0, 0.450F, 0.033F, 0.017F, 0.048F, new Color(0x338C85));
        mesh.diamond(0, 0.202F, 0.041F, 0.046F, 0.063F, new Color(0x187F76));
        Color bright = new Color(0x56FFDB).tinted(tint);
        Color core = new Color(0xCCFFF6).tinted(tint);
        for (int i = 0; i < PythagoreanBladeItem.GEMS; i++) {
            // Mirror the same two–one–two layout on both faces.
            float x = i == 2 ? 0 : (i == 0 || i == 3 ? -0.033F : 0.033F);
            float y = i == 2 ? 0.202F : i < 2 ? 0.108F : 0.296F;
            float size = i == 2 ? 1.28F : 1;
            mesh.diamond(x, y, 0.042F, 0.026F * size, 0.038F * size, new Color(0xEDCB88));
            mesh.diamond(x, y, 0.044F, 0.022F * size, 0.032F * size, new Color(0x07121F));
            mesh.diamond(x, y, 0.046F, 0.018F * size, 0.027F * size, i < lit ? bright : new Color(0x225062));
            mesh.diamond(x, y - 0.003F, 0.048F, 0.010F * size, 0.017F * size, i < lit ? core : new Color(0x427383));
        }
    }

    private record Mesh(VertexConsumer buffer, Matrix4f pose, float alpha) {
        void point(float x, float y, float z, Color c) {
            buffer.vertex(pose, x, y, z).color(c.red(), c.green(), c.blue(), alpha).endVertex();
        }

        void stripe(float x1, float y1, float x2, float y2, float w, float z, int rgb) {
            var color = new Color(rgb);
            for (int side = -1; side <= 1; side += 2) {
                point(x1 - side * w, y1, side * z, color);
                point(x1 + side * w, y1, side * z, color);
                point(x2 + side * w, y2, side * z, color);
                point(x2 - side * w, y2, side * z, color);
            }
        }

        void diamond(float x, float y, float z, float w, float h, Color color) {
            for (int side = -1; side <= 1; side += 2) {
                point(x, y - h, side * z, color);
                point(x + side * w, y, side * z, color);
                point(x, y + h, side * z, color);
                point(x - side * w, y, side * z, color);
            }
        }

        void band(float start, float end, float w, float d, int broad, int rim) {
            Color face = new Color(broad);
            Color edge = new Color(rim);
            for (int side = -1; side <= 1; side += 2) {
                float x = side * w, z = side * d;
                point(-x, start, z, face);
                point(x, start, z, face);
                point(x, end, z, face);
                point(-x, end, z, face);

                point(x, start, z, edge);
                point(x, start, -z, edge);
                point(x, end, -z, edge);
                point(x, end, z, edge);

                float y = side > 0 ? end : start;
                point(-w, y, z, edge);
                point(w, y, z, edge);
                point(w, y, -z, edge);
                point(-w, y, -z, edge);
            }
        }
    }
}
