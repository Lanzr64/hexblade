package com.lanzr.hexblade.client.patchouli;

import com.lanzr.hexblade.recipe.MediaAlchemyRecipe;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import vazkii.patchouli.api.IComponentProcessor;
import vazkii.patchouli.api.IVariable;
import vazkii.patchouli.api.IVariableProvider;

import java.util.List;

/** Supplies the book template from the recipes synced by the server. */
public final class MediaAlchemyProcessor implements IComponentProcessor {
    private MediaAlchemyRecipe recipe;

    @Override public void setup(Level level, IVariableProvider variables) {
        ResourceLocation id = ResourceLocation.tryParse(variables.get("recipe").asString());
        recipe = id == null ? null : level.getRecipeManager().byKey(id)
                .filter(MediaAlchemyRecipe.class::isInstance).map(MediaAlchemyRecipe.class::cast).orElse(null);
    }

    @Override public IVariable process(Level level, String key) {
        var entity = recipe == null ? null : recipe.entityResult();
        return switch (key) {
            case "available" -> IVariable.wrap(recipe != null);
            case "has_item" -> IVariable.wrap(recipe != null && entity == null);
            case "header" -> IVariable.from(recipe == null ? Component.translatable("patchouli.gui.lexicon.loading_error")
                    : entity == null ? recipe.getResultItem(level.registryAccess()).getHoverName() : entity.getDescription());
            // Patchouli builds even hidden components. Supply valid empty values for the unused output.
            case "result" -> recipe == null || entity != null ? IVariable.wrapList(List.of())
                    : IVariable.from(recipe.getResultItem(level.registryAccess()));
            case "entity" -> IVariable.wrap(entity == null ? "" : EntityType.getKey(entity).toString());
            case "inputs" -> IVariable.wrapList(recipe == null ? List.of()
                    : recipe.inputs().stream().map(IVariable::from).toList());
            case "dust" -> IVariable.wrap(recipe == null ? 0 : recipe.dust());
            default -> null;
        };
    }
}
