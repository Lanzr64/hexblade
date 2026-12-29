package com.lanzr.hexblade.items;

import at.petrak.hexcasting.api.casting.ParticleSpray;
import at.petrak.hexcasting.api.casting.eval.vm.CastingImage;
import at.petrak.hexcasting.api.casting.eval.vm.CastingVM;
import at.petrak.hexcasting.api.casting.iota.BooleanIota;
import at.petrak.hexcasting.api.casting.iota.EntityIota;
import at.petrak.hexcasting.api.casting.iota.Iota;
import at.petrak.hexcasting.api.casting.iota.IotaType;
import at.petrak.hexcasting.api.casting.iota.NullIota;
import at.petrak.hexcasting.api.mod.HexConfig;
import at.petrak.hexcasting.common.items.magic.ItemMediaHolder;
import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.Multimap;
import com.lanzr.hexblade.casting.KatanaCastEnv;
import com.lanzr.hexblade.network.KatanaNetwork;
import com.lanzr.hexblade.network.IntentPackets.Motion;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

public class KatanaItem extends SwordItem {
    private static final String DRAWN = "Drawn";
    private static final String SPELLS = "KatanaSpells";
    private static final String DEVOURED_DAMAGE = "DevouredAttackBonus";
    private final boolean cursebound;

    public enum CastMotion {
        SHEATHED, DRAWN, BOUND, PYTHAGOREAN, BOUND_STRIKE, DRAWN_STRIKE, PYTHAGOREAN_STRIKE;

        public boolean isStrike() {
            return this == BOUND_STRIKE || this == DRAWN_STRIKE || this == PYTHAGOREAN_STRIKE;
        }

        public boolean matches(CastMotion held) {
            return switch (this) {
                case BOUND_STRIKE -> held == BOUND;
                case DRAWN_STRIKE -> held == DRAWN;
                case PYTHAGOREAN_STRIKE -> held == PYTHAGOREAN;
                default -> this == held;
            };
        }
    }

    public static CastMotion attackMotion(ItemStack stack) {
        CastMotion held = castMotion(stack);
        if (held == CastMotion.DRAWN) return CastMotion.DRAWN_STRIKE;
        if (held == CastMotion.BOUND) return CastMotion.BOUND_STRIKE;
        if (held == CastMotion.PYTHAGOREAN) return CastMotion.PYTHAGOREAN_STRIKE;
        return null;
    }

    public static CastMotion castMotion(ItemStack stack) {
        if (!(stack.getItem() instanceof KatanaItem item)) return null;
        if (item instanceof PythagoreanBladeItem) return CastMotion.PYTHAGOREAN;
        if (item.cursebound) return CastMotion.BOUND;
        return isDrawn(stack) ? CastMotion.DRAWN : CastMotion.SHEATHED;
    }

    public enum SpellSlot {
        SCABBARD("scabbard", "wwedwwwdded"),
        BLADE("blade", "edwwwwedwwwdd"),
        SOUL("soul", "edwwwwedwwwdded");

        public final String key;
        public final String infusionAngles;

        SpellSlot(String key, String infusionAngles) {
            this.key = key;
            this.infusionAngles = infusionAngles;
        }
    }

    public KatanaItem() {
        this(false);
    }

    public KatanaItem(boolean cursebound) {
        super(cursebound ? Tiers.WOOD : Tiers.IRON, 3, -2.0F, new Properties());
        this.cursebound = cursebound;
    }

    @Override
    public boolean canBeDepleted() {
        return false;
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return true;
    }

    @Override
    public int getEnchantmentValue() {
        return Tiers.GOLD.getEnchantmentValue();
    }

    public static void setDevouredDamage(ItemStack stack, double bonus) {
        stack.getOrCreateTag().putDouble(DEVOURED_DAMAGE, bonus);
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        var defaults = super.getAttributeModifiers(slot, stack);
        if (slot != EquipmentSlot.MAINHAND || !stack.hasTag()
                || !stack.getTag().contains(DEVOURED_DAMAGE, Tag.TAG_DOUBLE)) return defaults;

        var modifiers = ArrayListMultimap.create(defaults);
        modifiers.replaceValues(Attributes.ATTACK_DAMAGE, List.of(new AttributeModifier(
                BASE_ATTACK_DAMAGE_UUID, "Weapon modifier", stack.getTag().getDouble(DEVOURED_DAMAGE),
                AttributeModifier.Operation.ADDITION)));
        return modifiers;
    }

