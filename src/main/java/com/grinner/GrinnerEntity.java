package com.grinner;

import com.nyfaria.awcapi.ClimberHelper;
import com.nyfaria.awcapi.entity.ClimberComponent;
import com.nyfaria.awcapi.entity.IAdvancedClimber;
import com.nyfaria.awcapi.entity.movement.ClimberJumpController;
import com.nyfaria.awcapi.entity.movement.ClimberLookController;
import com.nyfaria.awcapi.entity.movement.ClimberMoveController;
import com.nyfaria.awcapi.entity.movement.ClimberPathNavigator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

public class GrinnerEntity extends Monster implements GeoEntity, IAdvancedClimber {
    private final ClimberComponent climber;
    private int giveUp;
    public Vec3 tilt, tiltOffset; // client only: smoothed wall tilt
    public float tiltTime;
    public final float[] armPose = new float[4]; // client only: hand placement smoothing
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private int hitDelay;
    private ServerPlayer hitTarget;
    public static final int IDLE = 0, SPY = 1, HUNT = 2, TAUNT = 3, SEARCH = 4, ALERT = 5, PEEK = 6, DUCK = 7, STALK = 8, LURK = 9;
    private static final EntityDataAccessor<Boolean> PHASED =
            SynchedEntityData.defineId(GrinnerEntity.class, EntityDataSerializers.BOOLEAN);
    private int phaseTime, phaseCooldown = 200, lurkTime, wallTicks, stuckTicks;
    private BlockPos ambushWall;
    private int frozenTicks;
    private int peekTime, watched, nextPeek = 600, standTicks;
    private static final EntityDataAccessor<Integer> STATE =
            SynchedEntityData.defineId(GrinnerEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> CRAWL =
            SynchedEntityData.defineId(GrinnerEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> TARGET =
            SynchedEntityData.defineId(GrinnerEntity.class, EntityDataSerializers.INT);
    private static final String[] TAUNTS = {
            "That was your best hiding spot?",
            "Aww. You're shaking.",
            "I watched you build that little house. Cute.",
            "I could hear you breathing.",
            "Go on. Scream. It won't help.",
            "All that work... and you forgot to check behind you."
    };
    private int timer, searchTime, lostSight, stared, doorTime, cooldown;
    private ServerPlayer victim;
    private BlockPos lastKnown;

    public GrinnerEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        setMaxUpStep(0.6F); // slabs and stairs do not make him tilt
        climber = new ClimberComponent(this);
        moveControl = new ClimberMoveController<>(this);
        lookControl = new ClimberLookController<>(this);
        jumpControl = new ClimberJumpController<>(this);
        navigation = new ClimberPathNavigator<>(this, level, false);
        setPersistenceRequired();
        ((GroundPathNavigation) getNavigation()).setCanOpenDoors(true); // paths go through doors
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 150)
                .add(Attributes.ATTACK_DAMAGE, 7)
                .add(Attributes.MOVEMENT_SPEED, 0.26)
                .add(Attributes.FOLLOW_RANGE, 96)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(STATE, IDLE);
        entityData.define(CRAWL, false);
        entityData.define(TARGET, -1);
        entityData.define(PHASED, false);
    }
    @Override protected void registerGoals() { goalSelector.addGoal(0, new FloatGoal(this)); }

