package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.OperatorUtils;
import at.petrak.hexcasting.api.casting.RenderedSpell;
import at.petrak.hexcasting.api.casting.castables.SpellAction;
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment;
import at.petrak.hexcasting.api.casting.eval.OperationResult;
import at.petrak.hexcasting.api.casting.eval.vm.CastingImage;
import at.petrak.hexcasting.api.casting.eval.vm.SpellContinuation;
import at.petrak.hexcasting.api.casting.iota.Iota;
import at.petrak.hexcasting.api.casting.iota.NullIota;
import at.petrak.hexcasting.api.casting.iota.Vec3Iota;
import at.petrak.hexcasting.api.casting.mishaps.Mishap;
import at.petrak.hexcasting.api.casting.mishaps.MishapBadEntity;
import at.petrak.hexcasting.api.casting.mishaps.MishapBadLocation;
import at.petrak.hexcasting.api.casting.mishaps.MishapDisallowedSpell;
import at.petrak.hexcasting.api.casting.mishaps.MishapInvalidIota;
import at.petrak.hexcasting.api.casting.mishaps.MishapNotEnoughMedia;
import at.petrak.hexcasting.api.pigment.FrozenPigment;
import com.lanzr.hexblade.intent.BladeIntent;
import at.petrak.hexcasting.api.misc.MediaConstants;
import at.petrak.hexcasting.api.mod.HexConfig;
import com.lanzr.hexblade.items.KatanaItem;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public enum KatanaTechnique implements SpellAction {
    SPATIAL_THOUGHT("spatial_blade", "weqqqqqawww", 2),
    SPATIAL_IAI("spatial_iai", "wwaqaeaqwedeaqadw", 0),
    CLEAVE("iai", "wwaaqaew", 2), // Keep the original pattern and registry key.
    FULL_MOON("full_moon", "wewewewewewdqeeeeedw", 1),
    VECTOR_BLINK("vector_blink", "aqwaqdwaedwed", 1),
    SUMMON_DOUBLE("blade_double", "eewwqaqwweawaewwqaqwwee", 4),
    DISMISS_DOUBLE("dismiss_double", "ewwqaqwweedd", 1),
    DEVOUR_BLADE("devour_blade", "adaddwwdewwaqwwwaqaedadaawwa", 1);

    public final String id;
    public final String angles;
    private final int argc;

    KatanaTechnique(String id, String angles, int argc) {
        this.id = id;
        this.angles = angles;
        this.argc = argc;
    }

    @Override public int getArgc() { return argc; }

    static final class DisarmMishap extends Mishap {
        @Override public FrozenPigment accentColor(CastingEnvironment env, Context context) {
            return dyeColor(DyeColor.PURPLE);
        }

        @Override public void execute(CastingEnvironment env, Context context, List<Iota> stack) {
            var player = env.getCaster();
            if (player == null) return;
            for (var hand : InteractionHand.values()) {
                var held = player.getItemInHand(hand);
                if (held.isEmpty()) continue;
                var dropped = held.split(held.getCount());
                player.setItemInHand(hand, ItemStack.EMPTY);
                player.drop(dropped, false, true);
            }
        }

        @Override protected Component errorMessage(CastingEnvironment env, Context context) {
            return Component.translatable("hexblade.mishap.blade_disarm");
        }
    }

    private static KatanaCastEnv requireBlade(CastingEnvironment env) {
        if (!(env instanceof KatanaCastEnv katana) || !katana.hasBlade()) throw new DisarmMishap();
        return katana;
    }

    @Override public Result execute(List<? extends Iota> args, CastingEnvironment env) {
        var katana = requireBlade(env);
        if (!katana.supportsSlot()) throw new MishapDisallowedSpell("katana_required", null);
        if (this == DEVOUR_BLADE && !katana.canDevourBlade())
            throw new MishapDisallowedSpell("katana_soul_or_scabbard_required", null);
        if (this == SPATIAL_IAI && !katana.isSoul())
            throw new MishapDisallowedSpell("katana_soul_required", null);
        ServerPlayer player = katana.getCaster();
        Result result = switch (this) {
            case SPATIAL_THOUGHT -> SpatialBladeAction.record(args, env, player);
            case SPATIAL_IAI -> SpatialBladeAction.release(env, player);
            case CLEAVE -> cleave(args, katana);
            case FULL_MOON -> fullMoon(args, katana);
            case VECTOR_BLINK -> blink(args, env, player);
            case SUMMON_DOUBLE -> summon(args, player);
            case DISMISS_DOUBLE -> {
                int index = args.get(0) instanceof NullIota ? -1 : integer(args, 0, 0, BladeDouble.COUNT - 1);
                yield spell(0, ctx -> BladeDoubles.dismiss(player, index));
            }
            case DEVOUR_BLADE -> devourBlade(args, katana);
        };
        if (this == DEVOUR_BLADE || result.getCost() == 0 || !BladeIntent.of(player).active()) return result;
        long cost = releasedCost(result.getCost());
        return result.copy(result.getEffect(), cost, result.getParticles(), result.getOpCount());
    }

    private int integer(List<? extends Iota> args, int index, int min, int max) {
        double n = OperatorUtils.getDouble(args, index, args.size());
        if (!Double.isFinite(n) || n < min || n > max || n != Math.rint(n))
            throw new MishapInvalidIota(args.get(index), args.size() - 1 - index,
                    Component.translatable("hexblade.mishap.double_integer", min, max));
        return (int) n;
    }

    private Result summon(List<? extends Iota> args, ServerPlayer player) {
        Vec3 offset = OperatorUtils.getVec3(args, 0, args.size());
        if (!(offset.lengthSqr() <= BladeDouble.RANGE * BladeDouble.RANGE))
            throw new MishapInvalidIota(args.get(0), args.size() - 1,
                    Component.translatable("hexblade.mishap.double_offset", BladeDouble.RANGE));
        int index = integer(args, 1, 0, BladeDouble.COUNT - 1);
        int delay = integer(args, 2, 0, BladeDouble.MAX_DELAY);
        int seconds = integer(args, 3, 1, BladeDouble.MAX_SECONDS);
        BladePath rotation;
        try {
            rotation = args.size() == 4 || args.get(4) instanceof NullIota ? null
                    : BladePath.between(player.getLookAngle(), OperatorUtils.getVec3(args, 4, args.size()));
        } catch (IllegalArgumentException ex) {
            throw new MishapInvalidIota(args.get(4), 0, Component.translatable("hexblade.mishap.double_direction"));
        }
        var intent = BladeIntent.of(player);
        if (!intent.unlocked()) throw new MishapDisallowedSpell("blade_insight_locked", null);
        if (!intent.canSpend(BladeDoubles.SUMMON_POINTS))
            throw new MishapDisallowedSpell("double_intent", null);
        return spell(3L * MediaConstants.DUST_UNIT * seconds,
                ctx -> BladeDoubles.summon(player, index, offset, delay, seconds, rotation));
    }

    private Result fullMoon(List<? extends Iota> args, KatanaCastEnv env) {
        Vec3 vector = OperatorUtils.getVec3(args, 0, argc);
        try {
            double scale = KatanaSlashGeometry.moonScale(vector);
            Vec3 normal = VectorMath.normalizeDirection(vector);
            long cost = moonCost(scale);
            return spell(cost, ctx -> KatanaSlash.fullMoon(env, normal, scale));
        } catch (IllegalArgumentException ex) {
            throw new MishapInvalidIota(args.get(0), 0, Component.translatable("hexblade.mishap.moon_normal"));
        }
    }

    static long releasedCost(long baseCost) {
        return Math.max(1L, Math.round(baseCost / 20.0));
    }

    static long moonCost(double scale) {
        return Math.round(3 * MediaConstants.DUST_UNIT * scale * scale);
    }

    static long cleaveCost(KatanaSlashGeometry.Cleave cut) {
        return Math.max(MediaConstants.DUST_UNIT, Math.round(MediaConstants.DUST_UNIT * cut.extension().length() / 2));
    }

    private Result cleave(List<? extends Iota> args, KatanaCastEnv env) {
        Vec3 extension = vector(args, 0, KatanaSlashGeometry.MAX_EXTENSION);
        Vec3 swing = vector(args, 1, KatanaSlashGeometry.MAX_SWING);
        var cut = new KatanaSlashGeometry.Cleave(extension, swing);
        return spell(cleaveCost(cut), ctx -> KatanaSlash.cleave(env, cut));
    }

    private Vec3 vector(List<? extends Iota> args, int index, double limit) {
        Vec3 vector = OperatorUtils.getVec3(args, index, argc);
        try {
            return KatanaSlashGeometry.limit(vector, limit);
        } catch (IllegalArgumentException ex) {
            throw new MishapInvalidIota(args.get(index), argc - 1 - index,
                    Component.translatable("hexblade.mishap.direction_vector"));
        }
    }

    private Result devourBlade(List<? extends Iota> args, KatanaCastEnv env) {
        ItemEntity target = OperatorUtils.getItemEntity(args, 0, argc);
        env.assertEntityInRange(target);
        ItemStack original = target.getItem();
        ItemStack weapon = original.copyWithCount(1);
        weapon.removeTagKey("Enchantments");
        // Store only the item's contribution so the wielder's base damage is counted once.
        double base = DefaultAttributes.getSupplier(EntityType.PLAYER).getBaseValue(Attributes.ATTACK_DAMAGE);
        double bonus = KatanaSlash.weaponDamage(weapon, base) - base;
        if (!target.isAlive() || original.isEmpty() || !Double.isFinite(bonus) || bonus <= 0) {
            throw new MishapBadEntity(target, Component.translatable("hexblade.mishap.damaging_item"));
        }

        return spell(64L * MediaConstants.SHARD_UNIT, ctx -> {
            if (!env.canDevourBlade() || !target.isAlive() || target.level() != ctx.getWorld()
                    || target.getItem() != original || original.isEmpty()) return;
            ctx.assertEntityInRange(target);
            KatanaItem.setDevouredDamage(env.getCaster().getItemInHand(env.getCastingHand()), bonus);
            if (original.getCount() == 1) target.discard();
            else target.setItem(original.copyWithCount(original.getCount() - 1));
        });
    }

    private Result blink(List<? extends Iota> args, CastingEnvironment env, ServerPlayer player) {
        Vec3 offset = OperatorUtils.getVec3(args, 0, argc);
        Vec3 destination = player.position().add(offset);
        if (!Double.isFinite(destination.lengthSqr()))
            throw MishapInvalidIota.ofType(args.get(0), 0, "finite vector");
        if (!HexConfig.server().canTeleportInThisDimension(env.getWorld().dimension()))
            throw new MishapBadLocation(destination, "bad_dimension");
        env.assertVecInRange(destination);
        return spell(2 * MediaConstants.DUST_UNIT, ctx -> {
            // The caster may have moved since the spell was evaluated.
            if (player.level() != ctx.getWorld() || !ctx.isVecInAmbit(destination)) return;
            Vec3 origin = player.getBoundingBox().getCenter();
            ctx.getWorld().sendParticles(ParticleTypes.PORTAL, origin.x, origin.y, origin.z, 48, 0.3, 0.5, 0.3, 0.35);
            player.stopRiding();
            player.teleportTo(destination.x, destination.y, destination.z);
        });
    }

    static Result spell(long cost, Effect effect) {
        return new Result(effect, cost, List.of(), 0);
    }

    @FunctionalInterface
    interface Effect extends RenderedSpell {
        @Override default CastingImage cast(CastingEnvironment env, CastingImage image) {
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
        Result result = execute(args, env);
        if (this == DEVOUR_BLADE || result.getCost() == 0 || !BladeIntent.of(env.getCaster()).active()) return result;
        // Scope credit to this technique. An unrelated hex in the same VM must never consume it.
        KatanaCastEnv katana = (KatanaCastEnv) env;
        if (katana.payTechnique(result.getCost(), true) > 0) throw new MishapNotEnoughMedia(result.getCost());
        Effect paid = ctx -> {
            if (katana.payTechnique(result.getCost(), false) <= 0) result.getEffect().cast(ctx);
        };
        return result.copy(paid, 0, result.getParticles(), result.getOpCount());
    }

    @Override public OperationResult operate(CastingEnvironment env, CastingImage image, SpellContinuation continuation) {
        // Check the source before SpellAction pops inputs, including the optional fifth summon argument.
        requireBlade(env);
        if (this == SUMMON_DOUBLE && !image.getStack().isEmpty()) {
            Iota top = image.getStack().get(image.getStack().size() - 1);
            if (top instanceof Vec3Iota || top instanceof NullIota)
                return DirectedSummon.INSTANCE.operate(env, image, continuation);
        }
        return SpellAction.DefaultImpls.operate(this, env, image, continuation);
    }

    // Hex Casting pops a fixed number of inputs before execute(). Select the arity without
    // changing the registered pattern, the VM stack or the cost/intent handling.
    private enum DirectedSummon implements SpellAction {
        INSTANCE;

        @Override public int getArgc() { return 5; }
        @Override public boolean hasCastingSound(CastingEnvironment env) { return SUMMON_DOUBLE.hasCastingSound(env); }
        @Override public boolean awardsCastingStat(CastingEnvironment env) { return SUMMON_DOUBLE.awardsCastingStat(env); }
        @Override public Result execute(List<? extends Iota> args, CastingEnvironment env) {
            return SUMMON_DOUBLE.execute(args, env);
        }
        @Override public Result executeWithUserdata(List<? extends Iota> args, CastingEnvironment env, CompoundTag data) {
            return SUMMON_DOUBLE.executeWithUserdata(args, env, data);
        }
        @Override public OperationResult operate(CastingEnvironment env, CastingImage image, SpellContinuation continuation) {
            return SpellAction.DefaultImpls.operate(this, env, image, continuation);
        }
    }
}
