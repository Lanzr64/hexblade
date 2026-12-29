package com.lanzr.hexblade.mixin;

import at.petrak.hexcasting.api.addldata.ADMediaHolder;
import at.petrak.hexcasting.api.casting.eval.env.PlayerBasedCastEnv;
import at.petrak.hexcasting.api.utils.MediaHelper;
import com.lanzr.hexblade.intent.BladeIntent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Observe real inventory withdrawals before Hex converts any shortfall to health. */
@Mixin(value = PlayerBasedCastEnv.class, remap = false)
public abstract class InventoryIntentMixin {
    @Redirect(method = "extractMediaFromInventory", at = @At(value = "INVOKE", target =
            "Lat/petrak/hexcasting/api/utils/MediaHelper;extractMedia(Lat/petrak/hexcasting/api/addldata/ADMediaHolder;JZZ)J"))
    private long hexblade$creditInventory(ADMediaHolder holder, long cost, boolean battery, boolean simulate) {
        long paid = MediaHelper.extractMedia(holder, cost, battery, simulate);
        if (!simulate && paid > 0) BladeIntent.spent(((PlayerBasedCastEnv) (Object) this).getCaster(), Math.min(cost, paid));
        return paid;
    }
}