    public static boolean canDraw(ItemStack stack) {
        return stack.getItem() instanceof KatanaItem item && !item.cursebound && !(item instanceof PythagoreanBladeItem);
    }

    public static boolean castsOnAttack(ItemStack stack) {
        return stack.getItem() instanceof KatanaItem item && (item.cursebound || item instanceof PythagoreanBladeItem);
    }

    public static boolean isDrawn(ItemStack stack) {
        return stack.getItem() instanceof PythagoreanBladeItem
                || canDraw(stack) && stack.hasTag() && stack.getTag().getBoolean(DRAWN);
    }

    static void setDrawn(ItemStack stack, boolean drawn) {
        if (drawn && canDraw(stack)) {
            stack.getOrCreateTag().putBoolean(DRAWN, true);
        } else {
            stack.removeTagKey(DRAWN);
        }
    }

    public static boolean supportsSlot(ItemStack stack, SpellSlot slot) {
        if (!(stack.getItem() instanceof KatanaItem item)) return false;
        return switch (slot) {
            case BLADE -> true;
            case SOUL -> !item.cursebound;
            case SCABBARD -> !(item instanceof PythagoreanBladeItem);
        };
    }

    public static boolean hasSpell(ItemStack stack, SpellSlot slot) {
        return supportsSlot(stack, slot) && stack.hasTag()
                && stack.getTag().getCompound(SPELLS).contains(slot.key, Tag.TAG_LIST);
    }

    public static boolean hasAnySpell(ItemStack stack) {
        for (SpellSlot slot : SpellSlot.values()) {
            if (hasSpell(stack, slot)) return true;
        }
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        if (cursebound) {
            tooltip.add(Component.translatable("hexblade.tooltip.cursebound_blade")
                    .withStyle(net.minecraft.ChatFormatting.RED));
        } else if (this instanceof PythagoreanBladeItem) {
            tooltip.add(Component.translatable("hexblade.tooltip.pythagorean_blade")
                    .withStyle(net.minecraft.ChatFormatting.AQUA));
        }
        List<Component> infused = new ArrayList<>();
        for (SpellSlot slot : SpellSlot.values()) {
            if (hasSpell(stack, slot)) {
                infused.add(Component.translatable("hexblade.tooltip.katana." + slot.key)
                        .withStyle(style -> style.withColor(ItemMediaHolder.HEX_COLOR)));
            }
        }
        if (!infused.isEmpty()) {
            tooltip.add(Component.translatable("hexblade.tooltip.katana.infused",
                    ComponentUtils.formatList(infused, Component.translatable("hexblade.tooltip.katana.separator"))));
        }
    }

    public static void clearSpells(ItemStack stack) {
        stack.removeTagKey(SPELLS);
    }

    public static void writeSpell(ItemStack stack, SpellSlot slot, ListTag program) {
        if (!supportsSlot(stack, slot)) return;
        CompoundTag spells = stack.getOrCreateTag().getCompound(SPELLS);
        spells.put(slot.key, program.copy());
        stack.getOrCreateTag().put(SPELLS, spells);
    }

    public static List<Iota> readSpell(ItemStack stack, SpellSlot slot, ServerLevel level) {
        if (!hasSpell(stack, slot)) return List.of();
        ListTag program = stack.getTag().getCompound(SPELLS).getList(slot.key, Tag.TAG_COMPOUND);
        List<Iota> result = new ArrayList<>(program.size());
        for (int i = 0; i < program.size(); i++) {
            result.add(IotaType.deserialize(program.getCompound(i), level));
        }
        return result;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        SpellSlot slot = isDrawn(stack) ? SpellSlot.BLADE : SpellSlot.SCABBARD;
        return useSpell(player, hand, slot, List.of());
    }

