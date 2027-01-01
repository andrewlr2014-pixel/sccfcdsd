package com.grinner;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerSleepInBedEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

/** The director: memory, spawning, mind games, break-ins, EMF and Spirit Box. */
@Mod.EventBusSubscriber(modid = GrinnerMod.ID)
public class GameEvents {
    private static class Data {
        float noise, emf;
        Vec3 last, velocity = Vec3.ZERO;
        BlockPos lastMined, lamp;
        BlockState lampState;
        long lastBuild = -10000, lastAmbush = -10000, nextInvasion = 6000, nextEvent = 600;
        int joinTicks = -1, still, silence, knocks, replyIn = -1;
        String reply;
    }
    private static final Map<UUID, Data> DATA = new HashMap<>();
    private static final String[] GREETINGS = {"hi.", "i was waiting for you.", "are you going to build a house?", "build it. i want to see where you sleep."};
    private static final String[] CREEPY = {"nice house.", "i can see you.", "you missed one.", "why did you stop?", "don't look up.", "the door was open.", "are you alone?",
            "you hum when you're scared.", "i counted your torches.", "your bed is warm.", "check behind the house.", "you sleep on your side.",
            "i liked the part where you screamed.", "one of your doors is mine now.", "keep digging.", "it is almost night.", "i'm still here."};

    public static final String[] QUESTIONS = {"Where are you?", "Are you here?", "Who are you?", "What do you want?",
            "Why are you following me?", "Will you leave me alone?", "Are you inside my house?", "Can I see you?",
            "Are you going to hurt me?", "How long have you been watching?", "Can you hear me?", "What should I do?"};
    private static final String[] CHASE_LINES = {"found you.", "run faster.", "i can hear your heart.", "don't stop now.", "that wall won't help.", "you look so tired."};

    public static void taunt(ServerPlayer p) { GrinnerEntity.say(p, CHASE_LINES[p.getRandom().nextInt(CHASE_LINES.length)]); }

    private static Data data(Player p) { return DATA.computeIfAbsent(p.getUUID(), k -> new Data()); }

    // ---------- memory (saved with the player) ----------
    private static CompoundTag memory(Player p) {
        CompoundTag root = p.getPersistentData();
        CompoundTag kept = root.getCompound(Player.PERSISTED_NBT_TAG);
        root.put(Player.PERSISTED_NBT_TAG, kept);
        CompoundTag mem = kept.getCompound("grinner");
        kept.put("grinner", mem);
        return mem;
    }
    private static void remember(Player p, String list, BlockPos pos, int max) {
        CompoundTag m = memory(p);
        long[] old = m.getLongArray(list);
        long[] next = Arrays.copyOfRange(old, Math.max(0, old.length + 1 - max), old.length + 1);
        next[next.length - 1] = pos.asLong();
        m.putLongArray(list, next);
    }

    static void hurry(Player p) { Data d = data(p); d.nextEvent = Math.min(d.nextEvent, p.level().getGameTime() + 40); }
    public static float noise(Player p) { return data(p).noise; }
    public static Vec3 velocity(Player p) { return data(p).velocity; }
    public static int encounters(Player p) { return Math.min(10, memory(p).getInt("encounters")); }
    public static void addEncounter(Player p) { memory(p).putInt("encounters", memory(p).getInt("encounters") + 1); }
    public static void disappear(Player p, int ticks) { memory(p).putLong("back", p.level().getGameTime() + ticks); }

    public static void learnTrap(GrinnerEntity g) {
        if (g.level().getNearestPlayer(g, 64) instanceof ServerPlayer p) remember(p, "traps", g.blockPosition(), 16);
    }
    public static boolean nearTrap(Player p, BlockPos at) {
        for (long l : memory(p).getLongArray("traps")) if (BlockPos.of(l).closerThan(at, 3)) return true;
        return false;
    }

    private static BlockPos base(ServerPlayer p) {
        BlockPos bed = p.getRespawnPosition();
        if (bed != null && p.getRespawnDimension() == Level.OVERWORLD) return bed;
        CompoundTag m = memory(p);
        return m.contains("home") ? BlockPos.of(m.getLong("home")) : null;
    }

