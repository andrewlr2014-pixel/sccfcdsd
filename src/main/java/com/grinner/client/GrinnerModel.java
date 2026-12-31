package com.grinner.client;

import com.grinner.GrinnerEntity;
import com.grinner.GrinnerMod;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.VoxelShape;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

import java.util.Map;
import java.util.WeakHashMap;

public class GrinnerModel extends GeoModel<GrinnerEntity> {
    private static ResourceLocation id(String path) { return new ResourceLocation(GrinnerMod.ID, path); }
    @Override public ResourceLocation getModelResource(GrinnerEntity e) { return id("geo/grinner.geo.json"); }
    @Override public ResourceLocation getTextureResource(GrinnerEntity e) { return id("textures/entity/grinner.png"); }
    @Override public ResourceLocation getAnimationResource(GrinnerEntity e) { return id("animations/grinner.animation.json"); }

    /** Smoothed values per monster: two arms (x, z), head tilt, grin, neck. */
    private final Map<GrinnerEntity, float[]> smooth = new WeakHashMap<>();

    private static double surface(Level level, double x, double y, double z) {
        for (int dy = 2; dy >= 0; dy--) {
            BlockPos p = BlockPos.containing(x, y + dy + 0.1, z);
            VoxelShape shape = level.getBlockState(p).getCollisionShape(level, p);
            if (!shape.isEmpty()) return p.getY() + shape.max(Direction.Axis.Y) - y;
        }
        return 0;
    }
    private static boolean solid(Level level, double x, double y, double z) {
        BlockPos p = BlockPos.containing(x, y, z);
        return !level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    private CoreGeoBone bone(String name) { return getAnimationProcessor().getBone(name); }

    @Override
    public void setCustomAnimations(GrinnerEntity e, long instanceId, AnimationState<GrinnerEntity> state) {
        float[] v = smooth.computeIfAbsent(e, k -> new float[7]);
        Level level = e.level();
        int action = e.getAction();

        // hands rest on steps and walls, and tuck in beside blocks
        boolean free = !e.isCrawling() && !e.isDeadOrDying() && e.getSurface() == 0 && action == GrinnerEntity.NONE;
        float yaw = e.yBodyRot * Mth.DEG_TO_RAD;
        double fx = -Mth.sin(yaw), fz = Mth.cos(yaw);
        for (int i = 0; i < 2; i++) {
            CoreGeoBone ik = bone(i == 0 ? "ik_left" : "ik_right");
            if (ik == null) continue;
            double side = i == 0 ? 1 : -1;
            double sx = e.getX() + Mth.cos(yaw) * 1.1 * side, sz = e.getZ() + Mth.sin(yaw) * 1.1 * side;
            double forward = 0, inward = 0;
            if (free) {
                forward = Math.acos(1 - Mth.clamp(surface(level, sx + fx * 0.8, e.getY(), sz + fz * 0.8), 0, 2.4) / 3.4);
                for (double d = 0.5; d <= 2.2; d += 0.25) {
                    if (solid(level, sx + fx * d, e.getY() + 1.6, sz + fz * d)) {
                        forward = Math.asin(Mth.clamp((d - 0.9) / 3.4, -0.3, 0.6));
                        break;
                    }
                }
                if (solid(level, sx, e.getY() + 1.4, sz)) inward = 0.3;
            }
            v[i] += ((float) forward - v[i]) * 0.12F;
            v[i + 2] += ((float) inward - v[i + 2]) * 0.12F;
            ik.setRotX(v[i]);
            ik.setRotZ((float) side * v[i + 2]);
        }

        boolean still = action == GrinnerEntity.GRAB || e.isDeadOrDying();
        // slow head tilt while he stares
        boolean staring = !still && (e.getPhase() <= GrinnerEntity.STALKER || action == GrinnerEntity.PEEK) && !state.isMoving();
        v[4] += ((staring ? (e.getId() % 2 == 0 ? 0.9F : -0.9F) : 0) - v[4]) * (staring ? 0.02F : 0.2F);
        // the grin widens as he gets closer to you
        var viewer = Minecraft.getInstance().player;
        float near = viewer == null || still ? 0 : Mth.clamp((16 - e.distanceTo(viewer)) / 12, 0, 1);
        v[5] += (near - v[5]) * 0.05F;
        // neck stretches out
        v[6] += ((e.isStretched() && staring ? 1 : 0) - v[6]) * 0.03F;

        CoreGeoBone tilt = bone("tilt"), face = bone("face"), neckStretch = bone("neckseg"), neck = bone("neck");
        if (tilt != null) { tilt.setRotZ(v[4]); tilt.setPosZ(-7 * v[6]); }
        if (face != null) { face.setScaleX(1 + 0.45F * v[5]); face.setScaleY(1 + 0.15F * v[5]); }
        if (neckStretch != null) neckStretch.setScaleZ(1 + 1.4F * v[6]);
        if (neck != null) {
            EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
            neck.setRotX(still ? 0 : Mth.clamp(data.headPitch(), -35, 35) * Mth.DEG_TO_RAD);
            neck.setRotY(still ? 0 : Mth.clamp(data.netHeadYaw(), -60, 60) * Mth.DEG_TO_RAD);
        }
    }
}
