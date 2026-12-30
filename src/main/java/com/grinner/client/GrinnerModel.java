package com.grinner.client;

import com.grinner.GrinnerEntity;
import com.grinner.GrinnerMod;
import net.minecraft.resources.ResourceLocation;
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

    /** His head keeps tracking you on top of the animation. */
    @Override
    public void setCustomAnimations(GrinnerEntity e, long instanceId, AnimationState<GrinnerEntity> state) {
        CoreGeoBone head = getAnimationProcessor().getBone("head");
        if (head == null || e.getState() == GrinnerEntity.TAUNT || e.isDeadOrDying()) return;
        EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
        head.setRotX(head.getRotX() + data.headPitch() * Mth.DEG_TO_RAD);
        head.setRotY(head.getRotY() + data.netHeadYaw() * Mth.DEG_TO_RAD);
    }
}
