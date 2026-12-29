package com.lanzr.hexblade.client;

import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.casting.BladeDouble;
import com.lanzr.hexblade.items.KatanaItem;
import com.lanzr.hexblade.network.DoublePacket;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.pipeline.VertexConsumerWrapper;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Render player skins directly, including the owner's projections in first person. No dummy entities. */
@Mod.EventBusSubscriber(modid = HexBlade.ID, value = Dist.CLIENT)
public final class DoubleRenderer {
    private static final Map<UUID, History> VIEWS = new HashMap<>();
    private record Departure(Vec3 origin, int tint, DoubleTransition.Dissolve effect, long time) {}
    private static final List<Departure> DEPARTURES = new ArrayList<>();
    private static final Projection[] MODELS = new Projection[2];
    private static final int LIGHT = LightTexture.FULL_BRIGHT;

    private DoubleRenderer() {}

    static void dissolveAvatar(Vec3 origin, int tint, DoubleTransition.AvatarSurface surface, long time) {
        DEPARTURES.add(new Departure(origin, tint, new DoubleTransition.Dissolve(surface), time));
    }

    // One history per visible owner, shared by all five delays. Never copy spell NBT into the ring.
    private record Frame(long tick, ItemStack main, ItemStack off, KatanaCastPose cast,
                         KatanaClient.Animation draw, float attack, float nextAttack,
                         float body, float head, float pitch, Vec3 feet, float yaw,
                         float walk, float speed, boolean crouching, boolean riding) {
        static ItemStack blade(ItemStack stack, ItemStack old) {
            if (!(stack.getItem() instanceof KatanaItem)) return ItemStack.EMPTY;
            if (old.getItem() == stack.getItem() && KatanaItem.isDrawn(old) == KatanaItem.isDrawn(stack)) return old;
            var result = new ItemStack(stack.getItem());
            if (KatanaItem.isDrawn(stack)) result.getOrCreateTag().putBoolean("Drawn", true);
            return result;
        }

        KatanaCastPose castAt(float partial) {
            return cast == null ? null : new KatanaCastPose(cast.hand(), cast.motion(),
                    cast.age() + partial, cast.tint(), cast.heldTicks());
        }

        float swing(float partial) {
            float delta = nextAttack - attack;
            return attack + (delta < 0 ? delta + 1 : delta) * partial;
        }
    }

    private static final class History {
        List<BladeDouble> formation = List.of();

        void depart(BladeDouble copy, long now, AbstractClientPlayer owner) {
            var viewer = Minecraft.getInstance().player;
            if (viewer == null || latest == null || owner.isInvisibleTo(viewer) || owner.isSpectator()) return;
            long time = Math.min(now, copy.end() - 1);
            Frame frame = sample(Math.max(copy.start(), time - copy.delay()));
            Vec3 feet = copy.position(frame.feet, frame.yaw);
            var model = projection(owner);
            float yaw = model.prepare(owner, frame, frame, copy, time - copy.delay(), 0);
            var effect = new DoubleTransition.Dissolve(model.shape(yaw), copy.index());
            DEPARTURES.add(new Departure(feet, copy.tint(), effect, now));
        }

        final Frame[] frames = new Frame[BladeDouble.MAX_DELAY + 2];
        Frame latest;

        void capture(AbstractClientPlayer player, long tick) {
            if (latest != null && latest.tick == tick) return;
            ItemStack main = Frame.blade(player.getMainHandItem(), latest == null ? ItemStack.EMPTY : latest.main);
            ItemStack off = Frame.blade(player.getOffhandItem(), latest == null ? ItemStack.EMPTY : latest.off);
            latest = new Frame(tick, main, off, KatanaClient.castPose(player, 0), KatanaClient.currentAnimation(player),
                    player.getAttackAnim(0), player.getAttackAnim(1), player.yBodyRot, player.yHeadRot, player.getXRot(),
                    player.position(), player.getYRot(), player.walkAnimation.position(1), player.walkAnimation.speed(1),
                    player.isCrouching(), player.isPassenger());
            frames[Math.floorMod(tick, frames.length)] = latest;
        }

