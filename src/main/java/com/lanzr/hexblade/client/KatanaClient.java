package com.lanzr.hexblade.client;

import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.casting.KatanaCastEnv;
import com.lanzr.hexblade.items.KatanaCombat.Action;
import com.lanzr.hexblade.items.KatanaCombat;
import com.lanzr.hexblade.items.KatanaItem;
import com.lanzr.hexblade.items.KatanaItem.CastMotion;
import com.lanzr.hexblade.items.PythagoreanBladeItem;
import com.lanzr.hexblade.mixin.ItemInHandRendererInvoker;
import com.lanzr.hexblade.network.KatanaNetwork;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = HexBlade.ID, value = Dist.CLIENT)
public final class KatanaClient {
    static final ResourceLocation BLADE = new ResourceLocation(HexBlade.ID, "item/katana_blade");
    static final ResourceLocation SCABBARD = new ResourceLocation(HexBlade.ID, "item/katana_scabbard");
    static final KeyMapping TOGGLE = new KeyMapping("key.hexblade.katana", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "itemGroup.hexblade.general");

    record Animation(Action action, long start, int slot) {
        boolean hasSettled(long tick, boolean drawn) {
            return tick - start >= action.duration && drawn == (action == Action.DRAW);
        }

        float withdrawal(long tick, float partialTick) {
            return action.withdrawal(tick - start + partialTick);
        }
    }

    private static final Map<AbstractClientPlayer, Animation> ANIMATIONS = new WeakHashMap<>();
    private record Cast(InteractionHand hand, CastMotion motion, long start, int slot, int tint, int heldTicks) {}
    private static final Map<AbstractClientPlayer, Cast> CASTS = new WeakHashMap<>();
    private static boolean attackHeld;
    private static boolean useHeld;

    private KatanaClient() {}

