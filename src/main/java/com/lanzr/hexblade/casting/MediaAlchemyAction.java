package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.OperatorUtils;
import at.petrak.hexcasting.api.casting.ParticleSpray;
import at.petrak.hexcasting.api.casting.RenderedSpell;
import at.petrak.hexcasting.api.casting.castables.SpellAction;
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment;
import at.petrak.hexcasting.api.casting.eval.OperationResult;
import at.petrak.hexcasting.api.casting.eval.vm.CastingImage;
import at.petrak.hexcasting.api.casting.eval.vm.SpellContinuation;
import at.petrak.hexcasting.api.casting.iota.EntityIota;
import at.petrak.hexcasting.api.casting.iota.Iota;
import at.petrak.hexcasting.api.casting.mishaps.Mishap;
import at.petrak.hexcasting.api.casting.mishaps.MishapBadEntity;
import at.petrak.hexcasting.api.casting.mishaps.MishapDisallowedSpell;
import at.petrak.hexcasting.api.casting.mishaps.MishapInvalidIota;
import at.petrak.hexcasting.api.misc.MediaConstants;
import at.petrak.hexcasting.api.pigment.FrozenPigment;
import com.lanzr.hexblade.recipe.MediaAlchemyRecipe;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.Targeting;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashSet;
import java.util.List;

public final class MediaAlchemyAction implements SpellAction {
    public static final String ANGLES = "wqqqqqwaeaeaeaeaeqqwqwqwqwqwqeaeadaeadaeadaeadaeadaea";

    @Override public int getArgc() { return 3; }

    @Override public Result execute(List<? extends Iota> args, CastingEnvironment env) {
        List<ItemEntity> drops = materials(args, env);
        Entity entity = OperatorUtils.getEntity(args, 1, getArgc());
        env.assertEntityInRange(entity);
        if (!(entity instanceof LivingEntity donor) || !validDonor(donor, env))
            throw new MishapBadEntity(entity, Component.translatable("hexblade.mishap.media_alchemy_living"));
        Vec3 pos = OperatorUtils.getVec3(args, 2, getArgc());
        env.assertVecInRange(pos);
        List<ItemStack> stacks = drops.stream().map(ItemEntity::getItem).toList();
        for (MediaAlchemyRecipe recipe : env.getWorld().getRecipeManager().getAllRecipesFor(MediaAlchemyRecipe.TYPE.get())) {
            if (recipe.consumption(stacks) == null) continue;
            if (hasAttackIntent(donor)) throw new AggressiveDonorMishap();
            return new Result(new AlchemySpell(recipe, drops, donor, pos), recipe.dust() * MediaConstants.DUST_UNIT,
                    List.of(ParticleSpray.burst(pos, 0.6, 24)), 0);
        }
        throw new MishapDisallowedSpell("media_alchemy_recipe", null);
    }

    private List<ItemEntity> materials(List<? extends Iota> args, CastingEnvironment env) {
        var unique = new LinkedHashSet<ItemEntity>();
        for (Iota iota : OperatorUtils.getList(args, 0, getArgc())) {
            if (!(iota instanceof EntityIota ref) || !(ref.getEntity() instanceof ItemEntity drop)
                    || !validDrop(drop, env)) {
                throw new MishapInvalidIota(args.get(0), 2,
                        Component.translatable("hexblade.mishap.media_alchemy_items"));
            }
            env.assertEntityInRange(drop);
            unique.add(drop);
        }
        return List.copyOf(unique);
    }

    private static boolean validDrop(ItemEntity drop, CastingEnvironment env) {
        return drop.isAlive() && drop.level() == env.getWorld() && !drop.getItem().isEmpty();
    }

    private static boolean validDonor(LivingEntity living, CastingEnvironment env) {
        if (!living.isAlive() || living.level() != env.getWorld() || living instanceof ArmorStand
                || living.isSpectator() || living.isInvulnerable() || !Float.isFinite(living.getHealth())) return false;
        if (living instanceof Player player) {
            var caster = env.getCaster();
            return !player.isCreative() && (caster == null || caster == player || caster.canHarmPlayer(player));
        }
        return true;
    }

