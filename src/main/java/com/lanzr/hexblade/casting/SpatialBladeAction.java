package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.OperatorUtils;
import at.petrak.hexcasting.api.casting.castables.SpellAction;
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment;
import at.petrak.hexcasting.api.casting.iota.Iota;
import at.petrak.hexcasting.api.casting.mishaps.MishapDisallowedSpell;
import at.petrak.hexcasting.api.casting.mishaps.MishapInvalidIota;
import at.petrak.hexcasting.api.misc.MediaConstants;
import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.intent.BladeIntent;
import com.lanzr.hexblade.network.KatanaNetwork;
import net.minecraft.resources.ResourceKey;
import at.petrak.hexcasting.xplat.IXplatAbstractions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = HexBlade.ID)
public final class SpatialBladeAction {
    private static final double EPSILON = 1.0e-7;
    private static final int CAPACITY = 40;
    private static final Map<UUID, List<Blade>> PENDING = new HashMap<>();

    private SpatialBladeAction() {}

    public static int bladeColor(Player player, Vec3 start) {
        return IXplatAbstractions.INSTANCE.getPigment(player).getColorProvider()
                .getColor((float) player.level().getGameTime(), start) & 0xFFFFFF;
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) PENDING.remove(player.getUUID());
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        PENDING.clear();
    }

    static SpellAction.Result record(List<? extends Iota> args, CastingEnvironment env, ServerPlayer player) {
        Vec3 start = OperatorUtils.getVec3(args, 0, 2);
        Vec3 direction = OperatorUtils.getVec3(args, 1, 2);
        Vec3 end = start.add(direction);
        double length = direction.length();
        if (!Double.isFinite(start.lengthSqr()) || !Double.isFinite(end.lengthSqr())
                || !Double.isFinite(length) || length <= EPSILON)
            throw MishapInvalidIota.ofType(args.get(1), 1, "non-zero finite vector");
        env.assertVecInWorld(start);
        env.assertVecInWorld(end);
        env.assertVecInRange(start);
        env.assertVecInRange(end);

        UUID id = player.getUUID();
        if (PENDING.getOrDefault(id, List.of()).size() >= CAPACITY)
            throw new MishapDisallowedSpell("spatial_blades_full", null);
        Blade blade = new Blade(env.getWorld().dimension(), start, end);
        return KatanaTechnique.spell(costFor(length), ctx -> {
            List<Blade> blades = PENDING.computeIfAbsent(id, ignored -> new ArrayList<>());
            if (blades.size() < CAPACITY) blades.add(blade);
        });
    }

    static long costFor(double length) {
        return (long) Math.ceil(length * 3.0 * MediaConstants.DUST_UNIT);
    }

    static SpellAction.Result release(CastingEnvironment env, ServerPlayer player) {
        UUID id = player.getUUID();
        List<Blade> blades = PENDING.getOrDefault(id, List.of()).stream()
                .filter(blade -> blade.inRange(env)).toList();
        return KatanaTechnique.spell(0, ctx -> {
            // Only clear stored cuts when the release actually executes.
            PENDING.remove(id);
            Map<LivingEntity, Integer> hits = new LinkedHashMap<>();
            for (Blade blade : blades) blade.collectHits(ctx, player, hits);
            boolean eligible = !BladeIntent.of(player).unlocked() && blades.size() == 1 && hits.size() >= 5;
            strike(player, hits, eligible);
        });
    }

    // The Soul is cast from the main hand. Snapshot the releasing blade, including Devour Blade.
    private static void strike(ServerPlayer player, Map<LivingEntity, Integer> hits, boolean eligible) {
        if (hits.isEmpty()) return;
        ItemStack weapon = player.getMainHandItem();
        float attack = (float) KatanaSlash.weaponDamage(weapon, player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE));
        int fire = weapon.getEnchantmentLevel(Enchantments.FIRE_ASPECT);
        int knockback = weapon.getEnchantmentLevel(Enchantments.KNOCKBACK);
        var source = KatanaSlash.attackIgnoringCooldown(player);
        int kills = 0;
        for (var hit : hits.entrySet()) {
            LivingEntity target = hit.getKey();
            int count = hit.getValue();
            // Resolve all cuts in this release as one hit per target, including enchantment effects.
            float perCut = attack + EnchantmentHelper.getDamageBonus(weapon, target.getMobType());
            boolean ignite = fire > 0 && !target.isOnFire();
            if (ignite) target.setSecondsOnFire(1);
            boolean check = eligible && kills < 5 && !(target instanceof Player) && target.isAlive();
            if (!target.hurt(source, perCut * count)) {
                if (ignite) target.clearFire();
                continue;
            }
            if (check && target.isDeadOrDying()) kills++;
            if (fire > 0) target.setSecondsOnFire(4 * fire);
            if (knockback > 0) target.knockback(knockback * 0.5,
                    player.getX() - target.getX(), player.getZ() - target.getZ());
            player.setLastHurtMob(target);
            EnchantmentHelper.doPostHurtEffects(target, player);
            EnchantmentHelper.doPostDamageEffects(player, target);
        }
        if (kills == 5) BladeIntent.of(player).award();
    }

    private record Blade(ResourceKey<Level> dimension, Vec3 start, Vec3 end) {
        boolean inRange(CastingEnvironment env) {
            return dimension.equals(env.getWorld().dimension()) && env.isVecInAmbit(start) && env.isVecInAmbit(end);
        }

        void collectHits(CastingEnvironment env, ServerPlayer player, Map<LivingEntity, Integer> hits) {
            for (var entry : KatanaSlash.targets(player, new AABB(start, end)).entrySet()) {
                if (fullyCrosses(start, end, entry.getValue())) hits.merge(entry.getKey(), 1, Integer::sum);
            }

            int color = bladeColor(player, start);
            KatanaNetwork.sendStraight(env.getWorld(), player, start, end, color);
        }
    }

    // Both endpoints must be outside the interior of every part. Count a multipart entity only once.
    static boolean fullyCrosses(Vec3 start, Vec3 end, Collection<AABB> boxes) {
        Vec3 delta = end.subtract(start);
        boolean crossed = false;
        for (AABB box : boxes) {
            if (inside(start, box) || inside(end, box)) return false;
            if (!crossed && crossesInterior(start, delta, box)) crossed = true;
        }
        return crossed;
    }

    private static boolean inside(Vec3 p, AABB box) {
        return p.x > box.minX && p.x < box.maxX && p.y > box.minY && p.y < box.maxY
                && p.z > box.minZ && p.z < box.maxZ;
    }

    private static boolean crossesInterior(Vec3 start, Vec3 delta, AABB box) {
        double enter = 0;
        double exit = 1;
        double[] origins = {start.x, start.y, start.z};
        double[] deltas = {delta.x, delta.y, delta.z};
        double[] mins = {box.minX, box.minY, box.minZ};
        double[] maxs = {box.maxX, box.maxY, box.maxZ};
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(deltas[axis]) <= EPSILON) {
                if (origins[axis] <= mins[axis] || origins[axis] >= maxs[axis]) return false;
                continue;
            }
            double first = (mins[axis] - origins[axis]) / deltas[axis];
            double second = (maxs[axis] - origins[axis]) / deltas[axis];
            enter = Math.max(enter, Math.min(first, second));
            exit = Math.min(exit, Math.max(first, second));
            if (exit <= enter) return false;
        }
        return true;
    }
}
