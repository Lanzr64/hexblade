package com.lanzr.hexblade.casting;

import at.petrak.hexcasting.api.casting.castables.Action;
import at.petrak.hexcasting.api.casting.eval.CastingEnvironment;
import at.petrak.hexcasting.api.casting.eval.OperationResult;
import at.petrak.hexcasting.api.casting.eval.sideeffects.OperatorSideEffect;
import at.petrak.hexcasting.api.casting.eval.vm.CastingImage;
import at.petrak.hexcasting.api.casting.eval.vm.SpellContinuation;
import at.petrak.hexcasting.api.casting.iota.BooleanIota;
import at.petrak.hexcasting.api.casting.iota.DoubleIota;
import at.petrak.hexcasting.api.casting.math.HexDir;
import at.petrak.hexcasting.api.casting.mishaps.MishapDisallowedSpell;
import at.petrak.hexcasting.common.lib.hex.HexEvalSounds;
import com.lanzr.hexblade.intent.BladeIntent;
import com.lanzr.hexblade.intent.IntentClock;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

public enum IntentAction implements Action {
    OPEN("release_intent", "edwwwwedwwwddedwwwddedwdwd", HexDir.NORTH_EAST),
    CLOSE("still_intent", "edwwwwedwwwddedwwwdd", HexDir.NORTH_EAST),
    READ("read_intent", "edwwwedwwddedwwdd", HexDir.NORTH_EAST),
    INTROSPECT("introspect_intent", "edwwwedwwddedwwwaa", HexDir.NORTH_EAST);

    public final String id;
    public final String angles;
    public final HexDir startDir;

    IntentAction(String id, String angles, HexDir startDir) {
        this.id = id;
        this.angles = angles;
        this.startDir = startDir;
    }

    @Override public OperationResult operate(CastingEnvironment env, CastingImage image, SpellContinuation next) {
        var player = env.getCaster();
        if (player == null || !BladeIntent.of(player).unlocked())
            throw new MishapDisallowedSpell("blade_insight_locked", null);
        var intent = BladeIntent.of(player);
        var stack = image.getStack();
        List<OperatorSideEffect> effects = List.of();
        if (this == READ || this == INTROSPECT) {
            var output = new ArrayList<>(stack);
            output.add(this == INTROSPECT ? new BooleanIota(intent.active())
                    : new DoubleIota((double) intent.energy() / IntentClock.UNIT));
            stack = List.copyOf(output);
        } else {
            if (this == OPEN && !intent.active() && intent.energy() < intent.threshold()) {
                player.displayClientMessage(Component.translatable("hexblade.intent.insufficient",
                        (double) intent.energy() / IntentClock.UNIT, intent.threshold() / IntentClock.UNIT), true);
                throw new MishapDisallowedSpell("blade_intent_low", null);
            }
            // Defer state changes until the VM accepts the operation.
            KatanaTechnique.Effect change = ctx -> intent.toggle(this == OPEN);
            effects = List.of(new OperatorSideEffect.AttemptSpell(change, false, false));
        }
        var result = image.copy(stack, image.getParenCount(), image.getParenthesized(),
                image.getEscapeNext(), image.getOpsConsumed() + 1, image.getUserData());
        return new OperationResult(result, effects, next, HexEvalSounds.NORMAL_EXECUTE);
    }
}
