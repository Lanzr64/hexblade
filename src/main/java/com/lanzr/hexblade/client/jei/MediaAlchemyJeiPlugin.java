package com.lanzr.hexblade.client.jei;

import com.lanzr.hexblade.recipe.MediaAlchemyRecipe;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@JeiPlugin
public final class MediaAlchemyJeiPlugin implements IModPlugin {
    private static final RecipeType<MediaAlchemyRecipe> TYPE =
            new RecipeType<>(MediaAlchemyRecipe.ID, MediaAlchemyRecipe.class);

    @Override public ResourceLocation getPluginUid() { return MediaAlchemyRecipe.ID; }

    @Override public void registerCategories(IRecipeCategoryRegistration registration) {
        // JEI shares one height across every recipe in a category.
        int largest = recipes().stream().mapToInt(recipe -> recipe.inputs().size()).max()
                .orElse(MediaAlchemyRecipe.MAX_INPUTS);
        registration.addRecipeCategories(new Category(registration.getJeiHelpers().getGuiHelper(), largest));
    }

    @Override public void registerRecipes(IRecipeRegistration registration) {
        registration.addRecipes(TYPE, recipes());
    }

    private static List<MediaAlchemyRecipe> recipes() {
        var world = Minecraft.getInstance().level;
        return world == null ? List.of() : world.getRecipeManager().getAllRecipesFor(MediaAlchemyRecipe.TYPE.get());
    }

    private static final class Category implements IRecipeCategory<MediaAlchemyRecipe> {
        private static final ResourceLocation GUI_ICONS = new ResourceLocation("minecraft", "textures/gui/icons.png");
        private final IDrawable icon;
        private final IDrawable arrow;
        private final IDrawable slot;
        private final int height;
        private final Map<EntityType<?>, Entity> previews = new HashMap<>();

        Category(IGuiHelper gui, int largest) {
            height = MediaAlchemyLayout.categoryHeight(largest);
            icon = createPatternIcon();
            arrow = gui.getRecipeArrow();
            slot = gui.getSlotDrawable();
        }

        private static IDrawable createPatternIcon() {
            // Hex Casting moved the Brainsweep icon renderer out of the Forge package in 0.11.4.
            try {
                Class<?> drawable;
                try {
                    drawable = Class.forName("at.petrak.hexcasting.interop.jei.PatternDrawable");
                } catch (ClassNotFoundException legacyVersion) {
                    drawable = Class.forName("at.petrak.hexcasting.forge.interop.jei.PatternDrawable");
                }
                return drawable.asSubclass(IDrawable.class).getConstructor(ResourceLocation.class, int.class, int.class)
                        .newInstance(MediaAlchemyRecipe.ID, 16, 16);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Cannot create the Media Alchemy pattern icon", e);
            }
        }

        @Override public RecipeType<MediaAlchemyRecipe> getRecipeType() { return TYPE; }
        @Override public Component getTitle() {
            return Component.translatable("hexcasting.action.hexblade:media_alchemy");
        }
        @Override public IDrawable getIcon() { return icon; }
        @Override public int getWidth() { return MediaAlchemyLayout.WIDTH; }
        @Override public int getHeight() { return height; }

        @Override public void setRecipe(IRecipeLayoutBuilder builder, MediaAlchemyRecipe recipe, IFocusGroup focuses) {
            var layout = new MediaAlchemyLayout(recipe.inputs().size(), height);
            for (int i = 0; i < recipe.inputs().size(); i++) {
                builder.addSlot(RecipeIngredientRole.INPUT, layout.inputX(i), layout.inputY(i))
                        .setBackground(slot, -1, -1)
                        .addItemStack(recipe.inputs().get(i));
            }
            if (recipe.entityResult() == null) {
                builder.addSlot(RecipeIngredientRole.OUTPUT, layout.outputX(), layout.centerY())
                        .setBackground(slot, -1, -1)
                        .addItemStack(recipe.getResultItem(Minecraft.getInstance().level.registryAccess()));
            }
        }

        private void drawEntity(GuiGraphics graphics, EntityType<?> type, MediaAlchemyLayout layout) {
            var client = Minecraft.getInstance();
            if (client.level == null) return;
            int x = layout.outputX();
            int y = layout.centerY();
            slot.draw(graphics, x - 1, y - 1);
            Entity preview = previews.computeIfAbsent(type, key -> key.create(client.level));
            if (preview instanceof LivingEntity living) {
                int scale = Math.max(1, (int) (15 / Math.max(living.getBbHeight(), living.getBbWidth())));
                int bottom = y + 8 + Math.round(living.getBbHeight() * scale / 2);
                InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, x + 8, bottom, scale, 12, 0, living);
            } else {
                var name = type.getDescription();
                float scale = Math.min(1f, 16f / client.font.width(name));
                graphics.pose().pushPose();
                graphics.pose().translate(x + 8, y + 8, 0);
                graphics.pose().scale(scale, scale, 1);
                graphics.drawCenteredString(client.font, name, 0, -4, 0xffffff);
                graphics.pose().popPose();
            }
        }

        @Override public void getTooltip(ITooltipBuilder tooltip, MediaAlchemyRecipe recipe, IRecipeSlotsView slots,
                                         double mouseX, double mouseY) {
            var type = recipe.entityResult();
            if (type == null) return;
            var layout = new MediaAlchemyLayout(recipe.inputs().size(), height);
            if (mouseX >= layout.outputX() && mouseX < layout.outputX() + 16
                    && mouseY >= layout.centerY() && mouseY < layout.centerY() + 16)
                tooltip.add(type.getDescription());
        }

        @Override public void draw(MediaAlchemyRecipe recipe, IRecipeSlotsView slots, GuiGraphics graphics,
                                   double mouseX, double mouseY) {
            var layout = new MediaAlchemyLayout(recipe.inputs().size(), height);
            if (recipe.entityResult() != null) drawEntity(graphics, recipe.entityResult(), layout);
            arrow.draw(graphics, layout.arrowCenterX() - arrow.getWidth() / 2, layout.centerY());
            var font = Minecraft.getInstance().font;
            String cost = recipe.dust() + "×";
            int width = font.width(cost);
            int labelWidth = width + 2 + 9;
            float scale = Math.min(1f, (float) layout.costWidth() / labelWidth);
            graphics.pose().pushPose();
            graphics.pose().translate(layout.arrowCenterX() - Math.round(labelWidth * scale / 2), layout.centerY() + 18, 0);
            graphics.pose().scale(scale, scale, 1);
            graphics.drawString(font, cost, 0, 1, 0x404040, false);
            // Vanilla HUD draws the half-heart over an empty heart container.
            int heartX = width + 2;
            graphics.blit(GUI_ICONS, heartX, 0, 16, 0, 9, 9);
            graphics.blit(GUI_ICONS, heartX, 0, 61, 0, 9, 9);
            graphics.pose().popPose();
        }
    }
}
