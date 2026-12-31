package com.grinner.client;

import com.grinner.GrinnerMod;
import com.grinner.ModSounds;
import com.grinner.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;
import java.util.Random;

/** Beeps, static, flicker and sudden silence. */
@Mod.EventBusSubscriber(modid = GrinnerMod.ID, value = Dist.CLIENT)
public class ClientDevices {
    private static final Random RANDOM = new Random();
    private static int ticks, lit;
    private static float frequency = 88.1F;
    private static boolean wasHolding;

    public static int lights() { return lit; }
    public static String frequency() { return String.format(Locale.ROOT, "%.1f", frequency); }

    private static ItemStack holding(net.minecraft.world.item.Item item) {
        var p = Minecraft.getInstance().player;
        if (p == null) return ItemStack.EMPTY;
        return p.getMainHandItem().is(item) ? p.getMainHandItem() : p.getOffhandItem().is(item) ? p.getOffhandItem() : ItemStack.EMPTY;
    }
    public static boolean boxOn() {
        ItemStack s = holding(GrinnerMod.SPIRIT_BOX.get());
        return s.hasTag() && s.getTag().getBoolean("on");
    }

    private static void play(SoundEvent sound, float volume, float pitch) {
        var p = Minecraft.getInstance().player;
        p.level().playLocalSound(p.getX(), p.getY() + 1, p.getZ(), sound, SoundSource.PLAYERS, volume, pitch, false);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || Minecraft.getInstance().player == null || Minecraft.getInstance().isPaused()) return;
        ticks++;
        int level = Net.clientEmf;
        // lamps: the lower ones hold steady, the top one flickers, everything blinks when it is intense
        if (ticks % 3 == 0) {
            lit = level;
            if (level > 0 && RANDOM.nextInt(4) == 0) lit += RANDOM.nextBoolean() ? 1 : -1;
            if (level >= 4 && ticks % 6 == 0) lit = 0;
            lit = Math.max(0, Math.min(5, lit));
        }
        boolean holding = !holding(GrinnerMod.EMF.get()).isEmpty();
        if (holding && !wasHolding) play(ModSounds.EMFON.get(), 0.6F, 1);
        wasHolding = holding;
        if (holding && level > 0) {
            int every = new int[]{40, 30, 20, 12, 7, 4}[Math.min(5, level)];
            if (ticks % every == 0) play(level >= 4 ? ModSounds.EMFWARN.get() : ModSounds.EMFBEEP.get(), 0.35F, 0.8F + level * 0.1F);
        }
        if (boxOn()) {
            if (ticks % (level >= 4 ? 2 : 6) == 0) frequency = 87.5F + RANDOM.nextInt(205) / 10.0F;
            if (ticks % (level >= 4 ? 8 : 18) == 0) play(ModSounds.STATIC.get(), 0.2F + level * 0.1F, 0.8F + RANDOM.nextFloat() * 0.5F);
        }
    }

    /** "Unusually silent": ambient, music, weather and animal sounds stop. */
    @SubscribeEvent
    public static void silence(PlaySoundEvent e) {
        if (Net.clientSilence == 0 || e.getSound() == null) return;
        SoundSource s = e.getSound().getSource();
        if (s == SoundSource.AMBIENT || s == SoundSource.MUSIC || s == SoundSource.WEATHER || s == SoundSource.NEUTRAL) e.setSound(null);
    }
}
