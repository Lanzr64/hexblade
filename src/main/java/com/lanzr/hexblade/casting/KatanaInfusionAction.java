package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.OperatorUtils;
import at.petrak.hexcasting.api.casting.ParticleSpray;
import at.petrak.hexcasting.api.casting.RenderedSpell;
import at.petrak.hexcasting.api.casting.castables.SpellAction;
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment;
import at.petrak.hexcasting.api.casting.eval.OperationResult;
import at.petrak.hexcasting.api.casting.eval.vm.CastingImage;
import at.petrak.hexcasting.api.casting.eval.vm.SpellContinuation;
import at.petrak.hexcasting.api.casting.iota.Iota;
import at.petrak.hexcasting.api.casting.iota.IotaType;
import at.petrak.hexcasting.api.casting.mishaps.MishapBadEntity;
import at.petrak.hexcasting.api.casting.mishaps.MishapInvalidIota;
import at.petrak.hexcasting.api.casting.mishaps.MishapOthersName;
import at.petrak.hexcasting.api.misc.MediaConstants;
import com.lanzr.hexblade.items.KatanaItem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public record KatanaInfusionAction(KatanaItem.SpellSlot slot) implements SpellAction {
    private static final long COST = 20 * MediaConstants.SHARD_UNIT;
    @Override public int getArgc() { return 2; }

    @Override
    public Result execute(List<? extends Iota> args, CastingEnvironment env) {
        List<Iota> program = new ArrayList<>();
        OperatorUtils.getList(args, 0, getArgc()).forEach(program::add);
        ItemEntity target = OperatorUtils.getItemEntity(args, 1, getArgc());
        env.assertEntityInRange(target);
        if (!KatanaItem.supportsSlot(target.getItem(), slot)) {
            throw new MishapBadEntity(target, Component.translatable(switch (slot) {
                case SOUL -> "hexblade.mishap.soul_blade";
                case SCABBARD -> "hexblade.mishap.infusible_blade";
                case BLADE -> "hexblade.mishap.blade";
            }));
        }
        if (IotaType.isTooLargeToSerialize(program)) {
            throw new MishapInvalidIota(args.get(0), 1,
                    Component.translatable("hexblade.mishap.storable_spell"));
        }
        Player other = MishapOthersName.getTrueNameFromArgs(program,
                env.getCastingEntity() instanceof Player player ? player : null);
        if (other != null) throw new MishapOthersName(other);

        ListTag serialized = new ListTag();
        for (Iota iota : program) serialized.add(IotaType.serialize(iota));
        return new Result(new InfusionSpell(target, target.getItem(), slot, serialized), COST,
                List.of(ParticleSpray.burst(target.position(), 0.5, 12)), 0);
    }

    private record InfusionSpell(ItemEntity target, ItemStack original, KatanaItem.SpellSlot slot,
                                 ListTag program) implements RenderedSpell {
        @Override public void cast(CastingEnvironment env) {
            if (!target.isAlive() || target.level() != env.getWorld() || target.getItem() != original) return;
            env.assertEntityInRange(target);
            ItemStack written = original.copy();
            KatanaItem.writeSpell(written, slot, program);
            target.setItem(written);
        }

        @Override public CastingImage cast(CastingEnvironment env, CastingImage image) {
            return RenderedSpell.DefaultImpls.cast(this, env, image);
        }
    }

    @Override public boolean hasCastingSound(CastingEnvironment env) {
        return SpellAction.DefaultImpls.hasCastingSound(this, env);
    }

    @Override public boolean awardsCastingStat(CastingEnvironment env) {
        return SpellAction.DefaultImpls.awardsCastingStat(this, env);
    }

    @Override public Result executeWithUserdata(List<? extends Iota> args, CastingEnvironment env, CompoundTag userData) {
        return SpellAction.DefaultImpls.executeWithUserdata(this, args, env, userData);
    }

    @Override public OperationResult operate(CastingEnvironment env, CastingImage image, SpellContinuation continuation) {
        return SpellAction.DefaultImpls.operate(this, env, image, continuation);
    }
}
