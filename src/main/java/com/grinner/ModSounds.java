package com.grinner;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, GrinnerMod.ID);
    public static final RegistryObject<SoundEvent> BREATH = add("breath"), SPOT = add("spot"), STEP = add("step"), CLIMB = add("climb"), KNOCK = add("knock"), SMASH = add("smash"), TAP = add("tap"), LAUGH = add("laugh"), HURT = add("hurt"), DEATH = add("death"), SWIPE = add("swipe"), DUCK = add("duck"), SCREAM = add("scream"), HEART = add("heart");

    private static RegistryObject<SoundEvent> add(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(GrinnerMod.ID, name)));
    }
}