    @Override
    public boolean onLeftClickEntity(ItemStack stack, Player player, Entity target) {
        if (player instanceof ServerPlayer server && castsOnAttack(stack) && hasSpell(stack, SpellSlot.BLADE)
                && !server.getCooldowns().isOnCooldown(this)) {
            KatanaCombat.beginBladeAttack(server, stack);
        }
        return false;
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        boolean result = super.hurtEnemy(stack, target, attacker);
        if (attacker instanceof ServerPlayer player && KatanaCombat.finishBladeAttack(player, stack)) {
            useSpell(player, InteractionHand.MAIN_HAND, SpellSlot.BLADE, List.of(new EntityIota(target)));
        }
        return result;
    }

    public static void castOnClick(ServerPlayer player, boolean attack) {
        var stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof KatanaItem item)) return;
        if (attack && castsOnAttack(stack)) {
            // Air and intercepted block clicks have no server-side vanilla attack event.
            if (KatanaCombat.trySwing(player)) castMiss(player);
        } else if (!attack && item.cursebound) {
            item.useSpell(player, InteractionHand.MAIN_HAND, SpellSlot.SCABBARD, List.of());
        }
    }

    static void castMiss(ServerPlayer player) {
        var stack = player.getMainHandItem();
        if (stack.getItem() instanceof KatanaItem item && castsOnAttack(stack) && hasSpell(stack, SpellSlot.BLADE)) {
            item.useSpell(player, InteractionHand.MAIN_HAND, SpellSlot.BLADE, List.of(new NullIota()));
        }
    }

    private InteractionResultHolder<ItemStack> useSpell(Player player, InteractionHand hand, SpellSlot slot,
                                                       List<Iota> initialStack) {
        ItemStack stack = player.getItemInHand(hand);
        if (!hasSpell(stack, slot) || !player.isAlive() || player.isUsingItem() || player.isSpectator()
                || player.getCooldowns().isOnCooldown(this)
                || player instanceof ServerPlayer serverPlayer && KatanaCombat.isTransitioning(serverPlayer)) {
            return InteractionResultHolder.fail(stack);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.getCooldowns().addCooldown(this, HexConfig.common().artifactCooldown());
            cast(serverPlayer, hand, slot, initialStack);
        }
        // Consume without starting a second, vanilla swing on the client.
        return InteractionResultHolder.consume(stack);
    }

    void castSoul(ServerPlayer player, boolean drawing) {
        // A quick draw never changes the stack's persistent Drawn flag.
        cast(player, InteractionHand.MAIN_HAND, SpellSlot.SOUL, List.of(new BooleanIota(drawing)));
    }

    final void cast(ServerPlayer player, InteractionHand hand, SpellSlot slot, List<Iota> initialStack) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isAlive() || player.isSpectator() || stack.getItem() != this || !hasSpell(stack, slot)) return;
        KatanaCastEnv environment = new KatanaCastEnv(player, hand, slot);
        // Soul casts and left-click attacks already animate independently of the spell.
        if (slot == SpellSlot.SCABBARD || slot == SpellSlot.BLADE && canDraw(stack)) {
            KatanaNetwork.castMotion(player, hand, castMotion(stack), environment.bladeTint(player.getBoundingBox().getCenter()));
        }
        CastingVM vm = CastingVM.empty(environment);
        if (!initialStack.isEmpty()) {
            vm.setImage(new CastingImage().copy(initialStack, 0, List.of(), false, 0, new CompoundTag()));
        }
        var result = vm.queueExecuteAndWrapIotas(readSpell(stack, slot, player.serverLevel()), player.serverLevel());
        player.awardStat(Stats.ITEM_USED.get(this));
        if (result.getResolutionType().getSuccess()) {
            environment.finishCast(switch (slot) {
                case BLADE -> Motion.SWEEP;
                case SCABBARD -> Motion.SEAL;
                case SOUL -> !initialStack.isEmpty() && initialStack.get(0) instanceof BooleanIota flag
                        && !flag.getBool() ? Motion.SHEATHE : Motion.DRAW;
            });
            ParticleSpray.burst(player.position().add(0, 1, 0), 0.4, 12)
                    .sprayParticles(player.serverLevel(), environment.getPigment());
        }
        var sound = environment.getSound().sound();
        if (sound != null) {
            boolean success = result.getResolutionType().getSuccess();
            if (success) sound = SoundEvents.AMETHYST_BLOCK_CHIME;
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    sound, SoundSource.PLAYERS, success ? 0.65F : 1, 1);
        }
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || oldStack.getItem() != newStack.getItem();
    }
}