    /** Somewhere worth investigating: hiding spots, routes, torches or the base. */
    public static BlockPos pointOfInterest(ServerPlayer p) {
        CompoundTag m = memory(p);
        List<BlockPos> list = new ArrayList<>();
        for (long l : m.getLongArray("hides")) { list.add(BlockPos.of(l)); list.add(BlockPos.of(l)); }
        for (long l : m.getLongArray("routes")) list.add(BlockPos.of(l));
        if (base(p) != null) list.add(base(p));
        for (BlockPos pos : BlockPos.betweenClosed(p.blockPosition().offset(-10, -2, -10), p.blockPosition().offset(10, 3, 10)))
            if (p.level().getBlockState(pos).is(Blocks.TORCH)) { list.add(pos.immutable()); break; }
        list.removeIf(pos -> !pos.closerThan(p.blockPosition(), 48));
        return list.isEmpty() ? null : list.get(p.getRandom().nextInt(list.size()));
    }

    // ---------- what you do ----------
    private static void addNoise(Player p, float amount) { Data d = data(p); d.noise = Math.min(100, d.noise + amount); }

    @SubscribeEvent
    public static void join(PlayerEvent.PlayerLoggedInEvent e) {
        e.getEntity().setNoGravity(false);
        CompoundTag m = memory(e.getEntity());
        if (m.getBoolean("met")) return;
        m.putBoolean("met", true);
        data(e.getEntity()).joinTicks = 0;
        e.getEntity().getInventory().add(new ItemStack(GrinnerMod.EMF.get()));
        e.getEntity().getInventory().add(new ItemStack(GrinnerMod.SPIRIT_BOX.get()));
        GrinnerEntity.say((ServerPlayer) e.getEntity(), "i am outside.");
    }