    public static void play(int entityId, Action action, long start) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(entityId) instanceof AbstractClientPlayer player) {
            CASTS.remove(player);
            if (action == Action.IDLE) ANIMATIONS.remove(player);
            else ANIMATIONS.put(player, new Animation(action, start, selectedSlot(player)));
        }
    }

    public static void playCast(int entityId, InteractionHand hand, CastMotion motion, long start, int tint, int heldTicks) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(entityId) instanceof AbstractClientPlayer player) {
            if (motion.isStrike()) {
                startStrike(player, motion, tint);
                return;
            }
            // A new cast is only accepted after the server finishes any draw transition.
            ANIMATIONS.remove(player);
            if (motion == CastMotion.PYTHAGOREAN) {
                if (player instanceof LocalPlayer) {
                    // The hand has already started moving locally. Never replay a delayed release.
                    if (heldTicks >= 0 || !player.isUsingItem() || player.getUsedItemHand() != hand) return;
                } else if (heldTicks >= 0) {
                    start = level.getGameTime();
                }
            }
            CASTS.put(player, new Cast(hand, motion, start, selectedSlot(player), tint, heldTicks));
        }
    }

    private static void startStrike(AbstractClientPlayer player, CastMotion motion, int tint) {
        long now = player.level().getGameTime();
        int slot = selectedSlot(player);
        Cast previous = CASTS.get(player);
        // Rapid clicks must not restart the windup before the weapon has crossed the target.
        if (previous != null && previous.motion == motion && previous.slot == slot
                && now - previous.start < KatanaCastPose.strikeRecovery(motion)) return;
        CASTS.put(player, new Cast(InteractionHand.MAIN_HAND, motion, now, slot, tint, 0));
    }

    @SubscribeEvent
    public static void release(LivingEntityUseItemEvent.Stop event) {
        if (!(event.getEntity() instanceof LocalPlayer player)
                || !(event.getItem().getItem() instanceof PythagoreanBladeItem)) return;
        var cast = CASTS.get(player);
        int tint = cast != null && cast.motion == CastMotion.PYTHAGOREAN ? cast.tint : 0;
        CASTS.put(player, new Cast(player.getUsedItemHand(), CastMotion.PYTHAGOREAN, player.level().getGameTime(),
                selectedSlot(player), tint, player.getTicksUsingItem()));
    }

    static KatanaCastPose castPose(AbstractClientPlayer player, float partialTick) {
        Cast cast = CASTS.get(player);
        // A right-click can start locally during the cut's recovery, before its hold packet arrives.
        if (cast != null && cast.motion == CastMotion.PYTHAGOREAN_STRIKE && player instanceof LocalPlayer
                && player.getUseItem().getItem() instanceof PythagoreanBladeItem) {
            CASTS.remove(player);
            cast = null;
        }
        if (cast == null) {
            if (player.getUseItem().getItem() instanceof PythagoreanBladeItem) {
                return new KatanaCastPose(player.getUsedItemHand(), CastMotion.PYTHAGOREAN,
                        player.getTicksUsingItem() + partialTick, 0, PythagoreanBladeItem.HOLDING);
            }
            return null;
        }
        float age = player.level().getGameTime() - cast.start + partialTick;
        boolean holding = cast.heldTicks == PythagoreanBladeItem.HOLDING;
        if (holding && player instanceof LocalPlayer && player.isUsingItem()) {
            age = player.getTicksUsingItem() + partialTick;
        }
        // The entity's vanilla use flag and equipment can arrive just after the start packet.
        boolean stopped = !player.isUsingItem() || player.getUsedItemHand() != cast.hand;
        if (holding && stopped && age < 3) return null;
        if ((holding ? stopped : age >= KatanaCastPose.duration(cast.motion)) || !player.isAlive() || player.isSpectator()
                || cast.hand == InteractionHand.MAIN_HAND && cast.slot != selectedSlot(player)
                || !cast.motion.matches(KatanaItem.castMotion(player.getItemInHand(cast.hand)))) {
            CASTS.remove(player);
            return null;
        }
        return new KatanaCastPose(cast.hand, cast.motion, Math.max(0, age), cast.tint, cast.heldTicks);
    }

    public static boolean rendersCast(AbstractClientPlayer player, HumanoidArm arm) {
        var cast = castPose(player, Minecraft.getInstance().getFrameTime());
        return cast != null && cast.arm(player) == arm;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var client = Minecraft.getInstance();
        var player = client.player;
        if (player == null || !client.options.keyAttack.isDown()) attackHeld = false;
        if (player != null) castPose(player, 0);
        if (player == null || !client.options.keyUse.isDown()) useHeld = false;
        Animation animation = player == null ? null : currentAnimation(player);
        while (TOGGLE.consumeClick()) {
            if (player != null && KatanaItem.canDraw(player.getMainHandItem())
                    && !player.isSpectator() && animation == null) {
                KatanaNetwork.requestToggle();
            }
        }
    }

    @SubscribeEvent
    public static void interact(InputEvent.InteractionKeyMappingTriggered event) {
        var player = Minecraft.getInstance().player;
        if (player == null || player.isSpectator() || event.getHand() != InteractionHand.MAIN_HAND) return;
        ItemStack held = player.getMainHandItem();
        if (event.isAttack() && !attackHeld && !player.isUsingItem()) {
            var motion = KatanaItem.attackMotion(held);
            if (motion != null && currentAnimation(player) == null) {
                startStrike(player, motion, KatanaCastEnv.attackTint(player));
            }
        }
        if (KatanaItem.castsOnAttack(held)) {
            boolean attack = event.isAttack();
            var slot = attack ? KatanaItem.SpellSlot.BLADE : KatanaItem.SpellSlot.SCABBARD;
            // An empty scabbard still allows normal block and entity interactions.
            if (!attack && (!event.isUseItem() || !KatanaItem.hasSpell(held, slot))) return;
            // Let vanilla swing and hit entities even while the hex is on cooldown.
            HitResult hit = Minecraft.getInstance().hitResult;
            if (!attack || hit != null && hit.getType() == HitResult.Type.BLOCK) {
                event.setCanceled(true);
                event.setSwingHand(false);
            }
            boolean repeat = attack ? attackHeld : useHeld;
            if (attack) attackHeld = true;
            else useHeld = true;
            // The server resolves entity attacks after melee damage. An early empty cast would consume the cooldown.
            if (attack && hit != null && hit.getType() == HitResult.Type.ENTITY) return;
            // An ordinary swing still costs media with no Blade hex or while it is on cooldown.
            if (!repeat && !player.isUsingItem() && (attack || !player.getCooldowns().isOnCooldown(held.getItem()))) {
                KatanaNetwork.requestClickCast(attack, player.getInventory().selected);
            }
            return;
        }
        if (!event.isAttack() || !KatanaItem.canDraw(held)) return;
        boolean busy = currentAnimation(player) != null;
        if (!busy && KatanaItem.isDrawn(held)) {
            attackHeld = true;
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(false);
        // Forge also sends attack events every tick while mining. Discard presses during the animation.
        if (!attackHeld && !busy && !player.isUsingItem()) KatanaNetwork.requestQuickDraw();
        attackHeld = true;
    }

    @SubscribeEvent
    public static void miss(PlayerInteractEvent.LeftClickEmpty event) {
        // Forge only fires air swings on the client. Entity and block attacks reach the server directly.
        if (KatanaItem.castMotion(event.getEntity().getMainHandItem()) == CastMotion.DRAWN) KatanaNetwork.swingAtAir();
    }

    @SubscribeEvent
    public static void firstPerson(RenderHandEvent event) {
        var client = Minecraft.getInstance();
        var player = client.player;
        ItemStack stack = event.getItemStack();
        if (player == null || !(stack.getItem() instanceof KatanaItem)) return;
        var cast = castPose(player, event.getPartialTick());
        if (cast != null && (cast.hand() != event.getHand() || !cast.motion().matches(KatanaItem.castMotion(stack)))) {
            cast = null;
        }
        if (cast == null && (event.getHand() != InteractionHand.MAIN_HAND || !KatanaItem.canDraw(stack))) return;
        float withdrawal = withdrawal(player, event.getPartialTick());
        // Vanilla can still hold the previous sheathed stack when the draw animation finishes.
        if (cast == null && withdrawal == 1 && KatanaItem.isDrawn(stack)) return;
        event.setCanceled(true);

        PoseStack view = event.getPoseStack();
        HumanoidArm mainArm = cast == null ? player.getMainArm() : cast.arm(player);
        float side = mainArm == HumanoidArm.RIGHT ? 1 : -1;

        PoseStack belt = new PoseStack();
        belt.translate(-side * 0.39F, -0.48F, -0.92F);
        if (cast != null && cast.onBelt()) cast.liftBelt(belt, side, true);
        belt.mulPose(Axis.ZP.rotationDegrees(side * 132));
        belt.mulPose(Axis.XP.rotationDegrees(-18));

        PoseStack hand = new PoseStack();
        // Melee owns the whole first-person stroke, including windup and recovery.
        float swing = cast != null && cast.motion().isStrike() ? 0 : event.getSwingProgress();
        float swingRoot = Mth.sqrt(swing);
        hand.translate(-side * 0.4F * Mth.sin(swingRoot * Mth.PI),
                0.2F * Mth.sin(swingRoot * Mth.TWO_PI), -0.2F * Mth.sin(swing * Mth.PI));
        var vanillaHand = (ItemInHandRendererInvoker) client.gameRenderer.itemInHandRenderer;
        // Vanilla resets the equip height on use, which would hide the start of the sweep.
        vanillaHand.hexblade$applyItemArmTransform(hand, mainArm, cast == null ? event.getEquipProgress() : 0);
        vanillaHand.hexblade$applyItemArmAttackTransform(hand, mainArm, swing);
        applyItemTransform(hand, stack, mainArm == HumanoidArm.RIGHT
                ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND, mainArm);

        if (cast != null) {
            cast.render(stack, view, cast.onBelt() ? belt : hand, event.getMultiBufferSource(),
                    event.getPackedLight(), side, true);
            return;
        }

        PoseStack blade = bladePose(belt, hand, withdrawal);
        // Lower the empty scabbard out of view after the blade clears the mouth.
        if (withdrawal < 1) {
            PoseStack scabbard = new PoseStack();
            float lowering = smooth(Mth.clamp((withdrawal - KatanaCombat.BLADE_CLEARANCE)
                    / (1 - KatanaCombat.BLADE_CLEARANCE), 0, 1));
            scabbard.translate(0, -0.65F * lowering, 0);
            applyPose(scabbard, belt);
            renderPart(SCABBARD, stack, view, scabbard, event.getMultiBufferSource(), event.getPackedLight());
        }

        renderPart(BLADE, stack, view, blade, event.getMultiBufferSource(), event.getPackedLight());
    }

    public static void posePlayer(PlayerModel<?> model, AbstractClientPlayer player) {
        if (model instanceof DoubleRenderer.Projection) return;
        float partialTick = Minecraft.getInstance().getFrameTime();
        poseBlade(model, player, player.getMainHandItem(), castPose(player, partialTick), withdrawal(player, partialTick));
    }

    static void poseBlade(PlayerModel<?> model, AbstractClientPlayer player, ItemStack stack,
                          KatanaCastPose cast, float withdrawal) {
        if (cast != null) {
            cast.poseArm(model, player);
            return;
        }
        if (!KatanaItem.canDraw(stack)) return;
        if (withdrawal == 0 || withdrawal == 1) return;

        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        float side = right ? 1 : -1;
        var arm = right ? model.rightArm : model.leftArm;
        float weight = smooth(4 * withdrawal * (1 - withdrawal));
        arm.xRot = Mth.lerp(weight, arm.xRot, -0.85F);
        arm.yRot = Mth.lerp(weight, arm.yRot, -side * 0.16F);
        arm.zRot = Mth.lerp(weight, arm.zRot, side * 0.20F);
        (right ? model.rightSleeve : model.leftSleeve).copyFrom(arm);
    }

    public static float withdrawal(AbstractClientPlayer player, float partialTick) {
        Animation animation = currentAnimation(player);
        if (animation == null) return KatanaItem.isDrawn(player.getMainHandItem()) ? 1 : 0;
        return animation.withdrawal(player.level().getGameTime(), partialTick);
    }

    static Animation currentAnimation(AbstractClientPlayer player) {
        Animation animation = ANIMATIONS.get(player);
        if (animation == null) return null;
        ItemStack held = player.getMainHandItem();
        // The equipment update can arrive after the animation reaches its last pose.
        if (!KatanaItem.canDraw(held) || selectedSlot(player) != animation.slot
                || animation.hasSettled(player.level().getGameTime(), KatanaItem.isDrawn(held))) {
            ANIMATIONS.remove(player);
            return null;
        }
        return animation;
    }

    private static int selectedSlot(AbstractClientPlayer player) {
        return player instanceof LocalPlayer ? player.getInventory().selected : -1;
    }

    static PoseStack bladePose(PoseStack belt, PoseStack hand, float withdrawal) {
        final float clearance = KatanaCombat.BLADE_CLEARANCE;
        if (withdrawal == 0) return belt;
        if (withdrawal == 1) return hand;
        PoseStack blade = new PoseStack();
        applyPose(blade, belt);
        blade.translate(0, -1.15F * smooth(Math.min(withdrawal / clearance, 1)), 0);
        if (withdrawal <= clearance) return blade;

        float amount = smooth((withdrawal - clearance) / (1 - clearance));
        var from = blade.last().pose();
        var to = hand.last().pose();
        Vector3f position = from.getTranslation(new Vector3f()).lerp(to.getTranslation(new Vector3f()), amount);
        Quaternionf rotation = from.getUnnormalizedRotation(new Quaternionf())
                .slerp(to.getUnnormalizedRotation(new Quaternionf()), amount);
        Vector3f scale = from.getScale(new Vector3f()).lerp(to.getScale(new Vector3f()), amount);
        PoseStack result = new PoseStack();
        result.translate(position.x, position.y, position.z);
        result.mulPose(rotation);
        result.scale(scale.x, scale.y, scale.z);
        return result;
    }

    static void applyItemTransform(PoseStack pose, ItemStack stack, ItemDisplayContext context, HumanoidArm arm) {
        var client = Minecraft.getInstance();
        var model = client.getItemRenderer().getModel(stack, client.level, client.player, 0);
        model.getTransforms().getTransform(context).apply(arm == HumanoidArm.LEFT, pose);
    }

    static void renderPart(ResourceLocation part, ItemStack stack, PoseStack view, PoseStack transform,
                           MultiBufferSource buffers, int light) {
        var minecraft = Minecraft.getInstance();
        var model = minecraft.getModelManager().getModel(part);
        view.pushPose();
        applyPose(view, transform);
        minecraft.getItemRenderer().render(stack, ItemDisplayContext.NONE, false, view, buffers,
                light, OverlayTexture.NO_OVERLAY, model);
        view.popPose();
    }

    static void applyPose(PoseStack target, PoseStack source) {
        target.mulPoseMatrix(source.last().pose());
        target.last().normal().mul(source.last().normal());
    }

    private static float smooth(float progress) {
        return progress * progress * (3 - 2 * progress);
    }
}
