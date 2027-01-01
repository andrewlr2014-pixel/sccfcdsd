package com.grinner;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.HashMap;
import java.util.Map;

public class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, GrinnerMod.ID);
    public static final RegistryObject<SoundEvent> BREATH = add("breath");
    public static final RegistryObject<SoundEvent> SPOT = add("spot");
    public static final RegistryObject<SoundEvent> STEP = add("step");
    public static final RegistryObject<SoundEvent> CLIMB = add("climb");
    public static final RegistryObject<SoundEvent> KNOCK = add("knock");
    public static final RegistryObject<SoundEvent> SMASH = add("smash");
    public static final RegistryObject<SoundEvent> TAP = add("tap");
    public static final RegistryObject<SoundEvent> LAUGH = add("laugh");
    public static final RegistryObject<SoundEvent> HURT = add("hurt");
    public static final RegistryObject<SoundEvent> DEATH = add("death");
    public static final RegistryObject<SoundEvent> SWIPE = add("swipe");
    public static final RegistryObject<SoundEvent> DUCK = add("duck");
    public static final RegistryObject<SoundEvent> SCREAM = add("scream");
    public static final RegistryObject<SoundEvent> HEART = add("heart");
    public static final RegistryObject<SoundEvent> HANDLE = add("handle");
    public static final RegistryObject<SoundEvent> CREAK = add("creak");
    public static final RegistryObject<SoundEvent> FEED = add("feed");
    public static final RegistryObject<SoundEvent> WHISPER = add("whisper");
    public static final RegistryObject<SoundEvent> CHASEBREATH = add("chasebreath");
    public static final RegistryObject<SoundEvent> STATIC = add("static");
    public static final RegistryObject<SoundEvent> EMFON = add("emfon");
    public static final RegistryObject<SoundEvent> EMFBEEP = add("emfbeep");
    public static final RegistryObject<SoundEvent> EMFWARN = add("emfwarn");

    public static final RegistryObject<SoundEvent> REM = add("rem");

    /** Spirit Box voices and the words they say. */
    public static final Map<String, RegistryObject<SoundEvent>> VOICES = new HashMap<>();
    public static final Map<String, String> LINES = new HashMap<>();
    static {
        voice("behind", "behind you");
        voice("under", "underneath you");
        voice("see", "I see you");
        voice("close", "very close");
        voice("yes", "yes");
        voice("no", "no");
        voice("name", "you know me");
        voice("hungry", "hungry");
        voice("house", "nice house");
        voice("sleep", "go to sleep");
        voice("soon", "soon");
        voice("leave", "you should leave");
        voice("run", "run");
        voice("laugh", "ha ha ha ha");
        voice("watching", "I have been watching");
        voice("never", "never");
        voice("always", "always");
        voice("yours", "your house is mine now");
        voice("look", "look behind you");
        voice("window", "check your window");
        voice("door", "open the door");
        voice("cold", "it is so cold out here");
        voice("alone", "you are all alone");
        voice("skin", "I like your voice");
        voice("found", "I found you");
        voice("wait", "I can wait");
        voice("tonight", "tonight");
        voice("closer", "come closer");
        voice("stay", "stay with me");
        voice("dark", "turn off the light");
        voice("hear", "I can hear you breathing");
        voice("notyet", "not yet");
        voice("sleeping", "I watched you sleep");
        voice("roof", "I am on the roof");
    }

    private static void voice(String id, String words) {
        VOICES.put(id, add("v_" + id));
        LINES.put(id, words);
    }

    private static RegistryObject<SoundEvent> add(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(GrinnerMod.ID, name)));
    }
}