    public int getState() { return entityData.get(STATE); }
    public int getTargetId() { return entityData.get(TARGET); }
    public boolean isCrawling() { return entityData.get(CRAWL); }
    private void setState(int s) { if (getState() != s) entityData.set(STATE, s); }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (CRAWL.equals(key)) refreshDimensions();
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        // null check: this can run before synced data exists
        if (entityData != null && entityData.hasItem(CRAWL) && isCrawling()) return EntityDimensions.scalable(0.9F, 1.9F);
        return super.getDimensions(pose);
    }

    @Override
    public net.minecraft.world.phys.AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(2.5, 1.5, 2.5); }

    @Override
    protected float getStandingEyeHeight(Pose pose, EntityDimensions size) { return size.height * 0.85F; }

    // ---------- climbing and tilting ----------
    @Override public ClimberComponent getClimberComponent() { return climber; }
    @Override public Mob asMob() { return this; }
    @Override public float getMovementSpeed() { return (float) getAttributeValue(Attributes.MOVEMENT_SPEED); }
    @Override public float getBlockSlipperiness(BlockPos pos) {
        return level().getBlockState(pos).getFriction(level(), pos, this) * 0.91F;
    }
    @Override public boolean canClimbOnBlock(BlockState state, BlockPos pos) {
        return !state.is(BlockTags.LEAVES) && !state.is(BlockTags.LOGS);
    }
    @Override public Direction getGroundSide() { return climber == null ? Direction.DOWN : climber.getGroundSide(); }
    @Override public void setLerpYRot(Float v) { }
    @Override public void setLerpXRot(Float v) { }
    @Override public void setLerpYHeadRot(Float v) { }
    @Override public void setLerpHeadSteps(int v) { }

    @Override public void tick() {
        super.tick();
        ClimberHelper.tickClimber(this);
        if (getGroundSide() != Direction.DOWN) wallTicks = 10;
        else if (wallTicks > 0) wallTicks--;
    }
    @Override public void aiStep() {
        super.aiStep();
        ClimberHelper.livingTickClimber(this);
    }
    @Override public void travel(Vec3 input) {
        if (!ClimberHelper.handleTravel(this, input)) super.travel(input);
        ClimberHelper.postTravel(this, input);
    }
    @Override public void move(MoverType type, Vec3 movement) {
        ClimberHelper.handleMove(this, type, movement, true);
        super.move(type, movement);
        ClimberHelper.handleMove(this, type, movement, false);
    }
    @Override protected void jumpFromGround() {
        if (!ClimberHelper.handleJump(this)) super.jumpFromGround();
    }
    @Override public boolean causeFallDamage(float distance, float multiplier, DamageSource source) { return false; }
    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        climber.writeToNbt(tag);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        climber.readFromNbt(tag);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hit = super.hurt(source, amount);
        if (hit && !level().isClientSide) entityData.set(PHASED, false);
        if (hit && !level().isClientSide && source.getEntity() instanceof ServerPlayer p && !p.isCreative() && getState() != TAUNT) {
            entityData.set(TARGET, p.getId());
            giveUp = 0;
            cooldown = 0;
            lostSight = 0;
            setState(HUNT);
            playSound(ModSounds.SCREAM.get(), 3.0F, 0.8F);
            addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 1));
        }
        return hit;
    }

    // ---------- senses ----------
    private boolean facing(Vec3 from, Vec3 look, Vec3 to, double min) {
        return to.subtract(from).normalize().dot(look) > min;
    }

    private boolean canSee(ServerPlayer p) {
        double range = 10 + level().getMaxLocalRawBrightness(p.blockPosition()) * 1.8; // light makes you visible
        if (p.isCrouching()) range *= 0.5;
        if (p.isInvisible()) range *= 0.15;
        double d = distanceTo(p);
        if (d > range) return false;
        // vision cone, except very close
        if (d > 4 && !facing(getEyePosition(), getViewVector(1), p.getEyePosition(), 0.35)) return false;
        return hasLineOfSight(p);
    }

    private boolean canHear(ServerPlayer p) {
        float noise = GameEvents.noise(p);
        if (noise < 25) return false;
        double radius = noise * 0.5 * (hasLineOfSight(p) ? 1.0 : 0.6); // walls muffle
        return distanceTo(p) < radius;
    }

    // ---------- brain ----------
    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (tickCount % 5 == 0 && getState() != PEEK && getState() != DUCK && getState() != LURK) updateCrawl();
        // the hit lands when the claws come down, so you can still dodge
        if (hitDelay > 0 && --hitDelay == 0 && hitTarget != null && hitTarget.isAlive()
                && distanceTo(hitTarget) < 3.8 && hasLineOfSight(hitTarget)) doHurtTarget(hitTarget);
        if (getState() == TAUNT) { tickTaunt(); return; }
        if (cooldown > 0) cooldown--;
        if (giveUp > 0) giveUp--;

        if (!(level().getNearestPlayer(this, 128) instanceof ServerPlayer p) || p.isCreative() || p.isSpectator() || !p.isAlive()) {
            setState(IDLE);
            return;
        }
        double dist = distanceTo(p);
        // wedged between trunks or branches: slip away and come back elsewhere
        if (!getNavigation().isDone() && getDeltaMovement().lengthSqr() < 0.0004) stuckTicks++;
        else stuckTicks = 0;
        if (stuckTicks > 60 && dist > 12) { stuckTicks = 0; vanish(p); }
        if (getState() == LURK) { tickLurk(p); return; }
        if (tickPhase(p, dist)) return;
        boolean sees = cooldown == 0 && canSee(p);
        boolean building = GameEvents.isBuilding(p);

        if (getState() == PEEK || getState() == DUCK) { tickPeek(p); return; }
        if (nextPeek > 0) nextPeek--;
        if (nextPeek == 0 && dist > 16 && (getState() == IDLE || getState() == SPY) && !level().isNight() && tickCount % 20 == 0 && tryPeek(p)) return;

        if (getState() == ALERT) {
            getNavigation().stop();
            getLookControl().setLookAt(p, 60, 60);
            if (--timer <= 0) { setState(HUNT); lastKnown = p.blockPosition(); lostSight = 0; }
            return;
        }

        if (getState() == HUNT) {
            if (sees || dist < 4) lostSight = 0;
            else lostSight++;
            if (lostSight > 15) { loseInterest(); return; }
            getLookControl().setLookAt(p, 30, 30);
            if (lostSight == 0 && tickCount % 8 == 0) getNavigation().moveTo(p, 1.45);
            tryDoor();
            if (dist < 3.2 && tickCount % 20 == 0 && hasLineOfSight(p)) attack(p);
            return;
        }

        // spying: he watches you build from far off
        if (building && dist > 20) {
            setState(SPY);
            getLookControl().setLookAt(p, 30, 30);
            if (dist > 46) { if (tickCount % 40 == 0) moveTo(p.blockPosition(), 1.0); }
            else getNavigation().stop();
            boolean caught = facing(p.getEyePosition(), p.getViewVector(1), getEyePosition(), 0.97) && p.hasLineOfSight(this);
            stared = caught ? stared + 1 : 0;
            if (stared > 30) { stared = 0; vanish(p); }
            return;
        }

        if (sees) {
            entityData.set(TARGET, p.getId());
            setState(ALERT);
            playSound(ModSounds.SPOT.get(), 3.0F, 0.95F + random.nextFloat() * 0.1F);
            timer = 25;
            return;
        }
        if (cooldown == 0 && giveUp == 0 && tickCount % 10 == 0 && canHear(p)) {
            lastKnown = p.blockPosition();
            setState(SEARCH);
            searchTime = 200;
        }

        if (getState() == SEARCH && lastKnown != null) {
            tryDoor();
            if (tickCount % 30 == 0) moveTo(lastKnown.offset(random.nextInt(9) - 4, 0, random.nextInt(9) - 4), 0.85);
            if (--searchTime <= 0) setState(IDLE);
            return;
        }

        // stalks you: keeps its distance by day, creeps right up at night, freezes when seen
        if (cooldown == 0 && giveUp == 0 && dist > 8 && dist < 64) {
            setState(STALK);
            if (looking(p, 0.75)) {
                getNavigation().stop();
                getLookControl().setLookAt(p, 90, 90);
                if (++frozenTicks > 60) { frozenTicks = 0; setState(DUCK); peekTime = 9; playSound(ModSounds.DUCK.get(), 1.5F, 1.0F); }
            } else {
                frozenTicks = 0;
                if (!level().isNight() && dist < 22) { getNavigation().stop(); getLookControl().setLookAt(p, 30, 30); }
                else if (tickCount % 10 == 0) getNavigation().moveTo(p, 0.85);
            }
            return;
        }

        setState(IDLE);
        if (tickCount % 100 == 0) {
            if (giveUp > 0) { // wanders off instead of coming after you
                moveTo(blockPosition().offset(random.nextInt(17) - 8, 0, random.nextInt(17) - 8), 0.7);
                return;
            }
            BlockPos home = GameEvents.home(p);
            BlockPos goal = (level().isNight() && home != null) ? home : p.blockPosition();
            moveTo(goal.offset(random.nextInt(17) - 8, 0, random.nextInt(17) - 8), 0.8);
        }
    }

    // ---------- peeking ----------
    private boolean looking(ServerPlayer p, double min) {
        return facing(p.getEyePosition(), p.getViewVector(1), getEyePosition(), min)
                && level().clip(new net.minecraft.world.level.ClipContext(p.getEyePosition(), getEyePosition(),
                        net.minecraft.world.level.ClipContext.Block.VISUAL, net.minecraft.world.level.ClipContext.Fluid.NONE, p))
                        .getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    /** Appears beside a tree or wall, out of the player's view. */
    private boolean tryPeek(ServerPlayer p) {
        for (int i = 0; i < 40; i++) {
            double a = random.nextDouble() * Math.PI * 2, r = 16 + random.nextInt(10);
            BlockPos pos = level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    BlockPos.containing(p.getX() + Math.cos(a) * r, p.getY(), p.getZ() + Math.sin(a) * r));
            if (!level().hasChunkAt(pos) || Math.abs(pos.getY() - p.getY()) > 8) continue;
            boolean cover = false;
            for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos next = pos.relative(side).above();
                if (!level().getBlockState(next).getCollisionShape(level(), next).isEmpty()) cover = true;
            }
            if (!cover) continue;
            Vec3 old = position();
            if (facing(p.getEyePosition(), p.getViewVector(1), Vec3.atCenterOf(pos.above(2)), 0.5)) continue;
            setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            if (!level().noCollision(this) || !hasLineOfSight(p)) { setPos(old); continue; }
            startPeek(p, 200);
            return true;
        }
        return false;
    }

    private void startPeek(ServerPlayer p, int ticks) {
        getNavigation().stop();
        teleportTo(getX(), getY(), getZ());
        lookAt(p, 360, 90);
        yBodyRot = yHeadRot = getYRot();
        setState(PEEK);
        peekTime = ticks;
        watched = 0;
    }

    private void tickPeek(ServerPlayer p) {
        getNavigation().stop();
        getLookControl().setLookAt(p, 60, 60);
        peekTime--;
        if (getState() == DUCK) {
            if (peekTime <= 0) { setState(IDLE); nextPeek = 600 + random.nextInt(600); vanish(p); }
            return;
        }
        if (distanceTo(p) < 6 && hasLineOfSight(p)) { entityData.set(TARGET, p.getId()); setState(ALERT);
            playSound(ModSounds.SPOT.get(), 3.0F, 0.95F + random.nextFloat() * 0.1F); timer = 25; return; }
        watched = looking(p, 0.9) ? watched + 1 : 0;
        if (watched > 12 || peekTime <= 0) { setState(DUCK); peekTime = 9; playSound(ModSounds.DUCK.get(), 1.5F, 1.0F); }
    }

    // ---------- window tapping ----------
    public boolean freeToHaunt() {
        int s = getState();
        return s == IDLE || s == SPY || s == PEEK || s == STALK;
    }

    /** Crouches outside a window and taps on the glass. */
    public void tapWindow(ServerPlayer p, BlockPos glass) {
        boolean wasCrawling = isCrawling();
        Vec3 old = position();
        entityData.set(CRAWL, true);
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos out = glass.relative(side, 2);
            // only the far side of the window from the player
            if (p.distanceToSqr(Vec3.atCenterOf(out)) <= p.distanceToSqr(Vec3.atCenterOf(glass))) continue;
            for (int down = 0; down <= 4; down++) {
                BlockPos feet = out.below(down);
                if (level().getBlockState(feet.below()).getCollisionShape(level(), feet.below()).isEmpty()) continue;
                setPos(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
                if (!level().noCollision(this)) break;
                startPeek(p, 100);
                return;
            }
        }
        setPos(old);
        entityData.set(CRAWL, wasCrawling);
    }

    private void loseInterest() {
        getNavigation().stop();
        setState(IDLE);
        lastKnown = null;
        giveUp = 600;
        cooldown = 100;
    }

    // ---------- invisibility (EMF reader) ----------
    public boolean isPhased() { return entityData != null && entityData.hasItem(PHASED) && entityData.get(PHASED); }
    @Override public boolean isInvisible() { return isPhased() || super.isInvisible(); }

    private boolean tickPhase(ServerPlayer p, double dist) {
        if (phaseCooldown > 0) phaseCooldown--;
        int s = getState();
        if (!isPhased()) {
            boolean reader = p.getMainHandItem().is(GrinnerMod.EMF.get()) || p.getOffhandItem().is(GrinnerMod.EMF.get());
            if (phaseCooldown == 0 && dist > 10 && (s == IDLE || s == STALK || s == SPY)
                    && (reader || (level().isNight() && random.nextInt(1200) == 0))) {
                entityData.set(PHASED, true);
                phaseTime = 1200;
            }
            return false;
        }
        setState(STALK);
        if (dist < 6 && materialize(p)) return true;
        if (tickCount % 10 == 0) getNavigation().moveTo(p, 0.8);
        if (--phaseTime <= 0) { entityData.set(PHASED, false); phaseCooldown = 600; }
        return true;
    }

    /** Steps out of thin air right in front of you. */
    private boolean materialize(ServerPlayer p) {
        Vec3 look = p.getViewVector(1).multiply(1, 0, 1).normalize();
        Vec3 old = position();
        for (boolean crawl : new boolean[]{false, true}) {
            entityData.set(CRAWL, crawl);
            for (double d : new double[]{3, 2.5, 2, 4}) {
                setPos(p.getX() + look.x * d, p.getY(), p.getZ() + look.z * d);
                if (!level().noCollision(this) || !hasLineOfSight(p)) continue;
                getNavigation().stop();
                teleportTo(getX(), getY(), getZ());
                lookAt(p, 360, 90);
                yBodyRot = yHeadRot = getYRot();
                entityData.set(PHASED, false);
                entityData.set(TARGET, p.getId());
                setState(ALERT);
                timer = 12;
                cooldown = 0;
                giveUp = 0;
                phaseCooldown = 900;
                playSound(ModSounds.SPOT.get(), 3.0F, 1.1F);
                return true;
            }
        }
        setPos(old);
        return false;
    }

    // ---------- lying in wait ----------
    /** Crouches at a hiding spot: a cave mouth, or behind a wall you are mining. */
    public boolean lurk(BlockPos feet, BlockPos wall, int ticks) {
        if (isPhased() || !(freeToHaunt())) return false;
        boolean was = isCrawling();
        Vec3 old = position();
        entityData.set(CRAWL, true);
        setPos(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
        if (!level().noCollision(this)) { setPos(old); entityData.set(CRAWL, was); return false; }
        getNavigation().stop();
        teleportTo(getX(), getY(), getZ());
        setState(LURK);
        lurkTime = ticks;
        ambushWall = wall;
        return true;
    }

    public void wallBroken(BlockPos pos, ServerPlayer p) {
        if (getState() != LURK || !pos.equals(ambushWall)) return;
        ambushWall = null;
        entityData.set(TARGET, p.getId());
        setState(ALERT);
        timer = 10;
        playSound(ModSounds.SCREAM.get(), 3.0F, 1.0F);
    }

    private void tickLurk(ServerPlayer p) {
        getNavigation().stop();
        getLookControl().setLookAt(p, 60, 60);
        if (distanceTo(p) < 7 && hasLineOfSight(p)) {
            entityData.set(TARGET, p.getId());
            setState(ALERT);
            timer = 10;
            playSound(ModSounds.SPOT.get(), 3.0F, 1.0F);
        } else if (--lurkTime <= 0) {
            setState(IDLE);
            vanish(p);
        }
    }

    private void moveTo(BlockPos pos, double speed) {
        getNavigation().moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, speed);
    }

    private boolean roofed(BlockPos pos) {
        for (int i = 2; i <= 5; i++) {
            BlockPos up = pos.above(i);
            if (!level().getBlockState(up).getCollisionShape(level(), up).isEmpty()) return true;
        }
        return false;
    }

    /** Drops to all fours to follow you indoors, stands only when there is room. */
    private void updateCrawl() {
        // all fours whenever he is moving, chasing or on a wall
        boolean moving = !getNavigation().isDone() || getState() == HUNT || getDeltaMovement().horizontalDistanceSqr() > 0.002;
        boolean chasing = getState() == HUNT || getState() == SEARCH;
        boolean want = chasing && lastKnown != null && blockPosition().closerThan(lastKnown, 10) && roofed(lastKnown);
        if (!want && isCrawling() && !level().noCollision(this, getType().getDimensions().makeBoundingBox(position()).deflate(0.01)))
            want = true;
        if (!want && !isCrawling() && roofed(blockPosition())
                && !level().noCollision(this, getType().getDimensions().makeBoundingBox(position()).deflate(0.01)))
            want = true;
        if (getGroundSide() != Direction.DOWN) want = true;
        if (moving) want = true;
        standTicks = want ? 0 : standTicks + 5;
        if (want && !isCrawling()) entityData.set(CRAWL, true);
        else if (!want && isCrawling() && standTicks >= 40) entityData.set(CRAWL, false);
    }

    /** Bangs on wooden doors, then breaks them (respects the mobGriefing rule). */
    private void tryDoor() {
        BlockPos door = null;
        for (BlockPos pos : BlockPos.betweenClosed(blockPosition().offset(-1, 0, -1), blockPosition().offset(1, 1, 1))) {
            BlockState s = level().getBlockState(pos);
            if (s.is(BlockTags.WOODEN_DOORS) && !s.getValue(net.minecraft.world.level.block.DoorBlock.OPEN)) {
                door = pos.immutable();
                break;
            }
        }
        if (door == null) { doorTime = 0; return; }
        if (++doorTime % 18 == 1) {
            triggerAnim("action", "bang");
            level().playSound(null, door, ModSounds.KNOCK.get(), getSoundSource(), 2.0F, 0.9F + random.nextFloat() * 0.2F);
        }
        if (doorTime > 75 && ForgeEventFactory.getMobGriefingEvent(level(), this)) {
            level().playSound(null, door, ModSounds.SMASH.get(), getSoundSource(), 2.5F, 1.0F);
            level().destroyBlock(door, false, this);
            doorTime = 0;
        }
    }

    private void vanish(ServerPlayer p) {
        for (int i = 0; i < 12; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            BlockPos top = level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    BlockPos.containing(p.getX() + Math.cos(a) * 38, p.getY(), p.getZ() + Math.sin(a) * 38));
            // never reappear where the player is looking
            if (!level().hasChunkAt(top) || facing(p.getEyePosition(), p.getViewVector(1), Vec3.atCenterOf(top), 0.4)) continue;
            getNavigation().stop();
            teleportTo(top.getX() + 0.5, top.getY(), top.getZ() + 0.5);
            return;
        }
    }

    private void attack(ServerPlayer p) {
        if (p.getHealth() <= 11) {
            victim = p;
            timer = 80;
            setState(TAUNT);
            getNavigation().stop();
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 6));
            say(p, TAUNTS[random.nextInt(TAUNTS.length)]);
            playSound(ModSounds.LAUGH.get(), 2.0F, 1.0F);
        } else {
            triggerAnim("action", "attack");
            playSound(ModSounds.SWIPE.get(), 1.5F, 0.9F + random.nextFloat() * 0.2F);
            hitTarget = p;
            hitDelay = 6;
        }
    }

    private void tickTaunt() {
        getNavigation().stop();
        if (victim == null || !victim.isAlive() || victim.isCreative() || victim.isSpectator()
                || victim.level() != level() || distanceTo(victim) > 8) {
            loseInterest();
            return;
        }
        getLookControl().setLookAt(victim, 60, 60);
        if (--timer == 35) say(victim, "Say goodnight.");
        if (timer <= 0) {
            triggerAnim("action", "attack");
            playSound(ModSounds.SWIPE.get(), 1.5F, 0.9F + random.nextFloat() * 0.2F);
            playSound(ModSounds.SCREAM.get(), 3.0F, 1.2F);
            victim.hurt(damageSources().mobAttack(this), 1000F);
            setState(IDLE);
            cooldown = 600;
            if (!isRemoved()) vanish(victim);
        }
    }

    public static void say(ServerPlayer p, String line) {
        p.sendSystemMessage(Component.literal("<§4???§r> " + line));
    }

    // ---------- animation ----------
    private static RawAnimation loop(String n) { return RawAnimation.begin().thenLoop("animation.grinner." + n); }
    private static RawAnimation hold(String n) { return RawAnimation.begin().thenPlayAndHold("animation.grinner." + n); }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 10, state -> {
            int s = getState();
            boolean moving = state.isMoving();
            if (isDeadOrDying()) return state.setAndContinue(hold("death"));
            if (s == TAUNT) return state.setAndContinue(hold("taunt"));
            if (s == PEEK) return state.setAndContinue(isCrawling() ? loop("window_tap") : hold("peek"));
            if (s == DUCK) return state.setAndContinue(hold("duck"));
            if (s == ALERT) return state.setAndContinue(hold("alert"));
            boolean climbing = wallTicks > 0; // steady, no flicker
            if (climbing) return state.setAndContinue(loop(moving || Math.abs(getY() - yo) > 0.02 ? "climb" : "climb_idle"));
            if (moving) return state.setAndContinue(loop(s == HUNT ? "sprint" : "crawl"));
            if (s == STALK) return state.setAndContinue(loop("freeze"));
            if (s == LURK) return state.setAndContinue(loop("crawl_idle"));
            if (s == SEARCH) return state.setAndContinue(loop("search"));
            if (s == SPY) return state.setAndContinue(loop("spy"));
            if (isCrawling()) return state.setAndContinue(loop("crawl_idle"));
            return state.setAndContinue(loop("idle"));
        }));
        // one-shot moves layered on top
        controllers.add(new AnimationController<>(this, "action", 2, state -> PlayState.STOP)
                .triggerableAnim("attack", RawAnimation.begin().thenPlay("animation.grinner.attack"))
                .triggerableAnim("tap", RawAnimation.begin().thenPlay("animation.grinner.tap"))
                .triggerableAnim("bang", RawAnimation.begin().thenPlay("animation.grinner.bang")));
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    @Override protected void playStepSound(BlockPos pos, BlockState state) {
        if (isPhased()) return;
        float volume = getState() == HUNT ? 1.6F : 0.6F;
        playSound(getGroundSide() == Direction.DOWN ? ModSounds.STEP.get() : ModSounds.CLIMB.get(), volume, 0.85F + random.nextFloat() * 0.3F);
        super.playStepSound(pos, state); // also the surface's own footstep
    }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override public int getAmbientSoundInterval() { return 120; }
    @Override protected SoundEvent getAmbientSound() { return getState() == SPY || isPhased() ? null : ModSounds.BREATH.get(); }
    @Override protected SoundEvent getHurtSound(DamageSource s) { return ModSounds.HURT.get(); }
    @Override protected SoundEvent getDeathSound() { return ModSounds.DEATH.get(); }
}
