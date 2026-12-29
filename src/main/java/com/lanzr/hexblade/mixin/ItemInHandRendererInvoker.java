package com.lanzr.hexblade.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ItemInHandRenderer.class)
public interface ItemInHandRendererInvoker {
    @Invoker("applyItemArmTransform")
    void hexblade$applyItemArmTransform(PoseStack pose, HumanoidArm arm, float equipProgress);

    @Invoker("applyItemArmAttackTransform")
    void hexblade$applyItemArmAttackTransform(PoseStack pose, HumanoidArm arm, float swingProgress);
}
