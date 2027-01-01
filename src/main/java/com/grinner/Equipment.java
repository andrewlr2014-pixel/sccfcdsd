package com.grinner;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Ghost hunting gear, sanity and evidence. */
public class Equipment {
    public static final String[] EVIDENCE = {"EMF level 5", "freezing temperatures", "a REM pod alarm", "a Spirit Box reply"};
    private static final Map<UUID, float[]> STATE = new HashMap<>(); // sanity, temperature

    private static float[] state(Player p) { return STATE.computeIfAbsent(p.getUUID(), k -> new float[]{100, 18}); }
    public static int sanity(Player p) { return Math.round(state(p)[0]); }
    public static int temperature(Player p) { return Math.round(state(p)[1]); }

    private static CompoundTag memory(Player p) {
        CompoundTag root = p.getPersistentData();
        CompoundTag kept = root.getCompound(Player.PERSISTED_NBT_TAG);
        root.put(Player.PERSISTED_NBT_TAG, kept);
        return kept;
    }

    private static boolean holds(Player p, Item item) { return p.getMainHandItem().is(item) || p.getOffhandItem().is(item); }

    private static void tell(ServerPlayer p, String text) { p.displayClientMessage(Component.literal(text), false); }

    private static boolean inView(ServerPlayer p, GrinnerEntity g, double range, double dot) {
        return g != null && g.distanceTo(p) < range && p.hasLineOfSight(g)
                && g.getBoundingBox().getCenter().subtract(p.getEyePosition()).normalize().dot(p.getViewVector(1)) > dot;
    }

    public static void evidence(ServerPlayer p, int which) {
        CompoundTag m = memory(p);
        int found = m.getInt("grinnerEvidence");
        if ((found & (1 << which)) != 0) return;
        found |= 1 << which;
        tell(p, "§a[Journal] §fEvidence found: " + EVIDENCE[which] + " (" + Integer.bitCount(found) + "/4)");
        if (found == 15) {
            GrinnerEntity.say(p, "now you know too much.");
            p.serverLevel().getEntities(GrinnerMod.GRINNER.get(), g -> !g.isIllusion() && g.distanceTo(p) < 96).forEach(g -> g.alert(p));
            found = 0;
        }
        m.putInt("grinnerEvidence", found);
    }

    private static final String[] KINDS = {"sensor", "rem"};

    private static String list(String kind) { return kind.equals("rem") ? "grinnerRem" : "grinnerSensors"; }
    private static Item item(String kind) { return kind.equals("rem") ? GrinnerMod.REM_POD.get() : GrinnerMod.SENSOR.get(); }

    private static java.util.List<? extends Display.ItemDisplay> shown(ServerLevel level, BlockPos pos) {
        return level.getEntities(EntityType.ITEM_DISPLAY, d -> d.getTags().contains("grinner_" + pos.asLong()));
    }

    /** Swaps the shown model so its lamps turn on or off. */
    private static void show(Display.ItemDisplay display, String kind, boolean lit) {
        ItemStack stack = new ItemStack(item(kind));
        stack.getOrCreateTag().putBoolean("lit", lit);
        CompoundTag tag = display.saveWithoutId(new CompoundTag());
        tag.put("item", stack.save(new CompoundTag()));
        display.load(tag);
    }

