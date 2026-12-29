package com.lanzr.hexblade.casting;

import com.lanzr.hexblade.network.KatanaNetwork;
import com.lanzr.hexblade.intent.BladeIntent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import com.lanzr.hexblade.network.KatanaNetwork.SlashType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

final class KatanaSlash {
    private KatanaSlash() {}

    // Immutable inputs only. No live weapon, target list, casting environment or VM is retained.
    sealed interface Echo permits CleaveEcho, MoonEcho {
        void replay(ServerPlayer player, Vec3 center);
        void repeat(ServerPlayer player, Vec3 center, boolean released);
    }

    record CleaveEcho(KatanaSlashGeometry.Cleave cut, float damage, int tint) implements Echo {
        @Override public void replay(ServerPlayer player, Vec3 center) {
            strikeCleave(player, center, cut.enlarged(), damage, tint, true, true);
        }

        @Override public void repeat(ServerPlayer player, Vec3 center, boolean released) {
            strikeCleave(player, center, cut, damage, tint, released, false);
        }
    }

    record MoonEcho(KatanaSlashGeometry.MoonVolume volume, double radius, float damage, int tint) implements Echo {
        @Override public void replay(ServerPlayer player, Vec3 center) {
            strikeMoon(player, center, volume.enlarged(), radius * KatanaSlashGeometry.ECHO_SCALE,
                    damage, tint, true, true);
        }

        @Override public void repeat(ServerPlayer player, Vec3 center, boolean released) {
            strikeMoon(player, center, volume, radius, damage, tint, released, false);
        }
    }

    static void cleave(KatanaCastEnv env, KatanaSlashGeometry.Cleave cut) {
        ServerPlayer player = env.getCaster();
        Vec3 center = player.getBoundingBox().getCenter();
        long release = BladeIntent.of(player).activeRelease();
        float damage = weaponDamage(env) * 1.5F;
        int tint = env.bladeTint(center);
        strikeCleave(player, center, cut, damage, tint, release != 0, false);
        BladeDoubles.repeat(player, new CleaveEcho(cut, damage, tint), KatanaTechnique.cleaveCost(cut), release != 0);
        if (release != 0) env.record(release, new CleaveEcho(cut, damage, echoTint(player, center, tint)));
    }

    static void fullMoon(KatanaCastEnv env, Vec3 normal, double scale) {
        ServerPlayer player = env.getCaster();
        double radius = player.getEntityReach() * scale;
        if (radius <= 0) return;
        Vec3 center = player.getBoundingBox().getCenter();
        var volume = new KatanaSlashGeometry.MoonVolume(normal);
        long release = BladeIntent.of(player).activeRelease();
        float damage = weaponDamage(env);
        int tint = env.bladeTint(center);
        strikeMoon(player, center, volume, radius, damage, tint, release != 0, false);
        BladeDoubles.repeat(player, new MoonEcho(volume, radius, damage, tint), KatanaTechnique.moonCost(scale), release != 0);
        if (release != 0)
            env.record(release, new MoonEcho(volume, radius, damage, echoTint(player, center, tint)));
    }

    private static int echoTint(ServerPlayer player, Vec3 center, int tint) {
        // Zero is the original slash palette, whereas the avatar always uses the caster's pigment.
        return tint == 0 ? SpatialBladeAction.bladeColor(player, center) : tint;
    }

    private static void strikeCleave(ServerPlayer player, Vec3 center, KatanaSlashGeometry.Cleave cut,
                                     float damage, int tint, boolean released, boolean echo) {
        strike(player, cut.bounds(center), box -> cut.intersects(center, box), damage, released);
        KatanaNetwork.slash(player, SlashType.CLEAVE, center, cut.extension(), cut.swing(), 0, tint, echo);
    }

    private static void strikeMoon(ServerPlayer player, Vec3 center, KatanaSlashGeometry.MoonVolume volume,
                                   double radius, float damage, int tint, boolean released, boolean echo) {
        strike(player, volume.bounds(center, radius), box -> volume.intersects(center, radius, box), damage, released);
        KatanaNetwork.slash(player, SlashType.FULL_MOON, center, volume.normal(), Vec3.ZERO, radius, tint, echo);
    }

    // Use the casting weapon's modifiers even when held offhand or before the next equipment tick.
    private static float weaponDamage(KatanaCastEnv env) {
        ServerPlayer player = env.getCaster();
        return (float) weaponDamage(player.getItemInHand(env.getCastingHand()),
                player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE));
    }

    static double weaponDamage(ItemStack weapon, double baseDamage) {
        var attack = new AttributeInstance(Attributes.ATTACK_DAMAGE, ignored -> {});
        attack.setBaseValue(baseDamage);
        for (var modifier : weapon.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE)) {
            if (!attack.hasModifier(modifier)) attack.addTransientModifier(modifier);
        }
        return attack.getValue();
    }

    static DamageSource attackIgnoringCooldown(ServerPlayer player) {
        var attack = player.damageSources().playerAttack(player);
        return new DamageSource(attack.typeHolder(), player) {
            @Override public boolean is(TagKey<DamageType> tag) {
                return tag == DamageTypeTags.BYPASSES_COOLDOWN || super.is(tag);
            }
        };
    }

    private static void strike(ServerPlayer player, AABB bounds, Predicate<AABB> hit, float damage, boolean released) {
        var source = released ? attackIgnoringCooldown(player) : player.damageSources().playerAttack(player);
        targets(player, bounds).forEach((target, boxes) -> {
            if (boxes.stream().anyMatch(hit)) target.hurt(source, damage);
        });
    }

    static Map<LivingEntity, Set<AABB>> targets(ServerPlayer player, AABB bounds) {
        Map<LivingEntity, Set<AABB>> targets = new LinkedHashMap<>();
        for (Entity entity : player.serverLevel().getEntities(player, bounds.inflate(1.0e-7))) {
            Entity parent = entity instanceof PartEntity<?> part ? part.getParent() : entity;
            if (!(parent instanceof LivingEntity living) || living == player || !living.isAlive()
                    || living.isSpectator() || living instanceof ArmorStand) continue;
            Set<AABB> boxes = targets.computeIfAbsent(living, ignored -> new LinkedHashSet<>());
            if (entity instanceof PartEntity<?>) {
                boxes.add(entity.getBoundingBox());
            } else if (living.isMultipartEntity() && living.getParts() != null && living.getParts().length > 0) {
                for (PartEntity<?> part : living.getParts()) boxes.add(part.getBoundingBox());
            } else {
                boxes.add(living.getBoundingBox());
            }
        }
        return targets;
    }
}
