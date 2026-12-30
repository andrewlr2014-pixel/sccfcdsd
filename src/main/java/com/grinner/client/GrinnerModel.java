package com.grinner.client;

import com.grinner.GrinnerEntity;
import com.grinner.GrinnerMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.util.Mth;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

public class GrinnerModel extends GeoModel<GrinnerEntity> {
    private static ResourceLocation id(String path) { return new ResourceLocation(GrinnerMod.ID, path); }
    @Override public ResourceLocation getModelResource(GrinnerEntity e) { return id("geo/grinner.geo.json"); }
    @Override public ResourceLocation getTextureResource(GrinnerEntity e) { return id("textures/entity/grinner.png"); }
    @Override public ResourceLocation getAnimationResource(GrinnerEntity e) { return id("animations/grinner.animation.json"); }

    /** Head tracking lives on its own neck bone, so it never stacks up on the animation. */
    /** Height of the block top under a hand, measured from his feet. */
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

    /** Lays his hands on steps and walls and tucks them in beside blocks, so they don't pass through. */
    private void placeHands(GrinnerEntity e) {
        Level level = e.level();
        int s = e.getState();
        boolean free = !e.isCrawling() && !e.isDeadOrDying() && e.getGroundSide() == Direction.DOWN
                && s != GrinnerEntity.ALERT && s != GrinnerEntity.TAUNT && s != GrinnerEntity.PEEK && s != GrinnerEntity.DUCK;
        float yaw = e.yBodyRot * Mth.DEG_TO_RAD;
        double fx = -Mth.sin(yaw), fz = Mth.cos(yaw);
        for (int i = 0; i < 2; i++) {
            CoreGeoBone bone = getAnimationProcessor().getBone(i == 0 ? "ik_left" : "ik_right");
            if (bone == null) continue;
            double side = i == 0 ? 1 : -1;
            double sx = e.getX() + Mth.cos(yaw) * 1.15 * side, sz = e.getZ() + Mth.sin(yaw) * 1.15 * side;
            double forwardAngle = 0, inward = 0;
            if (free) {
                double h = Mth.clamp(surface(level, sx + fx * 0.8, e.getY(), sz + fz * 0.8), 0, 2.4);
                forwardAngle = Math.acos(1 - h / 3.4);
                for (double d = 0.5; d <= 2.2; d += 0.25) {
                    if (solid(level, sx + fx * d, e.getY() + 1.6, sz + fz * d)) {
                        forwardAngle = Math.asin(Mth.clamp((d - 0.9) / 3.4, -0.3, 0.6));
                        break;
                    }
                }
                if (solid(level, sx, e.getY() + 1.4, sz)) inward = 0.35;
            }
            e.armPose[i] += ((float) forwardAngle - e.armPose[i]) * 0.12F;
            e.armPose[i + 2] += ((float) inward - e.armPose[i + 2]) * 0.12F;
            bone.setRotX(e.armPose[i]);
            bone.setRotZ((float) side * e.armPose[i + 2]);
        }
    }

    @Override
    public void setCustomAnimations(GrinnerEntity e, long instanceId, AnimationState<GrinnerEntity> state) {
        CoreGeoBone neck = getAnimationProcessor().getBone("neck");
        placeHands(e);
        if (neck == null) return;
        boolean still = e.getState() == GrinnerEntity.TAUNT || e.isDeadOrDying();
        EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
        neck.setRotX(still ? 0 : Mth.clamp(data.headPitch(), -35, 35) * Mth.DEG_TO_RAD);
        neck.setRotY(still ? 0 : Mth.clamp(data.netHeadYaw(), -60, 60) * Mth.DEG_TO_RAD);
    }
}