    @SubscribeEvent
    public static void place(BlockEvent.EntityPlaceEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && p.level().dimension() == Level.OVERWORLD) {
            data(p).lastBuild = p.level().getGameTime();
            addNoise(p, 12);
            memory(p).putLong("home", e.getPos().asLong());
        }
    }

    @SubscribeEvent
    public static void broke(BlockEvent.BreakEvent e) {
        addNoise(e.getPlayer(), 25);
        if (e.getPlayer() instanceof ServerPlayer p)
            for (GrinnerEntity g : p.level().getEntitiesOfClass(GrinnerEntity.class, p.getBoundingBox().inflate(32)))
                g.wallBroken(e.getPos(), p);
    }

    @SubscribeEvent
    public static void use(PlayerInteractEvent.RightClickBlock e) {
        if (e.getEntity() instanceof ServerPlayer p && !p.isCrouching()) addNoise(p, 20);
    }

    @SubscribeEvent
    public static void fall(LivingFallEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && e.getDistance() > 1.5F) addNoise(p, e.getDistance() * 12);
    }

    @SubscribeEvent
    public static void sleep(PlayerSleepInBedEvent e) {
        if (e.getEntity() instanceof ServerPlayer p
                && !p.level().getEntitiesOfClass(GrinnerEntity.class, p.getBoundingBox().inflate(48), g -> !g.isIllusion()).isEmpty()) {
            e.setResult(Player.BedSleepingProblem.NOT_SAFE);
            GrinnerEntity.say(p, "you're not sleeping yet.");
        }
    }

    @SubscribeEvent
    public static void killed(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) {
            if (e.getEntity() instanceof GrinnerEntity g && !g.isIllusion()
                    && g.level().getNearestPlayer(g, 96) instanceof ServerPlayer near) disappear(near, 24000);
            return;
        }
        p.setNoGravity(false);
        if (!(e.getSource().getEntity() instanceof GrinnerEntity g)) return;
        GrinnerEntity.say(p, "ill be back in the night.");
        long time = p.level().getDayTime() % 24000;
        disappear(p, (int) (time < 13000 ? 13000 - time : 37000 - time));
        addEncounter(p);
        g.discard();
    }

    /** Mining into a wall? He may already be waiting on the other side. */
    @SubscribeEvent
    public static void mining(PlayerInteractEvent.LeftClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p.isCreative() || e.getFace() == null || e.getFace().getAxis().isVertical()) return;
        Data d = data(p);
        if (e.getPos().equals(d.lastMined)) return;
        d.lastMined = e.getPos().immutable();
        long now = p.level().getGameTime();
        GrinnerEntity g = find(p.serverLevel(), p, 96);
        if (g == null || now - d.lastAmbush < 1200 || p.getRandom().nextInt(6) != 0) return;
        for (int back = 1; back <= 3; back++)
            for (int down = 0; down <= 2; down++)
                if (g.lurk(e.getPos().relative(e.getFace().getOpposite(), back).below(down), e.getPos().immutable(), 400)) {
                    d.lastAmbush = now;
                    return;
                }
    }

    // ---------- Spirit Box ----------
    public static boolean boxOn(Player p) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack s = p.getItemInHand(hand);
            if (s.is(GrinnerMod.SPIRIT_BOX.get()) && s.hasTag() && s.getTag().getBoolean("on")) return true;
        }
        return false;
    }

    private static boolean has(String text, String... words) {
        for (String w : words) if (text.contains(w)) return true;
        return false;
    }

    /** Typing in chat works too. */
    @SubscribeEvent
    public static void chat(ServerChatEvent e) {
        if (boxOn(e.getPlayer())) ask(e.getPlayer(), e.getRawText());
    }

    public static void ask(ServerPlayer p, String question) {
        if (!boxOn(p)) return;
        Data d = data(p);
        GrinnerEntity g = find(p.serverLevel(), p, GrinnerMod.BOX_RANGE.get());
        String t = question.toLowerCase(Locale.ROOT);
        p.displayClientMessage(net.minecraft.network.chat.Component.literal("§7You: " + question), false);
        String answer;
        if (g == null) answer = p.getRandom().nextInt(3) == 0 ? pick(p, "soon", "wait", "tonight", "notyet") : null;
        else if (p.getRandom().nextInt(10) < 2) answer = null; // sometimes it ignores you
        else if (g.getPhase() == GrinnerEntity.CHASER) answer = pick(p, "run", "hungry", "found", "laugh");
        else if (has(t, "where")) answer = g.distanceTo(p) < 16 ? pick(p, "behind", "look", "closer")
                : !p.serverLevel().canSeeSky(g.blockPosition()) ? "under" : pick(p, "see", "window", "cold", "roof");
        else if (has(t, "inside", "house")) answer = pick(p, "house", "yours", "door", "roof", "window");
        else if (has(t, "who", "name")) answer = pick(p, "name", "skin", "alone");
        else if (has(t, "follow")) answer = pick(p, "skin", "yours", "sleeping", "stay");
        else if (has(t, "leave")) answer = pick(p, "never", "no", "stay");
        else if (has(t, "want")) answer = pick(p, "hungry", "stay", "yours", "closer");
        else if (has(t, "how long")) answer = pick(p, "always", "watching", "sleeping");
        else if (has(t, "see you")) answer = pick(p, "look", "soon", "dark", "window");
        else if (has(t, "hurt")) answer = pick(p, "notyet", "yes", "tonight", "laugh");
        else if (has(t, "hear")) answer = pick(p, "hear", "yes", "skin");
        else if (has(t, "should")) answer = pick(p, "run", "leave", "door", "dark", "stay");
        else if (has(t, "here", "there")) answer = g.distanceTo(p) < 48 ? pick(p, "close", "yes", "look") : pick(p, "notyet", "soon");
        else answer = pick(p, "laugh", "alone", "wait", "see", "dark");
        d.reply = answer;
        d.replyIn = 10 + p.getRandom().nextInt(60);
        addNoise(p, 10);
    }

    private static String pick(ServerPlayer p, String... options) { return options[p.getRandom().nextInt(options.length)]; }

    private static void speak(ServerPlayer p, String id) {
        p.playNotifySound(ModSounds.VOICES.get(id).get(), SoundSource.RECORDS, 1.0F, 1.0F);
        String words = ModSounds.LINES.get(id);
        Equipment.evidence(p, 3);
        p.displayClientMessage(net.minecraft.network.chat.Component.literal("§7[radio] §f" + words), false);
    }

    // ---------- sounds only you hear ----------
    private static void playAt(ServerPlayer p, Vec3 at, SoundEvent sound, float volume, float pitch) {
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound),
                SoundSource.HOSTILE, at.x, at.y, at.z, volume, pitch, p.getRandom().nextLong()));
    }

    private static void mindGame(ServerLevel level, ServerPlayer p, Data d, GrinnerEntity g) {
        var r = p.getRandom();
        Vec3 behind = p.position().subtract(p.getViewVector(1).scale(3 + r.nextInt(4)));
        Vec3 somewhere = p.position().add(r.nextInt(25) - 12, r.nextInt(5) - 2, r.nextInt(25) - 12);
        boolean cave = !level.canSeeSky(p.blockPosition());
        switch (r.nextInt(14)) {
            case 0 -> playAt(p, behind, ModSounds.STEP.get(), 1, 1);
            case 1 -> playAt(p, somewhere, SoundEvents.WOODEN_DOOR_OPEN, 1, 0.8F);
            case 2 -> playAt(p, somewhere, r.nextBoolean() ? SoundEvents.ZOMBIE_AMBIENT : SoundEvents.CREEPER_PRIMED, 0.8F, 1);
            case 3 -> playAt(p, behind, ModSounds.WHISPER.get(), 0.8F, 1);
            case 4 -> GrinnerEntity.say(p, CREEPY[r.nextInt(CREEPY.length)]);
            case 5 -> playAt(p, behind, SoundEvents.STONE_STEP, 1, 1);
            case 6 -> playAt(p, somewhere, SoundEvents.STONE_BREAK, 1, 0.8F);
            case 7 -> playAt(p, behind, ModSounds.BREATH.get(), 1, 1);
            case 8 -> playAt(p, p.position().add(r.nextInt(60) - 30, 0, r.nextInt(60) - 30), ModSounds.LAUGH.get(), 4, 0.8F);
            case 9 -> playAt(p, somewhere, SoundEvents.CHEST_OPEN, 0.8F, 0.6F);
            case 10 -> playAt(p, somewhere, cave ? SoundEvents.AMBIENT_CAVE.value() : ModSounds.CLIMB.get(), 1, 0.7F);
            case 11 -> d.knocks = 1;
            case 12 -> d.silence = 600; // the world goes quiet
            default -> { // lights die for a moment
                p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0));
                for (BlockPos pos : BlockPos.betweenClosed(p.blockPosition().offset(-8, -3, -8), p.blockPosition().offset(8, 4, 8))) {
                    BlockState s = level.getBlockState(pos);
                    if (s.is(Blocks.REDSTONE_LAMP) && s.getValue(RedstoneLampBlock.LIT) && d.lamp == null) {
                        d.lamp = pos.immutable();
                        d.lampState = s;
                        level.setBlock(pos, s.setValue(RedstoneLampBlock.LIT, false), 2);
                    }
                }
            }
        }
        d.emf = Math.max(d.emf, 2 + r.nextInt(3));
    }

    // ---------- world ----------
    private static GrinnerEntity find(ServerLevel level, ServerPlayer p, double range) {
        return level.getEntities(GrinnerMod.GRINNER.get(), g -> g.isAlive() && !g.isIllusion() && g.distanceTo(p) < range)
                .stream().min(Comparator.comparingDouble(p::distanceTo)).orElse(null);
    }

    /** Puts a new one on solid ground out of view: surface, cave, treeline or hilltop. */
    private static GrinnerEntity spawn(ServerLevel level, ServerPlayer p, int min, int max) {
        GrinnerEntity g = GrinnerMod.GRINNER.get().create(level);
        if (g == null) return null;
        g.setPos(p.getX(), p.getY(), p.getZ());
        if (!g.relocate(p, min, max)) return null;
        level.addFreshEntity(g);
        return g;
    }

    private static BlockPos nearestDoor(ServerLevel level, BlockPos from) {
        return BlockPos.betweenClosedStream(from.offset(-10, -2, -10), from.offset(10, 3, 10))
                .filter(pos -> level.getBlockState(pos).is(BlockTags.WOODEN_DOORS)
                        && level.getBlockState(pos).getValue(DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER)
                .map(BlockPos::immutable).min(Comparator.comparingDouble(pos -> pos.distSqr(from))).orElse(null);
    }

    private static BlockPos roofAbove(ServerLevel level, BlockPos from) {
        for (int i = 2; i <= 8; i++)
            if (!level.getBlockState(from.above(i)).getCollisionShape(level, from.above(i)).isEmpty()) return from.above(i);
        return null;
    }

    private static BlockPos caveExit(ServerLevel level, BlockPos start) {
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty() && seen.size() < 6000) {
            BlockPos pos = queue.poll();
            if (level.canSeeSky(pos) && !pos.closerThan(start, 12)) {
                for (int i = 0; i < 6 && level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty(); i++) pos = pos.below();
                return pos;
            }
            for (Direction side : Direction.values()) {
                BlockPos next = pos.relative(side);
                if (next.closerThan(start, 48) && level.hasChunkAt(next) && seen.add(next)
                        && level.getBlockState(next).getCollisionShape(level, next).isEmpty()) queue.add(next);
            }
        }
        return null;
    }

    private static void windowTap(ServerLevel level, ServerPlayer p, GrinnerEntity g) {
        BlockPos.betweenClosedStream(p.blockPosition().offset(-8, 0, -8), p.blockPosition().offset(8, 3, 8))
                .filter(pos -> level.getBlockState(pos).is(Tags.Blocks.GLASS) || level.getBlockState(pos).is(Tags.Blocks.GLASS_PANES))
                .map(BlockPos::immutable).findAny().ifPresent(glass -> {
                    level.playSound(null, glass, ModSounds.TAP.get(), SoundSource.HOSTILE, 1.5F, 1);
                    g.tapWindow(p, glass);
                });
    }

    private static void snuffTorch(ServerLevel level, BlockPos at, int r) {
        if (!level.hasChunkAt(at) || !level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return;
        BlockPos.betweenClosedStream(at.offset(-r, -3, -r), at.offset(r, 4, r))
                .filter(pos -> level.getBlockState(pos).is(Blocks.TORCH) || level.getBlockState(pos).is(Blocks.WALL_TORCH))
                .map(BlockPos::immutable).findAny().ifPresent(pos -> level.destroyBlock(pos, true));
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p)) return;
        Data d = data(p);
        ServerLevel level = p.serverLevel();
        var r = p.getRandom();
        long now = level.getGameTime();

        if (d.joinTicks >= 0 && ++d.joinTicks % 60 == 0) {
            GrinnerEntity.say(p, GREETINGS[d.joinTicks / 60 - 1]);
            if (d.joinTicks >= GREETINGS.length * 60) d.joinTicks = -1;
        }

        // noise, movement, hiding spots and routes
        Vec3 pos = p.position();
        Vec3 step = d.last == null ? Vec3.ZERO : pos.subtract(d.last).multiply(1, 0, 1);
        d.last = pos;
        if (step.lengthSqr() < 1) d.velocity = d.velocity.scale(0.9).add(step.scale(0.1));
        if (!p.isCrouching()) d.noise += (float) (Math.min(1, step.length()) * (p.isSprinting() ? 14 : 6));
        d.noise = Math.max(0, Math.min(100, d.noise - 1.2F));
        d.still = p.isCrouching() && step.lengthSqr() < 0.001 ? d.still + 1 : 0;
        if (d.still == 100) remember(p, "hides", p.blockPosition(), 8);
        if (p.tickCount % 600 == 0) remember(p, "routes", p.blockPosition(), 24);
        if (d.lamp != null && p.tickCount % 50 == 0) {
            if (level.getBlockState(d.lamp).is(Blocks.REDSTONE_LAMP)) level.setBlock(d.lamp, d.lampState, 2);
            d.lamp = null;
        }
        if (d.knocks > 0 && p.tickCount % 14 == 0) {
            BlockPos door = nearestDoor(level, p.blockPosition());
            playAt(p, door != null ? Vec3.atCenterOf(door) : pos.add(5, 1, 3), ModSounds.KNOCK.get(), 1.4F, 1);
            d.knocks = 0;
        }

        if (level.dimension() != Level.OVERWORLD || p.isSpectator()) return;
        GrinnerEntity g = find(level, p, GrinnerMod.BOX_RANGE.get());
        if (!p.isCreative()) Equipment.tick(p, g);
        if (g != null && g.isRemoved()) g = null;
        long back = memory(p).getLong("back");
        boolean gone = g == null;

        // EMF: phase sets the level, closeness and activity raise it
        float target = gone ? 0 : (g.getPhase() + 1) * 0.6F + Math.max(0, 40 - g.distanceTo(p)) / 10;
        if (!gone && g.getPhase() == GrinnerEntity.CHASER) target = 5;
        if (!gone && g.getAction() != GrinnerEntity.NONE) target += 1;
        if (r.nextInt(gone ? 900 : 120) == 0) target += 2 + r.nextInt(3);
        d.emf = Math.max(0, Math.min(5, target > d.emf ? target : d.emf - 0.04F));

        // Spirit Box answers and interruptions
        if (d.replyIn > 0 && --d.replyIn == 0 && d.reply != null && boxOn(p)) { speak(p, d.reply); d.emf = 5; }
        if (boxOn(p) && p.tickCount % 200 == 0 && r.nextInt(5) == 0) {
            if (gone) { if (r.nextInt(3) == 0) speak(p, pick(p, "soon", "name")); }
            else if (g.getPhase() == GrinnerEntity.CHASER) speak(p, pick(p, "run", "hungry", "laugh"));
            else if (g.distanceTo(p) < 16) speak(p, pick(p, "behind", "close"));
            else if (g.getPhase() <= GrinnerEntity.STALKER) speak(p, pick(p, "see", "house", "laugh", "sleep", "alone", "watching", "window", "dark", "wait", "hear"));
        }

        if (p.tickCount % 10 == 0) Net.send(p, !gone && g.distanceTo(p) < 40 ? Math.round(d.noise) : -1,
                Math.round(d.emf), d.silence > 0 ? 1 : 0,
                Equipment.temperature(p), Equipment.sanity(p));
        if (d.emf >= 4.5F && p.tickCount % 20 == 0 && (p.getMainHandItem().is(GrinnerMod.EMF.get())
                || p.getOffhandItem().is(GrinnerMod.EMF.get()))) Equipment.evidence(p, 0);
        if (d.silence > 0) d.silence--;
        if (p.isCreative()) return;

        boolean night = level.isNight() || level.isThundering();
        boolean cave = !level.canSeeSky(p.blockPosition())
                && p.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getBlockX(), p.getBlockZ()) - 6;

        // spawning, after a random cooldown
        if (gone) {
            if (p.tickCount % 200 == 0 && now >= back && (night || cave) && r.nextInt(cave ? 8 : level.isThundering() ? 2 : 4) == 0)
                spawn(level, p, 30, cave ? 40 : 64);
            // rare sighting in daylight, far off
            else if (p.tickCount % 2400 == 0 && now >= back && r.nextInt(12) == 0) spawn(level, p, 60, 80);
        }

        if (now >= d.nextEvent && now >= back) {
            d.nextEvent = now + (night ? 500 : 1500) + r.nextInt(1200);
            mindGame(level, p, d, g);
        }
        // nervous animals
        if (!gone && p.tickCount % 60 == 0)
            for (Animal a : level.getEntitiesOfClass(Animal.class, g.getBoundingBox().inflate(10))) {
                Vec3 flee = a.position().add(a.position().subtract(g.position()).normalize().scale(8));
                a.getNavigation().moveTo(flee.x, flee.y, flee.z, 1.4);
            }
        if (gone) return;

        double dist = g.distanceTo(p);
        if (dist < 24 && p.tickCount % (dist < 10 ? 15 : 30) == 0)
            p.playNotifySound(ModSounds.HEART.get(), SoundSource.HOSTILE, (float) (1.2 - dist / 30), 1);
        if (p.tickCount % 40 == 0 && r.nextInt(4) == 0) snuffTorch(level, g.blockPosition(), 3);

        // fake copies and silhouettes
        if (p.tickCount % 600 == 0 && night && r.nextInt(5) == 0) {
            GrinnerEntity copy = spawn(level, p, 26, 44);
            if (copy != null) copy.makeIllusion(r.nextBoolean());
        }

        BlockPos base = base(p);
        boolean atHome = base != null && base.closerThan(p.blockPosition(), 24);
        if (base != null && !atHome && night && p.tickCount % 400 == 0) snuffTorch(level, base, 10);
        if (atHome && night && g.isFree()) {
            if (p.tickCount % 100 == 0 && r.nextInt(8) == 0) windowTap(level, p, g);
            // rare break-in through the door or the roof
            if (p.tickCount % 200 == 0 && now >= d.nextInvasion && !level.canSeeSky(p.blockPosition())
                    && g.getPhase() >= GrinnerEntity.STALKER && r.nextInt(6) == 0) {
                BlockPos door = nearestDoor(level, p.blockPosition());
                BlockPos roof = roofAbove(level, p.blockPosition());
                if (r.nextBoolean() && roof != null) door = null;
                g.startInvasion(p, door, roof);
                d.nextInvasion = now + 12000 + r.nextInt(24000);
            }
        }
        if (cave && p.tickCount % 200 == 0 && dist > 16 && r.nextInt(3) == 0) {
            BlockPos exit = caveExit(level, p.blockPosition());
            if (exit != null) g.lurk(exit, null, 1200);
        }
    }
}
