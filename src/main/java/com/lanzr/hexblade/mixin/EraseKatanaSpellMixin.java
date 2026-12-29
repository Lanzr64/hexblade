package com.lanzr.hexblade.mixin;

import at.petrak.hexcasting.api.casting.castables.SpellAction;
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment;
import at.petrak.hexcasting.api.casting.iota.Iota;
import at.petrak.hexcasting.api.misc.MediaConstants;
import at.petrak.hexcasting.common.casting.actions.spells.OpErase;
import com.lanzr.hexblade.casting.KatanaEraseSpell;
import com.lanzr.hexblade.items.KatanaItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = OpErase.class, remap = false)
public abstract class EraseKatanaSpellMixin {
    @Invoker("execute$lambda$0")
    private static boolean hexblade$canEraseVanilla(ItemStack stack) {
        throw new AssertionError();
    }

    @Inject(method = "execute", at = @At("HEAD"), cancellable = true)
    private void hexblade$eraseKatana(List<? extends Iota> args, CastingEnvironment env,
                                          CallbackInfoReturnable<SpellAction.Result> result) {
        var held = env.getHeldItemToOperateOn(
                stack -> KatanaItem.hasAnySpell(stack) || hexblade$canEraseVanilla(stack));
        if (held != null && held.stack().getItem() instanceof KatanaItem) {
            ItemStack stack = held.stack();
            result.setReturnValue(new SpellAction.Result(new KatanaEraseSpell(stack),
                    MediaConstants.DUST_UNIT * stack.getCount(), List.of(), 0));
        }
    }
}