    private static boolean hasAttackIntent(LivingEntity donor) {
        if (donor instanceof Mob mob && mob.isAggressive()) return true;
        if (donor instanceof NeutralMob neutral && neutral.isAngry()) return true;
        if (donor instanceof Creeper creeper && creeper.getSwellDir() > 0) return true;
        if (donor instanceof Warden warden && warden.getAngerLevel().isAngry()) return true;
        if (donor instanceof Targeting targeting) {
            LivingEntity target = targeting.getTarget();
            if (target != null && target.isAlive()) return true;
        }
        // Anger can outlast the current target or precede the start of an attack.
        var brain = donor.getBrain();
        if (brain.hasMemoryValue(MemoryModuleType.ANGRY_AT)
                || brain.hasMemoryValue(MemoryModuleType.UNIVERSAL_ANGER)
                || brain.hasMemoryValue(MemoryModuleType.ROAR_TARGET)) return true;
        if (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                && brain.getMemory(MemoryModuleType.ATTACK_TARGET).filter(LivingEntity::isAlive).isPresent()) return true;
        if (donor.isAutoSpinAttack()) return true;
        // A swing alone can also mean mining or using an item.
        if (donor instanceof Player player && player.swinging && player.getLastHurtMob() != null
                && player.getLastHurtMobTimestamp() >= player.tickCount - Math.max(0, player.swingTime)) return true;
        return switch (donor.getUseItem().getUseAnimation()) {
            case BOW, CROSSBOW, SPEAR -> true;
            default -> false;
        };
    }

    private static final class AggressiveDonorMishap extends Mishap {
        static void backlash(CastingEnvironment env) {
            var caster = env.getCaster();
            if (caster != null) Mishap.trulyHurt(caster, caster.damageSources().magic(), 10F);
        }

        @Override public FrozenPigment accentColor(CastingEnvironment env, Context context) {
            return dyeColor(DyeColor.RED);
        }

        @Override public void execute(CastingEnvironment env, Context context, List<Iota> stack) {
            backlash(env);
        }

        @Override protected Component errorMessage(CastingEnvironment env, Context context) {
            return Component.translatable("hexblade.alchemy.aggressive");
        }
    }

    private record AlchemySpell(MediaAlchemyRecipe recipe, List<ItemEntity> drops, LivingEntity donor,
                                Vec3 pos) implements RenderedSpell {
        @Override public void cast(CastingEnvironment env) {
            // Casting can spend the caster's own health before the rendered spell runs.
            if (!env.isVecInRange(pos) || !validDonor(donor, env) || !env.isEntityInRange(donor)) return;
            for (ItemEntity drop : drops) if (!validDrop(drop, env) || !env.isEntityInRange(drop)) return;
            int[] take = recipe.consumption(drops.stream().map(ItemEntity::getItem).toList());
            if (take == null) return;

            // The donor can acquire a target between evaluation and the actual cast.
            if (hasAttackIntent(donor)) {
                AggressiveDonorMishap.backlash(env);
                if (env.getCaster() != null)
                    env.getCaster().displayClientMessage(Component.translatable("hexblade.alchemy.aggressive"), true);
                return;
            }
            var world = env.getWorld();
            if (donor.getHealth() < recipe.dust()) {
                drainHealth();
                if (env.getCaster() != null)
                    env.getCaster().displayClientMessage(Component.translatable("hexblade.alchemy.failed"), true);
                return;
            }
            if (!spawnResult(world)) return;

            for (int i = 0; i < take.length; i++) {
                if (take[i] == 0) continue;
                ItemEntity drop = drops.get(i);
                ItemStack stack = drop.getItem();
                int left = stack.getCount() - take[i];
                if (left == 0) drop.discard();
                else drop.setItem(stack.copyWithCount(left));
            }
            drainHealth();
        }

        private boolean spawnResult(ServerLevel world) {
            var type = recipe.entityResult();
            if (type != null) {
                var entity = type.create(world, null, null, BlockPos.containing(pos), MobSpawnType.MOB_SUMMONED,
                        false, false);
                if (entity == null) return false;
                entity.moveTo(pos);
                return world.addFreshEntity(entity);
            }
            ItemStack result = recipe.getResultItem(world.registryAccess());
            ItemEntity output = new ItemEntity(world, pos.x, pos.y, pos.z, result, 0, 0, 0);
            output.setDefaultPickUpDelay();
            return world.addFreshEntity(output);
        }

        private void drainHealth() {
            float left = Math.max(0, donor.getHealth() - recipe.dust());
            donor.setHealth(left);
            if (left == 0) donor.die(donor.damageSources().magic());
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
