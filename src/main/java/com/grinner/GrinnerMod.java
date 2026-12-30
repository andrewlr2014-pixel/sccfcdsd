package com.grinner;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(GrinnerMod.ID)
public class GrinnerMod {
    public static final String ID = "grinner";
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);

    public static final RegistryObject<EntityType<GrinnerEntity>> GRINNER = ENTITIES.register("grinner",
            () -> EntityType.Builder.of(GrinnerEntity::new, MobCategory.MONSTER)
                    .sized(1.2F, 4.0F).clientTrackingRange(10).build("grinner"));
    public static final RegistryObject<Item> EGG = ITEMS.register("grinner_spawn_egg",
            () -> new ForgeSpawnEggItem(GRINNER, 0x050505, 0xEEEEEE, new Item.Properties()));

    public static final RegistryObject<Item> EMF = ITEMS.register("emf_reader",
            () -> new Item(new Item.Properties().stacksTo(1)));

    public GrinnerMod() {
        Net.register();
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ENTITIES.register(bus);
        ITEMS.register(bus);
        ModSounds.SOUNDS.register(bus);
        software.bernie.geckolib.GeckoLib.initialize();
        bus.addListener((EntityAttributeCreationEvent e) -> e.put(GRINNER.get(), GrinnerEntity.attributes().build()));
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.SPAWN_EGGS) e.accept(EGG);
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(EMF);
        });
    }
}
