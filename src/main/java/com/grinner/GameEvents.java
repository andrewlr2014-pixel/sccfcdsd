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
        long lastBuild = -10000, lastAmbush = -10000;
        BlockPos lastMined;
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
        CompoundTag root = e.getEntity().getPersistentData();
        CompoundTag t = root.getCompound(Player.PERSISTED_NBT_TAG);
        if (t.getBoolean("grinnerMet")) return;
        t.putBoolean("grinnerMet", true);
        root.put(Player.PERSISTED_NBT_TAG, t);
        data(e.getEntity()).joinTicks = 0;
        e.getEntity().getInventory().add(new net.minecraft.world.item.ItemStack(GrinnerMod.EMF.get()));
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
        if (e.getPlayer() instanceof ServerPlayer p)
            for (GrinnerEntity g : p.level().getEntitiesOfClass(GrinnerEntity.class, p.getBoundingBox().inflate(32)))
                g.wallBroken(e.getPos(), p);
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
    private static void breakTorches(ServerLevel level, BlockPos home, int r) {
        if (!level.hasChunkAt(home) || !level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING)) return;
        List<BlockPos> torches = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(home.offset(-r, -4, -r), home.offset(r, 6, r))) {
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

    /** No sleeping while he is close. */
    @SubscribeEvent
    public static void sleep(net.minecraftforge.event.entity.player.PlayerSleepInBedEvent e) {
        if (e.getEntity() instanceof ServerPlayer p
                && !p.level().getEntitiesOfClass(GrinnerEntity.class, p.getBoundingBox().inflate(48)).isEmpty()) {
            e.setResult(Player.BedSleepingProblem.NOT_SAFE);
            GrinnerEntity.say(p, "you're not sleeping yet.");
        }
    }

    /** Heartbeat when close, breathing behind you, torches snuffed, doors left open. */
    private static void haunt(ServerLevel level, ServerPlayer p, GrinnerEntity g, BlockPos base) {
        double dist = g.distanceTo(p);
        haunt(level, p, g, base);
        if (dist < 24 && p.tickCount % (dist < 10 ? 15 : 30) == 0)
            p.playNotifySound(ModSounds.HEART.get(), SoundSource.HOSTILE, (float) (1.2 - dist / 30), 1.0F);
        if (level.isNight() && dist > 20 && p.tickCount % 200 == 0 && p.getRandom().nextInt(4) == 0) {
            Vec3 behind = p.position().subtract(p.getViewVector(1).scale(4));
            var sound = p.getRandom().nextBoolean() ? ModSounds.BREATH.get() : ModSounds.STEP.get();
            level.playSound(null, behind.x, behind.y + 1, behind.z, sound, SoundSource.HOSTILE, 1.0F, 1.0F);
        }
        if (!level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING)) return;
        if (p.tickCount % 40 == 0) breakTorches(level, g.blockPosition(), 3);
        // while you are out, you may come home to open doors
        if (base != null && level.isNight() && p.tickCount % 600 == 0 && !base.closerThan(p.blockPosition(), 40)
                && level.hasChunkAt(base)) {
            for (BlockPos pos : BlockPos.betweenClosed(base.offset(-8, -3, -8), base.offset(8, 4, 8))) {
                BlockState s = level.getBlockState(pos);
                if (s.is(net.minecraft.tags.BlockTags.WOODEN_DOORS) && s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock door) {
                    door.setOpen(null, level, s, pos, true);
                }
            }
        }
    }

    /** Walks the open air from you until it finds daylight. */
    private static BlockPos caveExit(ServerLevel level, BlockPos start) {
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty() && seen.size() < 8000) {
            BlockPos pos = queue.poll();
            if (level.canSeeSky(pos) && !pos.closerThan(start, 12)) {
                BlockPos floor = pos;
                for (int i = 0; i < 6 && level.getBlockState(floor.below()).getCollisionShape(level, floor.below()).isEmpty(); i++)
                    floor = floor.below();
                return floor;
            }
            for (net.minecraft.core.Direction side : net.minecraft.core.Direction.values()) {
                BlockPos next = pos.relative(side);
                if (next.closerThan(start, 48) && level.hasChunkAt(next) && seen.add(next)
                        && level.getBlockState(next).getCollisionShape(level, next).isEmpty()) queue.add(next);
            }
        }
        return null;
    }

    /** Mining into a wall? He may already be waiting on the other side. */
    @SubscribeEvent
    public static void mining(net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.isCreative() || e.getFace() == null
                || e.getFace().getAxis().isVertical()) return;
        Data d = data(p);
        if (e.getPos().equals(d.lastMined)) return;
        d.lastMined = e.getPos().immutable();
        long now = p.level().getGameTime();
        if (now - d.lastAmbush < 1200 || p.getRandom().nextInt(6) != 0) return;
        for (GrinnerEntity g : p.level().getEntitiesOfClass(GrinnerEntity.class, p.getBoundingBox().inflate(96))) {
            for (int back = 1; back <= 3; back++) {
                for (int down = 0; down <= 2; down++) {
                    BlockPos feet = e.getPos().relative(e.getFace().getOpposite(), back).below(down);
                    if (p.level().getBlockState(feet.below()).getCollisionShape(p.level(), feet.below()).isEmpty()) continue;
                    if (g.lurk(feet, e.getPos().immutable(), 400)) { d.lastAmbush = now; return; }
                }
            }
        }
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
                && !base.closerThan(p.blockPosition(), 40)) breakTorches(level, base, 10);

        List<GrinnerEntity> near = level.getEntitiesOfClass(GrinnerEntity.class, p.getBoundingBox().inflate(128));
        GrinnerEntity g = near.stream().min(Comparator.comparingDouble(p::distanceTo)).orElse(null);

        // one Grinner shows up at night
        if (g == null) {
            long back = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLong("grinnerBack");
            if (level.getDayTime() >= back && level.isNight() && p.tickCount % 200 == 0 && p.getRandom().nextInt(4) == 0) spawn(level, p);
            Net.send(p, -1);
            return;
        }
        double dist = g.distanceTo(p);
        // taps on your window while you are home at night
        if (base != null && level.isNight() && base.closerThan(p.blockPosition(), 24) && g.freeToHaunt()
                && p.tickCount % 100 == 0 && p.getRandom().nextInt(7) == 0) tapAtWindow(level, p, g);
        Net.send(p, dist < 40 ? Math.round(d.noise) : -1);
        // you are underground: he waits at the way out
        if (p.tickCount % 200 == 0 && dist > 16 && p.getRandom().nextInt(3) == 0 && !level.canSeeSky(p.blockPosition())
                && p.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getBlockX(), p.getBlockZ()) - 6) {
            BlockPos exit = caveExit(level, p.blockPosition());
            if (exit != null) g.lurk(exit, null, 1200);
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
