package com.grinner;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, GrinnerMod.ID);
    public static final RegistryObject<SoundEvent> BREATH = add("breath"), SCREAM = add("scream"), LAUGH = add("laugh"),
            STEP = add("step"), KNOCK = add("knock"), HURT = add("hurt"), DEATH = add("death"),
            STING = add("sting"), CHASE = add("chase");

    private static RegistryObject<SoundEvent> add(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(GrinnerMod.ID, name)));
    }
}