        Frame at(long tick) {
            var frame = frames[Math.floorMod(tick, frames.length)];
            return frame != null && frame.tick == tick ? frame : null;
        }

        // A newly tracked owner has no earlier frames. Hold the earliest available pose until caught up.
        Frame sample(long tick) {
            for (long t = Math.max(tick, latest.tick - frames.length + 1); t < latest.tick; t++) {
                Frame frame = at(t);
                if (frame != null) return frame;
            }
            return latest;
        }
    }

    public static void sync(DoublePacket msg) {
        var view = VIEWS.computeIfAbsent(msg.owner(), ignored -> new History());
        var next = msg.apply(view.formation);
        var level = Minecraft.getInstance().level;
        if (level != null && level.getPlayerByUUID(msg.owner()) instanceof AbstractClientPlayer owner) {
            for (var old : view.formation) {
                if ((msg.mask() & (1 << old.index())) == 0) continue;
                if (!next.contains(old)) view.depart(old, level.getGameTime(), owner);
            }
        }
        view.formation = next;
        if (view.formation.isEmpty()) VIEWS.remove(msg.owner());
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || (VIEWS.isEmpty() && DEPARTURES.isEmpty())) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        long now = mc.level.getGameTime();
        DEPARTURES.removeIf(effect -> now - effect.time >= DoubleTransition.LEAVE || now < effect.time);
        VIEWS.entrySet().removeIf(entry -> {
            var view = entry.getValue();
            var owner = mc.level.getPlayerByUUID(entry.getKey()) instanceof AbstractClientPlayer p ? p : null;
            if (owner != null) view.capture(owner, now);
            boolean expired = false;
            for (var copy : view.formation) {
                if (now < copy.end()) continue;
                if (owner != null) view.depart(copy, now, owner);
                expired = true;
            }
            if (expired) view.formation = view.formation.stream().filter(copy -> now < copy.end()).toList();
            return view.formation.isEmpty();
        });
    }

    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof AbstractClientPlayer player) VIEWS.remove(player.getUUID());
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        VIEWS.clear();
        DEPARTURES.clear();
        MODELS[0] = MODELS[1] = null;
    }

    private static Projection projection(AbstractClientPlayer owner) {
        int type = "slim".equals(owner.getModelName()) ? 1 : 0;
        if (MODELS[type] == null) MODELS[type] = new Projection(type == 1);
        return MODELS[type];
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES
                || (VIEWS.isEmpty() && DEPARTURES.isEmpty())) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        float partial = event.getPartialTick();
        long now = mc.level.getGameTime();
        Vec3 camera = event.getCamera().getPosition();
        var buffers = mc.renderBuffers().bufferSource();
        for (var exit : DEPARTURES) {
            exit.effect.draw(event.getPoseStack(), buffers, exit.origin.subtract(camera), exit.tint,
                    now - exit.time + partial);
        }
        for (var entry : VIEWS.entrySet()) {
            if (!(mc.level.getPlayerByUUID(entry.getKey()) instanceof AbstractClientPlayer owner)
                    || owner.isInvisibleTo(mc.player) || !owner.isAlive() || owner.isSpectator()) continue;
            var history = entry.getValue();
            history.capture(owner, now);
            for (var copy : history.formation) {
                if (now < copy.start() || now >= copy.end()) continue;
                long tick = now - copy.delay();
                Frame frame = history.sample(Math.max(tick, copy.start()));
                Frame prev = tick > copy.start() && frame.tick == tick ? history.at(tick - 1) : null;
                if (prev == null) prev = frame;
                Vec3 origin;
                if (copy.delay() == 0) {
                    float yaw = Mth.rotLerp(partial, owner.yRotO, owner.getYRot());
                    origin = copy.position(owner.getPosition(partial), yaw);
                } else {
                    float yaw = Mth.rotLerp(partial, prev.yaw, frame.yaw);
                    origin = copy.position(prev.feet.lerp(frame.feet, partial), yaw);
                }
                var bounds = owner.getBoundingBox().move(origin.subtract(owner.position()));
                if (!event.getFrustum().isVisible(bounds.inflate(2))) continue;
                double distance = origin.add(0, owner.getBbHeight() * .5, 0).distanceTo(camera);
                float fade = Mth.clamp((float) (distance - .8) * 2, 0, 1);
                if (fade <= 0) continue;
                projection(owner).draw(event.getPoseStack(), buffers, owner, origin.subtract(camera), frame, prev,
                        copy, tick, partial, fade);
            }
        }
        buffers.endBatch();
    }

    // The usual player mixin skips this model: the sampled cast is applied after vanilla locomotion.
    static final class Projection extends PlayerModel<AbstractClientPlayer> {
        Projection(boolean slim) {
            super(Minecraft.getInstance().getEntityModels().bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER), slim);
        }

        private KatanaCastPose cast;
        private float withdrawal;

        float prepare(AbstractClientPlayer owner, Frame frame, Frame prev, BladeDouble copy, long tick, float partial) {
            boolean ready = tick == frame.tick;
            float bodyYaw = Mth.rotLerp(partial, prev.body, frame.body);
            float headYaw = Mth.rotLerp(partial, prev.head, frame.head);
            float pitch = Mth.lerp(partial, prev.pitch, frame.pitch);
            var path = copy.path();
            if (path != null) {
                Vec3 forward = path.rotate(Vec3.directionFromRotation(0, bodyYaw));
                Vec3 look = path.rotate(Vec3.directionFromRotation(pitch, headYaw));
                // Keep the body upright. When forward points straight up, use the shoulder axis.
                if (forward.horizontalDistanceSqr() < 1e-8) {
                    Vec3 side = path.rotate(Vec3.directionFromRotation(0, bodyYaw + 90));
                    bodyYaw = yawOf(side) - 90;
                } else bodyYaw = yawOf(forward);
                headYaw = look.horizontalDistanceSqr() < 1e-8 ? bodyYaw : yawOf(look);
                pitch = (float) Math.toDegrees(Math.atan2(-look.y, look.horizontalDistance()));
            }
            cast = ready ? frame.castAt(partial) : null;
            withdrawal = ready && frame.draw != null ? frame.draw.withdrawal(tick, partial)
                    : KatanaItem.isDrawn(frame.main) ? 1 : 0;
            boolean right = owner.getMainArm() == HumanoidArm.RIGHT;
            rightArmPose = (right ? frame.main : frame.off).isEmpty() ? ArmPose.EMPTY : ArmPose.ITEM;
            leftArmPose = (right ? frame.off : frame.main).isEmpty() ? ArmPose.EMPTY : ArmPose.ITEM;
            young = owner.isBaby();
            crouching = frame.crouching;
            riding = frame.riding;
            attackTime = ready ? frame.swing(partial) : 0;
            hat.visible = owner.isModelPartShown(PlayerModelPart.HAT);
            jacket.visible = owner.isModelPartShown(PlayerModelPart.JACKET);
            rightSleeve.visible = owner.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE);
            leftSleeve.visible = owner.isModelPartShown(PlayerModelPart.LEFT_SLEEVE);
            rightPants.visible = owner.isModelPartShown(PlayerModelPart.RIGHT_PANTS_LEG);
            leftPants.visible = owner.isModelPartShown(PlayerModelPart.LEFT_PANTS_LEG);
            float walk = Mth.lerp(partial, prev.walk, frame.walk);
            float speed = ready
                    ? Mth.lerp(partial, prev.speed, frame.speed) : 0;
            prepareMobModel(owner, walk, speed, partial);
            setupAnim(owner, walk, speed, owner.tickCount + partial, Mth.wrapDegrees(headYaw - bodyYaw), pitch);
            KatanaClient.poseBlade(this, owner, frame.main, cast, withdrawal);
            return bodyYaw;
        }

        private void transform(PoseStack pose, float bodyYaw) {
            if (crouching) pose.translate(0, -.125, 0);
            pose.mulPose(Axis.YP.rotationDegrees(180 - bodyYaw));
            pose.scale(-.9375f, -.9375f, .9375f);
            pose.translate(0, -1.501, 0);
        }

        DoubleTransition.Shape shape(float yaw) {
            var local = new PoseStack();
            transform(local, yaw);
            return new DoubleTransition.Shape(this, local);
        }

        void draw(PoseStack pose, MultiBufferSource buffers, AbstractClientPlayer owner, Vec3 relative,
                  Frame frame, Frame prev, BladeDouble copy, long tick, float partial, float fade) {
            float bodyYaw = prepare(owner, frame, prev, copy, tick, partial);
            float age = tick + copy.delay() - copy.start() + partial;
            float skinFade = fade * (1 - DoubleTransition.flash(age));
            pose.pushPose();
            pose.translate(relative.x, relative.y, relative.z);
            transform(pose, bodyYaw);
            int color = FastColor.ARGB32.lerp(.38f, copy.tint(), 0xffffff);
            float r = FastColor.ARGB32.red(color) / 255f;
            float g = FastColor.ARGB32.green(color) / 255f;
            float b = FastColor.ARGB32.blue(color) / 255f;
            if (skinFade > 0) {
                var skin = buffers.getBuffer(RenderType.entityTranslucent(owner.getSkinTextureLocation()));
                renderToBuffer(pose, skin, LIGHT, OverlayTexture.NO_OVERLAY, r, g, b, .54f * skinFade);
            }
            MultiBufferSource blades = type -> {
                if (type.format() != DefaultVertexFormat.NEW_ENTITY) return buffers.getBuffer(type);
                var out = buffers.getBuffer(RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS));
                return new VertexConsumerWrapper(out) {
                    @Override public VertexConsumer color(int red, int green, int blue, int alpha) {
                        return super.color((int) (red * r), (int) (green * g), (int) (blue * b), (int) (alpha * .69f * fade));
                    }
                };
            };
            ItemStack held = cast == null ? ItemStack.EMPTY : cast.hand() == InteractionHand.MAIN_HAND ? frame.main : frame.off;
            KatanaLayer.renderBlade(this, pose, blades, LIGHT, owner, frame.main, cast, held, withdrawal);
            if (!frame.main.isEmpty() && (cast == null || cast.hand() != InteractionHand.MAIN_HAND)
                    && (!KatanaItem.canDraw(frame.main) || withdrawal == 1))
                weapon(frame.main, owner.getMainArm(), pose, blades);
            if (!frame.off.isEmpty() && (cast == null || cast.hand() != InteractionHand.OFF_HAND))
                weapon(frame.off, owner.getMainArm().getOpposite(), pose, blades);
            pose.popPose();
            if (age < DoubleTransition.ARRIVE)
                shape(bodyYaw).arrive(pose, buffers, relative, copy.tint(), copy.index(), age, fade);
        }

        private static float yawOf(Vec3 direction) {
            return (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
        }

        private void weapon(ItemStack item, HumanoidArm arm, PoseStack pose, MultiBufferSource buffers) {
            pose.pushPose();
            KatanaClient.applyPose(pose, KatanaLayer.handPose(this, item, arm));
            var mc = Minecraft.getInstance();
            mc.getItemRenderer().renderStatic(item, ItemDisplayContext.NONE, LIGHT, OverlayTexture.NO_OVERLAY,
                    pose, buffers, mc.level, 0);
            pose.popPose();
        }
    }
}
