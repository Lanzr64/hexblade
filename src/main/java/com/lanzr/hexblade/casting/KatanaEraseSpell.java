package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.RenderedSpell;
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment;
import at.petrak.hexcasting.api.casting.eval.vm.CastingImage;
import com.lanzr.hexblade.items.KatanaItem;
import net.minecraft.world.item.ItemStack;

public record KatanaEraseSpell(ItemStack stack) implements RenderedSpell {
    @Override public void cast(CastingEnvironment env) {
        KatanaItem.clearSpells(stack);
    }

    @Override public CastingImage cast(CastingEnvironment env, CastingImage image) {
        return RenderedSpell.DefaultImpls.cast(this, env, image);
    }
}
