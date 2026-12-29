package com.lanzr.hexblade.client;

import com.lanzr.hexblade.HexBlade;
import com.lanzr.hexblade.items.KatanaItem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = HexBlade.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class HexBladeClient {
    private HexBladeClient() {}

    @SubscribeEvent public static void shaders(RegisterShadersEvent event) {
        SpatialCutEffect.register(event);
    }

    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ItemProperties.register(HexBlade.KATANA.get(), new ResourceLocation(HexBlade.ID, "drawn"),
                    (stack, level, holder, seed) -> KatanaItem.isDrawn(stack) ? 1.0F : 0.0F);
        });
    }

    @SubscribeEvent public static void katanaKey(RegisterKeyMappingsEvent event) {
        event.register(KatanaClient.TOGGLE);
    }

    @SubscribeEvent public static void overlay(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("blade_intent", IntentClient::hud);
    }

    @SubscribeEvent public static void katanaModels(ModelEvent.RegisterAdditional event) {
        event.register(KatanaClient.BLADE);
        event.register(KatanaClient.SCABBARD);
    }

    @SubscribeEvent public static void layers(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            PlayerRenderer renderer = event.getSkin(skin);
            if (renderer != null) {
                renderer.addLayer(new KatanaLayer(renderer));
                renderer.addLayer(new IntentAvatar(renderer));
            }
        }
    }
}
