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
    public static final RegistryObject<Item> SPIRIT_BOX = ITEMS.register("spirit_box",
            () -> new SpiritBoxItem(new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> THERMOMETER = ITEMS.register("thermometer",
            () -> new ToolItem("thermo", new Item.Properties().stacksTo(1)));
    public static final RegistryObject<Item> SENSOR = ITEMS.register("motion_sensor",
            () -> new ToolItem("sensor", new Item.Properties().stacksTo(8)));
    public static final RegistryObject<Item> REM_POD = ITEMS.register("rem_pod",
            () -> new ToolItem("rem", new Item.Properties().stacksTo(8)));
    /** How far (in blocks) the Spirit Box can reach him. Set in config/grinner-common.toml */
    public static final net.minecraftforge.common.ForgeConfigSpec.IntValue BOX_RANGE;
    private static final net.minecraftforge.common.ForgeConfigSpec CONFIG;
    static {
        var builder = new net.minecraftforge.common.ForgeConfigSpec.Builder();
        BOX_RANGE = builder.comment("Spirit Box range in blocks").defineInRange("spiritBoxRange", 128, 32, 256);
        CONFIG = builder.build();
    }

    public GrinnerMod() {
        Net.register();
        net.minecraftforge.fml.ModLoadingContext.get().registerConfig(net.minecraftforge.fml.config.ModConfig.Type.COMMON, CONFIG);
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ENTITIES.register(bus);
        ITEMS.register(bus);
        ModSounds.SOUNDS.register(bus);
        software.bernie.geckolib.GeckoLib.initialize();
        bus.addListener((EntityAttributeCreationEvent e) -> e.put(GRINNER.get(), GrinnerEntity.attributes().build()));
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.SPAWN_EGGS) e.accept(EGG);
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) { e.accept(EMF); e.accept(SPIRIT_BOX); e.accept(THERMOMETER); e.accept(SENSOR); e.accept(REM_POD); }
        });
    }
}
