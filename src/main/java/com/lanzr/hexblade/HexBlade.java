package com.lanzr.hexblade;

import at.petrak.hexcasting.api.casting.ActionRegistryEntry;
import at.petrak.hexcasting.api.casting.math.HexDir;
import at.petrak.hexcasting.api.casting.math.HexPattern;
import at.petrak.hexcasting.common.lib.hex.HexActions;
import com.lanzr.hexblade.casting.KatanaCastEnv;
import com.lanzr.hexblade.casting.KatanaTechnique;
import com.lanzr.hexblade.casting.IntentAction;
import com.lanzr.hexblade.casting.KatanaInfusionAction;
import com.lanzr.hexblade.casting.MediaAlchemyAction;
import com.lanzr.hexblade.items.KatanaItem;
import com.lanzr.hexblade.items.PythagoreanBladeItem;
import com.lanzr.hexblade.network.KatanaNetwork;
import com.lanzr.hexblade.recipe.MediaAlchemyRecipe;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.network.chat.Component;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.InterModComms;
import net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;
import net.minecraftforge.registries.RegistryObject;

@Mod(HexBlade.ID)
public final class HexBlade {
    public static final String ID = "hexblade";
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);

    public static final RegistryObject<KatanaItem> KATANA = ITEMS.register("katana", KatanaItem::new);
    public static final RegistryObject<KatanaItem> CURSEBOUND_BLADE = ITEMS.register("cursebound_blade",
            () -> new KatanaItem(true));
    public static final RegistryObject<PythagoreanBladeItem> PYTHAGOREAN_BLADE =
            ITEMS.register("pythagorean_blade", PythagoreanBladeItem::new);

    private static final RegistryObject<CreativeModeTab> TAB = TABS.register("general",
            () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.hexblade.general"))
                    .icon(() -> KATANA.get().getDefaultInstance())
                    .displayItems((params, out) -> {
                        out.accept(KATANA.get());
                        out.accept(CURSEBOUND_BLADE.get());
                        out.accept(PYTHAGOREAN_BLADE.get());
                    }).build());

    public HexBlade() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, HexBladeConfig.SPEC);
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(bus);
        TABS.register(bus);
        MediaAlchemyRecipe.register(bus);
        bus.addListener(this::registerActions);
        bus.addListener(this::registerDelayIntegration);
        KatanaNetwork.init();
    }

    private void registerDelayIntegration(InterModEnqueueEvent event) {
        InterModComms.sendTo("hex_ranthought", "after_delayed_cast", KatanaCastEnv::continuationListener);
    }

    private void registerActions(RegisterEvent event) {
        if (!event.getRegistryKey().equals(HexActions.REGISTRY.key())) return;
        action(event, "media_alchemy", MediaAlchemyAction.ANGLES, HexDir.NORTH_EAST, new MediaAlchemyAction());
        for (IntentAction intent : IntentAction.values()) {
            action(event, intent.id, intent.angles, intent.startDir, intent);
        }
        for (KatanaTechnique technique : KatanaTechnique.values()) {
            action(event, technique.id, technique.angles, HexDir.NORTH_EAST, technique);
        }
        for (KatanaItem.SpellSlot slot : KatanaItem.SpellSlot.values()) {
            action(event, "infuse_" + slot.key, slot.infusionAngles, HexDir.NORTH_EAST, new KatanaInfusionAction(slot));
        }
    }

    private static void action(RegisterEvent event, String name, String angles, HexDir dir,
                               at.petrak.hexcasting.api.casting.castables.Action action) {
        event.register(HexActions.REGISTRY.key(), new ResourceLocation(ID, name),
                () -> new ActionRegistryEntry(HexPattern.fromAngles(angles, dir), action));
    }
}
