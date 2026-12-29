package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.eval.CastingEnvironment;
import at.petrak.hexcasting.api.casting.eval.env.PackagedItemCastEnv;
import at.petrak.hexcasting.api.misc.MediaConstants;
import at.petrak.hexcasting.api.pigment.FrozenPigment;
import at.petrak.hexcasting.xplat.IXplatAbstractions;
import at.petrak.hexcasting.api.advancements.HexAdvancementTriggers;
import at.petrak.hexcasting.api.utils.MediaHelper;
import at.petrak.hexcasting.api.mod.HexStatistics;
import com.lanzr.hexblade.intent.BladeIntent;
import com.lanzr.hexblade.network.IntentPackets.Motion;
import at.petrak.hexcasting.common.lib.HexItems;
import com.lanzr.hexblade.items.KatanaItem;
import com.lanzr.hexblade.items.KatanaItem.SpellSlot;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

public final class KatanaCastEnv extends PackagedItemCastEnv {
    private static final long ATTACK_COST = MediaConstants.DUST_UNIT / 2;

    private final SpellSlot slot;
    private final ItemStack katana;
    private boolean payingTechnique;
    private boolean doubleStrike;
    private Motion motion;
    private long release;
    private List<KatanaSlash.Echo> echoes;

    public KatanaCastEnv(ServerPlayer player, InteractionHand hand, SpellSlot slot) {
        super(player, hand);
        this.slot = slot;
        this.katana = player.getItemInHand(hand);
    }

    void record(long release, KatanaSlash.Echo slash) {
        if (echoes == null || this.release != release) {
            this.release = release;
            echoes = new ArrayList<>();
        }
        echoes.add(slash);
    }

    public void finishCast(Motion motion) {
        this.motion = motion;
        var gesture = BladeIntent.of(caster).gesture(motion);
        if (gesture != null && gesture.release() == release && echoes != null)
            SlashEchoes.schedule(caster, gesture, echoes);
        echoes = null;
    }

    public static BiConsumer<CastingEnvironment, Boolean> continuationListener() {
        return (env, success) -> {
            if (env instanceof KatanaCastEnv katana) katana.finishContinuation(success);
        };
    }

    // A resumed hex reuses this environment. Only its newly executed slashes may be replayed.
    void finishContinuation(boolean success) {
        if (success && motion != null && echoes != null) finishCast(motion);
        else echoes = null;
    }

    public boolean isSoul() {
        return slot == SpellSlot.SOUL;
    }

    public int bladeTint(Vec3 center) {
        return bladeTint(getPigment(), getWorld().getGameTime(), center);
    }

    public static int attackTint(Player player) {
        return bladeTint(IXplatAbstractions.INSTANCE.getPigment(player), player.level().getGameTime(),
                player.getBoundingBox().getCenter());
    }

    private static int bladeTint(FrozenPigment pigment, long tick, Vec3 center) {
        // Zero selects the original palette. Explicit dyes (even black) are opaque ARGB.
        if (pigment.item().isEmpty() || pigment.item().is(HexItems.DEFAULT_PIGMENT)) return 0;
        return 0xFF000000 | pigment.getColorProvider().getColor(tick, center);
    }

    boolean hasBlade() {
        return katana.getItem() instanceof KatanaItem;
    }

    public boolean supportsSlot() {
        return KatanaItem.supportsSlot(katana, slot);
    }

    public boolean canDevourBlade() {
        return supportsSlot() && caster.getItemInHand(getCastingHand()) == katana
                && (isSoul() || slot == SpellSlot.SCABBARD && !KatanaItem.isDrawn(katana));
    }

    public static boolean payForAttack(ServerPlayer player) {
        if (player.isCreative()) return true;
        var env = new KatanaCastEnv(player, InteractionHand.MAIN_HAND, SpellSlot.BLADE);
        // Swings always allow health to cover a shortfall. Infused spells keep their own overcast gate.
        if (env.extractMediaFromInventory(ATTACK_COST, true, true) > 0) return false;
        return env.extractMediaFromInventory(ATTACK_COST, true, false) <= 0 && player.isAlive();
    }

    static boolean payDoubleStrike(ServerPlayer player, long cost) {
        if (player.isCreative()) return true;
        var env = new KatanaCastEnv(player, InteractionHand.MAIN_HAND, SpellSlot.BLADE);
        // An automatic replay must not overcast or retain the original spell VM across ticks.
        env.doubleStrike = true;
        return env.payTechnique(cost, true) <= 0 && env.payTechnique(cost, false) <= 0;
    }

    long payTechnique(long cost, boolean simulate) {
        payingTechnique = true;
        try {
            // Apply the usual consumption attribute and casting-environment extensions.
            return extractMedia(cost, simulate);
        } finally {
            payingTechnique = false;
        }
    }

    @Override
    public long extractMediaEnvironment(long cost, boolean simulate) {
        if (cost <= 0 || caster.isCreative()) return 0;
        if (!payingTechnique) return extractMediaFromInventory(cost, canOvercast(), simulate);
        var state = BladeIntent.of(caster);
        long due = cost - state.credit();
        if (due <= 0) {
            if (!simulate) {
                state.setCredit(-due);
                if (doubleStrike) BladeIntent.spent(caster, cost);
            }
            return 0;
        }

        var holders = MediaHelper.scanPlayerForMediaStuff(caster);
        long missing = due;
        for (var holder : holders) {
            missing -= MediaHelper.extractMedia(holder, missing, false, true);
            if (missing <= 0) break;
        }
        if (missing > 0) {
            if (doubleStrike) return missing;
            // Leave all health conversion, advancement triggers and overcast checks to Hex.
            // The minimum health charge is not a material overpayment.
            long remainder = extractMediaFromInventory(due, canOvercast(), simulate);
            if (!simulate && remainder <= 0) state.setCredit(0);
            return remainder;
        }
        if (simulate) return 0;
        long left = due;
        // Prefer exact withdrawals before breaking a whole crystal. Keep Hex's priority within each pass.
        for (int pass = 0; pass < 2 && left > 0; pass++) {
            for (var holder : holders) {
                if (pass == 0 && MediaHelper.extractMedia(holder, left, false, true) > left) continue;
                left -= MediaHelper.extractMedia(holder, left, false, false);
                if (left <= 0) break;
            }
        }
        state.setCredit(Math.max(0, -left));
        if (doubleStrike && left <= 0) BladeIntent.spent(caster, cost);
        caster.awardStat(HexStatistics.MEDIA_USED, (int) Math.min(Integer.MAX_VALUE, due - left));
        HexAdvancementTriggers.SPEND_MEDIA_TRIGGER.trigger(caster, due - left, 0);
        return Math.max(0, left);
    }
}
