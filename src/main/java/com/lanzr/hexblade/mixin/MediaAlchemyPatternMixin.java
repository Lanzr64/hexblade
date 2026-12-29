package com.lanzr.hexblade.mixin;

import at.petrak.hexcasting.api.casting.ActionRegistryEntry;
import at.petrak.hexcasting.api.casting.math.EulerPathFinder;
import at.petrak.hexcasting.api.mod.HexTags;
import at.petrak.hexcasting.api.utils.HexUtils;
import at.petrak.hexcasting.common.lib.hex.HexActions;
import at.petrak.hexcasting.server.ScrungledPatternsSave;
import at.petrak.hexcasting.server.ScrungledPatternsSave.PerWorldEntry;
import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.recipe.MediaAlchemyRecipe;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(value = ScrungledPatternsSave.class, remap = false)
public abstract class MediaAlchemyPatternMixin {
    @Shadow @Final private Map<String, PerWorldEntry> lookup;
    @Shadow @Final private Map<ResourceKey<ActionRegistryEntry>, String> reverseLookup;

    @org.spongepowered.asm.mixin.Unique
    private static final ResourceLocation hexblade$spatialIai = new ResourceLocation(HexBlade.ID, "spatial_iai");

    // Hex Casting 0.11.2 only generates the per-world table when the save is first created.
    @Inject(method = "open", at = @At("RETURN"))
    private static void hexblade$updatePatterns(ServerLevel level,
                                            CallbackInfoReturnable<ScrungledPatternsSave> result) {
        var save = result.getReturnValue();
        var maps = (MediaAlchemyPatternMixin) (Object) save;
        maps.hexblade$ensurePattern(save, level, MediaAlchemyRecipe.ID);
        maps.hexblade$ensurePattern(save, level, hexblade$spatialIai);
    }

    private void hexblade$ensurePattern(ScrungledPatternsSave save, ServerLevel level, ResourceLocation id) {
        var key = ResourceKey.create(HexActions.REGISTRY.key(), id);
        if (reverseLookup.containsKey(key)
                || !HexUtils.isOfTag(HexActions.REGISTRY, key, HexTags.Actions.PER_WORLD_PATTERN)) return;
        // Keep the original stroke order and start direction, including spells already stored in items.
        var old = ResourceKey.create(HexActions.REGISTRY.key(), new ResourceLocation("hex_ranthought", id.getPath()));
        String previous = reverseLookup.remove(old);
        if (previous != null) {
            var entry = lookup.get(previous);
            lookup.put(previous, new PerWorldEntry(key, entry.canonicalStartDir()));
            reverseLookup.put(key, previous);
            save.setDirty();
            return;
        }
        var pattern = EulerPathFinder.findAltDrawing(HexActions.REGISTRY.get(key).prototype(), level.getSeed());
        String signature = pattern.anglesSignature();
        if (lookup.putIfAbsent(signature, new PerWorldEntry(key, pattern.getStartDir())) == null) {
            reverseLookup.put(key, signature);
            save.setDirty();
        }
    }
}
