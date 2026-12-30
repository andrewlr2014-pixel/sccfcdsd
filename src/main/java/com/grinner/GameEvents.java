package com.grinner;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

@Mod.EventBusSubscriber(modid = GrinnerMod.ID)
public class GameEvents {
    private static class Data {
        float noise;
        Vec3 last;
        int joinTicks = -1;
        long lastBuild = -10000;
    }
    private static final Map<UUID, Data> DATA = new HashMap<>();
    private static final String[] GREETINGS = {"hi.", "i was waiting for you.", "are you going to build a house?", "build it. i want to see where you sleep."};

    private static Data data(Player p) { return DATA.computeIfAbsent(p.getUUID(), k -> new Data()); }
    public static float noise(Player p) { return data(p).noise; }
    public static boolean isBuilding(Player p) { return p.level().getGameTime() - data(p).lastBuild < 1200; }

    public static BlockPos home(ServerPlayer p) {
        CompoundTag t = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        return t.contains("grinnerHome") ? BlockPos.of(t.getLong("grinnerHome")) : null;
    }

    @SubscribeEvent
    public static void join(PlayerEvent.PlayerLoggedInEvent e) {
        data(e.getEntity()).joinTicks = 0;
    }

    @SubscribeEvent
    public static void place(BlockEvent.EntityPlaceEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && p.level().dimension() == Level.OVERWORLD) {
            Data d = data(p);
            d.lastBuild = p.level().getGameTime();
            d.noise = Math.min(100, d.noise + 12);
            CompoundTag root = p.getPersistentData();
            CompoundTag t = root.getCompound(Player.PERSISTED_NBT_TAG);
            t.putLong("grinnerHome", e.getPos().asLong());
            root.put(Player.PERSISTED_NBT_TAG, t);
        }
    }

    @SubscribeEvent
    public static void broke(BlockEvent.BreakEvent e) {
        Data d = data(e.getPlayer());
        d.noise = Math.min(100, d.noise + 25);
    }

    private static void addNoise(Player p, float amount) {
        Data d = data(p);
        d.noise = Math.min(100, d.noise + amount);
    }

    // doors, chests and hard landings are loud too
    @SubscribeEvent
    public static void use(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) {
        if (e.getEntity() instanceof ServerPlayer p && !p.isCrouching()) addNoise(p, 20);
    }

    @SubscribeEvent
    public static void fall(net.minecraftforge.event.entity.living.LivingFallEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && e.getDistance() > 1.5F) addNoise(p, e.getDistance() * 12);
    }

    /** Killing you sends him away until the next night. */
    @SubscribeEvent
    public static void killed(net.minecraftforge.event.entity.living.LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(e.getSource().getEntity() instanceof GrinnerEntity g)) return;
        GrinnerEntity.say(p, "ill be back in the night.");
        long now = p.level().getDayTime();
        long back = now / 24000 * 24000 + 13000;
        if (now % 24000 >= 13000) back += 24000;
        CompoundTag root = p.getPersistentData();
        CompoundTag t = root.getCompound(Player.PERSISTED_NBT_TAG);
        t.putLong("grinnerBack", back);
        root.put(Player.PERSISTED_NBT_TAG, t);
        g.discard();
    }

    /** Bed spawn if set, otherwise the last block you placed. */
    private static BlockPos base(ServerPlayer p) {
        BlockPos bed = p.getRespawnPosition();
        return bed != null && p.getRespawnDimension() == Level.OVERWORLD ? bed : home(p);
    }

    /** While you are out at night he snuffs torches at home. They drop as items. */
    private static void breakTorches(ServerLevel level, BlockPos home) {
        if (!level.hasChunkAt(home) || !level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING)) return;
        List<BlockPos> torches = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(home.offset(-10, -4, -10), home.offset(10, 6, 10))) {
            BlockState s = level.getBlockState(pos);
            if (s.is(net.minecraft.world.level.block.Blocks.TORCH) || s.is(net.minecraft.world.level.block.Blocks.WALL_TORCH))
                torches.add(pos.immutable());
        }
        if (!torches.isEmpty()) level.destroyBlock(torches.get(level.random.nextInt(torches.size())), true);
    }

    private static void tapAtWindow(ServerLevel level, ServerPlayer p, GrinnerEntity g) {
        List<BlockPos> windows = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(p.blockPosition().offset(-8, 0, -8), p.blockPosition().offset(8, 3, 8))) {
            BlockState s = level.getBlockState(pos);
            if (s.is(net.minecraftforge.common.Tags.Blocks.GLASS) || s.is(net.minecraftforge.common.Tags.Blocks.GLASS_PANES))
                windows.add(pos.immutable());
        }
        if (windows.isEmpty()) return;
        BlockPos glass = windows.get(p.getRandom().nextInt(windows.size()));
        level.playSound(null, glass, ModSounds.TAP.get(), SoundSource.HOSTILE, 1.5F, 0.9F + p.getRandom().nextFloat() * 0.2F);
        g.tapWindow(p, glass);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p)) return;
        Data d = data(p);
        ServerLevel level = p.serverLevel();

        if (d.joinTicks >= 0) {
            d.joinTicks++;
            if (d.joinTicks % 60 == 0) GrinnerEntity.say(p, GREETINGS[d.joinTicks / 60 - 1]);
            if (d.joinTicks >= GREETINGS.length * 60) d.joinTicks = -1;
        }

        // noise: sprinting and jumping are loud, sneaking is silent
        Vec3 now = p.position();
        double moved = d.last == null ? 0 : Math.min(1, now.subtract(d.last).horizontalDistance());
        d.last = now;
        if (!p.isCrouching()) d.noise += (float) (moved * (p.isSprinting() ? 14 : 6));
        d.noise = Math.max(0, Math.min(100, d.noise - 1.2F));

        if (p.isCreative() || p.isSpectator() || level.dimension() != Level.OVERWORLD || p.tickCount % 5 != 0) return;

        BlockPos base = base(p);
        if (base != null && level.isNight() && p.tickCount % 200 == 0
                && !base.closerThan(p.blockPosition(), 40)) breakTorches(level, base);

        List<GrinnerEntity> near = level.getEntitiesOfClass(GrinnerEntity.class, p.getBoundingBox().inflate(128));
        GrinnerEntity g = near.stream().min(Comparator.comparingDouble(p::distanceTo)).orElse(null);

        // one Grinner shows up at night
        if (g == null) {
            long back = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLong("grinnerBack");
            if (level.getDayTime() >= back && level.isNight() && p.tickCount % 200 == 0 && p.getRandom().nextInt(4) == 0) spawn(level, p);
            return;
        }
        double dist = g.distanceTo(p);
        // taps on your window while you are home at night
        if (base != null && level.isNight() && base.closerThan(p.blockPosition(), 24) && g.freeToHaunt()
                && p.tickCount % 100 == 0 && p.getRandom().nextInt(7) == 0) tapAtWindow(level, p, g);
        if (dist < 40) {
            int bars = Math.round(d.noise / 5);
            String color = d.noise >= 60 ? "§c" : d.noise >= 30 ? "§e" : "§a";
            p.displayClientMessage(Component.literal("NOISE " + color + "|".repeat(bars) + "§8" + "|".repeat(20 - bars)), true);
        }
        // mind games: break sounds and particles nearby, but the block stays
        if (dist > 30 && p.tickCount % 100 == 0 && p.getRandom().nextInt(5) == 0) fakeBreak(level, p);
    }

    private static void spawn(ServerLevel level, ServerPlayer p) {
        double a = p.getRandom().nextDouble() * Math.PI * 2;
        BlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                BlockPos.containing(p.getX() + Math.cos(a) * 40, p.getY(), p.getZ() + Math.sin(a) * 40));
        if (level.hasChunkAt(pos)) GrinnerMod.GRINNER.get().spawn(level, pos, MobSpawnType.EVENT);
    }

    private static void fakeBreak(ServerLevel level, ServerPlayer p) {
        for (int i = 0; i < 30; i++) {
            BlockPos pos = p.blockPosition().offset(p.getRandom().nextInt(13) - 6, p.getRandom().nextInt(4) - 1, p.getRandom().nextInt(13) - 6);
            BlockState s = level.getBlockState(pos);
            if (s.isAir() || !s.getFluidState().isEmpty()) continue;
            level.levelEvent(2001, pos, Block.getId(s)); // effect only
            level.playSound(null, pos, s.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.5F, 0.8F);
            return;
        }
    }
}
