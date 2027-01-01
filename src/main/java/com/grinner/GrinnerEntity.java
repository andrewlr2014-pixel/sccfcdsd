package com.grinner;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.List;

public class GrinnerEntity extends Monster implements GeoEntity {
    public static final int OBSERVER = 0, STALKER = 1, PREDATOR = 2, CHASER = 3, DISAPPEARED = 4;
    public static final int NONE = 0, PEEK = 1, DUCK = 2, ALERT = 3, LURK = 4, GRAB = 5, DOOR = 6, ROOF = 7;

    private static EntityDataAccessor<Integer> intData() { return SynchedEntityData.defineId(GrinnerEntity.class, EntityDataSerializers.INT); }
    private static EntityDataAccessor<Boolean> boolData() { return SynchedEntityData.defineId(GrinnerEntity.class, EntityDataSerializers.BOOLEAN); }
    private static final EntityDataAccessor<Integer> ACTION = intData(), PHASE = intData(), TARGET = intData(), SURFACE = intData();
    private static final EntityDataAccessor<Boolean> SQUEEZE = boolData();
    private static final EntityDataAccessor<Boolean> CRAWL = boolData(), HIDDEN = boolData(), SILHOUETTE = boolData(),
            ILLUSION = boolData(), STRETCH = boolData();

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    public float tilt, tiltTime; // client only
    private int movingTicks, bumpTicks;
    private int actionTicks, tension, phaseTicks, nextPhaseCheck = 200, lostSight, watched, stuckTicks, standTicks;
    private int stunTicks;
    private int burst, retreat, fakeChase, attackDelay, hiddenTicks;
    private Vec3 grabDir = new Vec3(0, 0, 1);
    private ServerPlayer victim;
    private BlockPos objective;