    public static void place(ServerPlayer p, String kind, BlockPos pos) {
        ServerLevel level = p.serverLevel();
        if (!shown(level, pos).isEmpty()) { p.getInventory().add(new ItemStack(item(kind))); return; }
        CompoundTag m = memory(p);
        long[] old = m.getLongArray(list(kind));
        if (old.length >= 4) { // oldest one comes back to you
            BlockPos first = BlockPos.of(old[0]);
            shown(level, first).forEach(Display.ItemDisplay::discard);
            p.getInventory().add(new ItemStack(item(kind)));
            old = Arrays.copyOfRange(old, 1, old.length);
        }
        long[] next = Arrays.copyOf(old, old.length + 1);
        next[old.length] = pos.asLong();
        m.putLongArray(list(kind), next);
        Display.ItemDisplay display = EntityType.ITEM_DISPLAY.create(level);
        if (display != null) {
            show(display, kind, false);
            display.setPos(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            display.addTag("grinner_" + pos.asLong());
            level.addFreshEntity(display);
        }
        level.playSound(null, pos, SoundEvents.ITEM_FRAME_PLACE, SoundSource.PLAYERS, 1, 1);
        tell(p, kind.equals("rem") ? "§7REM pod switched on." : "§7Motion sensor armed.");
    }

    private static void devices(ServerPlayer p, GrinnerEntity g, String kind) {
        ServerLevel level = p.serverLevel();
        CompoundTag m = memory(p);
        int number = 0;
        for (long l : m.getLongArray(list(kind))) {
            BlockPos pos = BlockPos.of(l);
            number++;
            if (!pos.closerThan(p.blockPosition(), 96) || !level.hasChunkAt(pos)) continue;
            if (p.isCrouching() && pos.closerThan(p.blockPosition(), 1.2)) { // sneak onto it to pick it up
                shown(level, pos).forEach(Display.ItemDisplay::discard);
                m.putLongArray(list(kind), Arrays.stream(m.getLongArray(list(kind))).filter(x -> x != l).toArray());
                p.getInventory().add(new ItemStack(item(kind)));
                continue;
            }
            boolean rem = kind.equals("rem");
            boolean tripped = g != null && pos.closerThan(g.blockPosition(), rem ? 5 : 7);
            // a REM pod also catches stray energy when he is somewhere nearby
            if (rem && g != null && pos.closerThan(g.blockPosition(), 24) && p.getRandom().nextInt(60) == 0) tripped = true;
            for (Display.ItemDisplay display : shown(level, pos)) show(display, kind, tripped);
            if (!tripped) continue;
            level.playSound(null, pos, rem ? ModSounds.REM.get() : ModSounds.EMFWARN.get(), SoundSource.PLAYERS, 2.0F, rem ? 1 : 1.4F);
            p.displayClientMessage(Component.literal((rem ? "§dREM POD " : "§cMOTION sensor ") + number + " at " + pos.getX() + ", " + pos.getZ()), true);
            if (rem) evidence(p, 2);
        }
    }

    /** Runs every tick for each player; g is the nearest Outsider or null. */
    static void tick(ServerPlayer p, GrinnerEntity g) {
        ServerLevel level = p.serverLevel();
        float[] s = state(p);
        double dist = g == null ? 999 : g.distanceTo(p);

        // sanity: darkness and his presence drain it, light restores it
        boolean dark = level.getMaxLocalRawBrightness(p.blockPosition()) < 7;
        float change = (dark ? -0.025F : 0.04F) - (dist < 16 ? 0.05F : 0) - (inView(p, g, 48, 0.9) ? 0.08F : 0);
        s[0] = Math.max(0, Math.min(100, s[0] + change));
        if (p.tickCount % 200 == 0 && s[0] < 30) {
            GameEvents.hurry(p);
            if (p.getRandom().nextBoolean())
                tell(p, "<" + p.getGameProfile().getName() + "> " + (p.getRandom().nextBoolean() ? "help me" : "it's safe, come outside"));
        }

        // temperature drops as he gets close
        if (p.tickCount % 10 == 0) {
            float goal = 18 - (float) Math.max(0, 28 - dist) + p.getRandom().nextInt(3) - 1;
            s[1] += (goal - s[1]) * 0.25F;
            if (s[1] < 0 && holds(p, GrinnerMod.THERMOMETER.get())) evidence(p, 1);
        }
        if (s[1] < 4 && p.tickCount % 60 == 0) { // you can see your breath
            Vec3 mouth = p.getEyePosition().add(p.getViewVector(1).scale(0.6)).add(0, -0.2, 0);
            level.sendParticles(p, ParticleTypes.CLOUD, true, mouth.x, mouth.y, mouth.z, 4, 0.05, 0.03, 0.05, 0.01);
        }

        if (p.tickCount % 10 == 0)
            for (String kind : KINDS) devices(p, g, kind);
    }
}
