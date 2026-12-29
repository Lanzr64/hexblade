package com.lanzr.hexblade.client;

import com.lanzr.hexblade.items.KatanaItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemDisplayContext;

final class KatanaLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    KatanaLayer(PlayerRenderer renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       float walkTime, float walkAmount, float partialTick, float age, float headYaw, float headPitch) {
        ItemStack stack = player.getMainHandItem();
        if (player.isSpectator()) return;
        var cast = KatanaClient.castPose(player, partialTick);
        renderBlade(getParentModel(), pose, buffers, light, player, stack, cast,
                cast == null ? ItemStack.EMPTY : player.getItemInHand(cast.hand()), KatanaClient.withdrawal(player, partialTick));
    }

    static void renderBlade(PlayerModel<AbstractClientPlayer> model, PoseStack pose, MultiBufferSource buffers,
                            int light, AbstractClientPlayer player, ItemStack stack, KatanaCastPose cast,
                            ItemStack held, float withdrawal) {
        if (cast != null && !cast.onBelt()) {
            HumanoidArm arm = cast.arm(player);
            cast.render(held, pose, handPose(model, held, arm), buffers, light, arm == HumanoidArm.RIGHT ? 1 : -1, false);
        }
        if (!KatanaItem.canDraw(stack)) return;

        float side = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        PoseStack belt = new PoseStack();
        model.body.translateAndRotate(belt);
        belt.translate(side * 0.28F, 0.65F, -0.05F);
        if (cast != null && cast.onBelt()) cast.liftBelt(belt, side, false);
        belt.mulPose(Axis.ZP.rotationDegrees(side * -44));
        belt.mulPose(Axis.XP.rotationDegrees(19));
        if (cast != null && cast.onBelt()) {
            cast.render(stack, pose, belt, buffers, light, side, false);
            return;
        }
        KatanaClient.renderPart(KatanaClient.SCABBARD, stack, pose, belt, buffers, light);
        if (withdrawal == 1) return;

        KatanaClient.renderPart(KatanaClient.BLADE, stack, pose,
                KatanaClient.bladePose(belt, handPose(model, stack, player.getMainArm()), withdrawal), buffers, light);
    }

    static PoseStack handPose(PlayerModel<AbstractClientPlayer> model, ItemStack stack, HumanoidArm arm) {
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        PoseStack hand = new PoseStack();
        model.translateToHand(arm, hand);
        hand.mulPose(Axis.XP.rotationDegrees(-90));
        hand.mulPose(Axis.YP.rotationDegrees(180));
        hand.translate(side / 16, 0.125F, -0.625F);
        KatanaClient.applyItemTransform(hand, stack, arm == HumanoidArm.RIGHT
                ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
                arm);
        return hand;
    }
}