    public GrinnerEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        setMaxUpStep(1.1F);
        setPersistenceRequired();
        ((GroundPathNavigation) getNavigation()).setCanOpenDoors(true);
        setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, -1.0F);
        setPathfindingMalus(BlockPathTypes.LAVA, -1.0F);
        setPathfindingMalus(BlockPathTypes.DAMAGE_OTHER, -1.0F);
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 200).add(Attributes.ATTACK_DAMAGE, 7)
                .add(Attributes.MOVEMENT_SPEED, 0.26).add(Attributes.FOLLOW_RANGE, 96).add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(ACTION, NONE);
        entityData.define(PHASE, OBSERVER);
        entityData.define(TARGET, -1);
        entityData.define(SURFACE, 0);
        entityData.define(CRAWL, false);
        entityData.define(SQUEEZE, false);
        entityData.define(HIDDEN, false);
        entityData.define(SILHOUETTE, false);
        entityData.define(ILLUSION, false);
        entityData.define(STRETCH, false);
    }
    @Override protected void registerGoals() { goalSelector.addGoal(0, new FloatGoal(this)); }
    @Override protected PathNavigation createNavigation(Level level) { return new WallClimberNavigation(this, level); }

    public int getAction() { return entityData.get(ACTION); }
    public int getPhase() { return entityData.get(PHASE); }
    public int getSurface() { return entityData.get(SURFACE); }
    public boolean isCrawling() { return entityData.get(CRAWL); }
    public boolean isSqueezing() { return entityData.get(SQUEEZE); }
    public boolean isSilhouette() { return entityData.get(SILHOUETTE); }
    public boolean isIllusion() { return entityData.get(ILLUSION); }
    public boolean isStretched() { return entityData.get(STRETCH); }
    public boolean isHidden() { return entityData.hasItem(HIDDEN) && entityData.get(HIDDEN); }
    @Override public boolean isInvisible() { return isHidden() || super.isInvisible(); }
    @Override public boolean onClimbable() { return getSurface() == 1; }
    @Override public boolean shouldBeSaved() { return !isIllusion() && super.shouldBeSaved(); }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override public boolean causeFallDamage(float distance, float multiplier, DamageSource source) { return false; }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (CRAWL.equals(key) || SQUEEZE.equals(key)) refreshDimensions();
    }
    @Override public EntityDimensions getDimensions(Pose pose) {
        if (entityData != null && entityData.hasItem(SQUEEZE) && entityData.get(SQUEEZE)) return EntityDimensions.scalable(0.8F, 0.85F);
        if (entityData != null && entityData.hasItem(CRAWL) && entityData.get(CRAWL)) return EntityDimensions.scalable(1.2F, 2.4F);
        return super.getDimensions(pose);
    }
    @Override protected float getStandingEyeHeight(Pose pose, EntityDimensions size) { return size.height * 0.85F; }
    @Override public net.minecraft.world.phys.AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(3, 2, 3); }

    public void setPhase(int phase) {
        if (phase == getPhase()) return;
        entityData.set(PHASE, phase);
        phaseTicks = 0;
        lostSight = 0;
        nextPhaseCheck = 200 + random.nextInt(300);
        if (phase == PREDATOR) playSound(ModSounds.BREATH.get(), 1.5F, 0.7F);
    }
    private void setAction(int action, int ticks) {
        entityData.set(ACTION, action);
        actionTicks = ticks;
        watched = 0;
        if (action != NONE) getNavigation().stop();
    }
    public void reveal() { entityData.set(HIDDEN, false); entityData.set(SILHOUETTE, false); }
    public void stun(int ticks) { if (getAction() != GRAB) { stunTicks = ticks; getNavigation().stop(); } }
    public boolean isFree() { return !isIllusion() && getAction() == NONE && getPhase() != CHASER; }

    // ---------- body ----------
    @Override public void tick() {
        super.tick();
        if (Math.abs(getX() - xo) + Math.abs(getZ() - zo) > 0.015) movingTicks = 8;
        else if (movingTicks > 0) movingTicks--;
        if (level().isClientSide) return;
        BlockState wall = level().getBlockState(blockPosition().relative(getDirection()));
        bumpTicks = horizontalCollision ? bumpTicks + 1 : 0;
        int surface = (bumpTicks > 12 || (getSurface() == 1 && horizontalCollision)) && !wall.is(BlockTags.LEAVES) && !wall.is(BlockTags.LOGS) && getAction() == NONE ? 1 : 0;
        ServerPlayer prey = prey();
        boolean roofed = !level().noCollision(this, getBoundingBox().move(0, 0.4, 0));
        if (getPhase() == CHASER && getAction() == NONE && prey != null && roofed && (getSurface() != 0 || !onGround())) {
            Vec3 to = prey.position().subtract(position()).multiply(1, 0, 1);
            if (to.lengthSqr() > 9) {
                surface = 2;
                Vec3 step = to.normalize().scale(0.22);
                setDeltaMovement(step.x, 0.12, step.z);
                float yaw = (float) (Math.atan2(-step.x, step.z) * 180 / Math.PI);
                setYRot(yaw);
                yBodyRot = yHeadRot = yaw;
            }
        }
        setNoGravity(surface == 2);
        if (surface != getSurface()) entityData.set(SURFACE, surface);
    }

    private ServerPlayer prey() {
        return level().getEntity(entityData.get(TARGET)) instanceof ServerPlayer p && p.isAlive() ? p : null;
    }

    private boolean open(BlockPos pos) { return level().getBlockState(pos).getCollisionShape(level(), pos).isEmpty(); }

    /** Flattens to get through one-block gaps. */
    private void updateSqueeze() {
        ServerPlayer prey = prey();
        BlockPos front = blockPosition().relative(getDirection());
        boolean gap = open(front) && !open(front.above());
        boolean preyTucked = prey != null && distanceTo(prey) < 8 && !open(prey.blockPosition().above());
        boolean want = getPhase() == CHASER && getAction() == NONE && (gap || preyTucked);
        if (!want && isSqueezing() && !level().noCollision(this,
                EntityDimensions.scalable(1.2F, 2.4F).makeBoundingBox(position()).deflate(0.01))) want = true; // no room to rise yet
        if (want != isSqueezing()) entityData.set(SQUEEZE, want);
    }

    /** Smashes soft blocks that stand between him and you. */
    private void breakThrough(ServerPlayer p) {
        if (tickCount % 15 != 0 || !mayBreak() || !(horizontalCollision || getNavigation().isDone())) return;
        Vec3 to = p.position().subtract(position());
        Direction side = Direction.getNearest(to.x, 0, to.z);
        for (int up = isSqueezing() ? 0 : 2; up >= 0; up--) {
            BlockPos pos = blockPosition().relative(side).above(up);
            if (open(pos) || !breakable(pos)) continue;
            triggerAnim("action", "bang");
            sound(pos, ModSounds.SMASH.get(), 2.0F, 0.9F + random.nextFloat() * 0.2F);
            level().destroyBlock(pos, true, this);
            return;
        }
    }

    private void updateCrawl() {
        updateSqueeze();
        if (isSqueezing()) return;
        boolean moving = !getNavigation().isDone();
        boolean want = getSurface() != 0 || (moving && getPhase() != OBSERVER);
        boolean fits = level().noCollision(this, getType().getDimensions().makeBoundingBox(position()).deflate(0.01));
        if (!fits) want = true;
        standTicks = want ? 0 : standTicks + 5;
        if (want && !isCrawling()) entityData.set(CRAWL, true);
        else if (!want && isCrawling() && standTicks >= 30) entityData.set(CRAWL, false);
    }

    // ---------- senses ----------
    private static boolean facing(Vec3 from, Vec3 look, Vec3 to, double min) { return to.subtract(from).normalize().dot(look) > min; }

    /** Is the player looking at him? Glass does not count as cover. */
    private boolean looking(ServerPlayer p, double min) {
        return !isHidden() && facing(p.getEyePosition(), p.getViewVector(1), getEyePosition(), min)
                && level().clip(new ClipContext(p.getEyePosition(), getEyePosition(), ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
    }

    private boolean canSee(ServerPlayer p) {
        double range = 8 + level().getMaxLocalRawBrightness(p.blockPosition()) * 1.6;
        if (p.isCrouching()) range *= 0.5;
        if (p.isInvisible()) range *= 0.15;
        double d = distanceTo(p);
        return d < range && (d < 4 || facing(getEyePosition(), getViewVector(1), p.getEyePosition(), 0.35)) && hasLineOfSight(p);
    }

    private boolean inBrightLight() { return level().getBrightness(LightLayer.BLOCK, blockPosition()) >= 12; }

    // ---------- brain ----------
    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        ServerPlayer p = level().getNearestPlayer(this, 160) instanceof ServerPlayer sp ? sp : null;
        if (getAction() == GRAB) { tickGrab(); return; }
        if (p == null || p.isCreative() || p.isSpectator() || !p.isAlive()) { getNavigation().stop(); return; }
        entityData.set(TARGET, p.getId());
        double dist = distanceTo(p);
        phaseTicks++;
        if (stunTicks > 0) { stunTicks--; getNavigation().stop(); return; }
        if (isIllusion()) { tickIllusion(p, dist); return; }
        if (tickCount % 5 == 0 && getAction() != PEEK && getAction() != LURK && getAction() != DOOR) updateCrawl();
        if (attackDelay > 0 && --attackDelay == 0 && dist < 3.8 && hasLineOfSight(p)) doHurtTarget(p);

        switch (getAction()) {
            case PEEK -> { tickPeek(p, dist); return; }
            case DUCK -> { if (--actionTicks <= 0) { setAction(NONE, 0); relocate(p, 24, 40); } return; }
            case LURK -> { tickLurk(p, dist); return; }
            case ALERT -> {
                getLookControl().setLookAt(p, 60, 60);
                if (--actionTicks <= 0) { setAction(NONE, 0); setPhase(CHASER); }
                return;
            }
            case DOOR -> { tickDoor(p); return; }
            case ROOF -> { tickRoof(p); return; }
            default -> { }
        }

        // wedged somewhere: slip away
        if (!getNavigation().isDone() && getDeltaMovement().lengthSqr() < 0.0004) stuckTicks++;
        else stuckTicks = 0;
        if (stuckTicks > 80) { stuckTicks = 0; relocate(p, 14, 30); }

        if (--nextPhaseCheck <= 0) choosePhase(p, dist);
        if (!isAlive() || isRemoved()) return;

        boolean sees = canSee(p);
        if (getPhase() != CHASER) {
            if (tickCount % 20 == 0) {
                if (dist < 16) tension += 2;
                if (GameEvents.noise(p) > 50) tension += 4;
                if (sees) tension += 3;
                tension = Math.max(0, Math.min(100, tension - 1));
            }
            boolean provoked = sees && (getPhase() == PREDATOR ? dist < 16 : dist < 5);
            boolean heard = getPhase() == PREDATOR && GameEvents.noise(p) > 75 && dist < 32;
            if (!isHidden() && (provoked || heard)) { alert(p); return; }
        }
        if (GameEvents.nearTrap(p, blockPosition()) && dist > 8) { relocate(p, 16, 32); return; }

        switch (getPhase()) {
            case OBSERVER -> observe(p, dist);
            case STALKER -> stalk(p, dist);
            case PREDATOR -> hunt(p, dist);
            case CHASER -> chase(p, dist, sees);
            default -> { }
        }
    }

    /** Phases do not follow a fixed order: tension, memory and chance decide. */
    private void choosePhase(ServerPlayer p, double dist) {
        nextPhaseCheck = 200 + random.nextInt(400);
        if (getPhase() == CHASER) return;
        int heat = tension + GameEvents.encounters(p) * 4 + (level().isThundering() ? 20 : 0) + (level().isNight() ? 10 : -15);
        int roll = random.nextInt(100);
        if (roll < 8 && phaseTicks > 600) { disappear(p, 1200 + random.nextInt(4800)); return; }
        switch (getPhase()) {
            case OBSERVER -> { if (heat + roll > 80) setPhase(STALKER); }
            case STALKER -> { if (heat + roll > 120) setPhase(PREDATOR); else if (roll < 22) setPhase(OBSERVER); }
            case PREDATOR -> {
                if (heat + roll > 170 && dist < 32) alert(p);
                else if (roll < 30) setPhase(STALKER);
            }
            default -> { }
        }
    }

    public void alert(ServerPlayer p) {
        if (getAction() == GRAB || getPhase() == CHASER) return;
        entityData.set(HIDDEN, false);
        entityData.set(SILHOUETTE, false);
        entityData.set(TARGET, p.getId());
        GameEvents.addEncounter(p);
        setAction(ALERT, 24);
        playSound(ModSounds.SPOT.get(), 3.0F, 0.95F + random.nextFloat() * 0.1F);
    }

    public void disappear(ServerPlayer p, int ticks) {
        GameEvents.disappear(p, ticks);
        if (level() instanceof ServerLevel sl) sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1.5, getZ(), 30, 0.5, 1.2, 0.5, 0.01);
        discard();
    }

    // phase 1: far away, standing, watching
    private void observe(ServerPlayer p, double dist) {
        getLookControl().setLookAt(p, 30, 30);
        if (tickCount % 100 == 0) entityData.set(STRETCH, random.nextInt(4) == 0);
        if (dist < 22 || (inBrightLight() && looking(p, 0.9))) { relocate(p, 36, 56); return; }
        if (dist > 60) { if (tickCount % 20 == 0) walkTo(p.blockPosition(), 0.7); }
        else getNavigation().stop();
        watched = looking(p, 0.95) ? watched + 1 : 0;
        if (watched > 100) { setAction(DUCK, 9); playSound(ModSounds.DUCK.get(), 1.5F, 1); }
        else if (tickCount % 600 == 0 && random.nextBoolean()) relocate(p, 30, 56);
    }

    // phase 2: follows out of sight, freezes when watched, peeks
    private void stalk(ServerPlayer p, double dist) {
        tickHidden(p, dist);
        if (getPhase() != STALKER || getAction() != NONE) return;
        if (!isHidden() && looking(p, 0.75)) {
            getNavigation().stop();
            getLookControl().setLookAt(p, 90, 90);
            if (++watched > 60) { setAction(DUCK, 9); playSound(ModSounds.DUCK.get(), 1.5F, 1); tension += 5; }
            return;
        }
        watched = 0;
        if (tickCount % 400 == 0 && random.nextInt(3) == 0 && peekSpot(p)) return;
        if (tickCount % 20 != 0) return;
        if (dist > 22) walkTo(p.blockPosition(), 0.9);
        else if (dist < 14) relocate(p, 20, 30);
        else getNavigation().stop();
    }

    // phase 3: closer, investigates, predicts where you are going
    private void hunt(ServerPlayer p, double dist) {
        tickHidden(p, dist);
        if (getPhase() != PREDATOR || getAction() != NONE) return;
        if (!isHidden() && dist > 7 && looking(p, 0.85) && random.nextInt(3) != 0) { getNavigation().stop(); return; }
        if (fakeChase > 0) { // pretends to be after something else
            if (--fakeChase == 0) getNavigation().stop();
            return;
        }
        if (tickCount % 500 == 0 && random.nextInt(4) == 0) {
            List<Animal> animals = level().getEntitiesOfClass(Animal.class, getBoundingBox().inflate(16));
            if (!animals.isEmpty()) {
                getNavigation().moveTo(animals.get(0), 1.3);
                fakeChase = 80;
                return;
            }
        }
        if (tickCount % 20 != 0) return;
        if (objective == null || blockPosition().closerThan(objective, 3) || random.nextInt(10) == 0) objective = GameEvents.pointOfInterest(p);
        if (objective != null && random.nextInt(3) == 0) walkTo(objective, 1.0);
        else if (dist > 9) {
            Vec3 ahead = p.position().add(GameEvents.velocity(p).scale(40)); // where you will be
            walkTo(BlockPos.containing(ahead), 1.05);
        } else getNavigation().stop();
    }

    // phase 4
    private void chase(ServerPlayer p, double dist, boolean sees) {
        getLookControl().setLookAt(p, 30, 30);
        lostSight = sees || dist < 5 ? 0 : lostSight + 1;
        if (lostSight > 140 || phaseTicks > 1400) {
            getNavigation().stop();
            if (random.nextBoolean()) disappear(p, 1200 + random.nextInt(2400));
            else { tension = 30; setPhase(STALKER); relocate(p, 24, 40); }
            return;
        }
        if (retreat > 0) { // fake retreat, then straight back
            if (--retreat == 0) playSound(ModSounds.SCREAM.get(), 2.5F, 1.1F);
            return;
        }
        if (dist > 10 && random.nextInt(600) == 0) {
            Vec3 away = position().add(position().subtract(p.position()).normalize().scale(10));
            walkTo(BlockPos.containing(away), 1.2);
            retreat = 40;
            return;
        }
        if (burst > 0) burst--;
        else if (random.nextInt(120) == 0) burst = 30;
        if (tickCount % 6 == 0 && lostSight == 0) getNavigation().moveTo(p, burst > 0 ? 1.85 : 1.4);
        vault();
        openOrBreakDoor();
        if (dist > 2.5 && (!sees || horizontalCollision)) breakThrough(p);
        if (tickCount % 160 == 0 && random.nextBoolean()) GameEvents.taunt(p);
        if (dist < 3.2 && tickCount % 10 == 0 && attackDelay == 0 && hasLineOfSight(p)) {
            if (p.getHealth() <= 11) startGrab(p);
            else {
                triggerAnim("action", "attack");
                playSound(ModSounds.SWIPE.get(), 1.5F, 1);
                attackDelay = 6;
            }
        }
    }

    private void vault() {
        if (!onGround() || !horizontalCollision) return;
        BlockPos front = blockPosition().relative(getDirection());
        boolean low = !level().getBlockState(front).getCollisionShape(level(), front).isEmpty();
        boolean open = level().getBlockState(front.above(2)).getCollisionShape(level(), front.above(2)).isEmpty();
        if (low && open) {
            Vec3 f = Vec3.directionFromRotation(0, getYRot()).scale(0.35);
            setDeltaMovement(f.x, 0.62, f.z);
        }
    }

    private void openOrBreakDoor() {
        for (BlockPos pos : BlockPos.betweenClosed(blockPosition().offset(-1, 0, -1), blockPosition().offset(1, 1, 1))) {
            BlockState s = level().getBlockState(pos);
            if (s.getBlock() instanceof DoorBlock door && s.is(BlockTags.WOODEN_DOORS) && !s.getValue(DoorBlock.OPEN)) {
                door.setOpen(this, level(), s, pos.immutable(), true);
                return;
            }
        }
    }

    // ---------- movement helpers ----------
    private void walkTo(BlockPos pos, double speed) { getNavigation().moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, speed); }

    /** Moves to the spot if there is room for him. */
    private boolean tryPlace(BlockPos feet, boolean crawl) {
        if (!level().hasChunkAt(feet) || level().getBlockState(feet.below()).getCollisionShape(level(), feet.below()).isEmpty()) return false;
        Vec3 old = position();
        boolean was = isCrawling();
        entityData.set(CRAWL, crawl);
        setPos(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
        if (!level().noCollision(this) || !level().getFluidState(feet).isEmpty()) {
            setPos(old);
            entityData.set(CRAWL, was);
            return false;
        }
        getNavigation().stop();
        teleportTo(getX(), getY(), getZ());
        return true;
    }

    /** Reappears somewhere the player is not looking, preferring darkness. */
    public boolean relocate(ServerPlayer p, int min, int max) {
        boolean underground = !level().canSeeSky(p.blockPosition());
        for (int i = 0; i < 40; i++) {
            double a = random.nextDouble() * Math.PI * 2, r = min + random.nextInt(max - min + 1);
            BlockPos pos = BlockPos.containing(p.getX() + Math.cos(a) * r, p.getY(), p.getZ() + Math.sin(a) * r);
            if (underground) {
                for (int dy = 6; dy >= -6; dy--)
                    if (!level().getBlockState(pos.above(dy - 1)).getCollisionShape(level(), pos.above(dy - 1)).isEmpty()
                            && level().getBlockState(pos.above(dy)).isAir()) { pos = pos.above(dy); break; }
            } else pos = level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos);
            if (facing(p.getEyePosition(), p.getViewVector(1), Vec3.atCenterOf(pos.above(2)), 0.45)) continue;
            if (i < 25 && level().getBrightness(LightLayer.BLOCK, pos) > 7) continue;
            if (tryPlace(pos, underground)) {
                lookAt(p, 360, 90);
                yBodyRot = yHeadRot = getYRot();
                return true;
            }
        }
        return false;
    }

    // ---------- hiding and peeking ----------
    private boolean peekSpot(ServerPlayer p) {
        for (int i = 0; i < 40; i++) {
            double a = random.nextDouble() * Math.PI * 2, r = 12 + random.nextInt(14);
            BlockPos pos = level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    BlockPos.containing(p.getX() + Math.cos(a) * r, p.getY(), p.getZ() + Math.sin(a) * r));
            boolean cover = false;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = pos.relative(side).above();
                if (!level().getBlockState(next).getCollisionShape(level(), next).isEmpty()) cover = true;
            }
            if (!cover || Math.abs(pos.getY() - p.getY()) > 8
                    || facing(p.getEyePosition(), p.getViewVector(1), Vec3.atCenterOf(pos.above(2)), 0.5)) continue;
            Vec3 old = position();
            if (!tryPlace(pos, false)) continue;
            if (!hasLineOfSight(p)) { setPos(old); continue; }
            startPeek(p, 200);
            return true;
        }
        return false;
    }

    private void startPeek(ServerPlayer p, int ticks) {
        lookAt(p, 360, 90);
        yBodyRot = yHeadRot = getYRot();
        setAction(PEEK, ticks);
    }

    private void tickPeek(ServerPlayer p, double dist) {
        getNavigation().stop();
        getLookControl().setLookAt(p, 60, 60);
        if (dist < 6 && hasLineOfSight(p)) { setAction(NONE, 0); alert(p); return; }
        watched = looking(p, 0.9) ? watched + 1 : 0;
        if (watched > 14 || --actionTicks <= 0) { setAction(DUCK, 9); playSound(ModSounds.DUCK.get(), 1.5F, 1); }
    }

    /** Crouches outside a window and taps the glass. */
    public void tapWindow(ServerPlayer p, BlockPos glass) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos out = glass.relative(side, 2);
            if (p.distanceToSqr(Vec3.atCenterOf(out)) <= p.distanceToSqr(Vec3.atCenterOf(glass))) continue;
            for (int down = 0; down <= 4; down++) {
                if (tryPlace(out.below(down), true)) {
                    entityData.set(HIDDEN, false);
                    startPeek(p, 120);
                    return;
                }
            }
        }
    }

    /** Waits at a hiding spot: cave mouth, or behind a wall being mined. */
    public boolean lurk(BlockPos feet, BlockPos wall, int ticks) {
        if (!isFree() || isHidden() || !tryPlace(feet, true)) return false;
        objective = wall;
        setAction(LURK, ticks);
        return true;
    }

    public void wallBroken(BlockPos pos, ServerPlayer p) {
        if (getAction() != LURK || !pos.equals(objective)) return;
        setAction(NONE, 0);
        alert(p);
    }

    private void tickLurk(ServerPlayer p, double dist) {
        getNavigation().stop();
        getLookControl().setLookAt(p, 60, 60);
        if (dist < 7 && hasLineOfSight(p)) { setAction(NONE, 0); alert(p); }
        else if (--actionTicks <= 0) { setAction(NONE, 0); relocate(p, 24, 40); }
    }

    // ---------- invisibility ----------
    private void tickHidden(ServerPlayer p, double dist) {
        boolean reader = p.getMainHandItem().is(GrinnerMod.EMF.get()) || p.getOffhandItem().is(GrinnerMod.EMF.get());
        if (!isHidden()) {
            if (tickCount % 20 == 0 && dist > 12 && random.nextInt(reader ? 30 : 90) == 0) {
                entityData.set(HIDDEN, true);
                hiddenTicks = 900;
            }
            return;
        }
        if (dist < 6 && materialize(p)) return;
        if (tickCount % 10 == 0) getNavigation().moveTo(p, 0.8);
        if (--hiddenTicks <= 0) entityData.set(HIDDEN, false);
    }

    private boolean materialize(ServerPlayer p) {
        Vec3 look = p.getViewVector(1).multiply(1, 0, 1).normalize();
        for (double d : new double[]{3, 2.5, 4}) {
            Vec3 at = p.position().add(look.scale(d));
            if (tryPlace(BlockPos.containing(at), false) || tryPlace(BlockPos.containing(at), true)) {
                lookAt(p, 360, 90);
                yBodyRot = yHeadRot = getYRot();
                alert(p);
                return true;
            }
        }
        return false;
    }

    // ---------- illusions ----------
    public void makeIllusion(boolean silhouette) {
        entityData.set(ILLUSION, true);
        entityData.set(SILHOUETTE, silhouette);
        actionTicks = 600;
    }
    private void tickIllusion(ServerPlayer p, double dist) {
        getNavigation().stop();
        getLookControl().setLookAt(p, 30, 30);
        watched = looking(p, 0.95) ? watched + 1 : 0;
        if (watched > 25 || dist < 14 || --actionTicks <= 0) discard();
    }

    // ---------- break-ins ----------
    public void startInvasion(ServerPlayer p, BlockPos door, BlockPos roof) {
        if (!isFree()) return;
        entityData.set(HIDDEN, false);
        if (door != null) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos out = door.relative(side);
                if (p.distanceToSqr(Vec3.atCenterOf(out)) > p.distanceToSqr(Vec3.atCenterOf(door)) && tryPlace(out, true)) {
                    objective = door;
                    lookAt(p, 360, 90);
                    setAction(DOOR, 0);
                    return;
                }
            }
        }
        if (roof != null) {
            for (int up = 1; up <= 3; up++) {
                if (tryPlace(roof.above(up), true)) {
                    objective = roof;
                    setAction(ROOF, 0);
                    return;
                }
            }
        }
    }

    private void sound(BlockPos pos, SoundEvent sound, float volume, float pitch) {
        level().playSound(null, pos, sound, getSoundSource(), volume, pitch);
    }

    private boolean mayBreak() { return ForgeEventFactory.getMobGriefingEvent(level(), this); }

    private void tickDoor(ServerPlayer p) {
        BlockState s = level().getBlockState(objective);
        if (!(s.getBlock() instanceof DoorBlock door)) { finishInvasion(p); return; }
        getNavigation().stop();
        getLookControl().setLookAt(objective.getX() + 0.5, objective.getY() + 1, objective.getZ() + 0.5);
        int t = actionTicks++;
        if (t == 20 || t == 140) { triggerAnim("action", "bang"); sound(objective, ModSounds.KNOCK.get(), 1.8F, 1); }
        if (t == 80 || t == 110) sound(objective, ModSounds.HANDLE.get(), 1.4F, 1);
        if (t >= 180 && t < 260 && t % 20 == 0) {
            triggerAnim("action", "bang");
            sound(objective, ModSounds.SMASH.get(), 1.0F, 1.5F);
            level().levelEvent(1019, objective, 0); // door shudder
        }
        if (t >= 265) {
            triggerAnim("action", "bang");
            sound(objective, ModSounds.SMASH.get(), 2.5F, 1);
            if (mayBreak() && s.is(BlockTags.WOODEN_DOORS)) level().destroyBlock(objective, true, this);
            else if (s.is(BlockTags.WOODEN_DOORS)) door.setOpen(this, level(), s, objective, true);
            BlockPos inside = objective.offset(Integer.signum(objective.getX() - blockPosition().getX()), 0,
                    Integer.signum(objective.getZ() - blockPosition().getZ()));
            tryPlace(inside, true);
            finishInvasion(p);
        }
    }

    private boolean breakable(BlockPos pos) {
        BlockState s = level().getBlockState(pos);
        float hard = s.getDestroySpeed(level(), pos);
        return !s.isAir() && hard >= 0 && hard <= 2.5F && !s.hasBlockEntity();
    }

    private void tickRoof(ServerPlayer p) {
        getNavigation().stop();
        int t = actionTicks++;
        if (t < 120 && t % 25 == 0) sound(blockPosition(), t % 50 == 0 ? ModSounds.CLIMB.get() : ModSounds.CREAK.get(), 1.6F, 0.8F + random.nextFloat() * 0.3F);
        if (t >= 120 && t <= 210) {
            if (t % 20 == 0) { triggerAnim("action", "bang"); sound(objective, ModSounds.SMASH.get(), 0.9F, 1.4F); }
            level().destroyBlockProgress(getId(), objective, (t - 120) / 10);
        }
        if (t > 210) {
            level().destroyBlockProgress(getId(), objective, -1);
            if (mayBreak()) {
                for (int x = 0; x < 2; x++)
                    for (int z = 0; z < 2; z++)
                        if (breakable(objective.offset(x, 0, z))) level().destroyBlock(objective.offset(x, 0, z), true, this);
                BlockPos floor = objective.below();
                for (int i = 0; i < 8 && level().getBlockState(floor.below()).getCollisionShape(level(), floor.below()).isEmpty(); i++)
                    floor = floor.below();
                tryPlace(floor, true);
            }
            finishInvasion(p);
        }
    }

    private void finishInvasion(ServerPlayer p) {
        setAction(NONE, 0);
        setPhase(PREDATOR);
        objective = p.blockPosition().offset(random.nextInt(11) - 5, 0, random.nextInt(11) - 5); // searches room to room
        playSound(ModSounds.BREATH.get(), 1.5F, 0.8F);
    }

    // ---------- the kill ----------
    public void startGrab(ServerPlayer p) {
        victim = p;
        grabDir = p.position().subtract(position()).multiply(1, 0, 1).normalize();
        entityData.set(SQUEEZE, false);
        entityData.set(CRAWL, false);
        entityData.set(SURFACE, 0);
        setAction(GRAB, 0);
        p.stopRiding();
        p.setNoGravity(true);
        p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 140, 0));
        sound(blockPosition(), ModSounds.LAUGH.get(), 2, 0.9F);
    }

    private void release() {
        if (victim != null) victim.setNoGravity(false);
        victim = null;
    }

    private void tickGrab() {
        ServerPlayer p = victim;
        if (p == null || !p.isAlive() || p.isCreative() || p.isSpectator() || p.level() != level() || distanceTo(p) > 12) {
            release();
            setAction(NONE, 0);
            return;
        }
        int t = actionTicks++;
        getNavigation().stop();
        float yaw = (float) (Math.atan2(-grabDir.x, grabDir.z) * 180 / Math.PI);
        setYRot(yaw);
        yBodyRot = yHeadRot = yaw;
        double lift = 1.6 * Math.max(0, Math.min(1, (t - 16) / 24.0));
        double reach = 2.1 - 0.45 * Math.max(0, Math.min(1, (t - 40) / 20.0));
        double x = getX() + grabDir.x * reach, z = getZ() + grabDir.z * reach;
        // never push the player into a ceiling or wall
        var box = p.getDimensions(Pose.STANDING).makeBoundingBox(x, getY() + lift, z);
        while (lift > 0 && !level().noCollision(p, box)) { lift -= 0.2; box = box.move(0, -0.2, 0); }
        if (!level().noCollision(p, box)) { x = p.getX(); z = p.getZ(); }
        p.connection.teleport(x, getY() + Math.max(0, lift), z, yaw + 180, -10);
        p.setDeltaMovement(Vec3.ZERO);
        if (t > 60 && t % 6 == 0 && level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.SQUID_INK, x, p.getEyeY() - 0.3, z, 14, 0.2, 0.3, 0.2, 0.05);
            sound(blockPosition(), ModSounds.FEED.get(), 1.6F, 0.85F + random.nextFloat() * 0.3F);
        }
        if (t == 70) p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60, 0));
        if (t >= 95) {
            release();
            setAction(NONE, 0);
            p.hurt(damageSources().mobAttack(this), 10000);
        }
    }

    @Override public void remove(RemovalReason reason) {
        release();
        super.remove(reason);
    }

    // ---------- being hurt ----------
    @Override public boolean hurt(DamageSource source, float amount) {
        if (isIllusion()) { discard(); return false; }
        boolean hit = super.hurt(source, amount);
        if (hit && !level().isClientSide) {
            if (source.getEntity() instanceof ServerPlayer p && !p.isCreative()) alert(p);
            else if (source.getEntity() == null) GameEvents.learnTrap(this);
        }
        return hit;
    }

    public static void say(ServerPlayer p, String line) { p.sendSystemMessage(Component.literal("<§4???§r> " + line)); }

    // ---------- sounds ----------
    @Override protected void playStepSound(BlockPos pos, BlockState state) {
        if (isHidden() || isIllusion()) return;
        playSound(getSurface() == 0 ? ModSounds.STEP.get() : ModSounds.CLIMB.get(), getPhase() == CHASER ? 1.6F : 0.35F, 0.85F + random.nextFloat() * 0.3F);
        playSound(state.getSoundType().getStepSound(), 0.4F, 0.8F); // different on every surface
    }
    @Override public int getAmbientSoundInterval() { return 100; }
    @Override protected SoundEvent getAmbientSound() {
        return isHidden() || isIllusion() || getPhase() == OBSERVER ? null : getPhase() == CHASER ? ModSounds.CHASEBREATH.get() : ModSounds.BREATH.get();
    }
    @Override protected SoundEvent getHurtSound(DamageSource s) { return ModSounds.HURT.get(); }
    @Override protected SoundEvent getDeathSound() { return ModSounds.DEATH.get(); }

    // ---------- animation ----------
    private static RawAnimation loop(String n) { return RawAnimation.begin().thenLoop("animation.grinner." + n); }
    private static RawAnimation hold(String n) { return RawAnimation.begin().thenPlayAndHold("animation.grinner." + n); }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 10, state -> {
            int a = getAction(), phase = getPhase();
            boolean moving = movingTicks > 0;
            if (isDeadOrDying()) return state.setAndContinue(hold("death"));
            if (a == GRAB) return state.setAndContinue(hold("grab"));
            if (a == ALERT) return state.setAndContinue(hold("alert"));
            if (a == PEEK) return state.setAndContinue(isCrawling() ? loop("window_tap") : hold("peek"));
            if (a == DUCK) return state.setAndContinue(hold("duck"));
            if (a == LURK || a == DOOR) return state.setAndContinue(loop("crawl_idle"));
            if (a == ROOF) return state.setAndContinue(loop("climb_idle"));
            if (isSqueezing()) return state.setAndContinue(loop("squeeze"));
            if (getSurface() != 0) return state.setAndContinue(loop("climb"));
            if (moving) return state.setAndContinue(loop(phase == CHASER ? "sprint" : phase == PREDATOR ? "prowl" : phase == STALKER ? "crawl" : "walk"));
            if (isCrawling()) return state.setAndContinue(loop("crawl_idle"));
            return state.setAndContinue(loop(phase == OBSERVER ? "spy" : phase == STALKER ? "freeze" : "search"));
        }));
        controllers.add(new AnimationController<>(this, "action", 2, state -> PlayState.STOP)
                .triggerableAnim("attack", RawAnimation.begin().thenPlay("animation.grinner.attack"))
                .triggerableAnim("bang", RawAnimation.begin().thenPlay("animation.grinner.bang")));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
