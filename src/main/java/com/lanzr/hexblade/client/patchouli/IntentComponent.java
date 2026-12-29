package com.lanzr.hexblade.client.patchouli;

import com.lanzr.hexblade.client.IntentClient;
import com.lanzr.hexblade.intent.IntentClock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.IVariable;

import java.math.BigDecimal;
import java.util.function.UnaryOperator;

/** Resolve on render so changing servers does not leave stale numbers in a compiled book. */
public final class IntentComponent implements ICustomComponent {
    private transient int x, y;

    @Override public void onVariablesAvailable(UnaryOperator<IVariable> resolve) {}
    @Override public void onDisplayed(IComponentRenderContext context) {}
    @Override public void build(int x, int y, int page) {
        this.x = x;
        this.y = y;
    }

    @Override public void render(GuiGraphics graphics, IComponentRenderContext context, float tick, int mouseX, int mouseY) {
        var rules = IntentClient.rules();
        row(graphics, 0, "capacity", Long.toString(rules.cap() / IntentClock.UNIT));
        row(graphics, 1, "threshold", Long.toString(rules.threshold() / IntentClock.UNIT));
        row(graphics, 2, "regen", rate(rules.regen()));
        row(graphics, 3, "drain", rate(rules.drain()));
    }

    private static String rate(long value) {
        return BigDecimal.valueOf(value, 3).stripTrailingZeros().toPlainString();
    }

    private void row(GuiGraphics graphics, int index, String key, String number) {
        var font = Minecraft.getInstance().font;
        int line = y + index * 23;
        graphics.drawString(font, Component.translatable("hexblade.intent." + key), x, line, 0xff523e35, false);
        graphics.drawString(font, number, x + 114 - font.width(number), line, 0xff20655d, false);
        graphics.fill(x, line + 13, x + 114, line + 14, 0xffcbb69b);
    }
}
