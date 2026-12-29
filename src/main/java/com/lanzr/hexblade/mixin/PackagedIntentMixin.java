package com.lanzr.hexblade.mixin;

import at.petrak.hexcasting.api.addldata.ADMediaHolder;
import at.petrak.hexcasting.api.casting.eval.env.PackagedItemCastEnv;
import com.lanzr.hexblade.intent.BladeIntent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The item's own store is separate from the optional inventory fallback. */
@Mixin(value = PackagedItemCastEnv.class, remap = false)
public abstract class PackagedIntentMixin {
    @Redirect(method = "extractMediaEnvironment", at = @At(value = "INVOKE", target =
            "Lat/petrak/hexcasting/api/addldata/ADMediaHolder;withdrawMedia(JZ)J"))
    private long hexblade$creditItem(ADMediaHolder holder, long cost, boolean simulate) {
        long paid = holder.withdrawMedia(cost, simulate);
        if (!simulate && paid > 0) BladeIntent.spent(((PackagedItemCastEnv) (Object) this).getCaster(), Math.min(cost, paid));
        return paid;
    }
}
