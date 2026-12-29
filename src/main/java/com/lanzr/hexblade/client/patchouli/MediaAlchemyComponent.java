package com.lanzr.hexblade.client.patchouli;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;
import vazkii.patchouli.client.book.page.PageEntity;

import java.util.List;
import java.util.function.UnaryOperator;

/** The ingredient grid, rotating preview and costs on a 116-pixel-wide book page. */
public final class MediaAlchemyComponent implements ICustomComponent {
    private static final ResourceLocation ICONS = new ResourceLocation("minecraft", "textures/gui/icons.png");
    private static final int INK = 0xff876b58;
    private static final int RULE = 0xffcbb69b;
    private static final int CELL = 18;

    // Populated by Patchouli from the template.
    private IVariable inputs;
    private IVariable entity;
    private IVariable dust;
    private transient EntityType<?> output;
    private transient Entity preview;
    private transient List<ItemStack> stacks;
    private transient int cost;
    private transient int x, y;

    @Override public void onVariablesAvailable(UnaryOperator<IVariable> resolve) {
        stacks = resolve.apply(inputs).asStream().map(value -> value.as(ItemStack.class)).toList();
        String id = resolve.apply(entity).asString();
        if (!id.isEmpty()) output = BuiltInRegistries.ENTITY_TYPE.getOptional(new ResourceLocation(id)).orElse(null);
        cost = resolve.apply(dust).asNumber().intValue();
    }

    @Override public void build(int x, int y, int page) {
        this.x = x;
        this.y = y;
    }

    @Override public void onDisplayed(IComponentRenderContext context) {
        var level = Minecraft.getInstance().level;
        if (output != null && level != null && (preview == null || preview.level() != level)) {
            preview = output.create(level);
        }
    }

    @Override public void render(GuiGraphics graphics, IComponentRenderContext context, float tick, int mouseX, int mouseY) {
        if (stacks.isEmpty()) return;
        drawInputs(graphics, context, mouseX, mouseY);

        int middle = y + 27;
        graphics.fill(x + 59, middle - 1, x + 72, middle + 2, INK);
        for (int i = 0; i < 6; i++) {
            graphics.fill(x + 68 + i, middle - 5 + i, x + 69 + i, middle + 6 - i, INK);
        }
        if (preview != null) {
            // A side-on quadruped extends well beyond the width of its collision box.
            float span = preview.getBbWidth() * (preview instanceof Animal ? 2.1f : 1.42f);
            float height = preview.getBbHeight();
            float scale = Math.min(34f / Math.max(1f, span), 40f / height);
            // Ghast tentacles hang below the bottom of the collision box.
            float offset = height * (output == EntityType.GHAST ? 0.1f : 0.5f);
            PageEntity.renderEntity(graphics, preview, x + 95, middle, context.getTicksInBook() + tick - 35, scale, offset);
            if (context.isAreaHovered(mouseX, mouseY, x + 76, y + 3, 39, 48)) {
                context.setHoverTooltipComponents(List.of(output.getDescription()));
            }
        }
        drawCost(graphics, context, mouseX, mouseY);
    }

    private void drawInputs(GuiGraphics graphics, IComponentRenderContext context, int mouseX, int mouseY) {
        int count = stacks.size();
        int columns = (int) Math.ceil(Math.sqrt(count));
        int rows = (count + columns - 1) / columns;
        // Keep full-size stacks through 3x3. Larger recipes (up to 5x5) fit in the same space.
        float scale = Math.min(1f, 3f / columns);
        int centerX = x + 28;
        int centerY = y + 27;
        int mx = (int) Math.floor((mouseX - centerX) / scale);
        int my = (int) Math.floor((mouseY - centerY) / scale);
        graphics.pose().pushPose();
        graphics.pose().translate(centerX, centerY, 0);
        graphics.pose().scale(scale, scale, 1);
        for (int i = 0; i < count; i++) {
            int row = i / columns;
            int inRow = Math.min(columns, count - row * columns);
            int left = (i % columns) * CELL - inRow * CELL / 2;
            int top = row * CELL - rows * CELL / 2;
            graphics.fill(left, top, left + CELL, top + CELL, RULE);
            graphics.fill(left + 1, top + 1, left + CELL - 1, top + CELL - 1, 0xfff6efdb);
            context.renderItemStack(graphics, left + 1, top + 1, mx, my, stacks.get(i));
        }
        graphics.pose().popPose();
    }

    private void drawCost(GuiGraphics graphics, IComponentRenderContext context, int mouseX, int mouseY) {
        var font = Minecraft.getInstance().font;
        String amount = cost + "×";
        int top = y + 58;
        int width = font.width(amount) + 2 + 9;
        int start = x + 58 - width / 2;
        int heart = start + width - 9;
        graphics.fill(x + 1, top + 5, start - 4, top + 6, RULE);
        graphics.fill(start + width + 4, top + 5, x + 115, top + 6, RULE);
        graphics.drawString(font, amount, start, top + 1, context.getTextColor(), false);
        graphics.blit(ICONS, heart, top, 16, 0, 9, 9);
        graphics.blit(ICONS, heart, top, 61, 0, 9, 9);
        if (context.isAreaHovered(mouseX, mouseY, start, top, width, 9)) {
            context.setHoverTooltipComponents(List.of(Component.translatable("hexblade.book.alchemy.cost", cost)));
        }
    }
}
