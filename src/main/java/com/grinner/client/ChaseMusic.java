package com.grinner.client;

import com.grinner.GrinnerEntity;
import com.grinner.GrinnerMod;
import com.grinner.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Sting when he spots you, chase track only while he is in attack mode. */
@Mod.EventBusSubscriber(modid = GrinnerMod.ID, value = Dist.CLIENT)
public class ChaseMusic {
    private static Loop loop;
    private static boolean wasSpotted;

    /** Is any Grinner in one of these states and after this player? */
    private static boolean any(boolean spotting) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.player.isAlive()) return false;
        for (var entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof GrinnerEntity g) || !g.isAlive() || g.getTargetId() != mc.player.getId()) continue;
            int s = g.getState();
            if (spotting ? s == GrinnerEntity.ALERT : s == GrinnerEntity.HUNT || s == GrinnerEntity.TAUNT) return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;

        boolean spotted = any(true);
        if (spotted && !wasSpotted) {
            // not positioned in the world, so it stays in stereo
            mc.getSoundManager().play(new SimpleSoundInstance(ModSounds.STING.get().getLocation(), SoundSource.HOSTILE,
                    1.0F, 1.0F, SoundInstance.createUnseededRandom(), false, 0,
                    SoundInstance.Attenuation.NONE, 0, 0, 0, true));
        }
        wasSpotted = spotted;

        if (any(false) && (loop == null || loop.isStopped() || !mc.getSoundManager().isActive(loop))) {
            mc.getMusicManager().stopPlaying();
            loop = new Loop();
            mc.getSoundManager().play(loop);
        }
    }

    private static class Loop extends AbstractTickableSoundInstance {
        Loop() {
            super(ModSounds.CHASE.get(), SoundSource.HOSTILE, SoundInstance.createUnseededRandom());
            looping = true;
            delay = 0;
            relative = true;
            attenuation = Attenuation.NONE;
            volume = 1.0F;
        }

        @Override
        public void tick() {
            // fades out over 2 seconds once the attack ends
            volume = any(false) ? Math.min(1.0F, volume + 0.1F) : volume - 0.025F;
            if (volume <= 0 || Minecraft.getInstance().level == null) stop();
        }
    }
}
